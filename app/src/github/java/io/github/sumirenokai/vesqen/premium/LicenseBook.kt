package io.github.sumirenokai.vesqen.premium

import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class LicenseBook(
    private val scope: CoroutineScope,
    private val store: LicenseStore,
    private val key: InstallationKey,
    private val verifier: LicenseVerifier,
    private val redemption: LicenseRedemption?,
    private val bundledRevocations: LicenseRevocations,
    private val onChanged: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val revocationStore: RevocationStore? = null,
    private val fetchRevocations: (() -> String?)? = null,
) : LicenseAccess {
    private val mutex = Mutex()
    private val revocationsInFlight = AtomicBoolean(false)
    private var downloaded: SignedRevocations? = null
    private val mutableState = MutableStateFlow<LicenseState>(LicenseState.Checking)
    private val mutableResult = MutableStateFlow<LicenseResult?>(null)
    private val mutableRedeeming = MutableStateFlow(false)
    private val mutableLinkInput = MutableStateFlow<LicenseLinkInput?>(null)
    override val linkInput = mutableLinkInput.asStateFlow()
    override val state = mutableState.asStateFlow()
    override val lastResult = mutableResult.asStateFlow()
    override val canRedeem = redemption != null
    override val redeeming = mutableRedeeming.asStateFlow()

    private val initialization = scope.launch(io) {
        downloaded = try {
            revocationStore?.read()?.let(verifier::verifyRevocations)
        } catch (_: IOException) {
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // A damaged saved list is ignored; the next update check downloads a fresh one.
            null
        }
        val restored = try {
            stateOf(store.read())
        } catch (_: IOException) {
            LicenseState.None
        } catch (_: GeneralSecurityException) {
            LicenseState.OtherInstallation
        } catch (_: ProviderException) {
            LicenseState.OtherInstallation
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // Keystore and storage implementations can throw undeclared runtime exceptions.
            // Settling here keeps startup from crashing and the state from staying Checking (#505 N2).
            LicenseState.None
        }
        setState(restored)
    }

    override fun refreshRevocations() {
        val fetch = fetchRevocations ?: return
        val destination = revocationStore ?: return
        if (!revocationsInFlight.compareAndSet(false, true)) return
        scope.launch(io) {
            try {
                initialization.join()
                if (!mutex.withLock { store.read() != null }) return@launch
                val response = fetch() ?: return@launch
                val signed = verifier.verifyRevocations(response) ?: return@launch
                mutex.withLock {
                    if (signed.generatedAt <= (downloaded?.generatedAt ?: 0)) return@withLock
                    val next = stateOf(store.read(), signed)
                    destination.write(response)
                    downloaded = signed
                    setState(next)
                }
            } catch (_: IOException) {
                // This optional check leaves the installed license and last trusted list in use.
            } catch (_: GeneralSecurityException) {
                // If installation verification failed, wait for a later check to apply the list.
            } catch (_: ProviderException) {
                // The platform crypto provider may temporarily be unavailable.
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                // An undeclared Keystore or storage failure leaves the license and trusted list in use.
            } finally {
                revocationsInFlight.set(false)
            }
        }
    }

    override fun offerLinkCode(text: String) {
        if (!canRedeem) return
        val normalized = PurchaseCode.normalize(text) ?: return
        mutableLinkInput.value = LicenseLinkInput(PurchaseCode.display(normalized))
    }

    override fun clearLinkInput(input: LicenseLinkInput) {
        mutableLinkInput.compareAndSet(input, null)
    }

    override fun redeem(text: String) {
        val client = redemption ?: return
        if (!mutableRedeeming.compareAndSet(expect = false, update = true)) return
        mutableResult.value = null
        scope.launch(io) {
            try {
                initialization.join()
                // A refresh must not revoke the license between saving it and publishing success.
                mutex.withLock { mutableResult.value = redeemAndKeep(client, text) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                // An undeclared Keystore or storage failure must not escape into the application scope.
                mutableResult.value = LicenseResult.LOCAL_FAILURE
            } finally {
                mutableRedeeming.value = false
            }
        }
    }

    private fun redeemAndKeep(client: LicenseRedemption, text: String): LicenseResult {
        val code = PurchaseCode.normalize(text) ?: return LicenseResult.MALFORMED
        val reply = try {
            val spki = key.getOrCreatePublicKey()
            if (LicenseCrypto.publicKey(spki) == null) return LicenseResult.LOCAL_FAILURE
            val publicKey = Base64.getEncoder().encodeToString(spki)
            val first = send(client, code, publicKey, clock())
            if (first is RedeemReply.ClockSkew) send(client, code, publicKey, first.serverTime) else first
        } catch (_: InvalidLicenseResponse) {
            return LicenseResult.INVALID_RESPONSE
        } catch (_: IOException) {
            return LicenseResult.NETWORK
        } catch (_: GeneralSecurityException) {
            return LicenseResult.LOCAL_FAILURE
        } catch (_: ProviderException) {
            return LicenseResult.LOCAL_FAILURE
        }
        when (reply) {
            is RedeemReply.Failed -> return reply.result
            is RedeemReply.ClockSkew -> return LicenseResult.INVALID_RESPONSE
            is RedeemReply.Received -> {
                val kept = KeptLicense(code, reply.license, reply.remaining)
                val next = try {
                    stateOf(kept)
                } catch (_: GeneralSecurityException) {
                    return LicenseResult.LOCAL_FAILURE
                } catch (_: ProviderException) {
                    return LicenseResult.LOCAL_FAILURE
                }
                if (next == LicenseState.Revoked) return LicenseResult.REVOKED
                if (next !is LicenseState.Active) return LicenseResult.INVALID_RESPONSE
                try {
                    store.write(kept)
                } catch (_: IOException) {
                    return LicenseResult.LOCAL_FAILURE
                }
                setState(next)
                return LicenseResult.ACTIVATED
            }
        }
    }

    private fun send(client: LicenseRedemption, code: String, publicKey: String, requestedAt: Long): RedeemReply {
        val message = "vesqen.redeem.v1\n$code\n$publicKey\n$requestedAt".toByteArray(Charsets.UTF_8)
        val proof = LicenseCrypto.derToRaw(key.sign(message)) ?: throw GeneralSecurityException("Invalid installation signature")
        return client.redeem(code, publicKey, requestedAt, Base64.getEncoder().encodeToString(proof))
    }

    private fun stateOf(kept: KeptLicense?, latest: SignedRevocations? = downloaded): LicenseState {
        kept ?: return LicenseState.None
        val claims = verifier.verify(kept.license) ?: return LicenseState.None
        if (bundledRevocations.contains(claims) || latest?.ids?.contains(claims) == true) return LicenseState.Revoked
        if (!verifier.matchesInstallation(claims, key.existingPublicKey())) return LicenseState.OtherInstallation
        return LicenseState.Active(PurchaseCode.display(kept.code), kept.remaining)
    }

    private fun setState(value: LicenseState) {
        if (value !is LicenseState.Active) mutableResult.compareAndSet(LicenseResult.ACTIVATED, null)
        mutableState.value = value
        onChanged()
    }
}
