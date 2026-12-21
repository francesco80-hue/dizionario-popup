package it.francesco.dizionariopopup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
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
import kotlin.math.abs

class FloatingButtonService : Service() {
    private var windowManager: WindowManager? = null
    private var bubble: TextView? = null
    private var popup: View? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false

    private fun isDarkMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private val ink get() = if (isDarkMode()) Color.rgb(240, 236, 242) else Color.rgb(34, 40, 52)
    private val muted get() = if (isDarkMode()) Color.rgb(168, 175, 190) else Color.rgb(105, 114, 130)
    private val accent get() = if (isDarkMode()) Color.rgb(110, 168, 254) else Color.rgb(22, 82, 168)
    private val gold get() = Color.rgb(212, 170, 74)
    private val paper get() = if (isDarkMode()) Color.rgb(24, 27, 34) else Color.rgb(252, 253, 255)
    private val cardBg get() = if (isDarkMode()) Color.rgb(34, 38, 48) else Color.rgb(255, 255, 255)
    private val cardStroke get() = if (isDarkMode()) Color.rgb(52, 58, 72) else Color.rgb(228, 234, 244)
    private val soft get() = if (isDarkMode()) Color.rgb(42, 52, 72) else Color.rgb(238, 244, 253)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Dizionario Popup attivo")
            .setContentText("Tocca il pulsante mobile per cercare la parola copiata.")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        showBubble()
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
            text = "📖"
            textSize = 21f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            alpha = 0.96f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(22, 82, 168))
                setStroke(dp(2), gold)
            }
            elevation = dp(6).toFloat()
        }
        bubble = view
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val params = WindowManager.LayoutParams(
            dp(46), dp(46), overlayType(),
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
                        abs(dy) > ViewConfiguration.get(this).scaledTouchSlop) dragged = true
                    if (dragged) {
                        params.x = (startX - dx).coerceAtLeast(0)
                        params.y = startY + dy
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragged) {
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putInt("bubble_x", params.x)
                            .putInt("bubble_y", params.y)
                            .apply()
                    } else {
                        val capture = Intent(this@FloatingButtonService, ClipboardCaptureActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        }
                        startActivity(capture)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        try {
            windowManager?.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SHOW_LOOKUP) {
            showLookupPopup(intent.getStringExtra(EXTRA_COPIED_TEXT).orEmpty())
        }
        return START_STICKY
    }

    private fun showLookupPopup(copied: String) {
        val word = copied.split(Regex("\\s+")).firstOrNull().orEmpty()
            .trim(' ', '.', ',', ';', ':', '!', '?', '“', '”', '"', '(', ')', '[', ']')
        val entry = if (word.isNotBlank()) Dictionary.find(this, word) else null
        val lookupTarget = entry?.word ?: word

        bubble?.visibility = View.GONE
        popup?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }

        // Contenitore esterno trasparente: toccando fuori dalla scheda il popup si chiude
        val rootBackdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(95, 10, 14, 22))
            setOnClickListener { closeLookupPopup() }
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(14))
            background = rounded(paper, 24, cardStroke)
            elevation = dp(16).toFloat()
            isClickable = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("DIZIONARIO POPUP", 10f, accent, true, 0))
        brand.addView(label("Approfondisci la parola mentre leggi…", 13f, muted, false, 2))
        header.addView(brand, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        if (entry != null) {
            val copyBtn = TextView(this).apply {
                text = "Copia"
                textSize = 13f
                setTextColor(accent)
                setTypeface(typeface, Typeface.BOLD)
                background = rounded(soft, 20)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.rightMargin = dp(8)
                layoutParams = lp
                setOnClickListener {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText(entry.word, "${entry.word}: ${entry.definition}"))
                    Toast.makeText(this@FloatingButtonService, "Definizione copiata", Toast.LENGTH_SHORT).show()
                }
            }
            header.addView(copyBtn)
        }

        val close = TextView(this).apply {
            text = "✕"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(muted)
            background = rounded(soft, 30)
            setPadding(dp(12), dp(8), dp(12), dp(8))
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
            emptyCard.addView(label("Nessuna parola copiata", 21f, ink, true, 0))
            emptyCard.addView(label("Copia una parola in un'app e tocca il pulsante mobile del dizionario.", 14f, muted, false, 8))
            body.addView(emptyCard)
        } else {
            val wordCard = sectionCard()
            val displayWord = (entry?.word ?: word).replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            wordCard.addView(label(displayWord, 27f, ink, true, 0))
            if (entry != null && entry.word.lowercase() != word.lowercase()) {
                wordCard.addView(label("Forma cercata: $word", 12f, muted, false, 2))
            }
            if (entry?.pos?.isNotBlank() == true) {
                val badge = TextView(this).apply {
                    text = entry.pos
                    textSize = 12f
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
                definitionCard.addView(label("SIGNIFICATO", 10f, accent, true, 0))
                definitionCard.addView(label(entry.definition, 16f, ink, false, 7))
                body.addView(definitionCard)

                val synonymsCard = sectionCard()
                synonymsCard.addView(label("SINONIMI E TERMINI AFFINI (TOCCA PER CERCARE)", 10f, accent, true, 0))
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
                                textSize = 13f
                                setTextColor(ink)
                                background = rounded(soft, 10, cardStroke)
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
                    synonymsCard.addView(label("Nessun sinonimo disponibile per questa voce.", 14f, muted, false, 6))
                }
                body.addView(synonymsCard)

                if (entry.examples.isNotEmpty()) {
                    val examplesCard = sectionCard()
                    examplesCard.addView(label(if (entry.examples.size == 1) "ESEMPIO" else "ESEMPI", 10f, accent, true, 0))
                    entry.examples.take(3).forEachIndexed { index, example ->
                        examplesCard.addView(label("“$example”", 14f, ink, false, if (index == 0) 6 else 10))
                    }
                    body.addView(examplesCard)
                }

                if (entry.encyclopedia.isNotBlank()) {
                    val infoCard = sectionCard()
                    infoCard.addView(label("PRONUNCIA ED ETIMOLOGIA", 10f, accent, true, 0))
                    infoCard.addView(label(entry.encyclopedia, 13f, muted, false, 6))
                    body.addView(infoCard)
                }
            } else {
                val missingCard = sectionCard()
                missingCard.addView(label("Voce non presente nel dizionario offline", 14f, ink, true, 0))
                missingCard.addView(label("Puoi comunque cercarla direttamente online qui sotto.", 13f, muted, false, 5))
                body.addView(missingCard)
            }

            // Solo i 3 pulsanti richiesti: Google, JW.ORG e Biblioteca Online
            val sourcesCard = sectionCard()
            sourcesCard.addView(label("APPROFONDISCI ONLINE", 10f, accent, true, 0))

            val encoded = Uri.encode(lookupTarget)

            sourcesCard.addView(sourceRow("Google", "Cerca significato, Treccani e altri dizionari", "G") {
                closeLookupPopup()
                openWeb("https://www.google.com/search?q=" + Uri.encode("$lookupTarget significato"))
            })
            sourcesCard.addView(sourceRow("JW.ORG", "Ricerca diretta su jw.org", "JW") {
                closeLookupPopup()
                openWeb("https://www.jw.org/it/ricerca/?q=$encoded")
            })
            sourcesCard.addView(sourceRow("Biblioteca Online", "Ricerca diretta su wol.jw.org", "WOL") {
                closeLookupPopup()
                openWeb("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded")
            })

            body.addView(sourcesCard)
        }

        scroll.addView(body)
        val maxHeight = (resources.displayMetrics.heightPixels * 0.64f).toInt().coerceAtMost(dp(500))
        panel.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, maxHeight
        ))

        val width = (resources.displayMetrics.widthPixels * 0.92f).toInt().coerceAtMost(dp(580))
        val panelLp = FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        rootBackdrop.addView(panel, panelLp)
        popup = rootBackdrop

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            windowManager?.addView(rootBackdrop, params)
        } catch (_: Exception) {
            popup = null
            bubble?.visibility = View.VISIBLE
        }
    }

    private fun sectionCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = rounded(cardBg, 16, cardStroke)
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

    private fun sourceRow(title: String, subtitle: String, mark: String, action: () -> Unit): View {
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
            setTextColor(accent)
            background = rounded(soft, 10)
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(40), dp(36)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
            addView(label(title, 14f, ink, true, 0))
            addView(label(subtitle, 11f, muted, false, 2))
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
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Nessun browser disponibile per aprire il collegamento.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun rounded(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun closeLookupPopup() {
        popup?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        popup = null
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
        popup?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        bubble?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        popup = null
        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SHOW_LOOKUP = "it.francesco.dizionariopopup.SHOW_LOOKUP"
        const val EXTRA_COPIED_TEXT = "copied_text"
        private const val CHANNEL_ID = "dictionary_floating"
        private const val NOTIFICATION_ID = 7101
        private const val PREFS = "floating_button_settings"
    }
}
