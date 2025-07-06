package ru.roamiiing.atsserver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import androidx.core.net.toUri

class MessageReceiverService : Service() {

    private val TAG = "ATSMessageReceiverService"
    private val CHANNEL_ID = "ATSMessageServiceChannel"
    private val NOTIFICATION_ID = 101
    private val PORT = 8888

    private var isRunning = false
    private lateinit var serverSocket: ServerSocket
    private lateinit var executor: ExecutorService
    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): MessageReceiverService = this@MessageReceiverService
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundService()
        startMessageReceiver()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Message Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    private fun startForegroundService() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Local Messenger")
            .setContentText("Listening for messages...")
//            .setSmallIcon(R.drawable.ic_notification)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun startMessageReceiver() {
        isRunning = true
        executor = Executors.newSingleThreadExecutor()

        executor.execute {
            try {
                serverSocket = ServerSocket(PORT)
                Log.d(TAG, "Server started on port $PORT")

                while (isRunning) {
                    val clientSocket = serverSocket.accept()
                    Log.d(TAG, "Connection received from: ${clientSocket.inetAddress.hostAddress}")

                    BufferedReader(InputStreamReader(clientSocket.inputStream)).use { reader ->
                        val message = reader.readLine()
                        Log.d(TAG, "Message received: $message")

                        runIntent(message)
                    }
                    clientSocket.close()
                }
            } catch (e: IOException) {
                if (isRunning) {
                    Log.e(TAG, "Server error: ${e.message}")
                }
            } finally {
                serverSocket.close()
            }
        }
    }


    override fun onBind(intent: Intent?): IBinder {
        return binder
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Restart the service if it gets killed
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        executor.shutdownNow()
        try {
            serverSocket.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing socket: ${e.message}")
        }
        Log.d(TAG, "Service destroyed")
    }

    private fun runIntent(message: String) {
        // deserialize json
        try {
            val intentData = Json.decodeFromString<IntentDto>(message)
            val intent = Intent().apply {
                action = intentData.action ?: Intent.ACTION_VIEW
                data = intentData.data?.toUri()
                if (!intentData.pkg.isNullOrEmpty()) setPackage(intentData.pkg)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error processing message: ${e.message}")
        }
    }
}