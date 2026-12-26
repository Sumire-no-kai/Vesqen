package io.github.sumirenokai.vesqen.premium

import android.content.Context

/** No website purchase link in the Play build: Google Play sells its Pro features (#46). */
@Suppress("UNUSED_PARAMETER")
internal fun purchasePageUrl(context: Context): String? = null

/** Google Play handles its own purchases and refunds, and the Play build takes no activation codes. */
@Suppress("UNUSED_PARAMETER")
internal fun purchaseHelpUrl(context: Context): String? = null
