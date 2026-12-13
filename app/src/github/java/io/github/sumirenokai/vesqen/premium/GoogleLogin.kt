package io.github.sumirenokai.vesqen.premium

import android.content.Context
import androidx.core.content.edit
import io.github.sumirenokai.vesqen.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class GoogleLogin(
    context: Context,
    private val scope: CoroutineScope,
    private val book: LicenseBook,
    private val transport: HttpsLicenseTransport,
) {
    private val prefs = context.getSharedPreferences("google_login", Context.MODE_PRIVATE)
    private val mutableUi = MutableStateFlow(GoogleUi())
    val ui = mutableUi.asStateFlow()
    val bindReady = MutableStateFlow(false)
    @Volatile private var session: GoogleSession? = null
    @Volatile private var expires = 0L

    init {
        load()?.let(::scheduleRemoval)
    }

    private fun erase() {
        prefs.edit {
            remove("verifier")
            remove("action")
            remove("started")
            remove("binding")
        }
    }

    private fun load(): PendingGoogle? {
        val verifier = prefs.getString("verifier", null) ?: return null
        val action = GoogleAction.entries.find { it.name == prefs.getString("action", null) }
        val started = prefs.getLong("started", 0)
        if (action == null || System.currentTimeMillis() - started !in 0L until 600_000L) {
            erase()
            return null
        }
        return PendingGoogle(action, verifier, started, prefs.getString("binding", "").orEmpty())
    }

    private fun scheduleRemoval(login: PendingGoogle) {
        scope.launch(Dispatchers.Main.immediate) {
            delay((login.started + 600_000L - System.currentTimeMillis()).coerceIn(0, 600_000))
            if (prefs.getString("verifier", null) == login.verifier) erase()
        }
    }

    private fun activeCode() = (book.state.value as? LicenseState.Active)?.code?.takeIf(String::isNotEmpty)

    fun begin(action: GoogleAction): String {
        reset()
        book.clearResult()
        val binding = if (action == GoogleAction.BIND) googleChallenge(checkNotNull(activeCode())) else ""
        val login = PendingGoogle(action, newVerifier(), System.currentTimeMillis(), binding)
        prefs.edit {
            putString("action", action.name)
            putString("verifier", login.verifier)
            putLong("started", login.started)
            putString("binding", binding)
        }
        scheduleRemoval(login)
        return BuildConfig.LICENSE_API_BASE_URL.trimEnd('/') + "/v1/auth/google/start?challenge=" + googleChallenge(login.verifier)
    }

    fun reset(notice: GoogleNotice? = null) {
        erase()
        session = null
        mutableUi.value = GoogleUi(notice)
    }

    fun accept(raw: String?): Boolean {
        val login = load() ?: return false
        val result = login.result(raw, System.currentTimeMillis()) ?: return false
        erase()
        when (result) {
            "failed" -> reset(GoogleNotice.FAILED)
            "cancelled" -> reset(GoogleNotice.CANCELLED)
            else -> {
                val auth = GoogleSession(result, login.verifier, transport, BuildConfig.VERSION_NAME)
                val deadline = System.currentTimeMillis() + 300_000
                book.runGoogle(mutableUi) {
                    when (login.action) {
                        GoogleAction.BIND -> {
                            val code = activeCode()
                            if (code == null || googleChallenge(code) != login.binding) return@runGoogle GoogleUi(GoogleNotice.FAILED)
                            auth.link(code)
                            prefs.edit { putBoolean("linked", true) }
                            GoogleUi(GoogleNotice.BOUND)
                        }
                        else -> {
                            val items = auth.purchases()
                            when {
                                items.isEmpty() -> GoogleUi(GoogleNotice.EMPTY)
                                items.size == 1 && login.action == GoogleAction.RESTORE -> finish(auth, login.action, items.single())
                                else -> {
                                    session = auth
                                    expires = deadline
                                    scope.launch(Dispatchers.Main.immediate) {
                                        delay((deadline - System.currentTimeMillis()).coerceIn(0, 300_000))
                                        if (session === auth) reset(GoogleNotice.EXPIRED)
                                    }
                                    GoogleUi(purchases = items, selecting = login.action)
                                }
                            }
                        }
                    }
                }
            }
        }
        return true
    }

    fun choose(purchase: GooglePurchase) {
        val current = ui.value
        val action = current.selecting ?: return
        val auth = session ?: return
        if (purchase !in current.purchases || System.currentTimeMillis() >= expires) return reset(GoogleNotice.EXPIRED)
        reset()
        book.runGoogle(mutableUi) { finish(auth, action, purchase) }
    }

    private fun finish(auth: GoogleSession, action: GoogleAction, purchase: GooglePurchase): GoogleUi {
        if (action == GoogleAction.UNBIND) {
            auth.unlink(purchase.id)
            prefs.edit { putBoolean("linked", false) }
            return GoogleUi(GoogleNotice.UNBOUND)
        }
        if (purchase.revoked) return GoogleUi(GoogleNotice.REVOKED)
        val result = book.restoreGoogle(auth, purchase.id)
        if (result != LicenseResult.ACTIVATED) return GoogleUi(failure = result)
        prefs.edit { putBoolean("linked", true) }
        return GoogleUi()
    }

    val linkedHere get() = prefs.getBoolean("linked", false)
}
