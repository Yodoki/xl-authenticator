package de.yodoki.xlauthenticator.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import de.yodoki.xlauthenticator.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@Composable
fun SetupScreen(
    state: UiState,
    onSubmit: (input: String, name: String) -> String?,
    onOpenBackup: (Uri) -> Unit,
    /** true before opening the scanner or file picker, false when it returned. */
    onExternal: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val res = LocalResources.current
    val secretState = rememberTextFieldState()
    val secret = secretState.text.toString()
    var name by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var revealed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(secret) { error = null }

    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onExternal(false)
        if (uri != null) onOpenBackup(uri)
    }

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        onExternal(true)
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                onExternal(false)
                val raw = barcode.rawValue.orEmpty()
                error = onSubmit(raw, name)
            }
            .addOnFailureListener { e ->
                onExternal(false)
                error = res.getString(R.string.setup_scanner_unavailable, e.message.orEmpty())
            }
            .addOnCanceledListener { onExternal(false) }
    }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.accountUnreadable) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        stringResource(R.string.setup_unreadable),
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            Text(stringResource(R.string.setup_welcome), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.setup_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Hint(
                listOf(
                    stringResource(R.string.setup_step_1),
                    stringResource(R.string.setup_step_2),
                    stringResource(R.string.setup_step_3),
                )
            )
            // A new phone has no settings screen yet, so moving from the old phone starts here.
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.setup_transfer_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        stringResource(R.string.setup_transfer_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    FilledTonalButton(onClick = { scan() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.setup_transfer_scan))
                    }
                    OutlinedButton(
                        onClick = {
                            onExternal(true)
                            openBackup.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.setup_transfer_backup)) }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.setup_text),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = { scan() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.setup_scan)) }

            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.setup_manual), style = MaterialTheme.typography.titleSmall)
            OutlinedSecureTextField(
                state = secretState,
                label = { Text(stringResource(R.string.setup_secret_label)) },
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                ),
                trailingIcon = {
                    androidx.compose.material3.TextButton(onClick = { revealed = !revealed }) {
                        Text(stringResource(if (revealed) R.string.action_hide else R.string.action_show))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.setup_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = { error = onSubmit(secret, name) },
                enabled = secret.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_save)) }

            Spacer(Modifier.height(8.dp))
            Hint(
                listOf(
                    stringResource(R.string.setup_hint_migrate),
                    stringResource(R.string.setup_hint_storage),
                )
            )
        }
    }
}
