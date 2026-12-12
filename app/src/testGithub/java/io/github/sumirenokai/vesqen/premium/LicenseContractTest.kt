package io.github.sumirenokai.vesqen.premium

import android.app.Application
import java.io.File
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LicenseContractTest {
    private fun vector(name: String): JSONObject = JSONObject(File("../contracts/licenses", name).readText())

    @Test fun purchaseCodesFollowWorkerContract() {
        val vector = vector("purchase-codes-v1.json")
        val inputs = vector.getJSONArray("inputs")
        for (index in 0 until inputs.length()) {
            val entry = inputs.getJSONObject(index)
            val expected = if (entry.isNull("normalized")) null else entry.getString("normalized")
            assertEquals(entry.getString("input"), expected, PurchaseCode.normalize(entry.getString("input")))
        }
        val generated = vector.getJSONArray("generations")
        for (index in 0 until generated.length()) {
            val entry = generated.getJSONObject(index)
            assertEquals(entry.getString("display"), PurchaseCode.display(entry.getString("normalized")))
        }
    }

    @Test fun signedBinaryLicenseMatchesWorkerVector() {
        val vector = vector("license-v1.json")
        val key = checkNotNull(LicenseCrypto.publicKey(Base64.getDecoder().decode(vector.getString("signingPublicKey"))))
        val verifier = LicenseVerifier(mapOf(vector.getInt("keyId") to key))
        val encoded = vector.getString("license")
        val claims = checkNotNull(verifier.verify(encoded))
        val expected = vector.getJSONObject("expected")
        assertEquals(expected.getString("purchaseId"), claims.purchaseId)
        assertEquals(expected.getString("licenseId"), claims.licenseId)
        assertEquals(expected.getString("installationFingerprint"), LicenseCrypto.hex(claims.fingerprint))
        assertEquals(expected.getInt("issuedDay"), claims.issuedDay)
        assertTrue(verifier.matchesInstallation(claims, Base64.getDecoder().decode(vector.getString("installationPublicKey"))))
        assertFalse(verifier.matchesInstallation(claims, testEcKey().public.encoded))
        assertNull(LicenseVerifier(emptyMap()).verify(encoded))
        assertNull(verifier.verify(encoded + "="))
        for (offset in listOf(0, 1, 2, 3, 27, 61)) {
            val changed = Base64.getUrlDecoder().decode(encoded)
            changed[offset] = (changed[offset].toInt() xor 1).toByte()
            assertNull(verifier.verify(Base64.getUrlEncoder().withoutPadding().encodeToString(changed)))
        }
    }
}
