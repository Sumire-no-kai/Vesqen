package io.github.sumirenokai.vesqen.premium

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

internal interface InstallationKey {
    fun existingPublicKey(): ByteArray?
    /** May replace a key left unusable by an interrupted activation, so only call it when no kept license needs the old one. */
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

    // Android 9–11 store the key before its certificate, so an app killed in between leaves a key
    // that can never be used. Android 12 stores both at once: there a missing certificate is a failure.
    private fun reusablePublicKey(): ByteArray? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) store.getCertificate(alias)?.publicKey?.encoded
        else existingPublicKey()

    override fun getOrCreatePublicKey(): ByteArray = reusablePublicKey() ?: KeyPairGenerator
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
