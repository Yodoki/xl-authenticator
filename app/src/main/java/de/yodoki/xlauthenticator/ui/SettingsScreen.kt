package de.yodoki.xlauthenticator.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import de.yodoki.xlauthenticator.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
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
    /** Asks for the device unlock (if one is set up), then runs the callback. */
    onConfirmIdentity: (onConfirmed: () -> Unit) -> Unit,
    /** Content of the transfer QR code, or null without an account. */
    transferQr: () -> String?,
    onExportBackup: (Uri, CharArray) -> Unit,
    onOpenBackup: (Uri) -> Unit,
    /** true before opening a file picker, false when it returned. */
    onExternal: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val secretCopied = stringResource(R.string.secret_copied)
    var confirmClose by rememberSaveable { mutableStateOf(false) }
    var showSecret by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    // Not saveable on purpose: the QR code and the password must not end up in the saved state.
    var qrContent by remember { mutableStateOf<String?>(null) }
    var askExportPassword by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf<CharArray?>(null) }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        onExternal(false)
        val password = exportPassword
        exportPassword = null
        if (uri != null && password != null) onExportBackup(uri, password) else password?.fill('\u0000')
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onExternal(false)
        if (uri != null) onOpenBackup(uri)
    }
    val s = state.settings

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Column(Modifier.widthIn(max = 640.dp)) {
            SectionTitle(stringResource(R.string.settings_behavior))
            SwitchRow(
                title = stringResource(R.string.settings_auto_send),
                subtitle = stringResource(R.string.settings_auto_send_sub),
                checked = s.autoSend,
                onChange = onAutoSend,
            )
            SwitchRow(
                title = stringResource(R.string.settings_close),
                subtitle = stringResource(R.string.settings_close_sub),
                checked = s.closeAfterSend,
                enabled = s.autoSend,
                onChange = { if (it) confirmClose = true else onCloseAfterSend(false) },
            )
            Text(
                stringResource(R.string.settings_shortcut_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )

            SectionTitle(stringResource(R.string.settings_security))
            SwitchRow(
                title = stringResource(R.string.settings_lock),
                subtitle = stringResource(R.string.settings_lock_sub),
                checked = s.appLock,
                onChange = onAppLock,
            )

            SectionTitle(stringResource(R.string.settings_time))
            SwitchRow(
                title = stringResource(R.string.settings_check_clock),
                subtitle = stringResource(R.string.settings_check_clock_sub),
                checked = s.checkClock,
                onChange = onCheckClock,
            )
            if (s.checkClock) {
                val status = when {
                    s.clockCheckedAtMillis == 0L -> stringResource(R.string.settings_clock_not_checked)
                    ClockCheck.isSignificant(s.clockOffsetMillis) ->
                        stringResource(R.string.settings_clock_compensated, formatOffset(LocalResources.current, s.clockOffsetMillis))
                    else -> stringResource(R.string.settings_clock_ok)
                }
                ClickRow(stringResource(R.string.settings_check_now), status, onRecheckClock)
            }

            SectionTitle(stringResource(R.string.settings_targets))
            ClickRow(
                stringResource(R.string.settings_manage_targets),
                pluralStringResource(R.plurals.targets_count, s.targets.size, s.targets.size),
                onManageTargets,
            )

            SectionTitle(stringResource(R.string.settings_account))
            val account = state.account
            if (account != null) {
                val unnamed = stringResource(R.string.settings_account_unnamed)
                Text(
                    listOf(account.issuer, account.accountName).filter { it.isNotBlank() }.joinToString(" · ")
                        .ifEmpty { unnamed },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                ClickRow(stringResource(R.string.settings_show_secret), stringResource(R.string.settings_show_secret_sub)) {
                    onConfirmIdentity { showSecret = true }
                }
                ClickRow(stringResource(R.string.settings_replace_account), stringResource(R.string.settings_replace_account_sub), onReplaceAccount)
                ClickRow(stringResource(R.string.settings_remove_account), stringResource(R.string.settings_remove_account_sub)) { confirmDelete = true }
            }

            SectionTitle(stringResource(R.string.settings_transfer))
            if (account != null) {
                ClickRow(stringResource(R.string.settings_transfer_qr), stringResource(R.string.settings_transfer_qr_sub)) {
                    onConfirmIdentity { qrContent = transferQr() }
                }
                ClickRow(stringResource(R.string.settings_backup_export), stringResource(R.string.settings_backup_export_sub)) {
                    onConfirmIdentity { askExportPassword = true }
                }
            }
            ClickRow(stringResource(R.string.settings_backup_import), stringResource(R.string.settings_backup_import_sub)) {
                onExternal(true)
                openBackup.launch(arrayOf("*/*"))
            }

            SectionTitle(stringResource(R.string.settings_about))
            Text(
                stringResource(R.string.settings_about_text, BuildConfigInfo.versionName(context)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text(stringResource(R.string.close_dialog_title)) },
            text = {
                Text(stringResource(R.string.close_dialog_text))
            },
            confirmButton = {
                TextButton(onClick = {
                    onCloseAfterSend(true)
                    confirmClose = false
                }) { Text(stringResource(R.string.action_enable)) }
            },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (showSecret && state.account != null) {
        val secret = state.account.secret
        AlertDialog(
            onDismissRequest = { showSecret = false },
            // Keeps the secret out of screenshots, screen recordings and the recents preview.
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(stringResource(R.string.secret_dialog_title)) },
            text = {
                Column {
                    Text(
                        secret.chunked(4).joinToString(" "),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.secret_dialog_warning),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copySensitive(context, "Secret", secret)
                    onMessage(secretCopied)
                    showSecret = false
                }) { Text(stringResource(R.string.action_copy)) }
            },
            dismissButton = { TextButton(onClick = { showSecret = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }

    qrContent?.let { content ->
        TransferQrDialog(content, onDismiss = { qrContent = null })
    }

    if (askExportPassword) {
        BackupExportDialog(
            onConfirm = { password ->
                askExportPassword = false
                exportPassword = password
                onExternal(true)
                createBackup.launch(backupFileName())
            },
            onDismiss = { askExportPassword = false },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.remove_dialog_title)) },
            text = { Text(stringResource(R.string.remove_dialog_text)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAccount()
                    confirmDelete = false
                }) { Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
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
