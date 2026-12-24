package io.github.sumirenokai.vesqen.premium

import io.github.sumirenokai.vesqen.service.RequestDeadline
import io.github.sumirenokai.vesqen.service.jsonNestedWithin
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONException
import org.json.JSONObject

internal data class LicenseHttpResponse(val status: Int, val body: String) {
    fun json(): JSONObject? {
        if (!jsonNestedWithin(body)) return null
        return try {
            JSONObject(body)
        } catch (_: JSONException) {
            null
        }
    }
}

/** The connection and each read get five seconds, and the whole request [deadlineMs] (#505 N4). */
internal class HttpsLicenseTransport(
    private val baseUrl: String,
    private val deadlineMs: Long = 20_000,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    fun request(path: String, body: JSONObject?, maxResponseBytes: Int): LicenseHttpResponse {
        val base = URL(baseUrl)
        if (base.protocol != "https" || base.host.isBlank() || base.userInfo != null ||
            base.query != null || base.ref != null || base.path !in setOf("", "/")
        ) throw IOException("Invalid license endpoint")
        val connection = open(URL(base, path))
        val deadline = RequestDeadline()
        try {
            deadline.connection = connection
            deadline.restart(deadlineMs)
            connection.requestMethod = if (body == null) "GET" else "POST"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.setRequestProperty("Accept", "application/json")
            // Without this, HttpURLConnection sends a default agent naming the device model and build.
            connection.setRequestProperty("User-Agent", "")
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val input = when {
                status in 200..299 -> connection.inputStream
                status >= 400 -> connection.errorStream
                else -> null
            }
            val output = ByteArrayOutputStream()
            input?.use {
                val buffer = ByteArray(4096)
                while (true) {
                    val count = it.read(buffer)
                    deadline.check()
                    if (count < 0) break
                    if (count > maxResponseBytes - output.size()) throw InvalidLicenseResponse()
                    output.write(buffer, 0, count)
                }
            }
            return LicenseHttpResponse(status, output.toString(Charsets.UTF_8.name()))
        } catch (_: SecurityException) {
            throw IOException("License network unavailable")
        } finally {
            deadline.cancel()
            connection.disconnect()
        }
    }
}

internal class InvalidLicenseResponse : IOException("Invalid license response")

internal sealed interface RedeemReply {
    data class Received(val license: String, val remaining: Int) : RedeemReply
    data class ClockSkew(val serverTime: Long) : RedeemReply
    data class Failed(val result: LicenseResult) : RedeemReply
}

internal fun interface LicenseRedemption {
    fun redeem(code: String, publicKey: String, requestedAt: Long, signature: String): RedeemReply
}

internal class HttpLicenseRedemption(private val transport: HttpsLicenseTransport, private val version: String) : LicenseRedemption {
    override fun redeem(code: String, publicKey: String, requestedAt: Long, signature: String): RedeemReply {
        val response = transport.request(
            "/v1/licenses/redeem",
            JSONObject().put("code", code).put("publicKey", publicKey).put("requestedAt", requestedAt)
                .put("appVersion", version).put("signature", signature),
            maxResponseBytes = 4096,
        )
        return parse(response)
    }

    private fun parse(response: LicenseHttpResponse): RedeemReply {
        val body = response.json()
        val error = body?.opt("error")
        when (response.status) {
            200 -> {
                val license = body?.opt("license") as? String
                val remaining = body?.opt("remaining") as? Int
                if (license != null && remaining != null && remaining in 0..5) {
                    return RedeemReply.Received(license, remaining)
                }
            }
            400 -> if (error == "CLOCK_SKEW") {
                val time = (body?.opt("serverTime") as? Number)?.toString()?.toLongOrNull()?.takeIf { it > 0 }
                if (time != null) return RedeemReply.ClockSkew(time)
            }
            404 -> return RedeemReply.Failed(LicenseResult.NOT_GENUINE)
            410 -> return RedeemReply.Failed(LicenseResult.REVOKED)
            429 -> return RedeemReply.Failed(
                if (error == "ACTIVATION_LIMIT") LicenseResult.ACTIVATION_LIMIT else LicenseResult.RATE_LIMITED,
            )
            503 -> return RedeemReply.Failed(
                if (error == "SERVICE_PAUSED") LicenseResult.SERVICE_PAUSED else LicenseResult.SERVICE_UNAVAILABLE,
            )
        }
        return RedeemReply.Failed(LicenseResult.INVALID_RESPONSE)
    }
}
