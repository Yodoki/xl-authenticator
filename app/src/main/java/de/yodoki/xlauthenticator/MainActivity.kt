package de.yodoki.xlauthenticator

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import de.yodoki.xlauthenticator.ui.AppRoot
import de.yodoki.xlauthenticator.ui.MainViewModel
import de.yodoki.xlauthenticator.ui.Route
import de.yodoki.xlauthenticator.ui.XlAuthTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent, fresh = true)
        setContent {
            XlAuthTheme {
                AppRoot(viewModel, onCloseApp = { finishAndRemoveTask() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, fresh = false)
    }

    private fun handleIntent(intent: Intent?, fresh: Boolean) {
        val openSettings = intent?.action == ACTION_OPEN_SETTINGS
        if (openSettings) viewModel.navigate(Route.Settings)
        if (fresh) viewModel.onLaunch(allowAutoSend = !openSettings)
    }

    companion object {
        const val ACTION_OPEN_SETTINGS = "de.yodoki.xlauthenticator.action.OPEN_SETTINGS"
    }
}
