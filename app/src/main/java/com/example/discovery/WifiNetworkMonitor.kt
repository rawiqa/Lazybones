package com.example.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

class WifiNetworkMonitor(context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _isWifiAvailable = MutableStateFlow(checkCurrentNetwork())
    val isWifiAvailable: StateFlow<Boolean> = _isWifiAvailable.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isWifiAvailable.value = checkCurrentNetwork()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            _isWifiAvailable.value =
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                hasLocalIpv4Interface()
        }

        override fun onLost(network: Network) {
            _isWifiAvailable.value = checkCurrentNetwork()
        }
    }

    fun start() {
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        }
        _isWifiAvailable.value = checkCurrentNetwork()
    }

    fun stop() {
        runCatching { connectivityManager.unregisterNetworkCallback(callback) }
    }

    fun refresh() {
        _isWifiAvailable.value = checkCurrentNetwork()
    }

    private fun checkCurrentNetwork(): Boolean {
        val active = connectivityManager.activeNetwork
        val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
        val hasTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        return hasTransport || hasLocalIpv4Interface()
    }

    private fun hasLocalIpv4Interface(): Boolean {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return false
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                if (NetworkLogic.isNonLanInterfaceName(iface.name)) continue
                for (addr in iface.inetAddresses) {
                    // Без isSiteLocalAddress: роутеры с CGNAT выдают 100.64.x — это тоже локальная сеть.
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return true
                    }
                }
            }
            false
        }.getOrDefault(false)
    }
}
