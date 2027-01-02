package io.github.sumirenokai.vesqen.usage

import io.github.sumirenokai.vesqen.service.ServiceState
import io.github.sumirenokai.vesqen.service.ServiceStatus
import io.github.sumirenokai.vesqen.service.ServiceSwitchGate
import io.github.sumirenokai.vesqen.service.ServiceSwitchSource
import io.github.sumirenokai.vesqen.service.ServiceSwitchStore
import io.github.sumirenokai.vesqen.service.StoredServiceSwitch
import io.github.sumirenokai.vesqen.ui.screens.usageIntroductionDue
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class UsageStatisticsTest {
    @Test fun regionsAreCentralizedAndAnySignalCanRequireConsent() {
        // EU-27, seven outermost regions with their own codes, the EEA three, the UK, mainland
        // China and South Korea.
        assertEquals(40, UsageRegionRules.explicitConsentCountries.size)
        UsageRegionRules.explicitConsentCountries.forEach { country ->
            assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf(country.lowercase(), "US")))
            assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf("US", "JP", country)))
        }
        listOf("RE", "GP", "MQ", "GF", "YT", "MF", "AX").forEach {
            assertEquals(it, UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf(it)))
        }
        assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf("uk")))
        // A dual-SIM phone outside the consent regions is default-on, like any other phone there.
        assertEquals(UsageRegionPolicy.DEFAULT_ENABLED, UsageRegionRules.evaluate(listOf("SG", "sg", "SG")))
        // Mainland China and South Korea ask first; Hong Kong, Macao and Taiwan are separate codes.
        assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf("HK", "cn")))
        assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf("KR")))
        assertEquals(UsageRegionPolicy.DEFAULT_ENABLED, UsageRegionRules.evaluate(listOf("HK", "MO", "TW")))
        assertEquals(UsageRegionPolicy.DEFAULT_ENABLED, UsageRegionRules.evaluate(listOf("AU")))
        assertEquals(UsageRegionPolicy.REGION_UNAVAILABLE, UsageRegionRules.evaluate(listOf("", "invalid")))
        assertEquals(UsageRegionPolicy.REGION_UNAVAILABLE, UsageRegionRules.evaluate(emptyList()))
        listOf("CH", "BR", "US", "JP").forEach { assertFalse(UsageRegionRules.explicitConsentCountries.contains(it)) }
    }

    @Test fun theTimeZoneOnlyAddsAReasonToAskFirst() {
        // A US-English tablet with no SIM in Germany, Ireland or the UK asks first (#136 R24).
        listOf("DE", "ie", "uk", "CN").forEach {
            assertEquals(it, UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf("US"), it))
        }
        assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, UsageRegionRules.evaluate(listOf("DE"), "US"))
        assertEquals(UsageRegionPolicy.DEFAULT_ENABLED, UsageRegionRules.evaluate(listOf("US"), "US"))
        // A time zone elsewhere does not turn an unreadable device default-on (#143 Q3).
        assertEquals(UsageRegionPolicy.REGION_UNAVAILABLE, UsageRegionRules.evaluate(emptyList(), "US"))
        assertEquals(UsageRegionPolicy.REGION_UNAVAILABLE, UsageRegionRules.evaluate(listOf(""), "001"))
        assertEquals(UsageRegionPolicy.DEFAULT_ENABLED, UsageRegionRules.evaluate(listOf("US"), null))
    }

    @Test fun utcIsoWeekMonthAndYearBoundariesOnlyProduceBooleans() {
        val now = at("2027-01-01T12:00:00Z")
        val ping = usagePing(facts, now, ready.copy(lastAttemptEpochMs = at("2026-12-31T12:00:00Z")))
        assertTrue(ping.firstToday); assertFalse(ping.firstThisWeek); assertTrue(ping.firstThisMonth)
        assertTrue(usagePing(facts, at("2027-01-04T00:00:00Z"), ready.copy(lastAttemptEpochMs = now)).firstThisWeek)
        val sameDay = usagePing(facts, now, ready.copy(lastAttemptEpochMs = now - 1000))
        assertFalse(sameDay.firstToday); assertFalse(sameDay.firstThisWeek); assertFalse(sameDay.firstThisMonth)
        // One attempt per UTC day: a different UTC date is due even if less than 24 h passed.
        assertFalse(usageAttemptDue(now, now - 1000))
        assertFalse(usageAttemptDue(now, at("2027-01-01T00:00:00Z")))
        assertTrue(usageAttemptDue(now, at("2026-12-31T23:59:59Z")))
        assertTrue(usageAttemptDue(at("2027-01-02T00:00:01Z"), at("2027-01-01T23:59:00Z")))
        // A slightly ahead stamp waits; one a day or more ahead (clock was wrong) does not.
        assertFalse(usageAttemptDue(now, now + 1000))
        assertTrue(usageAttemptDue(now, now + USAGE_DAY_MS + 1))
    }

    @Test fun deviceStringsAreCleanedForTheServer() {
        assertEquals("PD2171_A_15.0.20.1", usageText("PD2171_A_15.0.20.1"))
        assertEquals("lineage_x-userdebug 14 AP2A eng.20240901", usageText("lineage_x-userdebug 14 AP2A eng.john.20240901"))
        // A login can contain dots; everything up to the build date goes.
        assertEquals("lineage_x-userdebug 14 AP2A eng.20240901.123456", usageText("lineage_x-userdebug 14 AP2A eng.john.smith.20240901.123456"))
        assertEquals("aosp_x-userdebug 15 userdebug test-keys", usageText("aosp_x-userdebug 15 userdebug.jane.doe test-keys"))
        // Without a date the login ends at the next separator, and nothing of it survives.
        assertEquals("eng(1)", withoutBuilderLogin("eng.john(1)"))
        assertEquals("eng:userdebug/test-keys", withoutBuilderLogin("eng.john:userdebug/test-keys"))
        assertEquals("eng.20240901", withoutBuilderLogin("eng.jürgen.20240901"))
        assertEquals("eng_x", usageText("eng.john/x"))
        // Vendor build names have no builder login and stay as they are.
        assertEquals("STF-AL00 9.1.0.226(C00E220R1P2)", withoutBuilderLogin("STF-AL00 9.1.0.226(C00E220R1P2)"))
        assertEquals("PD2171_A_15.1.10.5.W10", withoutBuilderLogin("PD2171_A_15.1.10.5.W10"))
        assertEquals("ROM_build_ 1", usageText("ROM/build# 1"))
        assertEquals(160, usageText("x".repeat(300)).length)
        assertEquals("unknown", usageText("  "))
    }

    @Test fun payloadHasOnlyReviewedFieldsAndRecentUsbExpires() {
        val ping = usagePing(facts, RECENT_USB_MS + 100, ready.copy(lastUsbEpochMs = 100))
        assertTrue(ping.recentUsbAudio)
        assertFalse(usagePing(facts, RECENT_USB_MS + 101, ready.copy(lastUsbEpochMs = 100)).recentUsbAudio)
        assertFalse(usagePing(facts, 99, ready.copy(lastUsbEpochMs = 100)).recentUsbAudio)
        assertEquals(setOf("schemaVersion", "appVersion", "channel", "androidVersion", "manufacturer", "model", "romBuild", "bitPerfectMixer", "recentUsbAudio", "firstToday", "firstThisWeek", "firstThisMonth"), ping.fields().keys)
        assertNull(ping.fields()["bitPerfectMixer"])
    }

    @Test fun coldStartForegroundWaitsForPreferencesWithoutLosingItsOneDailyOpportunity() = runBlocking {
        val store = MemoryStore(ready)
        var sends = 0
        val engine = DefaultUsageStatistics(this, store, { UsageRegionPolicy.DEFAULT_ENABLED }, true,
            { true }, { facts }, UsageTransport { sends++; null }, clock = { USAGE_DAY_MS * 10 })
        assertEquals(UsageSettingsStatus.LOADING, engine.snapshot.value.status)
        assertTrue(engine.onForeground())
        yield()
        assertEquals(1, sends)
        assertFalse(engine.onForeground())
    }

    @Test fun defaultOnStillWaitsForFirstIntroductionAndExplicitConsentDefaultsOff() = runBlocking {
        for (policy in UsageRegionPolicy.entries) {
            val store = MemoryStore()
            val engine = engine(store, region = { policy })
            assertEquals(policy == UsageRegionPolicy.DEFAULT_ENABLED, engine.snapshot.value.enabled)
            assertTrue(engine.snapshot.value.introductionRequired)
            assertFalse(engine.onForeground())
            engine.completeIntroduction(true, policy)
            assertTrue(engine.onForeground())
            assertEquals(UsageSettingsStatus.READY, engine.snapshot.value.status)
            assertEquals(if (policy == UsageRegionPolicy.DEFAULT_ENABLED) UsageConsent.DEFAULT_ENABLED else UsageConsent.ACCEPTED, store.value!!.consent)
        }
    }

    @Test fun failureIsSilentAndAttemptReservationSurvivesProcessRecreation() = runBlocking {
        val store = MemoryStore(ready)
        var sends = 0
        val engine = engine(store, transport = UsageTransport { sends++; throw IOException("network") })
        assertTrue(engine.onForeground())
        assertEquals(UsageSettingsStatus.READY, engine.snapshot.value.status)
        assertFalse(engine.onForeground())
        val reopened = engine(store, transport = UsageTransport { sends++; null })
        assertFalse(reopened.onForeground())
        assertEquals(1, sends)
        assertEquals(USAGE_DAY_MS * 10, store.value!!.lastAttemptEpochMs)
    }

    @Test fun offlineUnconfiguredDisabledAndCorruptConsentNeverSendOrReserve() = runBlocking {
        for (mode in 0..3) {
            val store = MemoryStore(if (mode == 2) ready.copy(enabled = false, consent = UsageConsent.DECLINED) else if (mode == 3) ready.copy(consent = UsageConsent.UNDECIDED) else ready)
            var calls = 0
            val engine = engine(store, configured = mode != 1, online = { mode != 0 }, transport = UsageTransport { calls++; null })
            assertFalse(engine.onForeground())
            assertEquals(0, calls)
            assertNull(store.value!!.lastAttemptEpochMs)
        }
    }

    @Test fun withdrawalDoesNotWaitForNetworkAndOnlyOneRequestCanBeInFlight() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val store = MemoryStore(ready)
        var sends = 0
        val engine = engine(store, transport = UsageTransport { sends++; release.await(); null })
        assertTrue(engine.onForeground())
        assertTrue(engine.onForeground())
        engine.setEnabled(false)
        assertFalse(engine.snapshot.value.enabled)
        assertEquals(UsageConsent.DECLINED, store.value!!.consent)
        release.complete(Unit)
        assertEquals(1, sends)
    }

    @Test fun theLastAnswerIsKeptWhateverOrderTheSavesRunIn() = runBlocking {
        val asks = UsageRegionPolicy.EXPLICIT_CONSENT
        val defaultOn = UsageRegionPolicy.DEFAULT_ENABLED
        val introduction = { policy: UsageRegionPolicy, yes: Boolean -> { engine: DefaultUsageStatistics -> engine.completeIntroduction(yes, policy) } }
        val switch = { yes: Boolean -> { engine: DefaultUsageStatistics -> engine.setEnabled(yes) } }
        val cases = listOf(
            Triple(asks, listOf(introduction(asks, true), introduction(asks, false)), UsageConsent.DECLINED),
            Triple(asks, listOf(introduction(asks, false), introduction(asks, true)), UsageConsent.ACCEPTED),
            Triple(asks, listOf(introduction(asks, true), introduction(asks, false), introduction(asks, true)), UsageConsent.ACCEPTED),
            Triple(asks, listOf(introduction(asks, false), introduction(asks, true), introduction(asks, false)), UsageConsent.DECLINED),
            Triple(asks, listOf(switch(true), switch(false)), UsageConsent.DECLINED),
            Triple(asks, listOf(introduction(asks, true), switch(false)), UsageConsent.DECLINED),
            // The same word twice: an answer to the default-on page is no consent here, the one in Settings is.
            Triple(asks, listOf(introduction(defaultOn, true), switch(true)), UsageConsent.ACCEPTED),
            Triple(asks, listOf(switch(true), introduction(defaultOn, true)), UsageConsent.UNDECIDED),
            Triple(defaultOn, listOf(switch(true), introduction(defaultOn, true)), UsageConsent.DEFAULT_ENABLED),
        )
        for ((index, case) in cases.withIndex()) for (newestFirst in listOf(false, true)) {
            val (policy, answers, consent) = case
            val name = "case $index, newest first: $newestFirst"
            val queue = TaskQueue()
            val store = MemoryStore()
            var sends = 0
            val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext + queue), store, { policy }, true, { true },
                { facts }, UsageTransport { sends++; null }, clock = { USAGE_DAY_MS * 10 })
            queue.runAll()
            answers.forEach { it(engine) }
            queue.runAll(newestFirst)
            assertEquals(name, consent, store.value!!.consent)
            assertEquals(name, consent, engine.snapshot.value.consent)
            val sending = consent == UsageConsent.ACCEPTED || consent == UsageConsent.DEFAULT_ENABLED
            assertEquals(name, sending, store.value!!.enabled)
            assertEquals(name, sending, engine.snapshot.value.enabled)
            assertEquals(name, sending, engine(store, region = { policy }, transport = UsageTransport { sends++; null }).onForeground())
            assertEquals(name, if (sending) 1 else 0, sends)
        }
    }

    @Test fun anOlderAnswerDoesNotReplaceTheNewestOneThatCouldNotBeSaved() = runBlocking {
        val queue = TaskQueue()
        val store = MemoryStore()
        val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext + queue), store, { UsageRegionPolicy.EXPLICIT_CONSENT }, true,
            { true }, { facts }, UsageTransport { null }, clock = { USAGE_DAY_MS * 10 })
        queue.runAll()
        engine.completeIntroduction(true, UsageRegionPolicy.EXPLICIT_CONSENT)
        engine.completeIntroduction(false, UsageRegionPolicy.EXPLICIT_CONSENT)
        store.fail = true
        queue.runNewest()
        store.fail = false
        queue.runAll()
        assertEquals(UsageSettingsStatus.STORAGE_UNAVAILABLE, engine.snapshot.value.status)
        assertEquals(UsageConsent.UNDECIDED, store.value!!.consent)
        engine.completeIntroduction(false, UsageRegionPolicy.EXPLICIT_CONSENT)
        queue.runAll()
        assertEquals(UsageSettingsStatus.READY, engine.snapshot.value.status)
        assertEquals(UsageConsent.DECLINED, store.value!!.consent)
    }

    @Test fun changedRegionRequiresConsentButPreviousExplicitChoiceSurvivesRestart() = runBlocking {
        var policy = UsageRegionPolicy.DEFAULT_ENABLED
        val store = MemoryStore(ready.copy(consent = UsageConsent.DEFAULT_ENABLED))
        val engine = engine(store, region = { policy })
        policy = UsageRegionPolicy.EXPLICIT_CONSENT
        engine.onForeground()
        assertFalse(engine.snapshot.value.enabled)
        assertTrue(engine.snapshot.value.introductionRequired)
        assertNull(store.value!!.lastAttemptEpochMs)
        engine.completeIntroduction(true, policy)
        assertFalse(engine(store, region = { policy }).snapshot.value.introductionRequired)
    }

    @Test fun failedDurableReservationStopsTransmissionAndUpdateManifestUsesExistingSeam() = runBlocking {
        val store = MemoryStore(ready)
        var sent = false
        val engine = engine(store, transport = UsageTransport { sent = true; null })
        store.fail = true
        engine.onForeground()
        assertFalse(sent)
        assertEquals(UsageSettingsStatus.STORAGE_UNAVAILABLE, engine.snapshot.value.status)
        var accepted: String? = null
        var standalone = 0
        val success = DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), MemoryStore(ready), { UsageRegionPolicy.DEFAULT_ENABLED }, true,
            { true }, { facts }, UsageTransport { "manifest" }, { accepted = it }, { standalone++ }, { USAGE_DAY_MS * 10 })
        success.onForeground()
        assertEquals("manifest", accepted)
        assertEquals(0, standalone)
    }

    @Test fun aSuccessfulPingWithoutUpdateDataHandsTheCheckBack() = runBlocking {
        fun CoroutineScope.run(transport: UsageTransport): Int {
            var standalone = 0
            DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), MemoryStore(ready), { UsageRegionPolicy.DEFAULT_ENABLED }, true,
                { true }, { facts }, transport, {}, { standalone++ }, { USAGE_DAY_MS * 10 }).also { runBlocking { it.onForeground() } }
            return standalone
        }
        assertEquals(1, run(UsageTransport { null }))
        // A ping that never reached the server was the day's only request (#78): the update check
        // would fail too, so none follows it.
        assertEquals(0, run(UsageTransport { throw IOException("offline") }))
        // A server that answered with an error (a rate limit, a schema mismatch) hands the check back.
        assertEquals(1, run(UsageTransport { throw UsageRequestRejected(429) }))
        assertEquals(1, run(UsageTransport { throw UsageRequestRejected(400) }))
        // OEM firewalls raise SecurityException from DNS; it must not crash playback.
        assertEquals(0, run(UsageTransport { throw SecurityException("Permission denied") }))
    }

    @Test fun aStartedTaskThatSendsNothingStillHandsTheUpdateCheckBackOnce() = runBlocking {
        // onForeground returned true in each case, so the updater skipped its own check and waits
        // for this task (#118).
        fun CoroutineScope.run(store: MemoryStore = MemoryStore(ready), region: () -> UsageRegionPolicy = { UsageRegionPolicy.DEFAULT_ENABLED },
            online: () -> Boolean = { true }, beforeForeground: () -> Unit = {}): Triple<Int, Int, Int> {
            var sends = 0
            var accepted = 0
            var standalone = 0
            val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), store, region, true,
                online, { facts }, UsageTransport { sends++; "manifest" }, { accepted++ }, { standalone++ }, { USAGE_DAY_MS * 10 })
            beforeForeground()
            assertTrue(runBlocking { engine.onForeground() })
            return Triple(sends, accepted, standalone)
        }
        // The person's region now asks for consent first.
        var policy = UsageRegionPolicy.DEFAULT_ENABLED
        assertEquals(Triple(0, 0, 1), run(MemoryStore(ready.copy(consent = UsageConsent.DEFAULT_ENABLED)), region = { policy },
            beforeForeground = { policy = UsageRegionPolicy.EXPLICIT_CONSENT }))
        // The network dropped between the foreground check and the task.
        val answers = ArrayDeque(listOf(true, false))
        assertEquals(Triple(0, 0, 1), run(online = { answers.removeFirstOrNull() ?: false }))
        // The day could not be reserved.
        val failing = MemoryStore(ready)
        assertEquals(Triple(0, 0, 1), run(failing, beforeForeground = { failing.fail = true }))
    }

    @Test fun statisticsTurnedOffJustBeforeThePingIsPreparedHandTheUpdateCheckBack() = runBlocking {
        var sends = 0
        var standalone = 0
        // A queued dispatcher: the switch-off is still waiting when onForeground reads the settings.
        val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext), MemoryStore(ready), { UsageRegionPolicy.DEFAULT_ENABLED },
            true, { true }, { facts }, UsageTransport { sends++; null }, {}, { standalone++ }, { USAGE_DAY_MS * 10 })
        yield()
        engine.setEnabled(false)
        assertTrue(engine.onForeground())
        coroutineContext.job.children.toList().joinAll()
        assertFalse(engine.snapshot.value.enabled)
        assertEquals(0, sends)
        assertEquals(1, standalone)
    }

    @Test fun aRefusalSavedJustBeforeThePingIsPreparedStaysARefusalInAConsentRegion() = runBlocking {
        val store = MemoryStore(ready)
        // As above: the ping task is started while the switch-off is still waiting, and runs after it.
        val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext), store, { UsageRegionPolicy.EXPLICIT_CONSENT },
            true, { true }, { facts }, UsageTransport { error("nothing may be sent") }, clock = { USAGE_DAY_MS * 10 })
        yield()
        engine.setEnabled(false)
        assertTrue(engine.onForeground())
        coroutineContext.job.children.toList().joinAll()
        assertEquals(UsagePreferences(enabled = false, consent = UsageConsent.DECLINED, introductionCompleted = true), store.value)
        assertFalse(usageIntroductionDue(engine.snapshot.value))
    }

    @Test fun leavingThePreselectedSwitchOnIsNoConsentAfterEnteringAConsentRegion() = runBlocking {
        for (answer in listOf(true, false)) {
            var policy = UsageRegionPolicy.DEFAULT_ENABLED
            var sends = 0
            val store = MemoryStore()
            val engine = engine(store, region = { policy }, transport = UsageTransport { sends++; null })
            assertEquals(UsageRegionPolicy.DEFAULT_ENABLED, engine.snapshot.value.regionPolicy)
            // The phone finds a network in the EU while the page with the preselected switch is open.
            policy = UsageRegionPolicy.EXPLICIT_CONSENT
            engine.completeIntroduction(answer, UsageRegionPolicy.DEFAULT_ENABLED)
            // A double tap reaches the engine before the page has changed.
            engine.completeIntroduction(answer, UsageRegionPolicy.DEFAULT_ENABLED)
            assertFalse(engine.snapshot.value.enabled)
            assertFalse(engine.onForeground())
            if (answer) {
                // The page for this region asks, and only its answer counts.
                assertEquals(UsageConsent.UNDECIDED, store.value!!.consent)
                assertTrue(usageIntroductionDue(engine.snapshot.value))
                assertEquals(UsageRegionPolicy.EXPLICIT_CONSENT, engine.snapshot.value.regionPolicy)
                engine.completeIntroduction(true, UsageRegionPolicy.EXPLICIT_CONSENT)
                assertEquals(UsageConsent.ACCEPTED, store.value!!.consent)
                assertTrue(engine.onForeground())
                assertEquals(1, sends)
            } else {
                assertEquals(UsageConsent.DECLINED, store.value!!.consent)
                assertFalse(usageIntroductionDue(engine.snapshot.value))
                assertEquals(0, sends)
            }
        }
    }

    @Test fun theServiceSwitchCanOnlyStopThePingAndHandsTheUpdateCheckBack() = runBlocking {
        fun CoroutineScope.run(status: ServiceStatus?, preferences: UsagePreferences = ready): Triple<Int, Int, Int> {
            var sends = 0
            var standalone = 0
            val source = CountingSource(status)
            DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), MemoryStore(preferences),
                { UsageRegionPolicy.DEFAULT_ENABLED }, true, { true }, { facts }, UsageTransport { sends++; null }, {},
                { standalone++ }, { USAGE_DAY_MS * 10 }, ServiceSwitchGate(source, MemorySwitchStore(), 12),
            ).also { runBlocking { it.onForeground() } }
            return Triple(sends, standalone, source.reads)
        }
        // Enabled: the ping goes out, then hands the update check back as before.
        assertEquals(Triple(1, 1, 1), run(switch(ServiceState.ENABLED)))
        // Paused, retired or unreadable: nothing is sent, and the updater checks on its own.
        listOf(switch(ServiceState.PAUSED), switch(ServiceState.RETIRED), null).forEach { assertEquals(Triple(0, 1, 1), run(it)) }
        // Statistics turned off: the switch file is never read.
        assertEquals(Triple(0, 0, 0), run(switch(ServiceState.ENABLED), ready.copy(enabled = false, consent = UsageConsent.DECLINED)))
    }

    @Test fun turningStatisticsOffWhileTheSwitchIsReadSendsNothing() = runBlocking {
        val switchFile = CompletableDeferred<ServiceStatus?>()
        var sends = 0
        var standalone = 0
        val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), MemoryStore(ready),
            { UsageRegionPolicy.DEFAULT_ENABLED }, true, { true }, { facts }, UsageTransport { sends++; null }, {},
            { standalone++ }, { USAGE_DAY_MS * 10 }, ServiceSwitchGate(object : ServiceSwitchSource {
                override suspend fun read() = switchFile.await()
            }, MemorySwitchStore(), 12))
        assertTrue(engine.onForeground())
        // The ping waits for the switch file; meanwhile the person turns statistics off.
        engine.setEnabled(false)
        assertFalse(engine.snapshot.value.enabled)
        switchFile.complete(switch(ServiceState.ENABLED))
        yield()
        assertEquals(0, sends)
        // Nothing was sent, so the updater checks on its own, as it does when statistics are off.
        assertEquals(1, standalone)
    }

    @Test fun turningStatisticsOffCountsBeforeItIsSaved() = runBlocking {
        val asked = CompletableDeferred<Unit>()
        val switchFile = CompletableDeferred<ServiceStatus?>()
        var sends = 0
        var standalone = 0
        // A queued dispatcher: the ping task runs again before the choice is saved.
        val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext), MemoryStore(ready),
            { UsageRegionPolicy.DEFAULT_ENABLED }, true, { true }, { facts }, UsageTransport { sends++; null }, {},
            { standalone++ }, { USAGE_DAY_MS * 10 }, ServiceSwitchGate(object : ServiceSwitchSource {
                override suspend fun read(): ServiceStatus? { asked.complete(Unit); return switchFile.await() }
            }, MemorySwitchStore(), 12))
        assertTrue(engine.onForeground())
        asked.await()
        switchFile.complete(switch(ServiceState.ENABLED))
        engine.setEnabled(false)
        assertTrue(engine.snapshot.value.enabled)
        coroutineContext.job.children.toList().joinAll()
        assertFalse(engine.snapshot.value.enabled)
        assertEquals(0, sends)
        assertEquals(1, standalone)
    }

    @Test fun aFailedConsentWriteCannotReleaseAnOfflinePing() = runBlocking {
        val store = MemoryStore(ready.copy(enabled = false, consent = UsageConsent.DECLINED))
        var online = false
        var sends = 0
        val engine = engine(store, region = { UsageRegionPolicy.EXPLICIT_CONSENT },
            online = { online }, transport = UsageTransport { sends++; null })
        assertFalse(engine.onForeground())
        store.fail = true
        engine.setEnabled(true)
        assertEquals(UsageSettingsStatus.STORAGE_UNAVAILABLE, engine.snapshot.value.status)
        online = true
        assertFalse(engine.onForeground())
        assertEquals(UsageConsent.DECLINED, store.value!!.consent)
        assertEquals(0, sends)

        store.fail = false
        engine.setEnabled(true)
        assertTrue(engine.onForeground())
        assertFalse(engine.onForeground())
        assertEquals(1, sends)
    }

    @Test fun theSwitchWorksAgainOnceStorageDoes() = runBlocking {
        // The first read fails, so no saved choice is known yet.
        val store = MemoryStore(ready).apply { fail = true }
        var sends = 0
        val engine = engine(store, transport = UsageTransport { sends++; null })
        assertEquals(UsageSettingsStatus.STORAGE_UNAVAILABLE, engine.snapshot.value.status)
        engine.setEnabled(false)
        assertEquals(UsageSettingsStatus.STORAGE_UNAVAILABLE, engine.snapshot.value.status)
        assertEquals(ready, store.value)

        store.fail = false
        engine.setEnabled(false)
        assertEquals(UsageSettingsStatus.READY, engine.snapshot.value.status)
        assertFalse(engine.snapshot.value.enabled)
        assertEquals(UsageConsent.DECLINED, store.value!!.consent)
        assertFalse(engine.onForeground())
        assertEquals(0, sends)
    }

    @Test fun aChoiceOnTheSettingsPageAnswersTheIntroductionThatCouldNotBeSaved() = runBlocking {
        for (enabled in listOf(false, true)) for (policy in listOf(UsageRegionPolicy.DEFAULT_ENABLED, UsageRegionPolicy.EXPLICIT_CONSENT)) {
            // First start with full storage: the answer to the introduction is lost.
            val store = MemoryStore().apply { fail = true }
            val engine = engine(store, region = { policy })
            engine.completeIntroduction(enabled, policy)
            yield()
            assertEquals(UsageSettingsStatus.STORAGE_UNAVAILABLE, engine.snapshot.value.status)

            // Every state from here on: the introduction must not come back, not even between two writes.
            store.fail = false
            val asked = mutableListOf<Boolean>()
            store.onWrite = { asked += usageIntroductionDue(engine.snapshot.value) }
            engine.setEnabled(enabled)
            yield()
            asked += usageIntroductionDue(engine.snapshot.value)
            assertFalse(asked.any { it })
            assertEquals(enabled, engine.snapshot.value.enabled)
            assertEquals(if (enabled) UsageConsent.ACCEPTED else UsageConsent.DECLINED, store.value!!.consent)
            // The next start does not ask again either.
            val restarted = engine(store, region = { policy })
            yield()
            assertFalse(usageIntroductionDue(restarted.snapshot.value))
            assertEquals(enabled, restarted.snapshot.value.enabled)
        }
    }

    @Test fun anUndecidedPersonInAConsentRegionIsNeverShownAsSending() = runBlocking {
        // Saved in a default-on region before the introduction was answered, then opened in the EU.
        val store = MemoryStore(UsagePreferences(enabled = true, consent = UsageConsent.UNDECIDED, introductionCompleted = false))
        val engine = engine(store, region = { UsageRegionPolicy.EXPLICIT_CONSENT })
        yield()
        assertFalse(engine.snapshot.value.enabled)
        assertTrue(engine.snapshot.value.introductionRequired)
        assertFalse(store.value!!.enabled)
        // A default-on region keeps the default until the person answers.
        val defaultOn = engine(MemoryStore(UsagePreferences(enabled = true, consent = UsageConsent.UNDECIDED, introductionCompleted = false)))
        yield()
        assertTrue(defaultOn.snapshot.value.enabled)
    }

    @Test fun aRetiredPingLeavesTheUiAndIsNotAttemptedAgain() = runBlocking {
        var now = USAGE_DAY_MS * 10
        val source = CountingSource(switch(ServiceState.RETIRED))
        var sends = 0
        val engine = DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), MemoryStore(ready),
            { UsageRegionPolicy.DEFAULT_ENABLED }, true, { true }, { facts }, UsageTransport { sends++; null },
            clock = { now }, serviceSwitch = ServiceSwitchGate(source, MemorySwitchStore(), 12))
        engine.onForeground()
        yield()
        assertEquals(ServiceState.RETIRED, engine.snapshot.value.service)
        now += USAGE_DAY_MS
        assertFalse(engine.onForeground())
        assertEquals(1, source.reads)
        assertEquals(0, sends)
    }

    @Test fun fakeExposesSelectionsWithoutStorageOrNetwork() {
        val fake = FakeUsageStatistics()
        fake.completeIntroduction(false, fake.snapshot.value.regionPolicy)
        assertFalse(fake.snapshot.value.enabled)
        assertFalse(fake.snapshot.value.introductionRequired)
        fake.setEnabled(true)
        assertEquals(UsageConsent.ACCEPTED, fake.snapshot.value.consent)
        val defaultOn = FakeUsageStatistics(UsageStatisticsSnapshot(UsageSettingsStatus.READY, regionPolicy = UsageRegionPolicy.DEFAULT_ENABLED))
        defaultOn.completeIntroduction(true, UsageRegionPolicy.DEFAULT_ENABLED)
        assertEquals(UsageConsent.DEFAULT_ENABLED, defaultOn.snapshot.value.consent)
    }

    private fun CoroutineScope.engine(store: MemoryStore, region: () -> UsageRegionPolicy = { UsageRegionPolicy.DEFAULT_ENABLED },
        configured: Boolean = true, online: () -> Boolean = { true }, transport: UsageTransport = UsageTransport { null }) =
        DefaultUsageStatistics(CoroutineScope(coroutineContext + Dispatchers.Unconfined), store, region, configured, online, { facts }, transport, clock = { USAGE_DAY_MS * 10 })
    private class MemoryStore(var value: UsagePreferences? = null) : UsagePreferencesStore {
        var fail = false
        var onWrite: () -> Unit = {}
        override fun read() = value
        override fun write(value: UsagePreferences) { if (fail) throw IOException("storage"); onWrite(); this.value = value }
    }
    /** Dispatchers.IO may run two queued saves in either order; here the test decides. */
    private class TaskQueue : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.addLast(block) }
        fun runNewest() = tasks.removeLast().run()
        fun runAll(newestFirst: Boolean = false) {
            while (tasks.isNotEmpty()) if (newestFirst) runNewest() else tasks.removeFirst().run()
        }
    }
    private val ready = UsagePreferences(true, UsageConsent.ACCEPTED, true)
    private fun switch(usage: ServiceState) = ServiceStatus(usage, ServiceState.ENABLED)
    private class CountingSource(private val status: ServiceStatus?) : ServiceSwitchSource {
        var reads = 0
        override suspend fun read(): ServiceStatus? { reads++; return status }
    }
    private class MemorySwitchStore : ServiceSwitchStore {
        private var value: StoredServiceSwitch? = null
        override fun read() = value
        override fun write(value: StoredServiceSwitch) { this.value = value }
    }
    private val facts = UsageFacts("1.0.0-beta.2", "github", "16", "Example", "Model", "Build", null)
    private fun at(value: String) = Instant.parse(value).toEpochMilli()
}
