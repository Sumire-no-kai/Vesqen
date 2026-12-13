package io.github.sumirenokai.vesqen.premium

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.github.sumirenokai.vesqen.MainActivity
import io.github.sumirenokai.vesqen.VesqenApplication
import java.net.URI
import java.net.URISyntaxException

/** Opens the GitHub build's Pro features form with a code from the activation link's fragment. */
class ActivationLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val code = licenseCodeFromLink(intent?.dataString)
        val licenseAccess = (application as VesqenApplication).licenseAccess
        val prefill = code != null && licenseAccess?.canRedeem == true
        if (prefill) licenseAccess.offerLinkCode(code)
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PREMIUM, prefill),
        )
        finish()
    }
}

internal fun licenseCodeFromLink(raw: String?): String? {
    if (raw == null || raw.length > 512) return null
    val uri = try { URI(raw) } catch (_: URISyntaxException) { return null }
    if (uri.scheme != "https" || !uri.host.equals("vesqen-api.sumirenokai.com", ignoreCase = true) ||
        (uri.port != -1 && uri.port != 443) || uri.rawUserInfo != null || uri.rawQuery != null ||
        (uri.rawPath != "/activate" && uri.rawPath != "/activate/")
    ) return null
    return uri.fragment?.let(PurchaseCode::normalize)
}
