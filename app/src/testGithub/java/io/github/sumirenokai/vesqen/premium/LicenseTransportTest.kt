package io.github.sumirenokai.vesqen.premium

import android.app.Application
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LicenseTransportTest {
    @Test fun requestMatchesWorkerAndNeverFollowsRedirects() {
        val connection = FixtureConnection(200, """{"license":"fixture","remaining":4}""")
        val client = HttpLicenseRedemption(HttpsLicenseTransport("https://example.invalid") { url ->
            assertEquals("https://example.invalid/v1/licenses/redeem", url.toExternalForm())
            connection
        }, "2.0.0-test")
        assertEquals(RedeemReply.Received("fixture", 4), client.redeem(TestCode, "public", 234, "signature"))
        val json = JSONObject(connection.written.toString(Charsets.UTF_8.name()))
        assertEquals(setOf("code", "publicKey", "requestedAt", "appVersion", "signature"), json.keys().asSequence().toSet())
        assertEquals(TestCode, json.getString("code"))
        assertEquals(234L, json.getLong("requestedAt"))
        assertEquals("2.0.0-test", json.getString("appVersion"))
        assertEquals("POST", connection.requestMethod)
        assertFalse(connection.instanceFollowRedirects)
        // An empty User-Agent keeps HttpURLConnection from adding the device model and build (#505 N1).
        assertEquals(setOf("Content-Type", "Accept", "User-Agent"), connection.requestProperties.keys)
        assertEquals("", connection.getRequestProperty("User-Agent"))
        assertTrue(connection.disconnected)
    }

    @Test fun distinguishesWorkerFailuresAndBoundsTheResponse() {
        val cases = listOf(
            Triple(404, """{"error":"INVALID_CODE"}""", LicenseResult.NOT_GENUINE),
            Triple(410, """{"error":"REVOKED"}""", LicenseResult.REVOKED),
            Triple(429, """{"error":"ACTIVATION_LIMIT","remaining":0}""", LicenseResult.ACTIVATION_LIMIT),
            Triple(429, """{"error":"RATE_LIMITED"}""", LicenseResult.RATE_LIMITED),
            Triple(503, """{"error":"SERVICE_PAUSED"}""", LicenseResult.SERVICE_PAUSED),
            Triple(503, """{"error":"SERVICE_UNAVAILABLE"}""", LicenseResult.SERVICE_UNAVAILABLE),
            Triple(400, """{"error":"CLOCK_SKEW","serverTime":"123"}""", LicenseResult.INVALID_RESPONSE),
            Triple(302, "", LicenseResult.INVALID_RESPONSE),
            Triple(200, """{"license":"x","remaining":6}""", LicenseResult.INVALID_RESPONSE),
        )
        for ((status, body, result) in cases) assertEquals(RedeemReply.Failed(result), redeem(status, body))
        assertEquals(RedeemReply.ClockSkew(123), redeem(400, """{"error":"CLOCK_SKEW","serverTime":123}"""))
        assertThrows(InvalidLicenseResponse::class.java) { redeem(200, " ".repeat(4097)) }
    }

    @Test fun revocationCheckSendsOnlyAPublicGet() {
        val connection = FixtureConnection(200, "{}")
        val transport = HttpsLicenseTransport("https://example.invalid") {
            assertEquals("/v1/licenses/revocations", it.path)
            assertEquals(null, it.query)
            connection
        }
        assertEquals("{}", transport.fetchRevocations())
        assertEquals("GET", connection.requestMethod)
        assertEquals(0, connection.written.size())
        // The empty User-Agent keeps the device model and build out of this public request (#505 N1).
        assertEquals(setOf("Accept", "User-Agent"), connection.requestProperties.keys)
        assertEquals("", connection.getRequestProperty("User-Agent"))
        assertFalse(connection.instanceFollowRedirects)
    }

    /** Each byte restarts the read timeout, so such a server held a redemption, and with it the license, for hours. */
    @Test fun aServerThatSendsAByteNowAndThenIsCutOffAtTheDeadline() {
        val connection = object : FixtureConnection(200, "") {
            override fun getInputStream() = object : InputStream() {
                private var sent = 0
                override fun read(): Int {
                    if (disconnected) throw IOException("Socket closed")
                    Thread.sleep(20)
                    return if (sent++ < 200) ' '.code else -1
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val byte = read()
                    if (byte < 0) return -1
                    b[off] = byte.toByte()
                    return 1
                }
            }
        }
        val transport = HttpsLicenseTransport("https://example.invalid", deadlineMs = 200) { connection }
        val failure = assertThrows(IOException::class.java) {
            HttpLicenseRedemption(transport, "2.0.0").redeem(TestCode, "public", 234, "signature")
        }
        assertFalse("A late answer is a network failure", failure is InvalidLicenseResponse)
    }

    private fun redeem(status: Int, body: String): RedeemReply = HttpLicenseRedemption(
        HttpsLicenseTransport("https://example.invalid") { FixtureConnection(status, body) }, "2.0.0",
    ).redeem(TestCode, "public", 234, "signature")

    private open class FixtureConnection(private val status: Int, private val body: String) :
        HttpURLConnection(URL("https://example.invalid")) {
        val written = ByteArrayOutputStream()
        @Volatile var disconnected = false
        override fun getResponseCode() = status
        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray())
        override fun getErrorStream() = ByteArrayInputStream(body.toByteArray())
        override fun getOutputStream() = written
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun connect() = Unit
    }
}
