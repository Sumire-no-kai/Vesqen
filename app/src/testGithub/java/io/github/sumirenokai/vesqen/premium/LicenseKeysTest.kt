package io.github.sumirenokai.vesqen.premium

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseKeysTest {
    @Test fun parsesTheBuildsProductionKeyList() {
        val first = testEcKey().public
        val second = testEcKey().public
        fun entry(id: Int, key: java.security.PublicKey) = "$id:" + Base64.getEncoder().encodeToString(key.encoded)
        val keys = LicenseKeys.parse(entry(1, first) + ";" + entry(2, second))
        assertEquals(setOf(1, 2), keys.keys)
        assertTrue(keys.getValue(1).encoded.contentEquals(first.encoded))
        assertTrue(keys.getValue(2).encoded.contentEquals(second.encoded))
        assertEquals(emptyMap<Int, java.security.PublicKey>(), LicenseKeys.parse(""))
    }
}
