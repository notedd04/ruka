package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkStatus(
    val isOnline: Boolean = true,
    val transportLabel: String = "Online"
)

class NetworkConnectivityMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        runCatching { appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager }
            .getOrNull()

    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _status.value = readCurrentStatus()
        }

        override fun onLost(network: Network) {
            _status.value = readCurrentStatus()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _status.value = evaluateCapabilities(networkCapabilities)
        }
    }

    init {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                connectivityManager?.registerDefaultNetworkCallback(callback)
            }
        }
    }

    fun refresh(): NetworkStatus {
        val current = readCurrentStatus()
        _status.value = current
        return current
    }

    private fun readCurrentStatus(): NetworkStatus {
        val cm = connectivityManager ?: return NetworkStatus(isOnline = true, transportLabel = "Connected")
        return runCatching {
            val active = cm.activeNetwork ?: return NetworkStatus(isOnline = false, transportLabel = "Offline")
            val caps = cm.getNetworkCapabilities(active)
                ?: return NetworkStatus(isOnline = false, transportLabel = "Offline")
            evaluateCapabilities(caps)
        }.getOrElse {
            NetworkStatus(isOnline = true, transportLabel = "Connected")
        }
    }

    private fun evaluateCapabilities(caps: NetworkCapabilities): NetworkStatus {
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val notSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        } else {
            true
        }
        val online = hasInternet && notSuspended
        val transport = when {
            !online -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Online"
        }
        return NetworkStatus(isOnline = online, transportLabel = transport)
    }
}
