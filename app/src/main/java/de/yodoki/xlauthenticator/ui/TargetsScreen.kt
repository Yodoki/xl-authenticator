package de.yodoki.xlauthenticator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.yodoki.xlauthenticator.core.HostInput
import de.yodoki.xlauthenticator.core.LauncherTarget

@Composable
fun TargetsScreen(
    state: UiState,
    editing: LauncherTarget?,
    onEdit: (LauncherTarget?) -> Unit,
    onSave: (LauncherTarget) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (id: String, delta: Int) -> Unit,
    onProbe: (LauncherTarget) -> Unit,
    contentPadding: PaddingValues,
) {
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 88.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp)) {
                    Text("So findet die App deinen Launcher", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Hint(
                        listOf(
                            "Im Heimnetz: die lokale IPv4-Adresse des PCs, z. B. 192.168.178.20 (Windows: ipconfig).",
                            "Über VPN (z. B. Tailscale für eine cloud.deck-VM): die VPN-Adresse 100.x.y.z oder der MagicDNS-Name.",
                            "Der Code geht immer an alle Ziele gleichzeitig. Der Port ist 4646, ein anderer lässt sich mit „:port“ angeben.",
                            "„Testen“ klappt nur, solange in XIVLauncher das OTP-Fenster offen ist. Es wird dabei kein Code gesendet.",
                        )
                    )
                }
            }
        }
        if (state.settings.targets.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Noch keine Ziele. Tippe unten rechts auf „Ziel hinzufügen“.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(8.dp),
                )
            }
        }
        val targets = state.settings.targets
        items(targets, key = { it.id }) { target ->
            val index = targets.indexOf(target)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(target.name.ifBlank { target.host }, style = MaterialTheme.typography.titleMedium)
                            Text(
                                target.address,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onEdit(target) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Bearbeiten")
                        }
                        IconButton(onClick = { deleting = target.id }) {
                            Icon(Icons.Default.Delete, contentDescription = "Löschen")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { onProbe(target) }) { Text("Testen") }
                        Spacer(Modifier.weight(1f))
                        if (targets.size > 1) {
                            IconButton(onClick = { onMove(target.id, -1) }, enabled = index > 0) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Nach oben")
                            }
                            IconButton(onClick = { onMove(target.id, 1) }, enabled = index < targets.lastIndex) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Nach unten")
                            }
                        }
                    }
                    val status = state.probeStatus[target.id]
                    if (status != null) {
                        Spacer(Modifier.height(8.dp))
                        StatusLine(status, Purpose.Probe, Modifier.padding(end = 8.dp))
                    }
                }
            }
        }
    }

    if (editing != null) {
        TargetDialog(
            initial = editing,
            onDismiss = { onEdit(null) },
            onSave = {
                onSave(it)
                onEdit(null)
            },
        )
    }

    deleting?.let { id ->
        val target = state.settings.targets.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Ziel löschen?") },
            text = { Text("„${target?.name?.ifBlank { target.host } ?: ""}“ wird entfernt.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(id)
                    deleting = null
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Abbrechen") } },
        )
    }
}

/** A blank target used to open the dialog in "add" mode. */
val NewTarget = LauncherTarget(id = "", name = "", host = "")

@Composable
private fun TargetDialog(
    initial: LauncherTarget,
    onDismiss: () -> Unit,
    onSave: (LauncherTarget) -> Unit,
) {
    val isNew = initial.id.isEmpty()
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var address by rememberSaveable {
        mutableStateOf(
            when {
                isNew -> ""
                initial.port == LauncherTarget.DEFAULT_PORT -> initial.host
                else -> initial.address
            }
        )
    }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun trySave() {
        HostInput.parse(address).fold(
            onSuccess = { parsed ->
                val base = if (isNew) LauncherTarget(name = "", host = "") else initial
                onSave(base.copy(name = name.trim(), host = parsed.host, port = parsed.port))
            },
            onFailure = { error = it.message },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Ziel hinzufügen" else "Ziel bearbeiten") },
        text = {
            Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    placeholder = { Text("Gaming-PC") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it
                        error = null
                    },
                    label = { Text("IP-Adresse oder Hostname") },
                    placeholder = { Text("192.168.178.20") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Text(error ?: "Port 4646 ist voreingestellt, sonst z. B. „host:4647“.")
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { trySave() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { trySave() }) { Text("Speichern") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
