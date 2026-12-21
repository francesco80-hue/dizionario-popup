package it.francesco.dizionariopopup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String
)

object AppUpdater {
    private const val MANIFEST_URL = "https://raw.githubusercontent.com/francesco80-hue/dizionario-popup/main/updates/app-manifest.json"
    private const val PREFS = "app_update_settings"
    private const val KEY_LAST_CHECK = "last_app_check_ms"

    fun currentVersionCode(context: Context): Int {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        } catch (_: Exception) {
            1
        }
    }

    fun currentVersionName(context: Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.5.0"
        } catch (_: Exception) {
            "0.5.0"
        }
    }

    fun fetchLatestRelease(context: Context, onResult: (AppReleaseInfo?) -> Unit) {
        val appCtx = context.applicationContext
        Thread {
            val info = loadManifest(appCtx)
            Handler(Looper.getMainLooper()).post { onResult(info) }
        }.start()
    }

    fun checkForUpdate(context: Context, manual: Boolean) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!manual) {
            val last = prefs.getLong(KEY_LAST_CHECK, 0L)
            if (System.currentTimeMillis() - last < 12L * 60L * 60L * 1000L) return
        }
        Thread {
            val info = loadManifest(appCtx)
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            if (manual) {
                Handler(Looper.getMainLooper()).post {
                    if (info != null) {
                        Toast.makeText(appCtx, "Nuova versione app ${info.versionName} disponibile!", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(appCtx, "L'app è già all'ultima versione.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    private fun loadManifest(context: Context): AppReleaseInfo? {
        return try {
            val conn = URL(MANIFEST_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("Cache-Control", "no-cache")
            val json = conn.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            conn.disconnect()
            val remoteCode = json.optInt("versionCode", 0)
            val remoteName = json.optString("versionName", "")
            val apkUrl = json.optString("apkUrl", "")
            if (remoteCode > currentVersionCode(context) && apkUrl.isNotBlank()) {
                AppReleaseInfo(remoteCode, remoteName.ifBlank { "v$remoteCode" }, apkUrl)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun downloadAndInstall(context: Context, info: AppReleaseInfo) {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appCtx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(appCtx, "Consenti l'installazione di aggiornamenti per Dizionario Popup e riprova.", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${appCtx.packageName}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appCtx.startActivity(intent)
            return
        }
        Toast.makeText(appCtx, "Download aggiornamento ${info.versionName} in corso…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val apkFile = File(appCtx.cacheDir, "update-app.apk")
                if (apkFile.exists()) apkFile.delete()
                val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 120000
                conn.inputStream.use { input -> apkFile.outputStream().use { output -> input.copyTo(output) } }
                conn.disconnect()

                val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Handler(Looper.getMainLooper()).post { appCtx.startActivity(installIntent) }
            } catch (_: Exception) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(appCtx, "Download aggiornamento non riuscito.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }
}
