package it.francesco.dizionariopopup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ActivityNotFoundException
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

    private val ink get() = if (isDarkMode()) Color.rgb(240, 235, 238) else Color.rgb(48, 43, 51)
    private val muted get() = if (isDarkMode()) Color.rgb(175, 168, 178) else Color.rgb(119, 111, 121)
    private val accent get() = if (isDarkMode()) Color.rgb(235, 95, 115) else Color.rgb(190, 43, 65)
    private val paper get() = if (isDarkMode()) Color.rgb(28, 25, 30) else Color.rgb(255, 253, 250)
    private val cardBg get() = if (isDarkMode()) Color.rgb(38, 34, 41) else Color.rgb(255, 255, 255)
    private val cardStroke get() = if (isDarkMode()) Color.rgb(58, 52, 62) else Color.rgb(241, 234, 234)
    private val soft get() = if (isDarkMode()) Color.rgb(55, 42, 48) else Color.rgb(249, 241, 241)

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
                setColor(Color.rgb(190, 43, 65))
                setStroke(dp(1), Color.argb(180, 255, 255, 255))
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

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(14))
            background = rounded(paper, 24, cardStroke)
            elevation = dp(16).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("DIZIONARIO POPUP", 10f, accent, true, 0))
        brand.addView(label("La parola, mentre leggi", 13f, muted, false, 2))
        header.addView(brand, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(this).apply {
            text = "✕"
            textSize = 18f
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
            emptyCard.addView(label("Copia una parola in un'app e tocca il pulsante rosso del dizionario.", 14f, muted, false, 8))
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
                missingCard.addView(label("Puoi comunque cercarla nelle fonti online qui sotto.", 13f, muted, false, 5))
                body.addView(missingCard)
            }

            val sourcesCard = sectionCard()
            sourcesCard.addView(label("APPROFONDISCI ONLINE", 10f, accent, true, 0))

            val encoded = Uri.encode(lookupTarget)
            val slug = Uri.encode(lookupTarget.lowercase())

            sourcesCard.addView(sourceRow("Google", "Cerca significato e utilizzi", "G") {
                openWeb("https://www.google.com/search?q=" + Uri.encode("$lookupTarget significato"))
            })
            sourcesCard.addView(sourceRow("JW.ORG", "Cerca la parola su jw.org", "JW") {
                openWeb("https://www.jw.org/it/ricerca/?q=$encoded")
            })

            val moreHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(10), dp(2), dp(4))
            }
            val moreTitle = TextView(this).apply {
                text = "Altre fonti (Wikipedia, Treccani, Zingarelli)"
                textSize = 13f
                setTextColor(accent)
                setTypeface(typeface, Typeface.BOLD)
            }
            moreHeader.addView(moreTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val expandIcon = TextView(this).apply {
                text = "＋"
                textSize = 18f
                setTextColor(accent)
                gravity = Gravity.CENTER
            }
            moreHeader.addView(expandIcon, LinearLayout.LayoutParams(dp(28), dp(28)))
            sourcesCard.addView(moreHeader)

            val moreLinks = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(0, dp(4), 0, 0)
            }
            moreLinks.addView(sourceRow("Wikipedia", "Voce enciclopedica", "W") {
                openWeb("https://it.wikipedia.org/w/index.php?search=$encoded")
            })
            moreLinks.addView(sourceRow("Treccani", "Vocabolario della lingua italiana", "T") {
                openWeb("https://www.treccani.it/vocabolario/$slug/")
            })
            moreLinks.addView(sourceRow("Zingarelli", "Ricerca sul dizionario Zanichelli", "Z") {
                openWeb("https://www.google.com/search?q=" + Uri.encode("site:dizionaripiu.zanichelli.it OR Zingarelli $lookupTarget"))
            })
            sourcesCard.addView(moreLinks)

            moreHeader.setOnClickListener {
                val expanded = moreLinks.visibility != View.VISIBLE
                moreLinks.visibility = if (expanded) View.VISIBLE else View.GONE
                expandIcon.text = if (expanded) "−" else "＋"
            }

            body.addView(sourcesCard)
        }

        scroll.addView(body)
        val maxHeight = (resources.displayMetrics.heightPixels * 0.62f).toInt().coerceAtMost(dp(480))
        panel.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, maxHeight
        ))
        popup = panel
        val width = (resources.displayMetrics.widthPixels * 0.92f).toInt().coerceAtMost(dp(580))
        val params = WindowManager.LayoutParams(
            width, WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        try {
            windowManager?.addView(panel, params)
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
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(accent)
            background = rounded(soft, 10)
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(36), dp(36)))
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
