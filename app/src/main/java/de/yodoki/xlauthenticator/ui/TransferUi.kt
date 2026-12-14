package de.yodoki.xlauthenticator.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import de.yodoki.xlauthenticator.R
import de.yodoki.xlauthenticator.core.BackupFile

/** One pixel per QR module; the Image scales it up without smoothing. */
private fun qrBitmap(content: String): ImageBitmap {
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2)
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix.get(i % matrix.width, i / matrix.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return android.graphics.Bitmap.createBitmap(pixels, matrix.width, matrix.height, android.graphics.Bitmap.Config.ARGB_8888)
        .asImageBitmap()
}

/** Shows the transfer QR code. Secure, so it stays out of screenshots and the recents preview. */
@Composable
fun TransferQrDialog(content: String, onDismiss: () -> Unit) {
    val bitmap = remember(content) { qrBitmap(content) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.transfer_qr_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.background(Color.White).padding(8.dp)) {
                    Image(
                        bitmap,
                        contentDescription = stringResource(R.string.transfer_qr_title),
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.size(240.dp),
                    )
                }
                Text(stringResource(R.string.transfer_qr_steps), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.transfer_qr_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/** Asks for a new backup password (twice) before the file is written. */
@Composable
fun BackupExportDialog(onConfirm: (CharArray) -> Unit, onDismiss: () -> Unit) {
    val password = rememberTextFieldState()
    val repeat = rememberTextFieldState()
    val tooShort = password.text.length < BackupFile.MIN_PASSWORD_LENGTH
    val mismatch = repeat.text.isNotEmpty() && repeat.text.toString() != password.text.toString()
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.backup_export_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.backup_export_text), style = MaterialTheme.typography.bodyMedium)
                PasswordField(
                    password,
                    stringResource(R.string.backup_password_label),
                    supporting = stringResource(R.string.backup_password_min, BackupFile.MIN_PASSWORD_LENGTH),
                )
                PasswordField(
                    repeat,
                    stringResource(R.string.backup_password_repeat),
                    supporting = if (mismatch) stringResource(R.string.backup_password_mismatch) else null,
                    isError = mismatch,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !tooShort && repeat.text.toString() == password.text.toString(),
                onClick = { onConfirm(password.text.toString().toCharArray()) },
            ) { Text(stringResource(R.string.backup_export_choose_file)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Asks for the password of a picked backup file. */
@Composable
fun BackupImportDialog(
    state: BackupImportState,
    replacesAccount: Boolean,
    onConfirm: (CharArray) -> Unit,
    onDismiss: () -> Unit,
) {
    val password = rememberTextFieldState()
    AlertDialog(
        onDismissRequest = { if (!state.busy) onDismiss() },
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.backup_import_title)) },
        text = {
            Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.backup_import_text), style = MaterialTheme.typography.bodyMedium)
                if (replacesAccount) {
                    Text(
                        stringResource(R.string.transfer_replaces_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                PasswordField(
                    password,
                    stringResource(R.string.backup_password_label),
                    supporting = state.error,
                    isError = state.error != null,
                )
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !state.busy && password.text.isNotEmpty(),
                onClick = { onConfirm(password.text.toString().toCharArray()) },
            ) { Text(stringResource(R.string.backup_import_action)) }
        },
        dismissButton = {
            TextButton(enabled = !state.busy, onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun PasswordField(state: TextFieldState, label: String, supporting: String? = null, isError: Boolean = false) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** File name suggested when saving a backup, e.g. `xl-authenticator-backup-2026-12-14.json`. */
fun backupFileName(): String =
    "xl-authenticator-backup-" + java.time.LocalDate.now().toString() + ".json"

/** Shows the report of the last crash so the user can copy it and send it to the developer. */
@Composable
fun CrashReportDialog(report: String, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.crash_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.crash_text), style = MaterialTheme.typography.bodyMedium)
                Text(
                    report,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Crash report", report))
                onDismiss()
            }) { Text(stringResource(R.string.crash_copy)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
