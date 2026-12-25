package com.flipx.hinge

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Downloads Shizuku-Next and hands it to Android's installer.
 *
 * Shizuku gets shell access, so the file is only offered for installing if it carries the
 * developer's signature. Lives outside the activity, so turning the screen doesn't restart it.
 */
object ShizukuDownload {
    sealed interface State {
        object Idle : State
        class Running(val percent: Int) : State
        object Ready : State
        class Failed(val message: Int) : State
    }

    @Volatile var state: State = State.Idle
        private set

    @Synchronized fun start(ctx: Context) {
        if (state is State.Running) return
        state = State.Running(0)
        val app = ctx.applicationContext
        Thread({ state = run(app) }, "flipx-shizuku-download").start()
    }

    /** Picks up a finished download from before flipx was restarted. Android restarts an app
     *  when the user allows it to install others, which is just when the file is needed. */
    @Synchronized fun resume(ctx: Context) {
        val app = ctx.applicationContext
        if (state !is State.Idle || !file(app).exists()) return
        state = State.Running(100)
        Thread({ state = if (isGenuine(app, file(app))) State.Ready else State.Idle }, "flipx-shizuku-check").start()
    }

    private fun run(ctx: Context): State {
        val file = file(ctx)
        return try {
            val partial = File(file.path + ".part")
            download(partial)
            if (!partial.renameTo(file)) throw IOException("can't rename $partial")
            if (isGenuine(ctx, file)) {
                Log.i(TAG, "Shizuku-Next downloaded, ${file.length()} bytes, signature ok")
                State.Ready
            } else {
                Log.w(TAG, "downloaded Shizuku-Next rejected: wrong package or signature")
                file.delete()
                State.Failed(R.string.shizuku_download_untrusted)
            }
        } catch (e: IOException) {
            Log.w(TAG, "Shizuku-Next download failed: $e")
            file.delete()
            State.Failed(R.string.shizuku_download_failed)
        }
    }

    private fun download(file: File) {
        file.parentFile?.mkdirs()
        val connection = URL(DOWNLOAD_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            val total = connection.contentLength.toLong()
            var done = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (done > MAX_BYTES) throw IOException("file too large")
                        if (total > 0) state = State.Running((done * 100 / total).toInt())
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("got $done of $total bytes")
        } finally {
            connection.disconnect()
        }
    }

    /** Opens Android's own install prompt. */
    fun install(activity: Activity) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file(activity))
        activity.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    /** Call once Shizuku is installed. */
    fun cleanUp(ctx: Context) {
        if (state !is State.Ready) return
        file(ctx).delete()
        state = State.Idle
    }

    /** Whether the installed Shizuku is Shizuku-Next. */
    fun isNextInstalled(ctx: Context): Boolean = try {
        isSignedByNext(ctx.packageManager.getPackageInfo(SetupStep.SHIZUKU_PKG, SIGNATURES))
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun isGenuine(ctx: Context, file: File): Boolean {
        val info = ctx.packageManager.getPackageArchiveInfo(file.path, SIGNATURES) ?: return false
        return info.packageName == SetupStep.SHIZUKU_PKG && isSignedByNext(info)
    }

    // The older field works on every Android version and for files as well as installed apps.
    // Android's installer checks the file against this signature again.
    @Suppress("DEPRECATION")
    private fun isSignedByNext(info: PackageInfo): Boolean {
        val signature = info.signatures?.singleOrNull() ?: return false
        val hash = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
        return hash.joinToString("") { "%02x".format(it) } == NEXT_CERTIFICATE
    }

    private fun file(ctx: Context) = File(ctx.cacheDir, "shizuku/shizuku-next.apk")

    private const val TAG = "FlipxHinge"
    private const val DOWNLOAD_URL =
        "https://github.com/rushiranpise/Shizuku-Next/releases/latest/download/shizuku-next.apk"

    /** SHA-256 of the certificate that signs Shizuku-Next's releases. */
    private const val NEXT_CERTIFICATE = "06360bb800d1a117c3a22c91a58e638bcd37281cb4d644fcfac5d7238c654293"

    @Suppress("DEPRECATION")
    @SuppressLint("PackageManagerGetSignatures")
    private const val SIGNATURES = PackageManager.GET_SIGNATURES
    private const val TIMEOUT_MS = 20_000
    private const val MAX_BYTES = 100L * 1024 * 1024
}
