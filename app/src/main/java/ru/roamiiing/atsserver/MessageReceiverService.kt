package ru.roamiiing.atsserver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import kotlinx.serialization.json.*
import java.io.IOException

class MessageReceiverService : Service() {
    private val tag = "ATSMessageReceiverService"
    private val channel = "ATSMessageServiceChannel"
    private var server: TvHttpServer? = null
    private var registration: NsdManager.RegistrationListener? = null

    private val handler = Handler(Looper.getMainLooper())
    private var stopped = false
    private var address: String? = null
    private val lan by lazy {
        LanMonitor(this) { current ->
            handler.post {
                if (!stopped && current != address) {
                    address = current
                    unregister()
                    reconcile()
                }
            }
        }
    }
    private val check = Runnable { reconcile() }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "Android TV Share", NotificationManager.IMPORTANCE_LOW)
            )
        }
        startForeground(101, NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Android TV Share")
            .setContentText("HTTP • 8888")
            .build())

        LocalAdb.restore(this)
        lan.start()
        reconcile()
    }

    // HTTP слушает на всех интерфейсах даже до получения IP. mDNS привязан к сети.
    private fun reconcile() {
        if (stopped) return
        handler.removeCallbacks(check)
        LocalAdb.connect(this, false)
        try {
            val id = deviceId()
            val info = TvInfo(id, "Android TV ${id.take(6)}", HTTP_PORT, 1)
            if (server?.isAlive != true) {
                unregister()
                server?.stop()
                val http = TvHttpServer(info, TvControls(this)::execute, ::launch)
                server = http
                http.start(5000)
                Log.i(tag, "HTTP listening on ${http.listeningPort}")
            }
            if (address != null && registration == null) advertise(info)
        } catch (e: IOException) {
            Log.e(tag, "HTTP unavailable, retrying", e)
        }
        handler.postDelayed(check, if (server?.isAlive == true) 30000L else 5000L)
    }

    private fun unregister() {
        val old = registration ?: return
        registration = null
        try {
            getSystemService(NsdManager::class.java).unregisterService(old)
        } catch (e: RuntimeException) {
            Log.w(tag, "Cannot remove previous mDNS registration", e)
        }
    }

    private fun advertise(info: TvInfo) {
        val service = NsdServiceInfo().apply {
            serviceName = info.name
            serviceType = "_atsserver._tcp."
            port = info.port
            setAttribute("id", info.id)
            setAttribute("apiVersion", info.apiVersion.toString())
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(service: NsdServiceInfo) {
                Log.i(tag, "mDNS registered: ${service.serviceName}")
            }

            override fun onRegistrationFailed(service: NsdServiceInfo, code: Int) {
                Log.e(tag, "mDNS registration failed: $code")
                handler.post {
                    if (!stopped && registration === this) {
                        registration = null
                        handler.removeCallbacks(check)
                        handler.postDelayed(check, 5000L)
                    }
                }
            }

            override fun onServiceUnregistered(service: NsdServiceInfo) {
                Log.i(tag, "mDNS unregistered")
            }

            override fun onUnregistrationFailed(service: NsdServiceInfo, code: Int) {
                Log.w(tag, "mDNS unregistration failed: $code")
            }
        }
        try {
            getSystemService(NsdManager::class.java)
                .registerService(service, NsdManager.PROTOCOL_DNS_SD, listener)
            registration = listener
        } catch (e: RuntimeException) {
            Log.e(tag, "mDNS unavailable", e)
        }
    }

    private fun launch(dto: IntentDto): Boolean {
        val intent = Intent(dto.action ?: Intent.ACTION_VIEW).apply {
            setDataAndType(dto.data?.toUri(), dto.type)
            for ((key, value) in dto.extras) {
                val item = value.jsonPrimitive
                when {
                    item.isString -> putExtra(key, item.content)
                    item.booleanOrNull != null -> putExtra(key, item.boolean)
                    item.intOrNull != null -> putExtra(key, item.int)
                    item.longOrNull != null -> putExtra(key, item.long)
                    item.doubleOrNull?.isFinite() == true -> putExtra(key, item.double)
                    else -> invalid("invalid_extra")
                }
            }
            dto.pkg?.takeIf { it.isNotBlank() }?.let { setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null)
        lan.stop()
        unregister()
        server?.stop()
        LocalAdb.stop()
        super.onDestroy()
    }
}
