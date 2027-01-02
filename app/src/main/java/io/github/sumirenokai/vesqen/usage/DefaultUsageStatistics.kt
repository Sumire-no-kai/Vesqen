package io.github.sumirenokai.vesqen.usage

import io.github.sumirenokai.vesqen.service.ReportService
import io.github.sumirenokai.vesqen.service.ServiceState
import io.github.sumirenokai.vesqen.service.ServiceSwitchGate
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DefaultUsageStatistics(
    private val scope: CoroutineScope,
    private val store: UsagePreferencesStore,
    private val region: () -> UsageRegionPolicy,
    private val endpointConfigured: Boolean,
    private val online: () -> Boolean,
    private val facts: () -> UsageFacts,
    private val transport: UsageTransport,
    private val acceptUpdate: (String) -> Unit = {},
    /** The started task brought no update data (no ping sent, or none in the reply): the updater checks on its own. */
    private val missingUpdate: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    /** #96: asked right before each ping. Null only in tests that do not exercise the switch. */
    private val serviceSwitch: ServiceSwitchGate? = null,
) : UsageStatistics {
    private val mutex = Mutex()
    private val pending = AtomicBoolean(false)
    @Volatile private var preferences: UsagePreferences? = null
    /** [introduction] is the region policy of the introduction that was answered; null for the settings switch. */
    private class Answer(val enabled: Boolean, val introduction: UsageRegionPolicy?)
    /**
     * The latest answer, set before it is saved: once the person says no, a prepared ping is not sent. The saves run on
     * several threads in any order, so each one first checks that its answer, this very object, is still the latest.
     */
    @Volatile private var latestAnswer: Answer? = null
    private val mutable = MutableStateFlow(UsageStatisticsSnapshot(endpointConfigured = endpointConfigured))
    override val snapshot = mutable.asStateFlow()

    private val initialization = scope.launch { mutex.withLock { storage { load(); publish(region()) } } }

    private fun load(): UsagePreferences {
        val policy = region()
        val loaded = store.read() ?: UsagePreferences(enabled = policy == UsageRegionPolicy.DEFAULT_ENABLED)
        val saved = if (loaded.consent == UsageConsent.UNDECIDED) loaded.copy(introductionCompleted = false) else loaded
        // Entering a consent region cannot carry a default-on choice across the boundary, and an
        // undecided person there is never shown as sending.
        val next = if (policy != UsageRegionPolicy.DEFAULT_ENABLED &&
            (saved.consent == UsageConsent.DEFAULT_ENABLED || saved.consent == UsageConsent.UNDECIDED))
            saved.copy(enabled = false, consent = UsageConsent.UNDECIDED, introductionCompleted = false) else saved
        store.write(next)
        preferences = next
        return next
    }

    override fun completeIntroduction(enabled: Boolean, shownFor: UsageRegionPolicy) = save(Answer(enabled, shownFor))
    override fun setEnabled(enabled: Boolean) = save(Answer(enabled, introduction = null))

    private fun save(answer: Answer) {
        latestAnswer = answer
        scope.launch { initialization.join(); mutex.withLock { storage {
            // Nothing of it is lost: an answer replaces everything an earlier one saved.
            if (answer !== latestAnswer) return@storage
            // After a failed first read the switch would otherwise stay dead until the next start.
            val saved = preferences ?: load()
            val policy = region()
            // The default-on introduction has its switch on already. If the phone has entered a consent region since,
            // leaving it on is no consent; the page for that region asks instead.
            val askAgain = answer.enabled && answer.introduction == UsageRegionPolicy.DEFAULT_ENABLED && policy != answer.introduction
            val next = if (askAgain) saved.copy(enabled = false, consent = UsageConsent.UNDECIDED, introductionCompleted = false)
            else saved.copy(enabled = answer.enabled,
                consent = if (!answer.enabled) UsageConsent.DECLINED else if (policy == UsageRegionPolicy.DEFAULT_ENABLED && answer.introduction != null)
                    UsageConsent.DEFAULT_ENABLED else UsageConsent.ACCEPTED,
                // The settings page gives the same explanation, so a choice there answers the introduction too.
                introductionCompleted = true)
            store.write(next)
            preferences = next
            publish(policy)
        } } }
    }

    /**
     * Called from the app's foreground hook. True suppresses the updater's duplicate manifest GET:
     * the started task then calls [acceptUpdate] or [missingUpdate] once, unless the ping itself
     * failed, which skips that day's automatic update check (#78).
     */
    suspend fun onForeground(): Boolean {
        initialization.join()
        // A report upload may have read the switch since; show its current word on usage too.
        refreshService()
        val state = mutable.value
        if (state.status != UsageSettingsStatus.READY || !state.enabled || state.introductionRequired ||
            !endpointConfigured || !online()) return false
        // Retired by the owner: no attempt and no switch reading in this app version (#96).
        if (serviceSwitch?.known?.value?.usagePings == ServiceState.RETIRED) return false
        if (pending.get()) return true
        if (!usageAttemptDue(clock(), preferences?.lastAttemptEpochMs)) return false
        if (!pending.compareAndSet(false, true)) return true
        scope.launch {
            try {
                val ping = mutex.withLock { storage {
                    var saved = preferences ?: return@storage null
                    // Turned off while this task waited: that answer stays, whatever the region asks for.
                    if (!saved.enabled) return@storage null
                    val policy = region()
                    if (policy != UsageRegionPolicy.DEFAULT_ENABLED && saved.consent != UsageConsent.ACCEPTED) {
                        saved = saved.copy(enabled = false, introductionCompleted = false, consent = UsageConsent.UNDECIDED)
                        store.write(saved); preferences = saved; publish(policy); return@storage null
                    }
                    val now = clock()
                    if (!saved.introductionCompleted || !online() || !usageAttemptDue(now, saved.lastAttemptEpochMs)) return@storage null
                    val prepared = usagePing(facts(), now, saved)
                    // Reserve before HTTP: connection loss/ack loss/process death cannot cause daily retries.
                    val reserved = saved.copy(lastAttemptEpochMs = now)
                    store.write(reserved); preferences = reserved
                    prepared
                } }
                if (ping != null && sendingAllowed()) {
                    // The switch can only stop the ping. Paused, retired or unreadable: nothing is sent,
                    // and the updater checks on its own as it does when statistics are off. Reading the
                    // file takes time, so the person may turn statistics off meanwhile; ask again.
                    val switchOpen = serviceSwitch == null ||
                        serviceSwitch.check(ReportService.USAGE_PINGS).also { refreshService() } == ServiceState.ENABLED
                    if (!switchOpen || !sendingAllowed()) {
                        missingUpdate()
                        return@launch
                    }
                    var failed = false
                    // A ping that never reached the server skips today's automatic update check
                    // (#78): the network is down, so the check would fail too. Any answer from the
                    // server, an error status included, hands the check back like a reply without
                    // update data: a rate limit or a schema mismatch on the server must not stop
                    // GitHub users from hearing about updates.
                    val manifest = try { transport.send(ping) }
                    catch (_: UsageRequestRejected) { null }
                    catch (_: IOException) { null.also { failed = true } /* No retry, logging or playback dependency. */ }
                    // OEM per-app firewalls surface as SecurityException from DNS, not IOException.
                    catch (_: SecurityException) { null.also { failed = true } }
                    if (manifest != null) acceptUpdate(manifest) else if (!failed) missingUpdate()
                } else {
                    // The region changed, the network dropped, storage failed or statistics were just
                    // turned off. onForeground already told the updater to wait for this task, so
                    // hand the check back, as when the switch stops the ping.
                    missingUpdate()
                }
            } finally { pending.set(false) }
        }
        return true
    }

    fun recordUsbAudioConnection() {
        scope.launch { initialization.join(); mutex.withLock { storage {
            val saved = preferences ?: return@storage
            if (!saved.enabled) return@storage
            val next = saved.copy(lastUsbEpochMs = clock())
            store.write(next); preferences = next
        } } }
    }

    private fun sendingAllowed() =
        latestAnswer?.enabled != false && mutable.value.enabled && mutable.value.status == UsageSettingsStatus.READY

    private fun publish(policy: UsageRegionPolicy) {
        val saved = requireNotNull(preferences)
        mutable.value = UsageStatisticsSnapshot(UsageSettingsStatus.READY, saved.enabled, saved.consent,
            policy, !saved.introductionCompleted, endpointConfigured, serviceSwitch?.known?.value?.usagePings)
    }
    /**
     * No collector: the switch changes only on a reading, and each reading is followed by this. It runs outside
     * [mutex], so the update has to be atomic: a choice saved meanwhile must not be overwritten.
     */
    private fun refreshService() {
        val service = serviceSwitch?.known?.value?.usagePings
        mutable.update { it.copy(service = service) }
    }

    private inline fun <T> storage(block: () -> T): T? = try { block() }
    catch (_: IOException) { mutable.update { it.copy(status = UsageSettingsStatus.STORAGE_UNAVAILABLE) }; null }
}
