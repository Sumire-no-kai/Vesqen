package io.github.sumirenokai.vesqen.premium

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.github.sumirenokai.vesqen.MainActivity
import io.github.sumirenokai.vesqen.VesqenApplication

class GoogleReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val book = (application as VesqenApplication).licenseAccess as? LicenseBook
        if (intent?.action == Intent.ACTION_VIEW && book?.google?.accept(intent.dataString) == true) {
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PREMIUM, true))
        }
        finish()
    }
}
