package io.github.sumirenokai.vesqen.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.premium.BindingLaunch
import io.github.sumirenokai.vesqen.premium.GoogleAction
import io.github.sumirenokai.vesqen.premium.GoogleLogin
import io.github.sumirenokai.vesqen.premium.GoogleNotice
import io.github.sumirenokai.vesqen.premium.GooglePurchase
import io.github.sumirenokai.vesqen.premium.LicenseAccess
import io.github.sumirenokai.vesqen.premium.LicenseBook
import io.github.sumirenokai.vesqen.premium.LicenseState
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun googleActivationSubmitter(access: LicenseAccess): (String) -> Unit {
    val book = access as? LicenseBook ?: return access::redeem
    if (book.google == null) return access::redeem
    val busy by book.redeeming.collectAsStateWithLifecycle()
    var bind by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = bind, enabled = !busy, role = Role.Checkbox) { bind = it },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = bind, onCheckedChange = null, enabled = !busy)
        Text(stringResource(R.string.google_also))
    }
    return {
        book.submit(it, bind)
        bind = false
    }
}

private fun GoogleLogin.start(context: Context, action: GoogleAction) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, begin(action).toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: RuntimeException) {
        reset(GoogleNotice.BROWSER)
    }
}

@Composable
internal fun AutoBindAfterActivation(access: LicenseAccess?) {
    val book = access as? LicenseBook ?: return
    val login = book.google ?: return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(book, lifecycle, context) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            book.bindingLaunch.collect { pending ->
                if (pending == BindingLaunch.READY && book.takeBindingLaunch()) login.start(context, GoogleAction.BIND)
            }
        }
    }
}

internal fun purchaseDates(items: List<GooglePurchase>, zone: ZoneId = ZoneId.systemDefault()): List<String> {
    val dates = items.map { Instant.ofEpochMilli(it.date).atZone(zone).toLocalDate() }
    val counts = dates.groupingBy { it }.eachCount()
    return dates.mapIndexed { index, date ->
        if (counts[date] == 1) date.toString() else "$date (${items[index].id.takeLast(4)})"
    }
}

@Composable
internal fun GoogleAccountOptions(access: LicenseAccess) {
    val book = access as? LicenseBook ?: return
    val login = book.google ?: return
    val current by book.state.collectAsStateWithLifecycle()
    val busy by book.redeeming.collectAsStateWithLifecycle()
    val ui by login.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val active = current as? LicenseState.Active
    if (active?.code == "") PremiumNote(stringResource(R.string.google_active))
    PremiumNote(stringResource(R.string.google_privacy))
    if (ui.selecting != null) {
        val restore = ui.selecting == GoogleAction.RESTORE
        PremiumNote(stringResource(if (restore) R.string.google_select_restore else R.string.google_select_unlink))
        val dates = purchaseDates(ui.purchases)
        for ((index, purchase) in ui.purchases.withIndex()) {
            val description = stringResource(R.string.google_item, dates[index], purchase.used, purchase.remaining)
            TextButton(onClick = { login.choose(purchase) }, enabled = !busy && !(restore && purchase.revoked)) {
                Text(if (purchase.revoked) description + " · " + stringResource(R.string.google_revoked) else description)
            }
        }
        TextButton(onClick = { login.reset() }) { Text(stringResource(R.string.google_cancel)) }
    } else if (current != LicenseState.Checking) {
        if (active == null) {
            PremiumNote(stringResource(R.string.google_cost))
            TextButton(onClick = { login.start(context, GoogleAction.RESTORE) }, enabled = !busy) { Text(stringResource(R.string.google_restore)) }
        } else if (active.code.isNotEmpty()) {
            TextButton(onClick = { login.start(context, GoogleAction.BIND) }, enabled = !busy) { Text(stringResource(R.string.google_bind)) }
        }
        TextButton(onClick = { login.start(context, GoogleAction.UNBIND) }, enabled = !busy) { Text(stringResource(R.string.google_unlink)) }
        ui.notice?.let { PremiumNote(stringResource(it.message())) }
        ui.failure?.let { PremiumNote(stringResource(it.message())) }
    }
}

private fun GoogleNotice.message() = when (this) {
    GoogleNotice.BOUND -> R.string.google_bound
    GoogleNotice.UNBOUND -> R.string.google_unbound
    GoogleNotice.CANCELLED -> R.string.google_cancelled
    GoogleNotice.EXPIRED -> R.string.google_expired
    GoogleNotice.FAILED -> R.string.google_failed
    GoogleNotice.CONFLICT -> R.string.google_conflict
    GoogleNotice.EMPTY -> R.string.google_empty
    GoogleNotice.BROWSER -> R.string.google_browser
    GoogleNotice.REVOKED -> R.string.google_revoked
}

@Composable
internal fun activationProgress(access: LicenseAccess): Int {
    val ui = (access as? LicenseBook)?.google?.ui?.collectAsStateWithLifecycle()?.value
    return if (ui?.processing == true) R.string.google_busy else R.string.premium_activation_in_progress
}
