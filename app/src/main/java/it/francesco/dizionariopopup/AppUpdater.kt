package it.francesco.dizionariopopup

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

object AppUpdater {
    // Imposta su false se in futuro pubblichi su Google Play Store
    const val ENABLE_SELF_UPDATE = true
    private const val MANIFEST_URL = "https://raw.githubusercontent.com/francesco80-hue/dizionario-popup/main/updates/app-manifest.json"

    fun checkForAppUpdate(context: Context, silentIfUpToDate: Boolean, onUpdateAvailable: (AppReleaseInfo) -> Unit) {
        if (!ENABLE_SELF_UPDATE) return
        Thread {
            try {
                val conn = URL(MANIFEST_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.setRequestProperty("Cache-Control", "no-cache")
                val json = conn.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                conn.disconnect()

                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "")
                val apkUrl = json.optString("apkUrl", "")
                val notes = json.optString("notes", "Miglioramenti grafici e funzionali.")

                val currentCode = getCurrentVersionCode(context)
                if (remoteCode > currentCode && apkUrl.isNotBlank()) {
                    val info = AppReleaseInfo(remoteCode, remoteName, apkUrl, notes)
                    Handler(Looper.getMainLooper()).post { onUpdateAvailable(info) }
                } else if (!silentIfUpToDate) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, "L'app è già aggiornata all'ultima versione.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                if (!silentIfUpToDate) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context, "Impossibile verificare aggiornamenti app.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    fun downloadAndInstall(context: Context, info: AppReleaseInfo, onProgress: (Boolean) -> Unit) {
        onProgress(true)
        Thread {
            try {
                val apkFile = File(context.cacheDir, "DizionarioPopup-update.apk")
                if (apkFile.exists()) apkFile.delete()

                val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 180000
                conn.instanceFollowRedirects = true
                conn.inputStream.use { input ->
                    apkFile.outputStream().use { output -> input.copyTo(output) }
                }
                conn.disconnect()

                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                Handler(Looper.getMainLooper()).post {
                    onProgress(false)
                    context.startActivity(installIntent)
                }
            } catch (_: Exception) {
                Handler(Looper.getMainLooper()).post {
                    onProgress(false)
                    Toast.makeText(context, "Errore durante il download dell'aggiornamento.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun getCurrentVersionCode(context: Context): Int {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }
}
