package ru.roamiiing.atsserver

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.isVisible
import ru.roamiiing.atsserver.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    private var currentAddress: String? = null
    private val lan by lazy {
        LanMonitor(this) { address ->
            runOnUiThread {
                if (isDestroyed || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@runOnUiThread
                if (address != currentAddress) {
                    currentAddress = address
                    binding.tvAddress.text = address ?: getString(R.string.no_network)
                    binding.qrCode.setImageBitmap(address?.let { remoteQr(it, deviceId()) })
                    binding.qrCode.isVisible = address != null
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.adbRow.isVisible = LocalAdb.supported
        if (LocalAdb.supported) {
            LocalAdb.state.observe(this) { state ->
                binding.adbSettings.isEnabled = state != LocalAdb.State.CONNECTING
                binding.adbSettings.setText(if (state == LocalAdb.State.READY) R.string.adb_disconnect else R.string.adb_settings)
                binding.adbStatus.setText(when (state) {
                    LocalAdb.State.OFF -> R.string.adb_off
                    LocalAdb.State.CONNECTING -> R.string.adb_pending
                    LocalAdb.State.READY -> R.string.adb_ready
                    else -> R.string.adb_unavailable
                })
            }
            binding.adbSettings.setOnClickListener {
                if (LocalAdb.available()) LocalAdb.disable(this) else LocalAdb.enable(this)
            }
        }
        binding.backgroundSettings.setOnClickListener {
            openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri()))
        }
        RemoteService.state.observe(this) { service ->
            binding.remoteStatus.setText(if (service != null) R.string.remote_on else R.string.remote_off)
        }
        binding.remoteSettings.setOnClickListener { openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        binding.mediaSettings.setOnClickListener { openSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // На некоторых прошивках ТВ нет прямой ссылки на раздел.
        } catch (_: SecurityException) {
            // Доступен только ручной переход.
        }
        Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
        binding.backgroundSettings.isVisible = !legacy
        binding.backgroundStatus.setText(when {
            legacy -> R.string.background_legacy
            Settings.canDrawOverlays(this) -> R.string.background_allowed
            else -> R.string.background_setup
        })
        val media = MediaControls(this, getSystemService(AudioManager::class.java))
        binding.mediaStatus.setText(if (media.hasAccess()) R.string.media_on else R.string.media_off)
    }

    override fun onStart() {
        super.onStart()
        lan.start()
        val serviceIntent = Intent(this, MessageReceiverService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
        else startService(serviceIntent)
    }

    override fun onStop() {
        lan.stop()
        currentAddress = null
        binding.qrCode.isVisible = false
        binding.tvAddress.setText(R.string.no_network)
        super.onStop()
    }
}
