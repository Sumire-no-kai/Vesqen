package io.github.sumirenokai.vesqen.premium

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LicenseLinkTest {
    @Test fun onlyOfficialHttpsActivationLinksSupplyAnInput() {
        assertEquals(TestCode, licenseCodeFromLink("https://vesqen-api.sumirenokai.com/activate/#mpd7-yr0c-nmcs-wwm4"))
        for (url in listOf(
            "http://vesqen-api.sumirenokai.com/activate#$TestCode",
            "https://vesqen-api.sumirenokai.com@example.org/activate#$TestCode",
            "https://user@vesqen-api.sumirenokai.com/activate#$TestCode",
            "https://vesqen-api.sumirenokai.com:8080/activate#$TestCode",
            "https://vesqen-api.sumirenokai.com/activate/elsewhere#$TestCode",
            "https://vesqen-api.sumirenokai.com/activate?x=1#$TestCode",
            "https://vesqen-api.sumirenokai.com/activate#%ZZ",
            "https://vesqen-api.sumirenokai.com/activate#not-a-code",
        )) assertNull(url, licenseCodeFromLink(url))
    }

    @Test fun prefillingDoesNotReplaceAnActiveLicenseOrSendARequest() = runBlocking {
        val signing = testEcKey()
        val install = SoftwareInstallation(testEcKey())
        val old = KeptLicense(TestCode, testLicense(signing, install.getOrCreatePublicKey()), 4)
        val store = TestLicenseStore(old)
        val runtime = LicenseBook(this, store, install, LicenseVerifier(mapOf(TestKeyId to signing.public)), { _, _, _, _ ->
            error("Prefilling must stay offline")
        }, LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        runtime.offerLinkCode("3XQ1-YYP7-JB3J-86VY")
        val first = checkNotNull(runtime.linkInput.value)
        runtime.offerLinkCode("WKBA-FQH3-JM7C-8JM7")
        runtime.clearLinkInput(first)
        assertEquals("WKBA-FQH3-JM7C-8JM7", runtime.linkInput.value?.code)
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), runtime.state.value)
        assertEquals(old, store.kept)
    }

    /** A buyer whose license cannot be read opens the email's link again; the page keeps it for when it can. */
    @Test fun aLinkOpenedWhileTheLicenseCannotBeReadWaitsForIt() = runBlocking {
        val signing = testEcKey()
        val install = SoftwareInstallation(testEcKey())
        val kept = KeptLicense(TestCode, testLicense(signing, install.getOrCreatePublicKey()), 4)
        var readable = false
        val store = object : LicenseStore {
            override fun read() = if (readable) kept else throw java.io.IOException("fixture")
            override fun write(license: KeptLicense) = error("Prefilling must not write")
        }
        val runtime = LicenseBook(this, store, install, LicenseVerifier(mapOf(TestKeyId to signing.public)), { _, _, _, _ ->
            error("Prefilling must stay offline")
        }, LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        assertEquals(LicenseState.Unavailable, runtime.state.value)
        runtime.offerLinkCode(TestCode)
        assertEquals(PurchaseCode.display(TestCode), runtime.linkInput.value?.code)
        readable = true
        runtime.retryLocalRead()
        assertEquals(LicenseState.Active(PurchaseCode.display(TestCode), 4), runtime.state.value)
        assertEquals(PurchaseCode.display(TestCode), runtime.linkInput.value?.code)
    }

    @Test fun aBuildThatCannotRedeemKeepsNoLink() = runBlocking {
        val runtime = LicenseBook(this, TestLicenseStore(), SoftwareInstallation(), LicenseVerifier(emptyMap()), null,
            LicenseRevocations(), {}, io = Dispatchers.Unconfined)
        runtime.offerLinkCode(TestCode)
        assertNull(runtime.linkInput.value)
    }
}
