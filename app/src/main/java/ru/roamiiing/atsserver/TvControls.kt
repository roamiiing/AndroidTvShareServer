package ru.roamiiing.atsserver

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import kotlinx.serialization.json.*

internal fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)
    ?.takeIf { it.isString }?.content ?: invalid("invalid_$key")

internal fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)
    ?.takeUnless { it.isString }?.longOrNull ?: invalid("invalid_$key")

internal class TvControls(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val stream = AudioManager.STREAM_MUSIC
    private val media = MediaControls(context, audio)
    private val pm = context.packageManager

    fun execute(path: String, params: JsonObject): JsonElement? = when {
        path == "/capabilities" -> buildJsonObject {
            put("volume", !audio.isVolumeFixed)
            put("mute", !audio.isVolumeFixed)
            put("apps", true)
            put("intents", true)
            put("mediaKeys", true)
            put("mediaSessions", media.hasAccess())
            put("remoteKeys", RemoteService.connected != null || LocalAdb.available())
            put("adbKeys", LocalAdb.available())
            put("keyHold", LocalAdb.available())
            put("textInput", RemoteService.connected != null)
            put("backgroundLaunch", Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(context))
        }
        path == "/apps" -> apps()
        path == "/apps/launch" -> {
            val pkg = params.string("package")
            if (pkg.isBlank()) invalid("invalid_package")
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
                ?: pm.getLaunchIntentForPackage(pkg) ?: unavailable("app_not_found")
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            null
        }
        path.startsWith("/volume") -> volume(path, params)
        path.startsWith("/media") -> media.execute(path, params)
        else -> {
            val remote = RemoteService.connected
            when (path) {
                "/remote/key" -> {
                    val key = KeyCommand.parse(params)
                    if (!LocalAdb.send(key)) {
                        LocalAdb.connect(context, false)
                        if (key.action != KeySession.TAP) unavailable("hold_unavailable")
                        (remote ?: denied("accessibility_required")).key(key.key)
                    }
                }
                "/remote/text" -> (remote ?: denied("accessibility_required")).text(params.string("text"))
                else -> invalid("unknown_command")
            }
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun apps(): JsonArray {
        val entries = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .filter { it.activityInfo.exported && it.activityInfo.enabled }
            .distinctBy { it.activityInfo.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .sortedBy { it.second.lowercase() }
        return buildJsonArray {
            for ((pkg, label) in entries) addJsonObject {
                put("package", pkg)
                put("name", label)
            }
        }
    }

    @Synchronized
    private fun volume(path: String, params: JsonObject): JsonObject {
        val min = if (Build.VERSION.SDK_INT >= 28) audio.getStreamMinVolume(stream) else 0
        val max = audio.getStreamMaxVolume(stream)
        if (path != "/volume") {
            if (audio.isVolumeFixed) unavailable("fixed_volume")
            if (path == "/volume/set") {
                val level = params.number("level")
                if (level !in min.toLong()..max.toLong()) invalid("level_out_of_range")
                audio.setStreamVolume(stream, level.toInt(), AudioManager.FLAG_SHOW_UI)
            } else {
                val direction = when (path) {
                    "/volume/up" -> AudioManager.ADJUST_RAISE
                    "/volume/down" -> AudioManager.ADJUST_LOWER
                    "/volume/mute" -> AudioManager.ADJUST_MUTE
                    "/volume/unmute" -> AudioManager.ADJUST_UNMUTE
                    "/volume/toggle" -> AudioManager.ADJUST_TOGGLE_MUTE
                    else -> invalid("unknown_command")
                }
                audio.adjustStreamVolume(stream, direction, AudioManager.FLAG_SHOW_UI)
            }
        }
        return buildJsonObject {
            put("current", audio.getStreamVolume(stream))
            put("min", min)
            put("max", max)
            put("muted", audio.isStreamMute(stream))
            put("fixed", audio.isVolumeFixed)
        }
    }
}
