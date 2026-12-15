package com.jmbroadband.smsgateway

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class UpdateInstallActivity : Activity() {
    private var waitingForPermission = false
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); installOrRequestPermission() }
    override fun onResume() { super.onResume(); if (waitingForPermission && (Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls())) { waitingForPermission = false; installApk() } }
    private fun installOrRequestPermission() {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            waitingForPermission = true
            Toast.makeText(this, "Allow JM SMS Gateway to install its downloaded update", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
        } else installApk()
    }
    private fun installApk() {
        val apk = File(cacheDir, "updates/jm-sms-gateway.apk")
        if (!apk.exists()) { Toast.makeText(this, "Update APK not found. Open the app to check again.", Toast.LENGTH_LONG).show(); finish(); return }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent); finish()
        } catch (e: Exception) { Toast.makeText(this, "Could not open Android installer: ${e.message}", Toast.LENGTH_LONG).show(); finish() }
    }
}
