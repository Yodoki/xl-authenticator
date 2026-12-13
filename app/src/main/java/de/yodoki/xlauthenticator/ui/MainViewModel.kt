package de.yodoki.xlauthenticator.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.yodoki.xlauthenticator.XlAuthApplication
import de.yodoki.xlauthenticator.core.AccountSetup
import de.yodoki.xlauthenticator.core.LauncherTarget
import de.yodoki.xlauthenticator.core.OtpAuthUri
import de.yodoki.xlauthenticator.core.SendOutcome
import de.yodoki.xlauthenticator.core.Totp
import de.yodoki.xlauthenticator.data.AppSettings
import de.yodoki.xlauthenticator.data.SecretStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Per-target state shown on the home and targets screens. */
sealed interface TargetStatus {
    data object Idle : TargetStatus
    data object Working : TargetStatus
    data class Done(val outcome: SendOutcome, val atMillis: Long) : TargetStatus
}

data class UiState(
    val loading: Boolean = true,
    val account: AccountSetup? = null,
    /** The stored secret could not be decrypted (key lost), so the user has to set it up again. */
    val accountUnreadable: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val sending: Boolean = false,
    /** Set while waiting a moment for a fresh code because the current one is about to expire. */
    val waitingForFreshCode: Boolean = false,
    val sendStatus: Map<String, TargetStatus> = emptyMap(),
    val probeStatus: Map<String, TargetStatus> = emptyMap(),
)

enum class Route { Home, Targets, Settings, Setup }

sealed interface UiEvent {
    data object CloseApp : UiEvent
    data class Message(val text: String) : UiEvent
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as XlAuthApplication
    private val secretStore = container.secretStore
    private val settingsRepo = container.settingsRepository
    private val client = container.launcherClient

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    var totp: Totp? = null
        private set

    private val _route = MutableStateFlow(Route.Home)
    val route: StateFlow<Route> = _route.asStateFlow()

    fun navigate(route: Route) {
        _route.value = route
    }

    private var sendJob: Job? = null
    private var autoSendHandled = false

    init {
        viewModelScope.launch {
            val account = when (val r = secretStore.load()) {
                is SecretStore.LoadResult.Loaded -> r.account
                SecretStore.LoadResult.Unreadable -> {
                    _state.update { it.copy(accountUnreadable = true) }
                    null
                }
                SecretStore.LoadResult.Empty -> null
            }
            totp = account?.let { runCatching { Totp.fromBase32(it.secret) }.getOrNull() }
            _state.update { it.copy(account = account, settings = settingsRepo.settings.first(), loading = false) }
            settingsRepo.settings.collect { s -> _state.update { it.copy(settings = s) } }
        }
    }

    /** Called once per launch from the launcher icon (not from the settings shortcut). */
    fun onLaunch(allowAutoSend: Boolean) {
        if (autoSendHandled) return
        autoSendHandled = true
        viewModelScope.launch {
            // Wait until account and settings are loaded.
            while (_state.value.loading) delay(20)
            val s = _state.value
            if (allowAutoSend && s.settings.autoSend && totp != null && s.settings.targets.isNotEmpty()) {
                send(auto = true)
            }
        }
    }

    fun send(auto: Boolean = false) {
        val generator = totp ?: return
        val targets = _state.value.settings.targets
        if (targets.isEmpty() || sendJob?.isActive == true) return
        sendJob = viewModelScope.launch {
            _state.update { s ->
                s.copy(sending = true, sendStatus = targets.associate { it.id to TargetStatus.Working })
            }
            // A code that expires in the next moment may be rejected by the time XIVLauncher
            // submits it, and Square Enix does not accept the previous code. Wait for the next one.
            val window = generator.windowAt(System.currentTimeMillis())
            if (window.remainingMillis < MIN_REMAINING_MILLIS) {
                _state.update { it.copy(waitingForFreshCode = true) }
                delay(window.remainingMillis + 150)
                _state.update { it.copy(waitingForFreshCode = false) }
            }
            val code = generator.codeAt(System.currentTimeMillis())
            val results = client.sendOtpToAll(targets, code)
            val now = System.currentTimeMillis()
            _state.update { s ->
                s.copy(sending = false, sendStatus = results.mapValues { TargetStatus.Done(it.value, now) })
            }
            val delivered = results.values.any { it.isSuccess }
            if (auto && delivered && _state.value.settings.closeAfterSend) {
                delay(CLOSE_DELAY_MILLIS)
                _events.send(UiEvent.CloseApp)
            }
        }
    }

    fun probe(target: LauncherTarget) {
        viewModelScope.launch {
            _state.update { it.copy(probeStatus = it.probeStatus + (target.id to TargetStatus.Working)) }
            val outcome = client.probe(target)
            _state.update {
                it.copy(probeStatus = it.probeStatus + (target.id to TargetStatus.Done(outcome, System.currentTimeMillis())))
            }
        }
    }

    /** @return an error message, or null on success. */
    fun setupAccount(input: String, name: String = ""): String? {
        val parsed = try {
            OtpAuthUri.parse(input, fallbackName = name)
        } catch (e: IllegalArgumentException) {
            return e.message ?: "Ungültige Eingabe"
        }
        val account = if (name.isNotBlank()) parsed.copy(accountName = name.trim()) else parsed
        val generator = Totp.fromBase32(account.secret)
        viewModelScope.launch {
            try {
                secretStore.save(account)
                totp = generator
                _state.update { it.copy(account = account, accountUnreadable = false, sendStatus = emptyMap()) }
                _route.value = Route.Home
                _events.send(UiEvent.Message("Konto gespeichert"))
            } catch (e: Exception) {
                _events.send(UiEvent.Message("Speichern fehlgeschlagen: ${e.message}"))
            }
        }
        return null
    }

    fun deleteAccount() {
        viewModelScope.launch {
            secretStore.clear()
            totp = null
            _state.update { it.copy(account = null, accountUnreadable = false, sendStatus = emptyMap()) }
        }
    }

    fun saveTarget(target: LauncherTarget) {
        viewModelScope.launch {
            settingsRepo.upsertTarget(target)
            _state.update { it.copy(probeStatus = it.probeStatus - target.id, sendStatus = it.sendStatus - target.id) }
        }
    }

    fun deleteTarget(id: String) {
        viewModelScope.launch { settingsRepo.deleteTarget(id) }
    }

    fun setAutoSend(value: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoSend(value) }
    }

    fun setCloseAfterSend(value: Boolean) {
        viewModelScope.launch { settingsRepo.setCloseAfterSend(value) }
    }

    fun message(text: String) {
        viewModelScope.launch { _events.send(UiEvent.Message(text)) }
    }

    private companion object {
        const val MIN_REMAINING_MILLIS = 2_000L
        const val CLOSE_DELAY_MILLIS = 1_200L
    }
}
