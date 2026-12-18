package com.example.aivlc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    // Inject the public version.json URL at build time; updater stays disabled until configured.
    private val versionUrl: String
        get() = BuildConfig.UPDATE_VERSION_URL

    data class Update(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val notes: String
    )

    @Suppress("DEPRECATION")
    private fun installedCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    fun check(context: Context): Update? {
        if (versionUrl.isBlank()) return null
        val conn = URL(versionUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        return try {
            val body = conn.inputStream.bufferedReader().readText()
            val json = JSONObject(body)
            val remote = json.getInt("versionCode")
            if (remote > installedCode(context)) {
                Update(
                    remote,
                    json.optString("versionName", "new"),
                    json.getString("apkUrl"),
                    json.optString("notes", "")
                )
            } else null
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    fun download(context: Context, update: Update, onProgress: (Int) -> Unit): File? {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "update.apk")
        return try {
            val conn = URL(update.apkUrl).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 10000
            conn.readTimeout = 60000
            conn.connect()
            if (conn.responseCode >= 400) return null
            val total = conn.contentLength
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(8192)
                    var read: Int
                    var done = 0
                    while (input.read(buf).also { read = it } > 0) {
                        output.write(buf, 0, read)
                        done += read
                        if (total > 0) onProgress((done * 100) / total)
                    }
                }
            }
            if (out.length() > 0 && signaturesMatch(context, out)) out else null
        } catch (e: Exception) {
            null
        }
    }

    private fun signaturesMatch(context: Context, apk: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28)
            PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

        val existing = pm.getPackageInfo(context.packageName, flags)
        val incoming = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false

        fun certs(info: PackageInfo): List<ByteArray> =
            if (Build.VERSION.SDK_INT >= 28)
                info.signingInfo?.apkContentsSigners?.map { it.toByteArray() } ?: emptyList()
            else @Suppress("DEPRECATION") (info.signatures ?: emptyArray()).map { it.toByteArray() }

        val a = certs(existing)
        val b = certs(incoming)
        return a.isNotEmpty() && b.isNotEmpty() &&
            a.size == b.size && a.zip(b).all { (x, y) -> x.contentEquals(y) }
    }

    fun canInstallPackages(activity: Activity): Boolean =
        Build.VERSION.SDK_INT < 26 || activity.packageManager.canRequestPackageInstalls()

    fun requestInstallPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 26) {
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
            )
        }
    }

    fun install(activity: Activity, apk: File) {
        val uri = FileProvider.getUriForFile(
            activity, "${activity.packageName}.fileprovider", apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }
}
