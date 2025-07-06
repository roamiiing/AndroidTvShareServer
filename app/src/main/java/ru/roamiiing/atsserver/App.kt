package ru.roamiiing.atsserver

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log

class App : Application() {
    private val TAG = "AtsApp"

    override fun onCreate() {
        super.onCreate()
        startNetworkMonitoring()
    }

    private fun startNetworkMonitoring() {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        connectivityManager.registerNetworkCallback(networkRequest, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Log.d(TAG, "WiFi network available")
            }

            override fun onLost(network: Network) {
                Log.d(TAG, "WiFi network lost")
            }
        })
    }
}