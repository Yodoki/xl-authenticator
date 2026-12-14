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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import de.yodoki.xlauthenticator.R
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
import de.yodoki.xlauthenticator.core.ClockCheck
import de.yodoki.xlauthenticator.core.Totp
import de.yodoki.xlauthenticator.data.NetworkKind
import kotlinx.coroutines.delay

/** Wall-clock time, refreshed while the screen is visible. */
@Composable
private fun rememberNow(clock: () -> Long): Long {
    var now by remember { mutableLongStateOf(clock()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock()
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
    clock: () -> Long,
    onSend: () -> Unit,
    onRecheckClock: () -> Unit,
    onAddTarget: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now = rememberNow(clock)
    val window = totp?.windowAt(now)
    val context = LocalContext.current
    val noCode = stringResource(R.string.home_no_code)
    val codeCopied = stringResource(R.string.code_copied)

    BoxWithConstraints(modifier) {
        val wide = maxWidth > 600.dp && maxWidth > maxHeight
        val codePane = @Composable { m: Modifier ->
            Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
                val name = state.account?.accountName.orEmpty()
                val issuer = state.account?.issuer.orEmpty().ifEmpty { stringResource(R.string.home_default_issuer) }
                Text(issuer, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (name.isNotEmpty()) Text(name, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                ClockWarning(state, onRecheckClock)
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
                                onMessage(codeCopied)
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
                                contentDescription = window?.code?.toList()?.joinToString(" ") ?: noCode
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
                            stringResource(R.string.home_valid_for, secs.toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                SendButton(state, onSend)
            }
        }
        val resultPane = @Composable { m: Modifier ->
            Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!state.settings.firstDeliveryDone) FirstSteps(state, onAddTarget)
                TargetResults(state, onAddTarget, Modifier.fillMaxWidth())
            }
        }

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
        enabled = hasTargets && (!state.sending || state.waitingForLauncher),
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
                state.waitingForFreshCode -> stringResource(R.string.send_waiting_fresh)
                state.waitingForLauncher -> stringResource(R.string.send_waiting_launcher)
                state.sending -> stringResource(R.string.send_sending)
                state.settings.targets.size > 1 -> stringResource(R.string.send_to_all)
                else -> stringResource(R.string.send_to_one)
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
            // While the getting-started card is visible it already asks for a PC.
            if (state.settings.firstDeliveryDone) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.home_no_target_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.home_no_target_text),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onAddTarget) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.action_add_target))
                        }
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
            Text(stringResource(R.string.home_check_title), style = MaterialTheme.typography.labelLarge)
            val res = LocalResources.current
            Hint(
                buildList {
                    add(res.getString(R.string.hint_option_enabled))
                    add(res.getString(R.string.hint_window_open))
                    when (state.networkAtSend) {
                        NetworkKind.MobileOnly -> add(res.getString(R.string.hint_mobile_only))
                        NetworkKind.None -> add(res.getString(R.string.hint_no_network))
                        else -> Unit
                    }
                    if (outcomes.any { it == SendOutcome.UnknownHost }) {
                        add(res.getString(R.string.hint_tailscale))
                    }
                    if (outcomes.any { it == SendOutcome.Timeout || it == SendOutcome.Unreachable }) {
                        add(res.getString(R.string.hint_same_network))
                        add(res.getString(R.string.hint_firewall))
                    }
                }
            )
        }
        if (state.sendStatus.isEmpty()) {
            Text(
                stringResource(R.string.home_open_window_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ClockWarning(state: UiState, onRecheck: () -> Unit) {
    val offset = state.settings.clockOffsetMillis
    if (!state.settings.checkClock || !ClockCheck.isSignificant(offset)) return
    val context = LocalContext.current
    Card(
        Modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                formatOffset(LocalResources.current, offset),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                stringResource(R.string.clock_warning_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_DATE_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text(stringResource(R.string.clock_open_settings)) }
                OutlinedButton(onClick = onRecheck) { Text(stringResource(R.string.clock_recheck)) }
            }
        }
    }
}

@Composable
private fun FirstSteps(state: UiState, onAddTarget: () -> Unit) {
    val hasTarget = state.settings.targets.isNotEmpty()
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.first_steps_title), style = MaterialTheme.typography.titleMedium)
            Step(done = state.account != null, text = stringResource(R.string.first_steps_account))
            Step(done = hasTarget, text = stringResource(R.string.first_steps_target))
            Step(
                done = false,
                text = stringResource(R.string.first_steps_option),
            )
            Step(done = false, text = stringResource(R.string.first_steps_send))
            if (!hasTarget) {
                OutlinedButton(onClick = onAddTarget) { Text(stringResource(R.string.first_steps_add_pc)) }
            }
        }
    }
}

@Composable
private fun Step(done: Boolean, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(if (done) "✓" else "○", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
