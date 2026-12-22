package ru.roamiiing.atsserver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.util.UUID

internal const val REMOTE_ORIGIN = "https://ats-remote-roamiiing.vercel.app"
internal const val HTTP_PORT = 8888

internal fun Context.deviceId(): String {
    val file = noBackupFilesDir.resolve("device-id")
    return if (file.exists()) file.readText() else UUID.randomUUID().toString().also { file.writeText(it) }
}

internal fun remoteQr(address: String, id: String): Bitmap {
    val matrix = QRCodeWriter().encode("$REMOTE_ORIGIN/#tv=$address&id=$id", BarcodeFormat.QR_CODE, 600, 600)
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) Color.BLACK else Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.RGB_565)
}

// Отслеживаем и сети без доступа в интернет, включая Ethernet на телевизорах.
internal class LanMonitor(context: Context, private val changed: (String?) -> Unit) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        val addresses = mutableMapOf<Network, String>()
        val observer = object : ConnectivityManager.NetworkCallback() {
            private fun update() {
                changed(addresses[manager.activeNetwork] ?: addresses.values.firstOrNull())
            }
            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                val ip = properties.linkAddresses.map { it.address }
                    .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
                if (ip == null) addresses.remove(network) else addresses[network] = "$ip:$HTTP_PORT"
                update()
            }
            override fun onLost(network: Network) {
                addresses.remove(network)
                update()
            }
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET).build()
        manager.registerNetworkCallback(request, observer)
        callback = observer
    }

    fun stop() {
        callback?.let { manager.unregisterNetworkCallback(it) }
        callback = null
    }
}
