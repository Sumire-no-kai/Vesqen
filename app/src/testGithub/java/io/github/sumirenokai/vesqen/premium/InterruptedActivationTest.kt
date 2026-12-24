package io.github.sumirenokai.vesqen.premium

import android.app.Application
import java.security.KeyPair
import java.security.KeyPairGeneratorSpi
import java.security.KeyStore
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.spec.AlgorithmParameterSpec
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Android 9–11 store the installation key first and its certificate after it, so a killed app can leave the key alone. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class InterruptedActivationTest {
    private val store = InstallationStore().apply { hasCertificate = false }
    private val signer = testEcKey()
    private val provider = Generator()
    private var generated = 0
    private var requests = 0

    @Before fun registerGenerator() { Security.addProvider(provider) }
    @After fun removeGenerator() { Security.removeProvider(provider.name) }

    @Test @Config(sdk = [30])
    fun theNextActivationStartsOverWithANewKey() = runBlocking {
        val licenses = TestLicenseStore()
        val book = book(licenses)
        book.redeem(TestCode)
        assertEquals(LicenseResult.ACTIVATED, book.lastResult.value)
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), book.state.value)
        assertEquals(1, generated)
        assertEquals(1, requests)
    }

    @Test @Config(sdk = [30])
    fun aKeyThatAKeptLicenseMayDependOnIsNotReplaced() = runBlocking {
        val licenses = TestLicenseStore(KeptLicense(TestCode, testLicense(signer, store.pair.public.encoded), 3))
        val book = book(licenses)
        assertEquals(LicenseState.Unavailable, book.state.value)
        book.redeem(TestCode)
        assertEquals(LicenseResult.LOCAL_FAILURE, book.lastResult.value)
        assertEquals(0, generated)
        assertEquals(0, requests)
        store.hasCertificate = true
        book.retryLocalRead()
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 3), book.state.value)
    }

    @Test @Config(sdk = [30])
    fun aKeyHiddenAtStartupIsNotReplacedWhenOnlyItsCertificateIsStillUnreadable() = runBlocking {
        val saved = KeptLicense(TestCode, testLicense(signer, store.pair.public.encoded), 3)
        val licenses = TestLicenseStore(saved)
        // Android 9–11 can report a lost service connection as an absent key.
        store.present = false
        val book = book(licenses)
        assertEquals(LicenseState.OtherInstallation, book.state.value)
        store.present = true
        book.redeem(TestCode)
        assertEquals(0, generated)
        assertEquals(0, requests)
        assertEquals(saved, licenses.kept)
        assertEquals(LicenseState.Unavailable, book.state.value)
        store.hasCertificate = true
        book.retryLocalRead()
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 3), book.state.value)
    }

    @Test @Config(sdk = [30])
    fun aRecoveredLicenseRequiresConfirmationBeforeReplacingIt() = runBlocking {
        val saved = KeptLicense(TestCode, testLicense(signer, store.pair.public.encoded), 3)
        val licenses = TestLicenseStore(saved)
        store.present = false
        val book = book(licenses)
        assertEquals(LicenseState.OtherInstallation, book.state.value)
        store.present = true
        store.hasCertificate = true
        val other = "3XQ1-YYP7-JB3J-86VY"
        book.redeem(other)
        assertEquals(0, requests)
        assertEquals(0, generated)
        assertEquals(saved, licenses.kept)
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 3), book.state.value)
        book.redeem(other)
        assertEquals(1, requests)
        assertEquals(LicenseState.Active(other, 4), book.state.value)
    }

    @Test @Config(sdk = [30])
    fun aGenuinelyMissingKeyStillAllowsConfirmedRestoration() = runBlocking {
        val saved = KeptLicense(TestCode, testLicense(signer, store.pair.public.encoded), 3)
        store.present = false
        val book = book(TestLicenseStore(saved))
        assertEquals(LicenseState.OtherInstallation, book.state.value)
        book.redeem(TestCode)
        assertEquals(1, generated)
        assertEquals(1, requests)
        assertEquals(LicenseResult.ACTIVATED, book.lastResult.value)
    }

    /** From Android 12 on both are stored together: a missing certificate is a failed lookup. */
    @Test @Config(sdk = [32])
    fun android12KeepsAKeyWhoseCertificateCannotBeRead() = runBlocking {
        val book = book(TestLicenseStore())
        book.redeem(TestCode)
        assertEquals(LicenseResult.LOCAL_FAILURE, book.lastResult.value)
        assertEquals(0, generated)
        assertEquals(0, requests)
    }

    private fun CoroutineScope.book(licenses: LicenseStore): LicenseBook {
        val key = AndroidInstallationKey { object : KeyStore(store, null, "test") {}.apply { load(null) } }
        return LicenseBook(this, licenses, key, LicenseVerifier(mapOf(TestKeyId to signer.public)), { _, publicKey, _, _ ->
            requests++
            RedeemReply.Received(testLicense(signer, Base64.getDecoder().decode(publicKey)), 4)
        }, LicenseRevocations(), {}, io = Dispatchers.Unconfined)
    }

    /** Stands in for Android's own generator, which also replaces whatever the alias held. */
    private inner class Generator : Provider("AndroidKeyStore", 1.0, "test") {
        init {
            putService(object : Service(this, "KeyPairGenerator", "EC", "test", null, null) {
                override fun newInstance(constructorParameter: Any?) = object : KeyPairGeneratorSpi() {
                    override fun initialize(keysize: Int, random: SecureRandom?) = error("Unexpected initialization")
                    override fun initialize(params: AlgorithmParameterSpec?, random: SecureRandom?) = Unit
                    override fun generateKeyPair(): KeyPair {
                        generated++
                        return testEcKey().also {
                            store.pair = it
                            store.present = true
                            store.hasCertificate = true
                        }
                    }
                }
            })
        }
    }
}
