package io.github.sumirenokai.vesqen.premium

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

internal interface InstallationKey {
    fun existingPublicKey(): ByteArray?
    fun getOrCreatePublicKey(): ByteArray
    fun sign(message: ByteArray): ByteArray
}

internal class AndroidInstallationKey(
    private val alias: String = "vesqen_license_installation_v1",
    openStore: () -> KeyStore = { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } },
) : InstallationKey {
    private val store by lazy(openStore)

    override fun existingPublicKey(): ByteArray? {
        // Certificate and alias lookups can hide service failures. getKey propagates them
        // on Android 12+, but Android 9–11 can report a lost connection as a missing key.
        if (store.getKey(alias, null) == null) return null
        return store.getCertificate(alias)?.publicKey?.encoded
            ?: throw java.security.KeyStoreException("Installation certificate unavailable")
    }

    override fun getOrCreatePublicKey(): ByteArray = existingPublicKey() ?: KeyPairGenerator
        .getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        .apply {
            initialize(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build(),
            )
        }.generateKeyPair().public.encoded

    override fun sign(message: ByteArray): ByteArray {
        val entry = store.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
            ?: throw java.security.KeyStoreException("Installation signing key unavailable")
        return Signature.getInstance("SHA256withECDSA").run {
            initSign(entry.privateKey)
            update(message)
            sign()
        }
    }
}
