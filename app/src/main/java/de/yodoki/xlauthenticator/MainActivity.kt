package de.yodoki.xlauthenticator

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import de.yodoki.xlauthenticator.ui.AppRoot
import de.yodoki.xlauthenticator.ui.MainViewModel
import de.yodoki.xlauthenticator.ui.Route
import de.yodoki.xlauthenticator.ui.XlAuthTheme

// FragmentActivity because the system unlock prompt (BiometricPrompt) needs it.
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var promptShowing = false
    /** After the user cancels a prompt, only the "Entsperren" button asks again (until the app was left). */
    private var autoPromptAllowed = true

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent, fresh = true)
        setContent {
            XlAuthTheme {
                AppRoot(
                    viewModel = viewModel,
                    onCloseApp = { finishAndRemoveTask() },
                    onRequestUnlock = ::requestUnlock,
                    onConfirmLockChange = ::confirmLockChange,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, fresh = false)
    }

    override fun onStop() {
        super.onStop()
        // Lock again when the app leaves the screen, but not for a rotation.
        if (!isChangingConfigurations && !promptShowing) {
            viewModel.relock()
            autoPromptAllowed = true
        }
    }

    private fun handleIntent(intent: Intent?, fresh: Boolean) {
        val action = intent?.action
        if (action == ACTION_OPEN_SETTINGS) viewModel.navigate(Route.Settings)
        if (fresh) {
            viewModel.onLaunch(allowAutoSend = action != ACTION_OPEN_SETTINGS, explicitSend = action == ACTION_SEND)
        } else if (action == ACTION_SEND) {
            viewModel.send()
        }
    }

    private fun requestUnlock(manual: Boolean) {
        if (promptShowing || (!manual && !autoPromptAllowed)) return
        if (!Unlock.isAvailable(this)) {
            // The screen lock was removed after enabling the app lock: nothing to check against.
            viewModel.onUnlocked()
            viewModel.message("Keine Displaysperre eingerichtet, App-Sperre wird übersprungen")
            return
        }
        promptShowing = true
        Unlock.prompt(
            this,
            title = "XL Authenticator entsperren",
            subtitle = null,
            onSuccess = {
                promptShowing = false
                viewModel.onUnlocked()
            },
            onFailure = { error ->
                promptShowing = false
                autoPromptAllowed = false
                error?.let(viewModel::message)
            },
        )
    }

    private fun confirmLockChange(enable: Boolean) {
        if (!Unlock.isAvailable(this)) {
            viewModel.message("Richte zuerst eine Displaysperre (Fingerabdruck oder PIN) in den Android-Einstellungen ein")
            return
        }
        promptShowing = true
        Unlock.prompt(
            this,
            title = if (enable) "App-Sperre aktivieren" else "App-Sperre deaktivieren",
            subtitle = "Bestätige mit Fingerabdruck oder Geräte-PIN",
            onSuccess = {
                promptShowing = false
                viewModel.setAppLock(enable)
            },
            onFailure = { error ->
                promptShowing = false
                error?.let(viewModel::message)
            },
        )
    }

    companion object {
        const val ACTION_OPEN_SETTINGS = "de.yodoki.xlauthenticator.action.OPEN_SETTINGS"
        const val ACTION_SEND = "de.yodoki.xlauthenticator.action.SEND"
    }
}
