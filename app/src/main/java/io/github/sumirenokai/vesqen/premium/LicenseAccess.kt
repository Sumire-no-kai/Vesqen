package io.github.sumirenokai.vesqen.premium

import kotlinx.coroutines.flow.StateFlow

/** Website purchases unlock the GitHub build. The Play flavor provides no license access. */
interface LicenseAccess {
    val state: StateFlow<LicenseState>
    val lastResult: StateFlow<LicenseResult?>
    val linkInput: StateFlow<LicenseLinkInput?>
    val canRedeem: Boolean
    val redeeming: StateFlow<Boolean>

    fun offerLinkCode(text: String)
    fun clearLinkInput(input: LicenseLinkInput)
    /** Recheck local storage after a transient startup failure, without network access. */
    fun retryLocalRead() = Unit
    fun refreshRevocations() = Unit

    /** Starts redemption after the user confirms the code. */
    fun redeem(text: String)
}

/** One in-memory prefill request. Even repeated links may arrive after the form was edited. */
class LicenseLinkInput(val code: String)

sealed interface LicenseState {
    data object Checking : LicenseState
    data object Unavailable : LicenseState
    data object None : LicenseState
    data class Active(val code: String, val remaining: Int) : LicenseState
    data object Revoked : LicenseState
    data object OtherInstallation : LicenseState
}

enum class LicenseResult {
    ACTIVATED, MALFORMED, NOT_GENUINE, REVOKED, ACTIVATION_LIMIT, RATE_LIMITED,
    SERVICE_PAUSED, SERVICE_UNAVAILABLE, NETWORK, INVALID_RESPONSE, LOCAL_FAILURE,
}
