package de.yodoki.xlauthenticator.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.yodoki.xlauthenticator.core.LauncherTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(viewModel: MainViewModel, onCloseApp: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val requestedRoute by viewModel.route.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<LauncherTarget?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                UiEvent.CloseApp -> onCloseApp()
                is UiEvent.Message -> {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(event.text)
                }
            }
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
                            Route.Home -> "XL Authenticator"
                            Route.Targets -> "Ziel-PCs"
                            Route.Settings -> "Einstellungen"
                            Route.Setup -> "Einrichtung"
                        }
                    )
                },
                navigationIcon = {
                    if (canGoBack) {
                        IconButton(onClick = { viewModel.navigate(Route.Home) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Zurück")
                        }
                    }
                },
                actions = {
                    if (route == Route.Home) {
                        IconButton(onClick = { viewModel.navigate(Route.Settings) }) {
                            Icon(Icons.Default.Settings, contentDescription = "Einstellungen")
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (route == Route.Targets) {
                ExtendedFloatingActionButton(
                    onClick = { editing = NewTarget },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Ziel hinzufügen") },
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
        when (route) {
            Route.Home -> HomeScreen(
                state = state,
                totp = viewModel.totp,
                onSend = { viewModel.send() },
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
                onProbe = viewModel::probe,
                contentPadding = padding,
            )
            Route.Settings -> SettingsScreen(
                state = state,
                onAutoSend = viewModel::setAutoSend,
                onCloseAfterSend = viewModel::setCloseAfterSend,
                onManageTargets = { viewModel.navigate(Route.Targets) },
                onReplaceAccount = { viewModel.navigate(Route.Setup) },
                onDeleteAccount = viewModel::deleteAccount,
                onMessage = viewModel::message,
                modifier = contentModifier,
            )
            Route.Setup -> SetupScreen(
                state = state,
                onSubmit = { input, name -> viewModel.setupAccount(input, name) },
                modifier = contentModifier,
            )
        }
    }
}
