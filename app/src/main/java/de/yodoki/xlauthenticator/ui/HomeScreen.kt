package de.yodoki.xlauthenticator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.yodoki.xlauthenticator.core.SendOutcome
import de.yodoki.xlauthenticator.core.Totp
import kotlinx.coroutines.delay

/** Wall-clock time, refreshed while the screen is visible. */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(100)
            }
        }
    }
    return now
}

@Composable
fun HomeScreen(
    state: UiState,
    totp: Totp?,
    onSend: () -> Unit,
    onAddTarget: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = rememberNow()
    val window = totp?.windowAt(now)
    val context = LocalContext.current

    BoxWithConstraints(modifier) {
        val wide = maxWidth > 600.dp && maxWidth > maxHeight
        val codePane = @Composable { m: Modifier ->
            Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
                val name = state.account?.accountName.orEmpty()
                val issuer = state.account?.issuer.orEmpty().ifEmpty { "Square Enix ID" }
                Text(issuer, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (name.isNotEmpty()) Text(name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                ElevatedCard(
                    Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = window != null) {
                                copySensitive(context, "OTP", window!!.code)
                                onMessage("Code kopiert")
                            }
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            window?.let { formatCode(it.code) } ?: "--- ---",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 52.sp,
                            modifier = Modifier.semantics {
                                contentDescription = window?.code?.toList()?.joinToString(" ") ?: "kein Code"
                            },
                        )
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { window?.progress ?: 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        val secs = window?.let { (it.remainingMillis + 999) / 1000 } ?: 0
                        Text(
                            "Noch $secs s gültig · Tippen zum Kopieren",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                SendButton(state, onSend)
            }
        }
        val resultPane = @Composable { m: Modifier -> TargetResults(state, onAddTarget, m) }

        if (wide) {
            Row(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                codePane(Modifier.weight(1f))
                resultPane(Modifier.weight(1f))
            }
        } else {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                codePane(Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                resultPane(Modifier.fillMaxWidth().widthIn(max = 480.dp))
            }
        }
    }
}

@Composable
private fun SendButton(state: UiState, onSend: () -> Unit) {
    val hasTargets = state.settings.targets.isNotEmpty()
    Button(
        onClick = onSend,
        enabled = hasTargets && !state.sending,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .heightIn(min = 56.dp),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
    ) {
        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(
            when {
                state.waitingForFreshCode -> "Warte auf neuen Code …"
                state.sending -> "Sende …"
                state.settings.targets.size > 1 -> "An alle Launcher senden"
                else -> "An Launcher senden"
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun TargetResults(state: UiState, onAddTarget: () -> Unit, modifier: Modifier) {
    val targets = state.settings.targets
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (targets.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Noch kein Ziel-PC eingetragen", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Trage die Adresse des PCs oder der VM ein, auf dem XIVLauncher läuft.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onAddTarget) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Ziel hinzufügen")
                    }
                }
            }
            return@Column
        }
        targets.forEach { target ->
            val status = state.sendStatus[target.id] ?: TargetStatus.Idle
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(target.name.ifBlank { target.host }, style = MaterialTheme.typography.titleSmall)
                    Text(
                        target.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (status != TargetStatus.Idle) {
                        Spacer(Modifier.height(6.dp))
                        StatusLine(status, Purpose.Send)
                    }
                }
            }
        }
        val outcomes = state.sendStatus.values.filterIsInstance<TargetStatus.Done>().map { it.outcome }
        if (outcomes.isNotEmpty() && outcomes.none { it.isSuccess }) {
            Spacer(Modifier.height(4.dp))
            Text("Nichts angekommen? Prüfe:", style = MaterialTheme.typography.labelLarge)
            Hint(
                buildList {
                    add("In XIVLauncher ist „XL Authenticator app/OTP macro support“ aktiviert (Core: „Use XL Authenticator/macros“).")
                    add("Das Fenster zur OTP-Eingabe ist gerade offen. Nur dann hört der Launcher auf Port 4646.")
                    if (outcomes.any { it == SendOutcome.Timeout || it == SendOutcome.Unreachable }) {
                        add("Handy und PC sind im selben Netz, bzw. das VPN ist auf beiden verbunden.")
                        add("Die Windows-Firewall erlaubt XIVLauncher im privaten Netz.")
                    }
                }
            )
        }
        if (state.sendStatus.isEmpty()) {
            Text(
                "Öffne in XIVLauncher das OTP-Fenster und tippe auf Senden.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
