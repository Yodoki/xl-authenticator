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
import de.yodoki.xlauthenticator.data.NetworkKind
import de.yodoki.xlauthenticator.data.SecretStore
import de.yodoki.xlauthenticator.widget.SendWidgetProvider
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
fun formatOffset(offsetMillis: Long): String {
    val seconds = kotlin.math.abs(offsetMillis) / 1000.0
    val direction = if (offsetMillis > 0) "nach" else "vor"
    return "Handy-Uhr geht %.0f s %s".format(java.util.Locale.GERMANY, seconds, direction)
}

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
    /** App lock is on and the user has not unlocked in this session yet. */
    val locked: Boolean = false,
    /** Network the phone was on during the last send, for hints. */
    val networkAtSend: NetworkKind? = null,
)

enum class Route { Home, Targets, Settings, Setup }

sealed interface UiEvent {
    data object CloseApp : UiEvent
    data class Message(val text: String) : UiEvent
    /** Ask the activity to show the biometric/device-credential prompt. */
    data object RequestUnlock : UiEvent
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as XlAuthApplication
    private val secretStore = container.secretStore
    private val settingsRepo = container.settingsRepository
    private val client = container.launcherClient
    private val otpService = container.otpService
    private var unlocked = false
    /** A send requested before unlocking (auto-send or widget tap) that runs after unlock. */
    private var pendingSend: Boolean? = null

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
            val initial = settingsRepo.settings.first()
            _state.update {
                it.copy(account = account, settings = initial, loading = false, locked = initial.appLock && account != null)
            }
            launch { otpService.refreshClockOffset() }
            settingsRepo.settings.collect { s ->
                _state.update { it.copy(settings = s, locked = s.appLock && it.account != null && !unlocked) }
            }
        }
    }

    /**
     * Called once per launch. [explicitSend] is a widget tap with the lock on: send even if
     * auto-send is off. With the lock on, the send waits until the user has unlocked.
     */
    fun onLaunch(allowAutoSend: Boolean, explicitSend: Boolean = false) {
        if (autoSendHandled) return
        autoSendHandled = true
        viewModelScope.launch {
            while (_state.value.loading) delay(20)
            val s = _state.value
            val wanted = explicitSend || (allowAutoSend && s.settings.autoSend)
            if (!wanted || totp == null || s.settings.targets.isEmpty()) return@launch
            if (s.locked) {
                pendingSend = !explicitSend
                _events.send(UiEvent.RequestUnlock)
            } else {
                send(auto = !explicitSend)
            }
        }
    }

    fun onUnlocked() {
        unlocked = true
        _state.update { it.copy(locked = false) }
        pendingSend?.let { auto ->
            pendingSend = null
            send(auto = auto)
        }
    }

    /** Called when the app goes to the background: lock again if the lock is on. */
    fun relock() {
        if (!_state.value.settings.appLock || _state.value.account == null) return
        unlocked = false
        _state.update { it.copy(locked = true) }
    }

    /** Clock used for display and sending, corrected if the phone clock is off. */
    fun now(): Long = otpService.correctedClock(_state.value.settings)()

    fun recheckClock() {
        viewModelScope.launch {
            val offset = otpService.refreshClockOffset(force = true)
            _events.send(
                UiEvent.Message(
                    when {
                        offset == null -> "Zeitabgleich fehlgeschlagen. Keine Internetverbindung?"
                        kotlin.math.abs(offset) < 1_000 -> "Uhrzeit stimmt"
                        else -> "Abweichung: ${formatOffset(offset)}"
                    }
                )
            )
        }
    }

    fun send(auto: Boolean = false) {
        val generator = totp ?: return
        val targets = _state.value.settings.targets
        if (targets.isEmpty() || sendJob?.isActive == true || _state.value.locked) return
        sendJob = viewModelScope.launch {
            _state.update { s ->
                s.copy(
                    sending = true,
                    sendStatus = targets.associate { it.id to TargetStatus.Working },
                    networkAtSend = otpService.networkKind(),
                )
            }
            val results = otpService.send(generator, targets) { waiting ->
                _state.update { it.copy(waitingForFreshCode = waiting) }
            }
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
                SendWidgetProvider.refresh(getApplication())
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
            SendWidgetProvider.refresh(getApplication())
            _state.update { it.copy(probeStatus = it.probeStatus - target.id, sendStatus = it.sendStatus - target.id) }
        }
    }

    fun deleteTarget(id: String) {
        viewModelScope.launch {
            settingsRepo.deleteTarget(id)
            SendWidgetProvider.refresh(getApplication())
        }
    }

    fun moveTarget(id: String, delta: Int) {
        viewModelScope.launch { settingsRepo.moveTarget(id, delta) }
    }

    /** Enabling or disabling the lock is confirmed by the activity's unlock prompt first. */
    fun setAppLock(value: Boolean) {
        viewModelScope.launch {
            unlocked = true
            settingsRepo.setAppLock(value)
            SendWidgetProvider.refresh(getApplication())
            _events.send(UiEvent.Message(if (value) "App-Sperre aktiviert" else "App-Sperre deaktiviert"))
        }
    }

    fun setCheckClock(value: Boolean) {
        viewModelScope.launch {
            settingsRepo.setCheckClock(value)
            if (value) otpService.refreshClockOffset(force = true)
        }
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
        const val CLOSE_DELAY_MILLIS = 1_200L
    }
}
