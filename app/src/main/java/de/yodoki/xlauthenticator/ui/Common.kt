package de.yodoki.xlauthenticator.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.yodoki.xlauthenticator.R
import de.yodoki.xlauthenticator.core.InputError
import de.yodoki.xlauthenticator.core.InputException
import de.yodoki.xlauthenticator.core.SendOutcome
import de.yodoki.xlauthenticator.core.SendSummary

enum class Purpose { Send, Probe }

fun SendOutcome.describe(res: Resources, purpose: Purpose): String = when (this) {
    is SendOutcome.Delivered -> {
        val base = res.getString(if (purpose == Purpose.Send) R.string.outcome_delivered else R.string.outcome_reachable)
        if (launcherVersion.isNullOrBlank()) base else res.getString(R.string.outcome_with_version, base, launcherVersion)
    }
    SendOutcome.PortClosed -> res.getString(R.string.outcome_port_closed)
    SendOutcome.Timeout -> res.getString(R.string.outcome_timeout)
    SendOutcome.UnknownHost -> res.getString(R.string.outcome_unknown_host)
    SendOutcome.Unreachable -> res.getString(R.string.outcome_unreachable)
    SendOutcome.NotXivLauncher -> res.getString(R.string.outcome_not_xivlauncher)
    SendOutcome.NoResponse -> res.getString(R.string.outcome_no_response)
    is SendOutcome.Failed -> res.getString(R.string.outcome_failed, message)
}

fun summaryText(context: Context, summary: SendSummary): String = when (summary) {
    is SendSummary.Delivered -> context.getString(R.string.summary_delivered, summary.targetNames.joinToString(", "))
    SendSummary.LauncherNotWaiting -> context.getString(R.string.summary_not_waiting)
    SendSummary.HostNotFound -> context.getString(R.string.summary_host_not_found)
    SendSummary.NothingReachable -> context.getString(R.string.summary_nothing_reachable)
}

fun InputError.message(res: Resources): String = when (this) {
    InputError.EmptySecret -> res.getString(R.string.error_empty_secret)
    is InputError.InvalidSecretChar -> res.getString(R.string.error_invalid_secret_char, char.toString())
    InputError.InvalidUri -> res.getString(R.string.error_invalid_uri)
    InputError.NotTotp -> res.getString(R.string.error_not_totp)
    InputError.MissingSecret -> res.getString(R.string.error_missing_secret)
    InputError.UnsupportedDigits -> res.getString(R.string.error_unsupported_digits)
    InputError.UnsupportedPeriod -> res.getString(R.string.error_unsupported_period)
    InputError.UnsupportedAlgorithm -> res.getString(R.string.error_unsupported_algorithm)
    InputError.EmptyHost -> res.getString(R.string.error_empty_host)
    InputError.MissingBracket -> res.getString(R.string.error_missing_bracket)
    InputError.InvalidPort -> res.getString(R.string.error_invalid_port)
    InputError.InvalidIpv6 -> res.getString(R.string.error_invalid_ipv6)
    InputError.InvalidIpv4 -> res.getString(R.string.error_invalid_ipv4)
    InputError.InvalidHostname -> res.getString(R.string.error_invalid_hostname)
    InputError.InvalidTransfer -> res.getString(R.string.error_invalid_transfer)
    InputError.TransferTooNew -> res.getString(R.string.error_transfer_too_new)
    InputError.NotABackup -> res.getString(R.string.error_not_a_backup)
    InputError.WrongPassword -> res.getString(R.string.error_wrong_password)
}

/** Localized message for a failure from core input parsing. */
fun Throwable.inputMessage(res: Resources): String =
    (this as? InputException)?.error?.message(res) ?: (message ?: toString())

/** "Phone clock is 12 s behind/ahead". */
fun formatOffset(res: Resources, offsetMillis: Long): String {
    val seconds = ((kotlin.math.abs(offsetMillis) + 500) / 1000).toInt()
    return res.getString(if (offsetMillis > 0) R.string.clock_behind else R.string.clock_ahead, seconds)
}

@Composable
fun StatusLine(status: TargetStatus, purpose: Purpose, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    when (status) {
        TargetStatus.Idle -> Unit
        TargetStatus.Working -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                stringResource(if (purpose == Purpose.Send) R.string.status_sending else R.string.status_testing),
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        is TargetStatus.Done -> {
            val outcome = status.outcome
            val (icon, color) = when (outcome) {
                is SendOutcome.Delivered ->
                    Icons.Default.CheckCircle to (if (dark) StatusColors.successDark else StatusColors.success)
                SendOutcome.PortClosed ->
                    Icons.Default.Info to (if (dark) StatusColors.warningDark else StatusColors.warning)
                else -> Icons.Default.Warning to MaterialTheme.colorScheme.error
            }
            Row(modifier, verticalAlignment = Alignment.Top) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                Text(
                    outcome.describe(LocalResources.current, purpose),
                    Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (outcome.isSuccess) color else Color.Unspecified,
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun Hint(lines: List<String>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach {
            Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Copies text and marks it as sensitive so Android does not show it in the clipboard preview. */
fun copySensitive(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text).apply {
        description.extras = PersistableBundle().apply {
            val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                "android.content.extra.IS_SENSITIVE"
            }
            putBoolean(key, true)
        }
    }
    clipboard.setPrimaryClip(clip)
}

fun formatCode(code: String): String = if (code.length == 6) "${code.take(3)} ${code.drop(3)}" else code
