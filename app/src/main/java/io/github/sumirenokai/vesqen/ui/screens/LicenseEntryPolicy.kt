package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.premium.LicenseState

internal fun canEnterLicenseCode(state: LicenseState): Boolean =
    state != LicenseState.Checking && state != LicenseState.Unavailable
