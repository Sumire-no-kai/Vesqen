package io.github.sumirenokai.vesqen.premium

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
}
