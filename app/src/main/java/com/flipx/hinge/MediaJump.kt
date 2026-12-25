package com.flipx.hinge

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log

/** Jumps back or forward in whatever is playing, through Android's media sessions: the same
 *  control as the progress bar in a media notification. Shell may use it for any app. */
class MediaJump(context: Context) {
    // Lazy, so a failure means one jump that does nothing instead of a daemon that won't start.
    private val sessions by lazy {
        initMediaServices()
        context.getSystemService(MediaSessionManager::class.java)
    }
    private val positions = JumpPositions()

    /** Returns false if nothing is playing or paused that can jump. */
    @Synchronized fun by(deltaMs: Long): Boolean = try {
        // Android lists playing sessions first, then the ones used most recently.
        val player = sessions?.getActiveSessions(null)?.firstOrNull()
        val state = player?.playbackState
        if (player == null || state == null || state.actions and PlaybackState.ACTION_SEEK_TO == 0L) {
            Log.i(TAG, "can't jump in ${player?.packageName}")
            false
        } else {
            val target = positions.target(playback(player, state), deltaMs, SystemClock.elapsedRealtime())
            player.transportControls.seekTo(target)
            Log.i(TAG, "jump in ${player.packageName} to $target ms")
            true
        }
    } catch (e: Exception) {
        Log.w(TAG, "jump failed: $e")
        false
    }

    /** Android does this when it starts an app, but not for a shell process like the daemon,
     *  where creating a MediaSessionManager would then crash. */
    @SuppressLint("PrivateApi")
    private fun initMediaServices() {
        // One for the platform's media classes, one for those in the updatable media module.
        for (name in listOf("MediaFrameworkPlatformInitializer", "MediaFrameworkInitializer")) {
            try {
                val initializer = Class.forName("android.media.$name")
                val manager = Class.forName("android.media.MediaServiceManager")
                if (initializer.getMethod("getMediaServiceManager").invoke(null) != null) continue
                initializer.getMethod("setMediaServiceManager", manager)
                    .invoke(null, manager.getDeclaredConstructor().newInstance())
            } catch (e: ReflectiveOperationException) {
                Log.w(TAG, "$name failed: $e")
            }
        }
    }

    private fun playback(player: MediaController, state: PlaybackState) = Playback(
        app = player.packageName,
        positionMs = state.position,
        updatedAt = state.lastPositionUpdateTime,
        speed = if (state.state == PlaybackState.STATE_PLAYING) state.playbackSpeed else 0f,
        durationMs = player.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
    )

    private companion object {
        const val TAG = "FlipxHinge"
    }
}

/** What a player last reported: it was at [positionMs] at [updatedAt], moving at [speed]. */
data class Playback(
    val app: String,
    val positionMs: Long,
    val updatedAt: Long,
    val speed: Float,
    /** 0 or less if unknown, e.g. for a live stream. */
    val durationMs: Long,
)

/** Works out where a jump should land. */
class JumpPositions {
    private class Jump(val app: String, val target: Long, val at: Long)

    private var last: Jump? = null

    fun target(p: Playback, deltaMs: Long, now: Long): Long {
        // Players take a moment to report a jump. Until then, count from where it went, or
        // several quick presses would all land in the same place.
        val pending = last?.takeIf { it.app == p.app && p.updatedAt < it.at && now - it.at < REPORT_MS }
        val from = pending?.target ?: p.positionMs
        val since = pending?.at ?: p.updatedAt
        val position = if (since > 0) from + ((now - since) * p.speed).toLong() else from

        var target = (position + deltaMs).coerceAtLeast(0)
        if (p.durationMs > 0) target = target.coerceAtMost(p.durationMs)
        last = Jump(p.app, target, now)
        return target
    }

    private companion object {
        const val REPORT_MS = 2000L
    }
}
