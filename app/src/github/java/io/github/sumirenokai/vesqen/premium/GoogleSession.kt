package io.github.sumirenokai.vesqen.premium

import java.security.SecureRandom
import java.util.Base64
import org.json.JSONObject

internal enum class GoogleAction { BIND, RESTORE, UNBIND }

private fun urlSafe(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
internal fun newVerifier() = urlSafe(ByteArray(32).also(SecureRandom()::nextBytes))
internal fun googleChallenge(verifier: String) = urlSafe(LicenseCrypto.sha256(verifier.toByteArray()))

internal class PendingGoogle(val action: GoogleAction, val verifier: String, val started: Long, val binding: String = "") {
    fun result(raw: String?, now: Long): String? {
        if (now - started !in 0L until 600_000L || raw == null || raw.length > 160) return null
        val prefix = "vesqen://google/return#"
        if (!raw.startsWith(prefix)) return null
        val fragment = raw.removePrefix(prefix)
        if (fragment.substringBefore('.') != googleChallenge(verifier)) return null
        val outcome = fragment.substringAfter('.', "")
        return when {
            outcome == "failed" || outcome == "cancelled" -> outcome
            outcome.matches(Regex("[a-zA-Z0-9_-]{43}")) -> fragment
            else -> null
        }
    }
}

internal data class GooglePurchase(
    val id: String,
    val date: Long,
    val revoked: Boolean,
    val used: Int,
    val remaining: Int,
)

internal enum class GoogleNotice { BOUND, UNBOUND, CANCELLED, EXPIRED, FAILED, CONFLICT, EMPTY, BROWSER, REVOKED }

internal data class GoogleUi(
    val notice: GoogleNotice? = null,
    val processing: Boolean = false,
    val failure: LicenseResult? = null,
    val purchases: List<GooglePurchase> = emptyList(),
    val selecting: GoogleAction? = null,
)

internal class GoogleFailure(val ui: GoogleUi) : Exception()

internal fun googleResponse(response: LicenseHttpResponse): JSONObject {
    val body = response.json()
    if (response.status == 200 && body != null) return body
    val error = body?.opt("error")
    val ui = when (error) {
        "ALREADY_BOUND" -> GoogleUi(GoogleNotice.CONFLICT)
        "INVALID_TICKET" -> GoogleUi(GoogleNotice.EXPIRED)
        "NOT_FOUND" -> GoogleUi(GoogleNotice.EMPTY)
        "REVOKED" -> GoogleUi(GoogleNotice.REVOKED)
        "INVALID_CODE" -> GoogleUi(failure = LicenseResult.NOT_GENUINE)
        "RATE_LIMITED" -> GoogleUi(failure = LicenseResult.RATE_LIMITED)
        "SERVICE_PAUSED" -> GoogleUi(failure = LicenseResult.SERVICE_PAUSED)
        else -> GoogleUi(failure = if (response.status >= 500) LicenseResult.SERVICE_UNAVAILABLE else LicenseResult.INVALID_RESPONSE)
    }
    throw GoogleFailure(ui)
}

internal fun parsePurchases(body: JSONObject): List<GooglePurchase> {
    val items = body.optJSONArray("purchases") ?: throw InvalidLicenseResponse()
    return List(items.length()) { index ->
        val item = items.optJSONObject(index) ?: throw InvalidLicenseResponse()
        val id = item.opt("purchaseId") as? String ?: throw InvalidLicenseResponse()
        val date = (item.opt("createdAt") as? Number)?.toString()?.toLongOrNull() ?: throw InvalidLicenseResponse()
        val revoked = item.opt("revoked") as? Boolean ?: throw InvalidLicenseResponse()
        val used = item.opt("used") as? Int ?: throw InvalidLicenseResponse()
        val remaining = item.opt("remaining") as? Int ?: throw InvalidLicenseResponse()
        if (!id.matches(Regex("[0-9a-f]{24}")) || date <= 0 || used < 0 || remaining != (5 - used).coerceAtLeast(0)) {
            throw InvalidLicenseResponse()
        }
        GooglePurchase(id, date, revoked, used, remaining)
    }
}

/** In-memory credentials for one transaction. Never include them in a data class or a saved UI state. */
internal class GoogleSession(
    private val ticket: String,
    private val verifier: String,
    private val transport: HttpsLicenseTransport,
    private val version: String,
) {
    private fun body() = JSONObject().put("ticket", ticket).put("verifier", verifier)

    private fun post(action: String, payload: JSONObject, limit: Int = 4096) =
        transport.request("/v1/auth/google/$action", payload, limit)

    fun purchases() = parsePurchases(googleResponse(post("purchases", body(), 128 * 1024)))

    fun link(code: String) = checkSuccess(post("bind", body().put("code", code)))
    fun unlink(id: String) = checkSuccess(post("unbind", body().put("purchaseId", id)))

    private fun checkSuccess(response: LicenseHttpResponse) {
        if (googleResponse(response).opt("ok") != true) throw InvalidLicenseResponse()
    }

    fun prefix(id: String) = "vesqen.redeem.google.v1\n$ticket\n$id"

    fun redeem(id: String, publicKey: String, requestedAt: Long, signature: String): RedeemReply {
        val response = post("redeem", body().put("purchaseId", id).put("publicKey", publicKey)
            .put("requestedAt", requestedAt).put("signature", signature).put("appVersion", version))
        if (response.status in setOf(401, 404)) googleResponse(response)
        return HttpLicenseRedemption(transport, version).parse(response)
    }
}
