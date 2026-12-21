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

    private fun isOverDismissZone(rawX: Float, rawY: Float): Boolean {
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val targetX = screenW / 2f
        val targetY = screenH - dp(60).toFloat()
        return hypot((rawX - targetX).toDouble(), (rawY - targetY).toDouble()) < dp(75)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SHOW_LOOKUP -> {
                showLookupPopup(intent.getStringExtra(EXTRA_COPIED_TEXT).orEmpty())
            }
        }
        return START_STICKY
    }

    private fun listenButton(targetWord: String): TextView =
        TextView(this).apply {
            text = "🔊 Ascolta"
            textSize = scaledSp(12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(accent)
            background = rounded(soft, 12, cardStroke, 1.2f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { speakWord(targetWord) }
        }

    private fun showLookupPopup(copied: String) {
        val word = copied.split(Regex("""\s+""")).firstOrNull().orEmpty()
            .trim(' ', '.', ',', ';', ':', '!', '?', '“', '”', '"', '(', ')', '[', ']')
        val entry = if (word.isNotBlank()) Dictionary.find(this, word) else null
        val lookupTarget = entry?.word ?: word

        if (lookupTarget.isNotBlank()) {
            SearchHistory.add(this, lookupTarget)
        }

        bubble?.visibility = View.GONE
        dismissZone?.visibility = View.GONE
        popupBackdrop?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }

        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            setOnClickListener {
                if (AppPrefs.getCloseOnOutsideTouch(this@FloatingButtonService)) {
                    closeLookupPopup()
                }
            }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(14))
            background = rounded(paper, 24, cardStroke, 1.5f)
            elevation = dp(16).toFloat()
            isClickable = true
            isFocusable = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("DIZIONARIO POPUP", scaledSp(10f), accent, true, 0))
        brand.addView(label("Approfondisci la parola mentre leggi…", scaledSp(12f), muted, false, 2))
        header.addView(brand, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (entry != null) {
            val copyBtn = TextView(this).apply {
                text = "Copia definizione"
                textSize = scaledSp(12f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(accent)
                background = rounded(cardBg, 16, cardStroke, 1.5f)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.rightMargin = dp(8)
                layoutParams = lp
                setOnClickListener {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    val textToCopy = "${entry.word}: ${entry.definition}"
                    clipboard.setPrimaryClip(ClipData.newPlainText("Definizione", textToCopy))
                    text = "✓ Copiato"
                    setTextColor(Color.WHITE)
                    background = rounded(successGreen, 16)
                    Handler(Looper.getMainLooper()).postDelayed({
                        text = "Copia definizione"
                        setTextColor(accent)
                        background = rounded(cardBg, 16, cardStroke, 1.5f)
                    }, 2000)
                }
            }
            header.addView(copyBtn)
        }

        val close = TextView(this).apply {
            text = "✕"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(muted)
            background = rounded(cardBg, 30, cardStroke, 1.5f)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            contentDescription = "Chiudi"
            setOnClickListener { closeLookupPopup() }
        }
        header.addView(close)
        panel.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
            setPadding(0, dp(12), 0, dp(2))
        }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        if (word.isBlank()) {
            val emptyCard = sectionCard()
            emptyCard.addView(label("Nessuna parola copiata", scaledSp(20f), ink, true, 0))
            emptyCard.addView(label("Copia prima una parola in un'app, poi tocca l'icona blu del dizionario.", scaledSp(14f), muted, false, 8))
            body.addView(emptyCard)
        } else {
            val wordCard = sectionCard()
            val displayWord = (entry?.word ?: word).replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

            val wordHeaderRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val wordTitleView = label(displayWord, scaledSp(26f), ink, true, 0)
            wordHeaderRow.addView(wordTitleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            wordHeaderRow.addView(listenButton(lookupTarget))
            wordCard.addView(wordHeaderRow)

            if (entry != null && entry.word.lowercase() != word.lowercase()) {
                wordCard.addView(label("Forma cercata: $word", scaledSp(12f), muted, false, 2))
            }
            if (entry?.pos?.isNotBlank() == true) {
                val badge = TextView(this).apply {
                    text = entry.pos
                    textSize = scaledSp(12f)
                    setTextColor(accent)
                    setTypeface(typeface, Typeface.BOLD)
                    background = rounded(soft, 8)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    lp.topMargin = dp(6)
                    layoutParams = lp
                }
                wordCard.addView(badge)
            }
            body.addView(wordCard)

            if (entry != null) {
                val definitionCard = sectionCard()
                definitionCard.addView(label("SIGNIFICATO", scaledSp(10f), accent, true, 0))
                definitionCard.addView(label(entry.definition, scaledSp(16f), ink, false, 7))
                body.addView(definitionCard)

                val synonymsCard = sectionCard()
                synonymsCard.addView(label("SINONIMI E TERMINI AFFINI (TOCCA PER CERCARE)", scaledSp(10f), accent, true, 0))
                if (entry.synonyms.isNotEmpty()) {
                    val synWrap = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(6), 0, 0)
                    }
                    entry.synonyms.distinct().take(15).chunked(3).forEach { rowItems ->
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            setPadding(0, dp(3), 0, dp(3))
                        }
                        rowItems.forEach { syn ->
                            val chip = TextView(this).apply {
                                text = syn
                                textSize = scaledSp(13f)
                                setTextColor(ink)
                                background = rounded(soft, 10, cardStroke, 1.2f)
                                setPadding(dp(10), dp(6), dp(10), dp(6))
                                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                                lp.rightMargin = dp(6)
                                layoutParams = lp
                                setOnClickListener { showLookupPopup(syn) }
                            }
                            row.addView(chip)
                        }
                        synWrap.addView(row)
                    }
                    synonymsCard.addView(synWrap)
                } else {
                    synonymsCard.addView(label("Nessun sinonimo disponibile per questa voce.", scaledSp(14f), muted, false, 6))
                }
                body.addView(synonymsCard)

                if (entry.examples.isNotEmpty()) {
                    val examplesCard = sectionCard()
                    examplesCard.addView(label(if (entry.examples.size == 1) "ESEMPIO" else "ESEMPI", scaledSp(10f), accent, true, 0))
                    entry.examples.take(3).forEachIndexed { index, example ->
                        examplesCard.addView(label("“$example”", scaledSp(14f), ink, false, if (index == 0) 6 else 10))
                    }
                    body.addView(examplesCard)
                }

                if (entry.encyclopedia.isNotBlank()) {
                    val infoCard = sectionCard()
                    val cardTitle = if (entry.hasEtymology) "PRONUNCIA ED ETIMOLOGIA" else "PRONUNCIA"
                    val infoHeader = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    infoHeader.addView(
                        label(cardTitle, scaledSp(10f), accent, true, 0),
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    )
                    infoHeader.addView(listenButton(entry.word))
                    infoCard.addView(infoHeader)
                    infoCard.addView(label(entry.encyclopedia, scaledSp(13f), muted, false, 6))
                    body.addView(infoCard)
                }
            } else {
                val missingCard = sectionCard()
                missingCard.addView(label("Voce non presente nel dizionario offline", scaledSp(14f), ink, true, 0))
                missingCard.addView(label("Puoi comunque cercarla direttamente nelle fonti online qui sotto.", scaledSp(13f), muted, false, 5))
                body.addView(missingCard)
            }

            val sourcesCard = sectionCard()
            sourcesCard.addView(label("APPROFONDISCI ONLINE", scaledSp(10f), accent, true, 0))

            val encoded = Uri.encode(lookupTarget)
            val dark = isDarkMode()

            sourcesCard.addView(
                sourceRow(
                    title = "Google",
                    subtitle = "Cerca significato e dizionari online",
                    mark = "G",
                    badgeBg = if (dark) Color.parseColor("#1E3A5F") else Color.parseColor("#E3F2FD"),
                    badgeText = if (dark) Color.parseColor("#90CAF9") else Color.parseColor("#1565C0")
                ) {
                    openWeb("https://www.google.com/search?q=" + Uri.encode("$lookupTarget significato"))
                }
            )
            sourcesCard.addView(
                sourceRow(
                    title = "JW.ORG",
                    subtitle = "Cerca direttamente sul sito ufficiale",
                    mark = "JW",
                    badgeBg = if (dark) Color.parseColor("#283059") else Color.parseColor("#E8EAF6"),
                    badgeText = if (dark) Color.parseColor("#9FA8DA") else Color.parseColor("#283593")
                ) {
                    openWeb("https://www.jw.org/it/cerca/?q=$encoded")
                }
            )
            sourcesCard.addView(
                sourceRow(
                    title = "Biblioteca Online",
                    subtitle = "Cerca nelle pubblicazioni su wol.jw.org",
                    mark = "WOL",
                    badgeBg = if (dark) Color.parseColor("#4A3B18") else Color.parseColor("#FFF8E1"),
                    badgeText = if (dark) Color.parseColor("#FFE082") else Color.parseColor("#B27B00")
                ) {
                    openWeb("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded")
                }
            )

            body.addView(sourcesCard)
        }

        scroll.addView(body)
        val maxHeight = (resources.displayMetrics.heightPixels * 0.66f).toInt().coerceAtMost(dp(520))
        panel.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, maxHeight
        ))

        val width = (resources.displayMetrics.widthPixels * 0.92f).toInt().coerceAtMost(dp(580))
        val panelLp = FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        backdrop.addView(panel, panelLp)
        popupBackdrop = backdrop

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        try {
            windowManager?.addView(backdrop, params)
        } catch (_: Exception) {
            popupBackdrop = null
            bubble?.visibility = View.VISIBLE
        }
    }

    private fun sectionCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = rounded(cardBg, 16, cardStroke, 1.5f)
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(9)
        layoutParams = lp
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean, top: Int): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = true
            setPadding(0, dp(top), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun sourceRow(
        title: String,
        subtitle: String,
        mark: String,
        badgeBg: Int,
        badgeText: Int,
        action: () -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        val icon = TextView(this).apply {
            text = mark
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(badgeText)
            background = rounded(badgeBg, 11, badgeText, 1f)
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
            addView(label(title, scaledSp(14f), ink, true, 0))
            addView(label(subtitle, scaledSp(11f), muted, false, 2))
        }
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "↗"
            textSize = 17f
            setTextColor(muted)
        })
        return row
    }

    private fun openWeb(url: String) {
        try {
            closeLookupPopup()
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Nessun browser disponibile per aprire il collegamento.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null, strokeWidthDp: Float = 1f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) {
                val px = (strokeWidthDp * resources.displayMetrics.density).toInt().coerceAtLeast(1)
                setStroke(px, stroke)
            }
        }

    private fun closeLookupPopup() {
        tts?.stop()
        popupBackdrop?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        popupBackdrop = null
        bubble?.visibility = View.VISIBLE
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Dizionario Popup", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        popupBackdrop?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        dismissZone?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        bubble?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        popupBackdrop = null
        dismissZone = null
        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SHOW_LOOKUP = "it.francesco.dizionariopopup.SHOW_LOOKUP"
        const val ACTION_STOP_SERVICE = "it.francesco.dizionariopopup.STOP_SERVICE"
        const val EXTRA_COPIED_TEXT = "copied_text"
        private const val CHANNEL_ID = "dictionary_floating"
        private const val NOTIFICATION_ID = 7101
        private const val PREFS = "floating_button_settings"
    }
}
