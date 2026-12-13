package de.yodoki.xlauthenticator.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.ui.unit.dp
import de.yodoki.xlauthenticator.core.SendOutcome

enum class Purpose { Send, Probe }

fun SendOutcome.describe(purpose: Purpose): String = when (this) {
    is SendOutcome.Delivered -> {
        val base = if (purpose == Purpose.Send) "Code zugestellt" else "Erreichbar, der Launcher wartet auf einen Code"
        if (launcherVersion.isNullOrBlank()) base else "$base (XIVLauncher $launcherVersion)"
    }
    SendOutcome.PortClosed ->
        "PC erreichbar, aber der Launcher wartet gerade nicht auf einen Code. " +
            "Ist das OTP-Fenster offen und die Authenticator-Option in XIVLauncher aktiviert?"
    SendOutcome.Timeout ->
        "Keine Antwort. PC aus, falsche Adresse, Firewall blockiert Port 4646 oder VPN nicht verbunden?"
    SendOutcome.UnknownHost ->
        "Hostname nicht gefunden. Tippfehler, oder ist das VPN (z. B. Tailscale) nicht verbunden?"
    SendOutcome.Unreachable ->
        "Netz nicht erreichbar. Bist du im selben WLAN, bzw. ist das VPN verbunden?"
    SendOutcome.NotXivLauncher -> "Auf diesem Port antwortet etwas anderes als XIVLauncher."
    is SendOutcome.Failed -> "Fehler: $message"
}

@Composable
fun StatusLine(status: TargetStatus, purpose: Purpose, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    when (status) {
        TargetStatus.Idle -> Unit
        TargetStatus.Working -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                if (purpose == Purpose.Send) "Sende …" else "Teste …",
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
                    outcome.describe(purpose),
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
