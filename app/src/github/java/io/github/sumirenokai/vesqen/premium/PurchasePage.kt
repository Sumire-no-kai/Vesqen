package io.github.sumirenokai.vesqen.premium

import android.content.Context
import io.github.sumirenokai.vesqen.R

/** The website's purchase page in the app's language; Pro features → Buy opens it (#277). */
internal fun purchasePageUrl(context: Context): String? = context.getString(R.string.premium_buy_url)

/** The website's form for lost or shared codes, used-up activations and refunds, in the app's language. */
internal fun purchaseHelpUrl(context: Context): String? = context.getString(R.string.premium_help_url)
