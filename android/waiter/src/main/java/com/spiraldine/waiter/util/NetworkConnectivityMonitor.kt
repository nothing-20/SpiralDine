package com.spiraldine.waiter.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class NetworkStatus {
    ONLINE,
    OFFLINE
}

/**
 * Real-time Network Connectivity Monitor for Waiter handheld terminals.
 *
 * Emits reactive [NetworkStatus] states to drive:
 * 1. Persistent top app bar offline banners.
 * 2. Automatic repository re-sync upon network reconnection.
 * 3. Graceful fallback to local Room caches.
 */
open class NetworkConnectivityMonitor(
    private val context: Context? = null,
    initialStatus: NetworkStatus = NetworkStatus.ONLINE
) {
    companion object {
        private const val TAG = "NetworkMonitor"
    }

    private val _networkStatus = MutableStateFlow(initialStatus)
    val networkStatus: StateFlow<NetworkStatus> = _networkStatus.asStateFlow()

    val isOnline: Boolean
        get() = _networkStatus.value == NetworkStatus.ONLINE

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        if (context != null) {
            startMonitoring()
        }
    }

    private fun startMonitoring() {
        try {
            connectivityManager = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val cm = connectivityManager ?: return

            // Initial state evaluation
            val activeNet = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(activeNet)
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            _networkStatus.value = if (hasInternet) NetworkStatus.ONLINE else NetworkStatus.OFFLINE

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            networkCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    Log.i(TAG, "Network available. Transitioning to ONLINE.")
                    _networkStatus.value = NetworkStatus.ONLINE
                }

                override fun onLost(network: Network) {
                    Log.w(TAG, "Network lost. Transitioning to OFFLINE.")
                    _networkStatus.value = NetworkStatus.OFFLINE
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    if (isValidated && _networkStatus.value != NetworkStatus.ONLINE) {
                        _networkStatus.value = NetworkStatus.ONLINE
                    }
                }
            }

            cm.registerNetworkCallback(request, networkCallback!!)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register network callback: ${e.message}", e)
        }
    }

    open fun setStatusForTesting(status: NetworkStatus) {
        _networkStatus.value = status
    }

    open fun stopMonitoring() {
        try {
            networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
            networkCallback = null
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering network callback: ${e.message}")
        }
    }
}
