package io.github.sumirenokai.vesqen.library

import java.math.BigDecimal

/** "44.1 kHz", "48 kHz": the rate as written on a DAC, without trailing zeros. */
internal fun formatKilohertz(rateHz: Int): String = "${kilohertz(rateHz)} kHz"

internal fun kilohertz(rateHz: Int): String = BigDecimal(rateHz).movePointLeft(3).stripTrailingZeros().toPlainString()
