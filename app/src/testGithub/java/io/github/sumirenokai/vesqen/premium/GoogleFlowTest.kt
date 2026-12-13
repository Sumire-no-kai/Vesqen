package io.github.sumirenokai.vesqen.premium

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GoogleFlowTest {
    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val signing = testEcKey()
    private val install = SoftwareInstallation(testEcKey())
    private val signed = testLicense(signing, install.getOrCreatePublicKey())
    private val id = "01".repeat(12)
    private val purchase = """{"purchaseId":"$id","createdAt":1000,"revoked":false,"used":1,"remaining":4}"""
    private val requests = mutableListOf<Pair<String, LicenseTransportTest.FixtureConnection>>()
    private var list = "[$purchase]"
    private var fail = false
    private val transport = HttpsLicenseTransport("https://example.invalid") { url ->
        if (fail) error("local failure")
        val action = url.path.substringAfterLast('/')
        val response = when (action) {
            "purchases" -> """{"purchases":$list}"""
            "redeem" -> """{"license":"$signed","remaining":4}"""
            "bind", "unbind" -> """{"ok":true}"""
            else -> error("unexpected request")
        }
        LicenseTransportTest.FixtureConnection(200, response).also { requests.add(action to it) }
    }

    private fun book(onRedeem: () -> Unit = {}) = LicenseBook(scope, AndroidLicenseStore(app), install,
        LicenseVerifier(mapOf(TestKeyId to signing.public)), { _, _, _, _ -> onRedeem(); RedeemReply.Received(signed,4) },
        LicenseRevocations(), {}, io = Dispatchers.Unconfined,
        googleFactory = { GoogleLogin(app, scope, it, transport) })

    private fun callback(start: String) = "vesqen://google/return#" + start.substringAfter("challenge=") + "." + newVerifier()

    @After fun stop() { scope.cancel() }

    @Test fun singlePurchaseSurvivesActivityAndLicenseBookRecreation() {
        val raw = callback(book().google!!.begin(GoogleAction.RESTORE))
        val next = book()
        assertFalse(next.google!!.accept(raw + "x"))
        assertTrue(next.google.accept(raw))
        assertFalse(next.google.accept(raw))
        assertEquals(LicenseState.Active("", 4), next.state.value)
        assertEquals(next.state.value, book().state.value)
        assertEquals(listOf("purchases", "redeem"), requests.map { it.first })
        val connection = requests.last().second
        assertFalse(connection.instanceFollowRedirects)
        assertEquals("", connection.getRequestProperty("User-Agent"))
        val body = JSONObject(connection.written.toString("UTF-8"))
        assertEquals(id, body.getString("purchaseId"))
        assertEquals(raw.substringAfter('#'), body.getString("ticket"))
        val prefix = "vesqen.redeem.google.v1\n" + body.getString("ticket") + "\n$id\n"
        val payload = body.getString("publicKey") + "\n" + body.getLong("requestedAt")
        assertTrue(LicenseCrypto.verify(install.pair!!.public, prefix, payload.toByteArray(),
            java.util.Base64.getDecoder().decode(body.getString("signature"))))
    }

    @Test fun multiplePurchasesWaitForSelectionAndUnlinkAlwaysRequiresChoice() {
        list = "[$purchase," + purchase.replace(id,"02".repeat(12)) + "]"
        val book = book()
        val login = book.google!!
        assertTrue(login.accept(callback(login.begin(GoogleAction.RESTORE))))
        assertEquals(2, login.ui.value.purchases.size)
        assertEquals(LicenseState.None, book.state.value)
        login.choose(login.ui.value.purchases.first())
        assertTrue(book.state.value is LicenseState.Active)
        list = "[$purchase]"
        login.accept(callback(login.begin(GoogleAction.UNBIND)))
        assertEquals(GoogleAction.UNBIND, login.ui.value.selecting)
        login.choose(login.ui.value.purchases.single())
        assertEquals(GoogleNotice.UNBOUND, login.ui.value.notice)
        assertTrue(book.state.value is LicenseState.Active)
    }

    @Test fun leavingDuringActivationCancelsOnlyTheBrowserLaunch() {
        lateinit var active: LicenseBook
        active = book { active.leavePremium() }
        active.submit(TestCode, true)
        assertTrue(active.state.value is LicenseState.Active)
        assertEquals(BindingLaunch.IDLE, active.bindingLaunch.value)
        assertFalse(active.takeBindingLaunch())
    }

    @Test fun leavingAfterActivationClearsTheUnconsumedLaunch() {
        val active = book()
        active.submit(TestCode, true)
        assertTrue(active.state.value is LicenseState.Active)
        assertEquals(BindingLaunch.READY, active.bindingLaunch.value)
        active.leavePremium()
        assertEquals(BindingLaunch.IDLE, active.bindingLaunch.value)
        assertFalse(active.takeBindingLaunch())
    }

    @Test fun bindingFailureLeavesActivatedLicenseAndSettles() {
        val book = book()
        val login = book.google!!
        book.submit("invalid",true)
        assertFalse(book.takeBindingLaunch())
        book.submit(TestCode,true)
        assertTrue(book.takeBindingLaunch())
        assertFalse(book.takeBindingLaunch())
        fail = true
        login.accept(callback(login.begin(GoogleAction.BIND)))
        assertEquals(LicenseResult.LOCAL_FAILURE, login.ui.value.failure)
        assertFalse(book.redeeming.value)
        assertTrue(book.state.value is LicenseState.Active)
        fail = false
        login.accept(callback(login.begin(GoogleAction.BIND)))
        assertEquals(GoogleNotice.BOUND, login.ui.value.notice)
        assertEquals(PurchaseCode.display(TestCode), JSONObject(requests.last().second.written.toString("UTF-8")).getString("code"))
    }

    @Test fun errorsAndInvalidPurchaseDataDoNotStartRecovery() {
        for ((error, notice) in mapOf("INVALID_TICKET" to GoogleNotice.EXPIRED, "ALREADY_BOUND" to GoogleNotice.CONFLICT,
            "NOT_FOUND" to GoogleNotice.EMPTY, "REVOKED" to GoogleNotice.REVOKED)) {
            val ex = assertThrows(GoogleFailure::class.java) { googleResponse(LicenseHttpResponse(400,"""{"error":"$error"}""")) }
            assertEquals(notice, ex.ui.notice)
        }
        assertThrows(InvalidLicenseResponse::class.java) { parsePurchases(JSONObject("""{"purchases":[{}]}""")) }
        val login = book().google!!
        list = "[]"
        login.accept(callback(login.begin(GoogleAction.RESTORE)))
        assertEquals(GoogleNotice.EMPTY, login.ui.value.notice)
        list = "[$purchase]".replace("false","true")
        login.accept(callback(login.begin(GoogleAction.RESTORE)))
        assertEquals(GoogleNotice.REVOKED, login.ui.value.notice)
        assertTrue(requests.all { it.first == "purchases" })
    }
}
