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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.yodoki.xlauthenticator.R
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
                    Text(stringResource(R.string.targets_help_title), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Hint(
                        listOf(
                            stringResource(R.string.targets_help_lan),
                            stringResource(R.string.targets_help_vpn),
                            stringResource(R.string.targets_help_all),
                            stringResource(R.string.targets_help_test),
                        )
                    )
                }
            }
        }
        if (state.settings.targets.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.targets_empty),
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
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit))
                        }
                        IconButton(onClick = { deleting = target.id }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { onProbe(target) }) { Text(stringResource(R.string.action_test)) }
                        Spacer(Modifier.weight(1f))
                        if (targets.size > 1) {
                            IconButton(onClick = { onMove(target.id, -1) }, enabled = index > 0) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.action_move_up))
                            }
                            IconButton(onClick = { onMove(target.id, 1) }, enabled = index < targets.lastIndex) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.action_move_down))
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
            title = { Text(stringResource(R.string.target_delete_title)) },
            text = { Text(stringResource(R.string.target_delete_text, target?.name?.ifBlank { target.host } ?: "")) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(id)
                    deleting = null
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } },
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
    val res = LocalContext.current.resources

    fun trySave() {
        HostInput.parse(address).fold(
            onSuccess = { parsed ->
                val base = if (isNew) LauncherTarget(name = "", host = "") else initial
                onSave(base.copy(name = name.trim(), host = parsed.host, port = parsed.port))
            },
            onFailure = { error = it.inputMessage(res) },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.target_add_title else R.string.target_edit_title)) },
        text = {
            Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.target_name_label)) },
                    placeholder = { Text(stringResource(R.string.target_name_placeholder)) },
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
                    label = { Text(stringResource(R.string.target_address_label)) },
                    placeholder = { Text("192.168.178.20") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Text(error ?: stringResource(R.string.target_address_help))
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
        confirmButton = { TextButton(onClick = { trySave() }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
