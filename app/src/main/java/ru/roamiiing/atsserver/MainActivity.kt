package ru.roamiiing.atsserver

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import ru.roamiiing.atsserver.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.backgroundSettings.setOnClickListener {
            val settings = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            try {
                startActivity(settings)
            } catch (_: ActivityNotFoundException) {
                binding.backgroundStatus.setText(R.string.background_unavailable)
            } catch (_: SecurityException) {
                binding.backgroundStatus.setText(R.string.background_unavailable)
            }
        }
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
    }

    override fun onStart() {
        super.onStart()
        val serviceIntent = Intent(this, MessageReceiverService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }
}
