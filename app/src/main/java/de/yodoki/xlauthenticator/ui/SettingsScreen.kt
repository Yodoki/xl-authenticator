package de.yodoki.xlauthenticator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.yodoki.xlauthenticator.BuildConfigInfo
import de.yodoki.xlauthenticator.core.ClockCheck

@Composable
fun SettingsScreen(
    state: UiState,
    onAutoSend: (Boolean) -> Unit,
    onCloseAfterSend: (Boolean) -> Unit,
    onAppLock: (Boolean) -> Unit,
    onCheckClock: (Boolean) -> Unit,
    onRecheckClock: () -> Unit,
    onManageTargets: () -> Unit,
    onReplaceAccount: () -> Unit,
    onDeleteAccount: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var showSecret by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val s = state.settings

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Column(Modifier.widthIn(max = 640.dp)) {
            SectionTitle("Verhalten")
            SwitchRow(
                title = "Beim Öffnen automatisch senden",
                subtitle = "Der aktuelle Code geht sofort an alle Ziele.",
                checked = s.autoSend,
                onChange = onAutoSend,
            )
            SwitchRow(
                title = "Nach erfolgreichem Senden schließen",
                subtitle = "Nur wenn mindestens ein Launcher den Empfang bestätigt hat.",
                checked = s.closeAfterSend,
                enabled = s.autoSend,
                onChange = { if (it) confirmClose = true else onCloseAfterSend(false) },
            )
            Text(
                "Tipp: Lange auf das App-Symbol drücken und „Einstellungen“ wählen öffnet die App ohne zu senden.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )

            SectionTitle("Sicherheit")
            SwitchRow(
                title = "App-Sperre",
                subtitle = "Code erst nach Fingerabdruck oder Geräte-PIN zeigen und senden. " +
                    "Das Widget öffnet dann die App zum Entsperren.",
                checked = s.appLock,
                onChange = onAppLock,
            )

            SectionTitle("Uhrzeit")
            SwitchRow(
                title = "Uhrzeit prüfen",
                subtitle = "Vergleicht die Handy-Uhr mit einem Zeitserver (connectivitycheck.gstatic.com) " +
                    "und gleicht Abweichungen ab 5 s aus.",
                checked = s.checkClock,
                onChange = onCheckClock,
            )
            if (s.checkClock) {
                val status = when {
                    s.clockCheckedAtMillis == 0L -> "Noch nicht geprüft"
                    ClockCheck.isSignificant(s.clockOffsetMillis) -> formatOffset(s.clockOffsetMillis) + ", wird ausgeglichen"
                    else -> "Uhrzeit stimmt (Abweichung unter 5 s)"
                }
                ClickRow("Jetzt prüfen", status, onRecheckClock)
            }

            SectionTitle("Ziele")
            ClickRow("Ziel-PCs verwalten", "${s.targets.size} eingetragen", onManageTargets)

            SectionTitle("Konto")
            val account = state.account
            if (account != null) {
                Text(
                    listOf(account.issuer, account.accountName).filter { it.isNotBlank() }.joinToString(" · ")
                        .ifEmpty { "Konto ohne Namen" },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                ClickRow("Secret anzeigen", "Zum Sichern oder Übertragen auf ein anderes Gerät") { showSecret = true }
                ClickRow("Konto neu einrichten", "Neuen QR-Code scannen oder Secret eingeben", onReplaceAccount)
                ClickRow("Konto entfernen", "Löscht das Secret von diesem Gerät") { confirmDelete = true }
            }

            SectionTitle("Über")
            Text(
                "XL Authenticator ${BuildConfigInfo.versionName(context)}\n" +
                    "Sendet den Code per HTTP an Port 4646 von XIVLauncher bzw. XIVLauncher.Core. " +
                    "Am Launcher muss nichts verändert werden.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Automatisch schließen?") },
            text = {
                Text(
                    "Die App schließt sich nach dem automatischen Senden, sobald ein Launcher den Code bestätigt hat. " +
                        "Klappt das Senden nicht, bleibt sie offen.\n\n" +
                        "In die Einstellungen kommst du dann über langes Drücken auf das App-Symbol → „Einstellungen“."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onCloseAfterSend(true)
                    confirmClose = false
                }) { Text("Aktivieren") }
            },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Abbrechen") } },
        )
    }

    if (showSecret && state.account != null) {
        val secret = state.account.secret
        AlertDialog(
            onDismissRequest = { showSecret = false },
            title = { Text("Secret") },
            text = {
                Column {
                    Text(
                        secret.chunked(4).joinToString(" "),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Wer dieses Secret kennt, kann deine Codes erzeugen. Bewahre es sicher auf.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copySensitive(context, "Secret", secret)
                    onMessage("Secret kopiert")
                    showSecret = false
                }) { Text("Kopieren") }
            },
            dismissButton = { TextButton(onClick = { showSecret = false }) { Text("Schließen") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Konto entfernen?") },
            text = { Text("Das Secret wird von diesem Gerät gelöscht. Ohne Sicherung kannst du dann keine Codes mehr erzeugen.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAccount()
                    confirmDelete = false
                }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun ClickRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}
