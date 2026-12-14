package de.yodoki.xlauthenticator.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.yodoki.xlauthenticator.R
import de.yodoki.xlauthenticator.XlAuthApplication
import de.yodoki.xlauthenticator.core.AccountSetup
import de.yodoki.xlauthenticator.core.BackupFile
import de.yodoki.xlauthenticator.core.InputError
import de.yodoki.xlauthenticator.core.InputException
import de.yodoki.xlauthenticator.core.TransferCodec
import de.yodoki.xlauthenticator.core.TransferData
import de.yodoki.xlauthenticator.core.LauncherTarget
import de.yodoki.xlauthenticator.core.OtpAuthUri
import de.yodoki.xlauthenticator.core.SendOutcome
import de.yodoki.xlauthenticator.core.Totp
import de.yodoki.xlauthenticator.data.AppSettings
import de.yodoki.xlauthenticator.data.NetworkKind
import de.yodoki.xlauthenticator.data.SecretStore
import de.yodoki.xlauthenticator.widget.SendWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.withContext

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
    /** Set while retrying because no launcher is listening yet; tapping Send again cancels. */
    val waitingForLauncher: Boolean = false,
    val sendStatus: Map<String, TargetStatus> = emptyMap(),
    val probeStatus: Map<String, TargetStatus> = emptyMap(),
    /** App lock is on and the user has not unlocked in this session yet. */
    val locked: Boolean = false,
    /** Network the phone was on during the last send, for hints. */
    val networkAtSend: NetworkKind? = null,
    /** A backup file was picked and waits for its password. */
    val backupImport: BackupImportState? = null,
)

data class BackupImportState(val busy: Boolean = false, val error: String? = null)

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
    private val res get() = getApplication<Application>().resources
    private var unlocked = false
    /** A send requested before unlocking (auto-send or widget tap) that runs after unlock. */
    private var pendingSend: Boolean? = null
    /** Content of the picked backup file while the password dialog is open. */
    private var pendingBackup: String? = null
    /** Uptime when the app opened a file picker or scanner, 0 when none is open. */
    private var externalSince = 0L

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

    /**
     * Called before the app opens the file picker or QR scanner. Leaving the app for those does
     * not lock it, so the result does not land behind the lock screen.
     */
    fun beginExternal() {
        externalSince = SystemClock.elapsedRealtime()
    }

    fun endExternal() {
        externalSince = 0L
    }

    /** Called when the app comes back: lock if a picker or scanner was left open for too long. */
    fun onReturn() {
        if (externalSince != 0L && SystemClock.elapsedRealtime() - externalSince > EXTERNAL_MAX_MILLIS) {
            externalSince = 0L
            relock()
        }
    }

    /** Called when the app goes to the background: lock again if the lock is on. */
    fun relock() {
        if (externalSince != 0L) return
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
                        offset == null -> res.getString(R.string.clock_check_failed)
                        kotlin.math.abs(offset) < 1_000 -> res.getString(R.string.clock_ok)
                        else -> res.getString(R.string.clock_deviation, formatOffset(res, offset))
                    }
                )
            )
        }
    }

    fun send(auto: Boolean = false) {
        val generator = totp ?: return
        val targets = _state.value.settings.targets
        if (sendJob?.isActive == true && _state.value.waitingForLauncher) {
            sendJob?.cancel()
            return
        }
        if (targets.isEmpty() || sendJob?.isActive == true || _state.value.locked) return
        sendJob = viewModelScope.launch {
            _state.update { s ->
                s.copy(
                    sending = true,
                    sendStatus = targets.associate { it.id to TargetStatus.Working },
                    networkAtSend = otpService.networkKind(),
                )
            }
            val results = try {
                otpService.send(
                    generator,
                    targets,
                    onWaiting = { waiting -> _state.update { it.copy(waitingForFreshCode = waiting) } },
                    patienceMillis = LAUNCHER_PATIENCE_MILLIS,
                    onWaitingForLauncher = { waiting -> _state.update { it.copy(waitingForLauncher = waiting) } },
                )
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(sending = false, waitingForFreshCode = false, waitingForLauncher = false, sendStatus = emptyMap())
                }
                throw e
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
        if (TransferCodec.isQr(input)) {
            val data = try {
                TransferCodec.fromQr(input)
            } catch (e: IllegalArgumentException) {
                return e.inputMessage(res)
            }
            viewModelScope.launch { importTransfer(data) }
            return null
        }
        val parsed = try {
            OtpAuthUri.parse(input, fallbackName = name)
        } catch (e: IllegalArgumentException) {
            return e.inputMessage(res)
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
                _events.send(UiEvent.Message(res.getString(R.string.account_saved)))
            } catch (e: Exception) {
                _events.send(UiEvent.Message(res.getString(R.string.account_save_failed, e.message.orEmpty())))
            }
        }
        return null
    }

    /** Account, targets and behavior switches for the transfer QR code and the backup file. */
    fun transferData(): TransferData? {
        val s = _state.value
        val account = s.account ?: return null
        return TransferData(
            account = account,
            targets = s.settings.targets,
            autoSend = s.settings.autoSend,
            closeAfterSend = s.settings.closeAfterSend,
            checkClock = s.settings.checkClock,
        )
    }

    fun transferQr(): String? = transferData()?.let(TransferCodec::toQr)

    /** Replaces account and targets with imported data. @return whether it was saved. */
    private suspend fun importTransfer(data: TransferData): Boolean {
        return try {
            secretStore.save(data.account)
            settingsRepo.applyTransfer(data.targets, data.autoSend, data.closeAfterSend, data.checkClock)
            totp = Totp.fromBase32(data.account.secret)
            _state.update {
                it.copy(
                    account = data.account,
                    accountUnreadable = false,
                    sendStatus = emptyMap(),
                    probeStatus = emptyMap(),
                )
            }
            _route.value = Route.Home
            SendWidgetProvider.refresh(getApplication())
            _events.send(
                UiEvent.Message(res.getQuantityString(R.plurals.transfer_imported, data.targets.size, data.targets.size))
            )
            true
        } catch (e: Exception) {
            _events.send(UiEvent.Message(res.getString(R.string.account_save_failed, e.message.orEmpty())))
            false
        }
    }

    /** Encrypts account and targets with [password] and writes them to [uri]. */
    fun exportBackup(uri: Uri, password: CharArray) {
        val data = transferData() ?: return
        viewModelScope.launch {
            _events.send(UiEvent.Message(res.getString(R.string.backup_working)))
            val ok = try {
                withContext(Dispatchers.Default) {
                    val file = BackupFile.encrypt(TransferCodec.toJson(data), password)
                    withContext(Dispatchers.IO) {
                        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use {
                            it.write(file.toByteArray(Charsets.UTF_8))
                        }
                    }
                }
                true
            } catch (e: Exception) {
                false
            } finally {
                password.fill('\u0000')
            }
            _events.send(UiEvent.Message(res.getString(if (ok) R.string.backup_saved else R.string.backup_save_failed)))
        }
    }

    /** Reads a picked backup file; on success the password dialog opens. */
    fun openBackup(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)!!.use { input ->
                        // A backup is well under 64 KiB; refuse anything much larger.
                        val bytes = input.readNBytesCompat(MAX_BACKUP_BYTES + 1)
                        if (bytes.size > MAX_BACKUP_BYTES) null else String(bytes, Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            if (text == null || !BackupFile.looksLikeBackup(text)) {
                _events.send(UiEvent.Message(InputError.NotABackup.message(res)))
                return@launch
            }
            pendingBackup = text
            _state.update { it.copy(backupImport = BackupImportState()) }
        }
    }

    fun unlockBackup(password: CharArray) {
        val file = pendingBackup ?: return
        if (_state.value.backupImport?.busy == true) return
        _state.update { it.copy(backupImport = BackupImportState(busy = true)) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    Result.success(TransferCodec.fromJson(BackupFile.decrypt(file, password)))
                } catch (e: InputException) {
                    Result.failure(e)
                } finally {
                    password.fill('\u0000')
                }
            }
            result.fold(
                onSuccess = { data ->
                    if (importTransfer(data)) cancelBackupImport()
                    else _state.update { it.copy(backupImport = BackupImportState()) }
                },
                onFailure = { e ->
                    _state.update { it.copy(backupImport = BackupImportState(error = e.inputMessage(res))) }
                },
            )
        }
    }

    fun cancelBackupImport() {
        pendingBackup = null
        _state.update { it.copy(backupImport = null) }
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
            _events.send(UiEvent.Message(res.getString(if (value) R.string.lock_enabled else R.string.lock_disabled)))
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

        /** How long a send keeps trying while XIVLauncher opens its port after showing the OTP dialog. */
        const val LAUNCHER_PATIENCE_MILLIS = 20_000L
        const val EXTERNAL_MAX_MILLIS = 3 * 60 * 1000L
        const val MAX_BACKUP_BYTES = 256 * 1024
    }
}

/** Reads at most [limit] bytes (InputStream.readNBytes needs API 33). */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
