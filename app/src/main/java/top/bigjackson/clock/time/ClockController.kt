package top.bigjackson.clock.time

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds

sealed interface SyncStatus {
    data object Offline : SyncStatus
    data object Syncing : SyncStatus
    data class Synced(
        val offsetMillis: Long,
        val roundTripMillis: Long,
        val serverHost: String,
        val syncedAtSystemMillis: Long
    ) : SyncStatus

    data class Failed(val reason: String) : SyncStatus
}

data class ClockUiState(
    val timeText: String = "00:00:00",
    val amPmText: String = "",
    val dateText: String = "",
    val isNetworkConnected: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.Offline,
    val use24Hour: Boolean = true,
    val showControls: Boolean = false,
    val showAboutDialog: Boolean = false
)

class ClockController(
    private val scope: CoroutineScope,
    private val timeSource: TimeSource,
    private val networkTimeClient: NetworkTimeClient,
    private val timeZoneProvider: () -> TimeZone = { TimeZone.getDefault() },
    private val localeProvider: () -> Locale = { Locale.getDefault() }
) {
    private val _uiState = MutableStateFlow(ClockUiState())
    val uiState: StateFlow<ClockUiState> = _uiState.asStateFlow()

    @Volatile
    private var syncAnchor: SyncAnchor? = null
    private var tickerJob: Job? = null
    private var syncJob: Job? = null
    private var periodicSyncJob: Job? = null
    private var lastSyncAttemptElapsedMs: Long = Long.MIN_VALUE

    fun start() {
        updateDisplayedTime()

        if (tickerJob?.isActive != true) {
            tickerJob = scope.launch {
                while (isActive) {
                    val currentMillis = currentEffectiveMillis()
                    renderMillis(currentMillis)
                    val delayMs = ClockTimeCalculator.millisUntilNextSecond(currentMillis)
                    delay(delayMs.milliseconds)
                }
            }
        }

        if (periodicSyncJob?.isActive != true) {
            periodicSyncJob = scope.launch {
                while (isActive) {
                    delay(PERIODIC_SYNC_INTERVAL_MS.milliseconds)
                    if (_uiState.value.isNetworkConnected) {
                        triggerNetworkSync(force = true)
                    }
                }
            }
        }
    }

    fun onNetworkConnectivityChanged(isConnected: Boolean) {
        val wasConnected = _uiState.value.isNetworkConnected
        _uiState.update { it.copy(isNetworkConnected = isConnected) }

        if (isConnected) {
            val shouldSync = !wasConnected ||
                syncAnchor == null ||
                _uiState.value.syncStatus is SyncStatus.Failed ||
                (timeSource.elapsedRealtimeMillis() - lastSyncAttemptElapsedMs) >= MIN_RESYNC_GAP_MS
            if (shouldSync) {
                triggerNetworkSync(force = false)
            }
        } else {
            syncJob?.cancel()
            syncAnchor = null
            _uiState.update { it.copy(syncStatus = SyncStatus.Offline) }
            updateDisplayedTime()
        }
    }

    fun onSystemTimeChanged() {
        syncAnchor = null
        updateDisplayedTime()
        if (_uiState.value.isNetworkConnected) {
            triggerNetworkSync(force = true)
        }
    }

    fun onManualSyncRequested() {
        if (!_uiState.value.isNetworkConnected) {
            _uiState.update { it.copy(syncStatus = SyncStatus.Offline) }
            return
        }
        triggerNetworkSync(force = true)
    }

    fun toggle24Hour() {
        _uiState.update { it.copy(use24Hour = !it.use24Hour) }
        updateDisplayedTime()
    }

    fun toggleControls() {
        _uiState.update { it.copy(showControls = !it.showControls) }
    }

    fun hideControls() {
        _uiState.update { it.copy(showControls = false) }
    }

    fun openAboutDialog() {
        _uiState.update { it.copy(showAboutDialog = true, showControls = false) }
    }

    fun closeAboutDialog() {
        _uiState.update { it.copy(showAboutDialog = false) }
    }

    internal fun triggerNetworkSync(force: Boolean) {
        val nowElapsed = timeSource.elapsedRealtimeMillis()
        if (!force && syncJob?.isActive == true) return
        if (!force && lastSyncAttemptElapsedMs != Long.MIN_VALUE &&
            (nowElapsed - lastSyncAttemptElapsedMs) < MIN_RETRY_COOLDOWN_MS &&
            syncAnchor != null
        ) {
            return
        }

        syncJob?.cancel()
        lastSyncAttemptElapsedMs = nowElapsed
        _uiState.update { it.copy(syncStatus = SyncStatus.Syncing) }

        syncJob = scope.launch {
            val result = networkTimeClient.fetchNetworkTime()
            result.fold(
                onSuccess = { networkResult ->
                    syncAnchor = SyncAnchor(
                        networkTimeMillis = networkResult.networkTimeMillis,
                        elapsedRealtimeMillis = networkResult.elapsedRealtimeMillis,
                        offsetFromSystemMillis = networkResult.clockOffsetMillis,
                        roundTripDelayMillis = networkResult.roundTripDelayMillis,
                        serverHost = networkResult.serverHost
                    )
                    _uiState.update {
                        it.copy(
                            syncStatus = SyncStatus.Synced(
                                offsetMillis = networkResult.clockOffsetMillis,
                                roundTripMillis = networkResult.roundTripDelayMillis,
                                serverHost = networkResult.serverHost,
                                syncedAtSystemMillis = timeSource.currentTimeMillis()
                            )
                        )
                    }
                    updateDisplayedTime()
                },
                onFailure = { error ->
                    syncAnchor = null
                    _uiState.update {
                        it.copy(
                            syncStatus = SyncStatus.Failed(
                                reason = error.message ?: "Sync failed"
                            )
                        )
                    }
                    updateDisplayedTime()
                }
            )
        }
    }

    private fun currentEffectiveMillis(): Long {
        val anchor = syncAnchor
        return anchor?.currentTimeMillis(timeSource.elapsedRealtimeMillis())
            ?: timeSource.currentTimeMillis()
    }

    private fun updateDisplayedTime() {
        renderMillis(currentEffectiveMillis())
    }

    private fun renderMillis(epochMillis: Long) {
        val display = ClockTimeCalculator.computeDisplayTime(
            epochMillis = epochMillis,
            timeZone = timeZoneProvider(),
            locale = localeProvider(),
            use24Hour = _uiState.value.use24Hour
        )
        _uiState.update { current ->
            if (current.timeText == display.timeText &&
                current.amPmText == display.amPmText &&
                current.dateText == display.dateText
            ) {
                current
            } else {
                current.copy(
                    timeText = display.timeText,
                    amPmText = display.amPmText,
                    dateText = display.dateText
                )
            }
        }
    }

    companion object {
        private const val PERIODIC_SYNC_INTERVAL_MS = 15L * 60L * 1000L
        private const val MIN_RESYNC_GAP_MS = 60L * 1000L
        private const val MIN_RETRY_COOLDOWN_MS = 10L * 1000L
    }
}
