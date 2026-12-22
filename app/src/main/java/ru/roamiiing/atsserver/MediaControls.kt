package ru.roamiiing.atsserver

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import kotlinx.serialization.json.*

// Android разрешает доступ к медиасессиям включённому слушателю. Уведомления не обрабатываем.
class MediaAccessService : NotificationListenerService()

internal class MediaControls(context: Context, private val audio: AudioManager) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaAccessService::class.java)

    fun hasAccess() = try {
        sessions.getActiveSessions(listener)
        true
    } catch (_: SecurityException) {
        false
    }

    private fun active(): MediaController? {
        val controllers = try {
            sessions.getActiveSessions(listener)
        } catch (_: SecurityException) {
            denied("notification_access_required")
        }
        return controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
    }

    fun execute(path: String, params: JsonObject): JsonObject? {
        when (path) {
            "/media" -> return describe(active())
            "/media/seek" -> {
                val position = params.number("positionMs")
                val player = active() ?: unavailable("no_media_session")
                if (!canSeek(player.playbackState)) unavailable("seek_unsupported")
                val duration = player.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
                if (position < 0 || (duration > 0 && position > duration)) invalid("position_out_of_range")
                player.transportControls.seekTo(position)
            }
            else -> {
                val key = when (path) {
                    "/media/play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                    "/media/pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    "/media/toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    "/media/next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    "/media/previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    "/media/stop" -> KeyEvent.KEYCODE_MEDIA_STOP
                    else -> invalid("unknown_command")
                }
                val time = SystemClock.uptimeMillis()
                audio.dispatchMediaKeyEvent(KeyEvent(time, time, KeyEvent.ACTION_DOWN, key, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(time, time, KeyEvent.ACTION_UP, key, 0))
            }
        }
        return null
    }

    private fun canSeek(state: PlaybackState?) =
        ((state?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO) != 0L

    private fun describe(player: MediaController?) = buildJsonObject {
        put("active", player != null)
        if (player == null) return@buildJsonObject
        val state = player.playbackState
        val metadata = player.metadata
        put("package", player.packageName)
        put("title", metadata?.description?.title?.toString())
        put("artist", metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST))
        put("durationMs", metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION))
        put("playing", state?.state == PlaybackState.STATE_PLAYING)
        put("canSeek", canSeek(state))
        var position = state?.position ?: -1
        if (state != null && state.state == PlaybackState.STATE_PLAYING && position >= 0 && state.lastPositionUpdateTime > 0) {
            position += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        }
        put("positionMs", position.takeIf { it >= 0 })
    }
}
