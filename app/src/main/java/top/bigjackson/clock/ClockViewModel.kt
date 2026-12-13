package top.bigjackson.clock

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import top.bigjackson.clock.time.ClockController
import top.bigjackson.clock.time.ClockUiState
import top.bigjackson.clock.time.SntpClient
import top.bigjackson.clock.time.TimeSource

class ClockViewModel(application: Application) : AndroidViewModel(application) {

    private val timeSource = object : TimeSource {
        override fun currentTimeMillis(): Long = System.currentTimeMillis()
        override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
    }

    private val controller = ClockController(
        scope = viewModelScope,
        timeSource = timeSource,
        networkTimeClient = SntpClient(timeSource = timeSource)
    )

    val uiState: StateFlow<ClockUiState> = controller.uiState

    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            controller.onNetworkConnectivityChanged(isNetworkOnline())
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            controller.onNetworkConnectivityChanged(isNetworkOnline())
        }

        override fun onLost(network: Network) {
            controller.onNetworkConnectivityChanged(isNetworkOnline())
        }
    }

    private val timeChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED -> {
                    controller.onSystemTimeChanged()
                }
            }
        }
    }

    init {
        controller.start()
        controller.onNetworkConnectivityChanged(isNetworkOnline())
        registerNetworkObserver()
        registerTimeReceiver()
    }

    fun onResume() {
        val online = isNetworkOnline()
        controller.onNetworkConnectivityChanged(online)
    }

    fun requestManualSync() {
        controller.onManualSyncRequested()
    }

    fun toggle24Hour() {
        controller.toggle24Hour()
    }

    fun toggleControls() {
        controller.toggleControls()
    }

    fun hideControls() {
        controller.hideControls()
    }

    fun openAboutDialog() {
        controller.openAboutDialog()
    }

    fun closeAboutDialog() {
        controller.closeAboutDialog()
    }

    private fun registerNetworkObserver() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } else {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
        }
    }

    private fun registerTimeReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            getApplication(),
            timeChangeReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun isNetworkOnline(): Boolean {
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        runCatching { getApplication<Application>().unregisterReceiver(timeChangeReceiver) }
    }
}
