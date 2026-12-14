package de.yodoki.xlauthenticator

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.yodoki.xlauthenticator.ui.AppRoot
import de.yodoki.xlauthenticator.ui.CrashReportDialog
import de.yodoki.xlauthenticator.ui.MainViewModel
import de.yodoki.xlauthenticator.ui.Route
import de.yodoki.xlauthenticator.ui.XlAuthTheme

// FragmentActivity because the system unlock prompt (BiometricPrompt) needs it.
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var promptShowing = false
    /** After the user cancels a prompt, only the "Unlock" button asks again (until the app was left). */
    private var autoPromptAllowed = true

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent, fresh = true)
        hideFromRecentsWhileLocked()
        setContent {
            XlAuthTheme {
                AppRoot(
                    viewModel = viewModel,
                    onCloseApp = { finishAndRemoveTask() },
                    onRequestUnlock = ::requestUnlock,
                    onConfirmLockChange = ::confirmLockChange,
                    onConfirmIdentity = ::confirmIdentity,
                )
                var crash by remember { mutableStateOf(CrashLog.read(this)) }
                crash?.let { report ->
                    CrashReportDialog(report) {
                        CrashLog.clear(this)
                        crash = null
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, fresh = false)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onReturn()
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
            viewModel.message(getString(R.string.lock_no_screen_lock_skip))
            return
        }
        promptShowing = true
        Unlock.prompt(
            this,
            title = getString(R.string.lock_prompt_title),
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

    /** With the app lock on, the recents screen shows no snapshot of the app (Android 13+). */
    private fun hideFromRecentsWhileLocked() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.state.map { it.settings.appLock }.distinctUntilChanged().collect { locked ->
                    setRecentsScreenshotEnabled(!locked)
                }
            }
        }
    }

    /**
     * Asks for fingerprint or device PIN before showing sensitive data such as the secret,
     * even when the app lock is off. Without a screen lock there is nothing to check against.
     */
    private fun confirmIdentity(onConfirmed: () -> Unit) {
        if (!Unlock.isAvailable(this)) {
            onConfirmed()
            return
        }
        promptShowing = true
        Unlock.prompt(
            this,
            title = getString(R.string.secret_dialog_title),
            subtitle = getString(R.string.lock_confirm_subtitle),
            onSuccess = {
                promptShowing = false
                onConfirmed()
            },
            onFailure = { error ->
                promptShowing = false
                error?.let(viewModel::message)
            },
        )
    }

    private fun confirmLockChange(enable: Boolean) {
        if (!Unlock.isAvailable(this)) {
            viewModel.message(getString(R.string.lock_no_screen_lock))
            return
        }
        promptShowing = true
        Unlock.prompt(
            this,
            title = getString(if (enable) R.string.lock_enable_title else R.string.lock_disable_title),
            subtitle = getString(R.string.lock_confirm_subtitle),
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
