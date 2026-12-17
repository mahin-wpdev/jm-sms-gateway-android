package com.jmbroadband.smsgateway

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class GitHubUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        return try {
            val manual = inputData.getBoolean("manual", false)
            val allowMetered = inputData.getBoolean("allow_metered", false)
            val connectivity = applicationContext.getSystemService(ConnectivityManager::class.java)
            if (manual && connectivity.isActiveNetworkMetered && !allowMetered) return Result.failure()
            val release = JSONObject(get("https://api.github.com/repos/" + BuildConfig.GITHUB_REPOSITORY + "/releases/latest"))
            val tag = release.optString("tag_name")
            val remoteCode = tag.substringAfterLast('+').toLongOrNull() ?: return Result.success()
            val info = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
            val localCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            if (remoteCode <= localCode) return Result.success()

            val assets = release.optJSONArray("assets") ?: return Result.retry()
            var apkUrl = ""; var expectedHash = ""; var checksumUrl = ""; var signatureUrl = ""
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                when (asset.optString("name")) {
                    "jm-sms-gateway.apk" -> {
                        apkUrl = asset.optString("browser_download_url")
                        expectedHash = asset.optString("digest").removePrefix("sha256:").lowercase()
                    }
                    "jm-sms-gateway.apk.sha256" -> checksumUrl = asset.optString("browser_download_url")
                    "jm-sms-gateway.apk.sha256.sig" -> signatureUrl = asset.optString("browser_download_url")
                }
            }
            if (apkUrl.isBlank() || checksumUrl.isBlank() || signatureUrl.isBlank() ||
                !apkUrl.startsWith("https://") || !checksumUrl.startsWith("https://") ||
                !signatureUrl.startsWith("https://") || expectedHash.length != 64) return Result.retry()
            val checksumBytes = getBytes(checksumUrl)
            val signatureBytes = getBytes(signatureUrl)
            if (!UpdateSignatureVerifier.verify(checksumBytes, signatureBytes)) return Result.failure()
            val checksumText = checksumBytes.toString(Charsets.UTF_8).trim()
            val signedHash = checksumText.substringBefore(' ').lowercase()
            val signedFilename = checksumText.substringAfterLast(' ').removePrefix("*")
            if (signedHash.length != 64 || signedFilename != "jm-sms-gateway.apk") return Result.failure()
            if (signedHash != expectedHash) return Result.failure()
            val dir = File(applicationContext.cacheDir, "updates").apply { mkdirs() }
            val apk = File(dir, "jm-sms-gateway.apk")
            download(apkUrl, apk)
            val actual = MessageDigest.getInstance("SHA-256").digest(apk.readBytes())
                .joinToString("") { "%02x".format(it) }
            if (!actual.equals(expectedHash, true)) { apk.delete(); return Result.failure() }
            applicationContext.getSharedPreferences("gateway_updates", Context.MODE_PRIVATE).edit()
                .putLong("available_version_code", remoteCode).putString("available_version_name", tag)
                .putString("release_notes", release.optString("body")).apply()
            showReadyNotification(tag)
            Result.success()
        } catch (e: Exception) {
            android.util.Log.e("JMUpdate", "GitHub update check failed: ${e.javaClass.simpleName}")
            Result.retry()
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "JM-SMS-Gateway-Android")
            if (c.responseCode !in 200..299) error("GitHub API HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun getBytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "JM-SMS-Gateway-Android")
            if (c.responseCode !in 200..299) error("Checksum download HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun download(url: String, target: File) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20000; c.readTimeout = 60000
            c.setRequestProperty("User-Agent", "JM-SMS-Gateway-Android")
            if (c.responseCode !in 200..299) error("APK download HTTP ${c.responseCode}")
            c.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        } finally { c.disconnect() }
    }

    private fun showReadyNotification(tag: String) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val intent = android.content.Intent(applicationContext, UpdateInstallActivity::class.java)
        val pending = android.app.PendingIntent.getActivity(
            applicationContext, 7401, intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("JM SMS Gateway update ready")
            .setContentText("$tag downloaded and verified. Tap to install.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$tag downloaded and SHA-256 verified. Tap to install the update."))
            .setContentIntent(pending).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification) } catch (_: SecurityException) { }
    }

    companion object { private const val CHANNEL = "jm_app_updates"; private const val NOTIFICATION_ID = 7401 }
}
