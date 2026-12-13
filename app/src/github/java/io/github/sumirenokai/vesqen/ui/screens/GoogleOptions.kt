package io.github.sumirenokai.vesqen.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.premium.GoogleAction
import io.github.sumirenokai.vesqen.premium.GoogleNotice
import io.github.sumirenokai.vesqen.premium.LicenseAccess
import io.github.sumirenokai.vesqen.premium.LicenseBook
import io.github.sumirenokai.vesqen.premium.LicenseState
import java.text.DateFormat
import java.util.Date

@Composable
internal fun googleActivationSubmitter(access: LicenseAccess): (String) -> Unit {
    val book = access as? LicenseBook ?: return access::redeem
    val login = book.google ?: return access::redeem
    val current by book.state.collectAsStateWithLifecycle()
    val busy by book.redeeming.collectAsStateWithLifecycle()
    val ui by login.ui.collectAsStateWithLifecycle()
    val ready by login.bindReady.collectAsStateWithLifecycle()
    var bind by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun start(action: GoogleAction) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, login.begin(action).toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: RuntimeException) {
            login.reset(GoogleNotice.BROWSER)
        }
    }
    LaunchedEffect(ready, busy, current) {
        if (ready && !busy && current != LicenseState.Checking && login.bindReady.compareAndSet(true, false)) {
            bind = false
            if (book.state.value is LicenseState.Active) start(GoogleAction.BIND)
        }
    }

    val active = current as? LicenseState.Active
    if (active?.code == "") PremiumNote(stringResource(R.string.google_active))
    PremiumNote(stringResource(R.string.google_privacy))
    if (login.linkedHere) PremiumNote(stringResource(R.string.google_linked))
    if (ui.selecting != null) {
        val restore = ui.selecting == GoogleAction.RESTORE
        PremiumNote(stringResource(if (restore) R.string.google_select_restore else R.string.google_select_unlink))
        for (purchase in ui.purchases) {
            val date = DateFormat.getDateInstance().format(Date(purchase.date))
            val description = stringResource(R.string.google_item, date, purchase.id, purchase.used, purchase.remaining)
            TextButton(onClick = { login.choose(purchase) }, enabled = !busy && !(restore && purchase.revoked)) {
                Text(if (purchase.revoked) description + " · " + stringResource(R.string.google_revoked) else description)
            }
        }
        TextButton(onClick = { login.reset() }) { Text(stringResource(R.string.google_cancel)) }
    } else if (current != LicenseState.Checking) {
        if (active == null) {
            PremiumNote(stringResource(R.string.google_cost))
            TextButton(onClick = { start(GoogleAction.RESTORE) }, enabled = !busy) { Text(stringResource(R.string.google_restore)) }
        } else if (active.code.isNotEmpty()) {
            TextButton(onClick = { start(GoogleAction.BIND) }, enabled = !busy) { Text(stringResource(R.string.google_bind)) }
        }
        TextButton(onClick = { start(GoogleAction.UNBIND) }, enabled = !busy) { Text(stringResource(R.string.google_unlink)) }
        ui.notice?.let { PremiumNote(stringResource(it.message())) }
        ui.failure?.let { PremiumNote(stringResource(it.message())) }
        Row(
            modifier = Modifier.toggleable(value = bind, enabled = !busy, role = Role.Checkbox) { bind = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = bind, onCheckedChange = null, enabled = !busy)
            Text(stringResource(R.string.google_also))
        }
    }
    return { book.submit(it, bind) }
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
