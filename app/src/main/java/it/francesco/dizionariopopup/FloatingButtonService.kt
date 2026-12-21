package it.francesco.dizionariopopup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

class FloatingButtonService : Service() {
    private var windowManager: WindowManager? = null
    private var bubble: TextView? = null
    private var dismissZone: TextView? = null
    private var dismissParams: WindowManager.LayoutParams? = null
    private var popupBackdrop: View? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private fun isDarkMode(): Boolean = AppPrefs.isDarkEffective(this)
    private fun fontScale(): Float = if (AppPrefs.isLargeText(this)) 1.18f else 1.0f
    private fun scaledSp(base: Float): Float = base * fontScale()

    private val ink get() = if (isDarkMode()) Color.rgb(241, 245, 249) else Color.rgb(30, 41, 59)
    private val muted get() = if (isDarkMode()) Color.rgb(160, 174, 192) else Color.rgb(100, 116, 139)
    private val accent get() = if (isDarkMode()) Color.rgb(125, 211, 252) else Color.rgb(17, 74, 130)
    private val paper get() = if (isDarkMode()) Color.rgb(18, 25, 38) else Color.parseColor("#EDF4FC")
    private val cardBg get() = if (isDarkMode()) Color.rgb(29, 39, 56) else Color.WHITE
    private val cardStroke get() = if (isDarkMode()) Color.rgb(66, 86, 115) else Color.parseColor("#BDD6F2")
    private val soft get() = if (isDarkMode()) Color.rgb(38, 53, 77) else Color.parseColor("#E3EFFC")
    private val successGreen get() = Color.rgb(22, 163, 74)

    override fun onCreate() {
        super.onCreate()
        initTts()
        createNotificationChannel()
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, FloatingButtonService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Dizionario Popup attivo")
            .setContentText("Tocca l'icona mobile per cercare la parola copiata.")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disattiva", stopIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        showBubble()
    }

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.ITALIAN)
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
    }

    private fun speakWord(wordToSpeak: String) {
        if (wordToSpeak.isBlank()) return
        if (!ttsReady) {
            Toast.makeText(this, "Sintesi vocale italiana non disponibile sul dispositivo.", Toast.LENGTH_SHORT).show()
            return
        }
        tts?.speak(wordToSpeak, TextToSpeech.QUEUE_FLUSH, null, "popup_word_tts")
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun showBubble() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = TextView(this).apply {
            text = "🔍"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            alpha = 0.96f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(17, 74, 130))
                setStroke(dp(2), Color.rgb(229, 193, 88))
            }
            elevation = dp(6).toFloat()
        }
        bubble = view

        val targetView = TextView(this).apply {
            text = "✕ Nascondi"
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.argb(230, 185, 28, 28))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.argb(180, 255, 255, 255))
            }
            setPadding(dp(18), dp(10), dp(18), dp(10))
            elevation = dp(8).toFloat()
        }
        dismissZone = targetView
        val dParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(36)
        }
        dismissParams = dParams

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val params = WindowManager.LayoutParams(
            dp(48), dp(48), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = prefs.getInt("bubble_x", dp(10))
            y = prefs.getInt("bubble_y", 0)
        }

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > ViewConfiguration.get(this).scaledTouchSlop ||
                        abs(dy) > ViewConfiguration.get(this).scaledTouchSlop) {
                        if (!dragged) {
                            dragged = true
                            dismissZone?.visibility = View.VISIBLE
                        }
                    }
                    if (dragged) {
                        params.x = (startX - dx).coerceAtLeast(0)
                        params.y = startY + dy
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                        val overDismiss = isOverDismissZone(event.rawX, event.rawY)
                        dismissZone?.scaleX = if (overDismiss) 1.12f else 1.0f
                        dismissZone?.scaleY = if (overDismiss) 1.12f else 1.0f
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    dismissZone?.visibility = View.GONE
                    dismissZone?.scaleX = 1.0f
                    dismissZone?.scaleY = 1.0f
                    if (dragged) {
                        if (isOverDismissZone(event.rawX, event.rawY)) {
                            Toast.makeText(this, "Icona mobile disattivata", Toast.LENGTH_SHORT).show()
                            stopSelf()
                        } else {
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .putInt("bubble_x", params.x)
                                .putInt("bubble_y", params.y)
                                .apply()
                        }
                    } else {
                        val capture = Intent(this@FloatingButtonService, ClipboardCaptureActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        }
                        startActivity(capture)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    dismissZone?.visibility = View.GONE
                    true
                }
                else -> false
            }
        }
        try {
            windowManager?.addView(targetView, dParams)
            windowManager?.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

