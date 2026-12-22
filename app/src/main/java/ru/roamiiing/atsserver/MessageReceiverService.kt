package ru.roamiiing.atsserver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.util.UUID

class MessageReceiverService : Service() {
    private val tag = "ATSMessageReceiverService"
    private val channel = "ATSMessageServiceChannel"
    private var server: TvHttpServer? = null
    private var registration: NsdManager.RegistrationListener? = null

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

        try {
            // Не переносим идентификатор на другой телевизор при восстановлении из резервной копии.
            val file = File(noBackupFilesDir, "device-id")
            val id = if (file.exists()) file.readText() else UUID.randomUUID().toString().also {
                file.writeText(it)
            }
            val info = TvInfo(id, "Android TV ${id.take(6)}", 8888, 1)
            val http = TvHttpServer(info, TvControls(this)::execute, ::launch)
            server = http
            http.start(5000)
            Log.i(tag, "HTTP listening on ${http.listeningPort}")
            advertise(info)
        } catch (e: IOException) {
            Log.e(tag, "HTTP startup failed", e)
            stopSelf()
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
        registration?.let {
            try {
                getSystemService(NsdManager::class.java).unregisterService(it)
            } catch (e: IllegalArgumentException) {
                Log.w(tag, "mDNS registration already gone", e)
            }
        }
        server?.stop()
        super.onDestroy()
    }
}
