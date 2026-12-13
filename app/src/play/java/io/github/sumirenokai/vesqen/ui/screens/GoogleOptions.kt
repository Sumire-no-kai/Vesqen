package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.runtime.Composable
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.premium.LicenseAccess

@Composable
internal fun googleActivationSubmitter(access: LicenseAccess): (String) -> Unit = access::redeem

@Composable
internal fun activationProgress(access: LicenseAccess): Int = R.string.premium_activation_in_progress

@Composable
internal fun AutoBindAfterActivation(access: LicenseAccess?) = Unit

@Composable
internal fun GoogleAccountOptions(access: LicenseAccess) = Unit
