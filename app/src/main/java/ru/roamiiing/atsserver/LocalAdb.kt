package ru.roamiiing.atsserver

import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.lifecycle.MutableLiveData
import com.tananaev.adblib.AdbBase64
import com.tananaev.adblib.AdbConnection
import com.tananaev.adblib.AdbCrypto
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// Только локальный adbd. Ни адрес, ни команда оболочки не приходят из HTTP.
internal object LocalAdb {
    enum class State { OFF, CONNECTING, READY, UNAVAILABLE }
    val state = MutableLiveData(State.OFF)
    val supported get() = Build.VERSION.SDK_INT < 33
    private val worker = Executors.newSingleThreadExecutor()
    private val watchdog = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var enabled = false
    @Volatile private var ready = false
    @Volatile private var connecting = false
    private var connection: AdbConnection? = null
    private var socket: Socket? = null
    private var crypto: AdbCrypto? = null

    internal fun keyCode(name: String): Int? = when (name) {
        "DPAD_UP" -> 19
        "DPAD_DOWN" -> 20
        "DPAD_LEFT" -> 21
        "DPAD_RIGHT" -> 22
        "DPAD_CENTER" -> 23
        "MENU" -> 82
        "HOME" -> 3
        "BACK" -> 4
        else -> null
    }

    private fun keys(context: Context): AdbCrypto {
        val privateFile = context.noBackupFilesDir.resolve("local-adb-key")
        val publicFile = context.noBackupFilesDir.resolve("local-adb-key.pub")
        val encoder = AdbBase64 { Base64.encodeToString(it, Base64.NO_WRAP) }
        return if (privateFile.exists() && publicFile.exists()) {
            AdbCrypto.loadAdbKeyPair(encoder, privateFile, publicFile)
        } else {
            AdbCrypto.generateAdbKeyPair(encoder).also { it.saveAdbKeyPair(privateFile, publicFile) }
        }
    }

    fun restore(context: Context) {
        if (!supported) return
        enabled = context.noBackupFilesDir.resolve("local-adb-enabled").exists()
        if (enabled) connect(context, false)
    }

    fun enable(context: Context) {
        if (!supported) return
        context.noBackupFilesDir.resolve("local-adb-enabled").createNewFile()
        enabled = true
        connect(context, true)
    }

    fun disable(context: Context) {
        context.noBackupFilesDir.resolve("local-adb-enabled").delete()
        enabled = false
        ready = false
        worker.execute { disconnect() }
        state.value = State.OFF
    }

    fun available() = supported && enabled && ready

    @Synchronized
    fun connect(context: Context, prompt: Boolean) {
        if (!supported || !enabled || connecting || ready) return
        val app = context.applicationContext
        connecting = true
        if (prompt) state.postValue(State.CONNECTING)
        worker.execute {
            try {
                disconnect()
                val pair = crypto ?: keys(app).also { crypto = it }
                val local = Socket()
                socket = local
                local.connect(InetSocketAddress("127.0.0.1", 5555), 1200)
                val adb = AdbConnection.create(local, pair)
                connection = adb
                // Только локальная кнопка на ТВ может вызвать диалог подтверждения.
                if (!adb.connect(if (prompt) 90L else 4L, TimeUnit.SECONDS, !prompt)) {
                    throw java.io.IOException("ADB timeout")
                }
                ready = enabled
                if (ready) state.postValue(State.READY)
            } catch (e: Exception) {
                Log.w("ATS-ADB", "Local ADB unavailable: ${e.javaClass.simpleName}")
                disconnect()
                if (enabled) state.postValue(State.UNAVAILABLE)
            } finally {
                connecting = false
            }
        }
    }

    // Клавиши идут последовательно. После возможной отправки не повторяем команду.
    fun send(name: String): Boolean {
        val code = keyCode(name) ?: invalid("invalid_key")
        if (!available()) return false
        val job = worker.submit<Boolean> {
            val adb = connection ?: return@submit false
            if (!available()) return@submit false
            val local = socket ?: return@submit false
            val timer = watchdog.schedule({ local.close() }, 3500, TimeUnit.MILLISECONDS)
            try {
                adb.open("shell:input dpad keyevent $code").use { stream ->
                    while (!stream.isClosed) {
                        try { stream.read() } catch (e: java.io.IOException) {
                            if (!stream.isClosed) throw e
                        }
                    }
                }
                if (local.isClosed) throw java.io.IOException("ADB timeout")
                true
            } catch (e: Exception) {
                disconnect()
                if (enabled) state.postValue(State.UNAVAILABLE)
                throw e
            } finally {
                timer.cancel(false)
            }
        }
        return try {
            job.get(4200, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            job.cancel(true)
            unavailable("adb_key_failed")
        }
    }

    private fun disconnect() {
        ready = false
        runCatching { socket?.close() }
        runCatching { connection?.close() }
        socket = null
        connection = null
    }
}
