package de.yodoki.xlauthenticator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.yodoki.xlauthenticator.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import de.yodoki.xlauthenticator.core.LauncherTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    viewModel: MainViewModel,
    onCloseApp: () -> Unit,
    /** manual = the user tapped "Unlock"; automatic prompts stop after the user cancelled one. */
    onRequestUnlock: (manual: Boolean) -> Unit,
    onConfirmLockChange: (Boolean) -> Unit,
    onConfirmIdentity: (onConfirmed: () -> Unit) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val requestedRoute by viewModel.route.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<LauncherTarget?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                UiEvent.CloseApp -> onCloseApp()
                UiEvent.RequestUnlock -> onRequestUnlock(false)
                is UiEvent.Message -> {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(event.text)
                }
            }
        }
    }

    // Ask for unlock whenever the app is visible and locked.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.locked, lifecycle) {
        if (state.locked) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { onRequestUnlock(false) }
        }
    }

    // Without an account only the setup screen makes sense.
    val route = if (!state.loading && state.account == null) Route.Setup else requestedRoute
    val canGoBack = route != Route.Home && !(route == Route.Setup && state.account == null)
    BackHandler(enabled = canGoBack) {
        viewModel.navigate(Route.Home)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (route) {
                            Route.Home -> stringResource(R.string.title_home)
                            Route.Targets -> stringResource(R.string.title_targets)
                            Route.Settings -> stringResource(R.string.title_settings)
                            Route.Setup -> stringResource(R.string.title_setup)
                        }
                    )
                },
                navigationIcon = {
                    if (canGoBack) {
                        IconButton(onClick = { viewModel.navigate(Route.Home) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    }
                },
                actions = {
                    if (route == Route.Home && !state.locked) {
                        IconButton(onClick = { viewModel.navigate(Route.Settings) }) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.title_settings))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (route == Route.Targets && !state.locked) {
                ExtendedFloatingActionButton(
                    onClick = { editing = NewTarget },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.action_add_target)) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .consumeWindowInsets(padding)
        if (state.loading) {
            Box(contentModifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        if (state.locked) {
            LockedScreen(onUnlock = { onRequestUnlock(true) }, modifier = contentModifier)
            return@Scaffold
        }
        when (route) {
            Route.Home -> HomeScreen(
                state = state,
                totp = viewModel.totp,
                clock = viewModel::now,
                onSend = { viewModel.send() },
                onRecheckClock = viewModel::recheckClock,
                onAddTarget = {
                    viewModel.navigate(Route.Targets)
                    editing = NewTarget
                },
                onMessage = viewModel::message,
                modifier = contentModifier,
            )
            Route.Targets -> TargetsScreen(
                state = state,
                editing = editing,
                onEdit = { editing = it },
                onSave = viewModel::saveTarget,
                onDelete = viewModel::deleteTarget,
                onMove = viewModel::moveTarget,
                onProbe = viewModel::probe,
                contentPadding = padding,
            )
            Route.Settings -> SettingsScreen(
                state = state,
                onAutoSend = viewModel::setAutoSend,
                onCloseAfterSend = viewModel::setCloseAfterSend,
                onAppLock = onConfirmLockChange,
                onCheckClock = viewModel::setCheckClock,
                onRecheckClock = viewModel::recheckClock,
                onManageTargets = { viewModel.navigate(Route.Targets) },
                onReplaceAccount = { viewModel.navigate(Route.Setup) },
                onDeleteAccount = viewModel::deleteAccount,
                onMessage = viewModel::message,
                onConfirmIdentity = onConfirmIdentity,
                transferQr = viewModel::transferQr,
                onExportBackup = viewModel::exportBackup,
                onOpenBackup = viewModel::openBackup,
                onExternal = { if (it) viewModel.beginExternal() else viewModel.endExternal() },
                modifier = contentModifier,
            )
            Route.Setup -> SetupScreen(
                state = state,
                onSubmit = { input, name -> viewModel.setupAccount(input, name) },
                onOpenBackup = viewModel::openBackup,
                onExternal = { if (it) viewModel.beginExternal() else viewModel.endExternal() },
                modifier = contentModifier,
            )
        }
    }

    state.backupImport?.let { import ->
        if (!state.locked) {
            BackupImportDialog(
                state = import,
                replacesAccount = state.account != null,
                onConfirm = viewModel::unlockBackup,
                onDismiss = viewModel::cancelBackupImport,
            )
        }
    }
}

@Composable
private fun LockedScreen(onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Column(
        modifier,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Default.Lock,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = androidx.compose.material3.MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.lock_title),
            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            stringResource(R.string.lock_text),
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
        )
        androidx.compose.material3.Button(onClick = onUnlock, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.lock_unlock))
        }
    }
}
