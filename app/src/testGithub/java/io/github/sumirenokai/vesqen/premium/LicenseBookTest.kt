package io.github.sumirenokai.vesqen.premium

import java.security.Signature
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseBookTest {
    private val signer = testEcKey()
    private val verifier = LicenseVerifier(mapOf(TestKeyId to signer.public))
    private val installation = SoftwareInstallation()

    @Test fun malformedCodeStopsBeforeKeyCreationOrNetwork() = runBlocking {
        val book = LicenseBook(this, TestLicenseStore(), installation, verifier, { _, _, _, _ ->
            error("Malformed code must stay offline")
        }, LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        book.redeem("XXXX-XXXX-XXXX-XXXX")
        assertEquals(LicenseResult.MALFORMED, book.lastResult.value)
        assertNull(installation.existingPublicKey())
    }

    @Test fun retriesServerClockOnceWithFreshProofAndKeepsVerifiedLicense() = runBlocking {
        val times = mutableListOf<Long>()
        val store = TestLicenseStore()
        val book = LicenseBook(this, store, installation, verifier, { code, publicKey, at, signature ->
            times += at
            val spki = Base64.getDecoder().decode(publicKey)
            val message = "$code\n$publicKey\n$at".toByteArray()
            assertTrue(LicenseCrypto.verify(checkNotNull(LicenseCrypto.publicKey(spki)),
                "vesqen.redeem.v1\n", message, Base64.getDecoder().decode(signature)))
            if (times.size == 1) RedeemReply.ClockSkew(123456)
            else RedeemReply.Received(testLicense(signer, spki), 4)
        }, LicenseRevocations(), {}, clock = { 42 }, io = Dispatchers.Unconfined)
        book.redeem(PurchaseCode.display(TestCode).lowercase())
        assertEquals(listOf(42L, 123456L), times)
        assertEquals(LicenseResult.ACTIVATED, book.lastResult.value)
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), book.state.value)
        assertEquals(TestCode, store.kept?.code)
    }

    @Test fun startupChecksSignatureInstallationAndBundledRevocations() = runBlocking {
        val encoded = testLicense(signer, installation.getOrCreatePublicKey())
        val kept = KeptLicense(TestCode, encoded, 3)
        fun startup(store: TestLicenseStore, key: InstallationKey, list: LicenseRevocations = LicenseRevocations()): LicenseState =
            LicenseBook(this, store, key, verifier, null,
                list, {}, io = Dispatchers.Unconfined).state.value

        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 3), startup(TestLicenseStore(kept), installation))
        assertEquals(LicenseState.OtherInstallation, startup(TestLicenseStore(kept), SoftwareInstallation(testEcKey())))
        assertEquals(LicenseState.OtherInstallation, startup(TestLicenseStore(kept), SoftwareInstallation()))
        val claims = checkNotNull(verifier.verify(encoded))
        assertEquals(LicenseState.Revoked, startup(TestLicenseStore(kept), installation,
            LicenseRevocations(purchases = setOf(claims.purchaseId))))
        assertEquals(LicenseState.Revoked, startup(TestLicenseStore(kept), installation,
            LicenseRevocations(licenses = setOf(claims.licenseId))))
        assertEquals(LicenseState.None, startup(TestLicenseStore(kept.copy(license = encoded.drop(1))), installation))
    }

    @Test fun failedReplacementKeepsPreviousLicenseIncludingWriteAndSignatureFailures() = runBlocking {
        val original = KeptLicense(TestCode, testLicense(signer, installation.getOrCreatePublicKey()), 3)
        val store = TestLicenseStore(original)
        var next: RedeemReply = RedeemReply.Failed(LicenseResult.REVOKED)
        var calls = 0
        val book = LicenseBook(this, store, installation, verifier, { _, _, _, _ -> calls++; next },
            LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        fun checkFailure(expected: LicenseResult) {
            book.redeem(TestCode)
            assertEquals(expected, book.lastResult.value)
            assertEquals(original, store.kept)
            assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 3), book.state.value)
        }
        checkFailure(LicenseResult.REVOKED)
        next = RedeemReply.Received(testLicense(testEcKey(), installation.getOrCreatePublicKey()), 2)
        checkFailure(LicenseResult.INVALID_RESPONSE)
        next = RedeemReply.Received(testLicense(signer, testEcKey().public.encoded), 2)
        checkFailure(LicenseResult.INVALID_RESPONSE)
        next = RedeemReply.ClockSkew(123)
        checkFailure(LicenseResult.INVALID_RESPONSE)
        assertEquals(5, calls)
        next = RedeemReply.Received(testLicense(signer, installation.getOrCreatePublicKey(), purchase = 3), 2)
        store.failWrite = true
        checkFailure(LicenseResult.LOCAL_FAILURE)
        store.failWrite = false
        book.redeem(TestCode)
        assertEquals(LicenseResult.ACTIVATED, book.lastResult.value)
        assertEquals(next.license, store.kept?.license)
    }

    @Test fun unexpectedStartupFailureSettlesWithoutEscaping() = runBlocking {
        // Some Keystore and storage implementations throw undeclared runtime exceptions (#505 N2).
        val failingStore = object : LicenseStore {
            override fun read(): KeptLicense? = throw IllegalStateException("keystore implementation failure")
            override fun write(license: KeptLicense) = Unit
        }
        val book = LicenseBook(this, failingStore, installation, verifier, null,
            LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        assertEquals(LicenseResult.LOCAL_FAILURE, book.lastResult.value)
        assertEquals(LicenseState.Unavailable, book.state.value)
    }

    @Test fun temporaryStartupFaultsBlockReplacementWithoutSpendingAnActivation() = runBlocking {
        val saved = KeptLicense(TestCode, testLicense(signer, installation.getOrCreatePublicKey()), 3)
        for (fileError in listOf(true, false)) {
            var unavailable = true
            var writes = 0
            var requests = 0
            val store = object : LicenseStore {
                override fun read(): KeptLicense {
                    if (unavailable && fileError) throw java.io.IOException("storage unavailable")
                    return saved
                }
                override fun write(license: KeptLicense) { writes++ }
            }
            val key = object : InstallationKey by installation {
                override fun existingPublicKey(): ByteArray? {
                    if (unavailable) throw java.security.KeyStoreException("provider unavailable")
                    return installation.existingPublicKey()
                }
            }
            val book = LicenseBook(this, store, key, verifier, { _, _, _, _ ->
                requests++
                RedeemReply.Failed(LicenseResult.NETWORK)
            }, LicenseRevocations(), {}, io = Dispatchers.Unconfined)
            assertEquals(LicenseState.Unavailable, book.state.value)
            assertTrue(!book.canRedeem)
            book.redeem(TestCode)
            assertEquals(0, requests)
            assertEquals(0, writes)
            unavailable = false
            if (fileError) book.refreshRevocations() else book.retryLocalRead()
            assertEquals(null, book.lastResult.value)
            assertTrue(book.state.value is LicenseState.Active)
            assertTrue(book.canRedeem)
            assertEquals(0, requests)
            assertEquals(0, writes)
        }
    }

    @Test fun unexpectedRedemptionFailureReportsLocalFailure() = runBlocking {
        val brokenKey = object : InstallationKey {
            override fun existingPublicKey(): ByteArray? = null
            override fun getOrCreatePublicKey(): ByteArray = throw IllegalStateException("keystore implementation failure")
            override fun sign(message: ByteArray): ByteArray = throw IllegalStateException("keystore implementation failure")
        }
        val book = LicenseBook(this, TestLicenseStore(), brokenKey, verifier, { _, _, _, _ ->
            error("A failed key must stay offline")
        }, LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        book.redeem(TestCode)
        assertEquals(LicenseResult.LOCAL_FAILURE, book.lastResult.value)
        assertEquals(false, book.redeeming.value)
    }

    @Test fun rejectsNonCanonicalDer() {
        val bytes = Signature.getInstance("SHA256withECDSA").run {
            initSign(signer.private)
            update(byteArrayOf(1))
            sign()
        }
        assertEquals(64, LicenseCrypto.derToRaw(bytes)?.size)
        assertNull(LicenseCrypto.derToRaw(bytes + 0))
        assertNull(LicenseCrypto.derToRaw(byteArrayOf(0x30,6,2,1,-1,2,1,1)))
        assertNull(LicenseCrypto.derToRaw(byteArrayOf(0x30,7,2,2,0,1,2,1,1)))
    }
}
