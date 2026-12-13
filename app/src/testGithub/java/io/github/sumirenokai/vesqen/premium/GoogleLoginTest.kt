package io.github.sumirenokai.vesqen.premium

import io.github.sumirenokai.vesqen.ui.screens.purchaseDates
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class GoogleLoginTest {
    private val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
    private val challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
    private val url = "vesqen://google/return#$challenge." + "a".repeat(43)

    @Test fun independentVerifiersAndS256() {
        assertEquals(challenge, googleChallenge(verifier))
        assertNotEquals(newVerifier(), newVerifier())
        assertEquals(43, newVerifier().length)
    }

    @Test fun exactReturnAndPendingLoginRequired() {
        val pending = PendingGoogle(GoogleAction.RESTORE, verifier, 1000)
        assertEquals(url.substringAfter('#'), pending.result(url, 1001))
        assertNull(pending.result(url, 601000))
        assertNull(pending.result(url, 999))
        for (bad in listOf(url + "?", url.replace("return", "other"), url.replace("google","other"),
            url.substringBefore('#'), url.substringBefore('.'), url.replace(challenge, newVerifier()))) {
            assertNull(pending.result(bad, 1001))
        }
    }

    @Test fun onlySharedLocalDatesShowTheLastFourDigits() {
        val first = GooglePurchase("a".repeat(20) + "1a2b", Instant.parse("2026-12-12T23:59:00Z").toEpochMilli(), false, 1, 4)
        val next = first.copy(id = "b".repeat(20) + "cdef", date = first.date + 120_000)
        val later = next.copy(date = next.date + 86_400_000)
        val purchases = listOf(first, later, next)
        assertEquals(listOf("2026-12-12", "2026-12-14", "2026-12-13"), purchaseDates(purchases, ZoneId.of("UTC")))
        assertEquals(listOf("2026-12-13 (1a2b)", "2026-12-14", "2026-12-13 (cdef)"),
            purchaseDates(purchases, ZoneId.of("Asia/Tokyo")))
    }
}
