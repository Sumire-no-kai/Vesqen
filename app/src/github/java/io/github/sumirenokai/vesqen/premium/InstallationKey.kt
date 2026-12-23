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

internal class AndroidInstallationKey(private val alias: String = "vesqen_license_installation_v1") : InstallationKey {
    private val store: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    override fun existingPublicKey(): ByteArray? {
        val certificate = store.getCertificate(alias)
        if (certificate == null && !store.containsAlias(alias)) return null
        return certificate?.publicKey?.encoded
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
