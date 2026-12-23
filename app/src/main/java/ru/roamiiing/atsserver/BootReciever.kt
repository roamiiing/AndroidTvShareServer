package ru.roamiiing.atsserver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON" -> {
                Log.i("ATS-Boot", "Starting TV server: ${intent.action}")
                ContextCompat.startForegroundService(context, Intent(context, MessageReceiverService::class.java))
            }
        }
    }
}
