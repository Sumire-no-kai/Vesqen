package io.github.sumirenokai.vesqen.premium

import android.content.Context
import kotlinx.coroutines.CoroutineScope

/** Google Play sells this build's Pro features (#46); it never accepts website activation codes. */
@Suppress("UNUSED_PARAMETER")
internal fun createLicenseAccess(context: Context, scope: CoroutineScope, onChanged: () -> Unit): LicenseAccess? = null
