package io.github.sumirenokai.vesqen.premium

import android.app.Application
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SignedRevocationsTest {
    private val signer = testEcKey()
    private val keys = mapOf(TestKeyId to signer.public)
    private val verifier = LicenseVerifier(keys)
    private val installation = SoftwareInstallation(testEcKey())
    private val kept = KeptLicense(TestCode, testLicense(signer, installation.getOrCreatePublicKey()), 4)
    private val claims = checkNotNull(verifier.verify(kept.license))

    @Test fun validatesExactBytesAndRejectsMalformedUnknownOrUnsignedDocuments() {
        val payload = """{ "version":1, "generatedAt":20, "purchases":["${claims.purchaseId}"], "licenses":[] }"""
        val response = sign(payload)
        assertEquals(SignedRevocations(20, LicenseRevocations(purchases = setOf(claims.purchaseId))),
            verifySignedRevocations(response, keys))
        val forged = JSONObject(response).put("payload", b64(payload.trimEnd(' ', '}').plus("}").toByteArray()))
        assertNull(verifySignedRevocations(forged.toString(), keys))
        assertNull(verifySignedRevocations(response, emptyMap()))
        assertNull(verifySignedRevocations(sign(payload.replace("version\":1", "version\":2")), keys))
        assertNull(verifySignedRevocations(sign(payload.replace("${claims.purchaseId}", "invalid")), keys))
        assertNull(verifySignedRevocations(sign(payload.replace("\"generatedAt\":20", "\"generatedAt\":20,\"generatedAt\":21")), keys))
        assertNull(verifySignedRevocations(sign(payload + "{}"), keys))
    }

    @Test fun absentLicenseAndNetworkFailureLeaveStateAlone() = runBlocking {
        val store = TestLicenseStore()
        val downloaded = MemoryRevocations()
        var requests = 0
        val book = LicenseBook(this, store, installation, verifier, null, LicenseRevocations(), {},
            io = Dispatchers.Unconfined, revocationStore = downloaded, fetchRevocations = {
                requests++
                throw IOException("offline")
            })
        book.refreshRevocations()
        assertEquals(0, requests)
        assertEquals(LicenseState.None, book.state.value)

        store.kept = kept
        val licensed = LicenseBook(this, store, installation, verifier, null, LicenseRevocations(), {},
            io = Dispatchers.Unconfined, revocationStore = downloaded, fetchRevocations = {
                requests++
                throw IOException("offline")
            })
        licensed.refreshRevocations()
        assertEquals(1, requests)
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), licensed.state.value)
        assertNull(downloaded.saved)
    }

    @Test fun revocationClearsAnEarlierActivationSuccessInTheSameProcess() = runBlocking {
        var response = signedList(1000)
        val book = LicenseBook(this, TestLicenseStore(), installation, verifier,
            { _, _, _, _ -> RedeemReply.Received(kept.license, kept.remaining) }, LicenseRevocations(), {},
            io = Dispatchers.Unconfined, revocationStore = MemoryRevocations(), fetchRevocations = { response })
        book.redeem(TestCode)
        book.refreshRevocations()
        assertEquals(LicenseResult.ACTIVATED, book.lastResult.value)

        response = signedList(2000, purchases = listOf(claims.purchaseId))
        book.refreshRevocations()
        assertEquals(LicenseState.Revoked, book.state.value)
        assertNull(book.lastResult.value)
    }

    @Test fun unexpectedFailuresInSavedOrDownloadedListsLeaveTheLicenseInUse() = runBlocking {
        // Undeclared runtime exceptions must not escape into the application scope (#505 N2).
        val damaged = object : RevocationStore {
            override fun read(): String? = throw IllegalStateException("storage implementation failure")
            override fun write(value: String) = Unit
        }
        val book = LicenseBook(this, TestLicenseStore(kept), installation, verifier, null, LicenseRevocations(), {},
            io = Dispatchers.Unconfined, revocationStore = damaged,
            fetchRevocations = { throw IllegalStateException("transport implementation failure") })
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), kept.remaining), book.state.value)
        book.refreshRevocations()
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), kept.remaining), book.state.value)
    }

    @Test fun comparesFreshnessPersistsAndAppliesBothTypesOfRevocation() = runBlocking {
        for (byPurchase in listOf(true, false)) {
            val store = TestLicenseStore(kept)
            val downloaded = MemoryRevocations()
            var response = signedList(1000)
            val book = LicenseBook(this, store, installation, verifier, null, LicenseRevocations(), {},
                io = Dispatchers.Unconfined, revocationStore = downloaded, fetchRevocations = { response })
            book.refreshRevocations()
            assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), book.state.value)
            val old = downloaded.saved
            response = if (byPurchase) signedList(2000, purchases = listOf(claims.purchaseId))
                else signedList(2000, licenses = listOf(claims.licenseId))
            downloaded.failWrite = true
            book.refreshRevocations()
            assertEquals(old, downloaded.saved)
            assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), book.state.value)
            downloaded.failWrite = false
            book.refreshRevocations()
            assertEquals(LicenseState.Revoked, book.state.value)
            assertEquals(response, downloaded.saved)
            val accepted = response
            for (invalid in listOf(signedList(1000), signedList(2000), "{invalid")) {
                response = invalid
                book.refreshRevocations()
                assertEquals(LicenseState.Revoked, book.state.value)
                assertEquals(accepted, downloaded.saved)
            }
            val offlineRestart = LicenseBook(this, store, installation, verifier, null, LicenseRevocations(), {},
                io = Dispatchers.Unconfined, revocationStore = downloaded)
            assertEquals(LicenseState.Revoked, offlineRestart.state.value)
        }
    }

    private fun signedList(at: Long, purchases: List<String> = emptyList(), licenses: List<String> = emptyList()): String {
        val json = JSONObject().put("version", 1).put("generatedAt", at)
            .put("purchases", org.json.JSONArray(purchases)).put("licenses", org.json.JSONArray(licenses))
        return sign(json.toString())
    }

    private fun sign(payload: String): String {
        val bytes = payload.toByteArray(Charsets.UTF_8)
        return JSONObject().put("keyId", TestKeyId).put("payload", b64(bytes))
            .put("signature", b64(testSignature(signer, "vesqen.revocations.v1\n", bytes))).toString()
    }

    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    private class MemoryRevocations : RevocationStore {
        var saved: String? = null
        var failWrite = false
        override fun read(): String? = saved
        override fun write(value: String) {
            if (failWrite) throw IOException("fixture")
            saved = value
        }
    }
}
