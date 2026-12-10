package io.github.sumirenokai.vesqen.premium

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InstallationKeyDeviceTest {
    @Test fun persistsNonExportableKeyAndSignsP256Proof() {
        val alias = "vesqen_license_test_${UUID.randomUUID()}"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        try {
            val first = AndroidInstallationKey(alias)
            assertNull(first.existingPublicKey())
            val spki = first.getOrCreatePublicKey()
            assertEquals(91, spki.size)
            val reopened = AndroidInstallationKey(alias)
            assertArrayEquals(spki, reopened.getOrCreatePublicKey())
            assertNull((store.getEntry(alias, null) as KeyStore.PrivateKeyEntry).privateKey.encoded)
            val payload = "test proof".toByteArray()
            val raw = checkNotNull(LicenseCrypto.derToRaw(reopened.sign(payload)))
            assertTrue(LicenseCrypto.verify(checkNotNull(LicenseCrypto.publicKey(spki)), "", payload, raw))
        } finally {
            store.deleteEntry(alias)
        }
    }
}
