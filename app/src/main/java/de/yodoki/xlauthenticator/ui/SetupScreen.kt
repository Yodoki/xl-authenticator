package de.yodoki.xlauthenticator.ui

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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val secretState = rememberTextFieldState()
    val secret = secretState.text.toString()
    var name by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var revealed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(secret) { error = null }

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { barcode ->
                val raw = barcode.rawValue.orEmpty()
                error = onSubmit(raw, name)
            }
            .addOnFailureListener { e ->
                error = "Scanner nicht verfügbar (${e.message}). Gib das Secret stattdessen von Hand ein."
            }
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
                        "Das gespeicherte Secret lässt sich nicht mehr entschlüsseln (z. B. nach einer " +
                            "Gerätewiederherstellung). Bitte richte das Konto neu ein.",
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            Text("Willkommen", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Diese App erzeugt deinen Square-Enix-Einmalcode und schickt ihn an XIVLauncher, " +
                    "damit du ihn nicht abtippen musst. So geht es los:",
                style = MaterialTheme.typography.bodyMedium,
            )
            Hint(
                listOf(
                    "1. Konto einrichten (hier)",
                    "2. Den PC eintragen, auf dem XIVLauncher läuft",
                    "3. In XIVLauncher die Authenticator-Option einschalten",
                )
            )
            Spacer(Modifier.height(4.dp))
            Text("Konto einrichten", style = MaterialTheme.typography.titleLarge)
            Text(
                "Scanne den QR-Code, den Square Enix beim Einrichten des Software-Authenticators anzeigt, " +
                    "oder gib das Secret von Hand ein.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = { scan() }, modifier = Modifier.fillMaxWidth()) { Text("QR-Code scannen") }

            Spacer(Modifier.height(8.dp))
            Text("Oder von Hand", style = MaterialTheme.typography.titleSmall)
            OutlinedSecureTextField(
                state = secretState,
                label = { Text("Secret (Base32) oder otpauth-Link") },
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
                        Text(if (revealed) "Verbergen" else "Zeigen")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Kontoname (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = { error = onSubmit(secret, name) },
                enabled = secret.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Speichern") }

            Spacer(Modifier.height(8.dp))
            Hint(
                listOf(
                    "Umstieg von der alten XL-Authenticator-App: Dort in den Einstellungen auf „Registered“ tippen, " +
                        "dann ist das Secret in der Zwischenablage und kann hier eingefügt werden.",
                    "Das Secret wird verschlüsselt im Android Keystore gespeichert und nicht gesichert oder auf neue Geräte übertragen.",
                )
            )
        }
    }
}
