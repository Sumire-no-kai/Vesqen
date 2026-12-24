package io.github.sumirenokai.vesqen.premium

import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.PublicKey
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AndroidInstallationKeyTest {
    private val spi = InstallationStore()
    private val key = AndroidInstallationKey {
        object : KeyStore(spi, null, "test") {}.apply { load(null) }
    }

    @Test fun lookupFailureIsNotAMissingKey() {
        spi.unavailable = true
        assertThrows(UnrecoverableKeyException::class.java) { key.existingPublicKey() }
    }

    @Test fun absentKeyReturnsNull() {
        spi.present = false
        assertNull(key.existingPublicKey())
    }

    @Test fun existingKeyReturnsItsCertificatePublicKey() {
        assertArrayEquals(spi.pair.public.encoded, key.existingPublicKey())
    }

    @Test fun existingKeyWithoutCertificateIsUnavailable() {
        spi.hasCertificate = false
        assertThrows(KeyStoreException::class.java) { key.existingPublicKey() }
    }

    @Test fun licenseBookRetriesTheSameKeyAfterServiceRecovery() = runBlocking {
        val signer = testEcKey()
        val saved = KeptLicense(TestCode, testLicense(signer, spi.pair.public.encoded), 3)
        val store = TestLicenseStore(saved)
        spi.unavailable = true
        var creationAttempts = 0
        val observed = object : InstallationKey by key {
            override fun getOrCreatePublicKey(): ByteArray {
                creationAttempts++
                return key.getOrCreatePublicKey()
            }
        }
        val book = LicenseBook(this, store, observed, LicenseVerifier(mapOf(TestKeyId to signer.public)),
            { _, _, _, _ -> throw AssertionError("Local recovery must stay offline") },
            LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        assertEquals(LicenseState.Unavailable, book.state.value)
        assertFalse(book.canRedeem)
        book.redeem(TestCode)
        spi.unavailable = false
        book.retryLocalRead()
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 3), book.state.value)
        assertEquals(0, creationAttempts)
        assertEquals(saved, store.kept)
    }
}

// Android can hide a provider failure behind both a missing certificate and a negative alias check.
internal class InstallationStore : KeyStoreSpi() {
    var pair = testEcKey()
    var unavailable = false
    var present = true
    var hasCertificate = true

    override fun engineGetKey(alias: String, password: CharArray?): Key? {
        if (unavailable) throw UnrecoverableKeyException("Keystore unavailable")
        return if (present) pair.private else null
    }

    override fun engineContainsAlias(alias: String) = present && !unavailable

    override fun engineGetCertificate(alias: String): Certificate? {
        if (!engineContainsAlias(alias) || !hasCertificate) return null
        return object : Certificate("test") {
            override fun getPublicKey() = pair.public
            override fun getEncoded(): ByteArray = error("Unexpected encoding")
            override fun verify(key: PublicKey) = error("Unexpected verification")
            override fun verify(key: PublicKey, sigProvider: String) = error("Unexpected verification")
            override fun toString() = "Test installation certificate"
        }
    }

    override fun engineGetEntry(alias: String, protParam: KeyStore.ProtectionParameter?): KeyStore.Entry? =
        engineGetCertificate(alias)?.let { KeyStore.PrivateKeyEntry(pair.private, arrayOf(it)) }

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    override fun engineGetCertificateChain(alias: String) = null
    override fun engineGetCertificateAlias(cert: Certificate) = null
    override fun engineGetCreationDate(alias: String) = null
    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) = error("Read only")
    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = error("Read only")
    override fun engineSetCertificateEntry(alias: String, cert: Certificate) = error("Read only")
    override fun engineDeleteEntry(alias: String) = error("Read only")
    override fun engineStore(stream: OutputStream, password: CharArray?) = error("Read only")
    override fun engineAliases() = error("Unexpected enumeration")
    override fun engineSize() = error("Unexpected size check")
    override fun engineIsKeyEntry(alias: String) = error("Unexpected key entry check")
    override fun engineIsCertificateEntry(alias: String) = error("Unexpected certificate entry check")
}
