package it.francesco.dizionariopopup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay

class LookupActivity : ComponentActivity() {
    private var shownForCurrentIntent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFinishOnTouchOutside(AppPrefs.getCloseOnOutsideTouch(this))
        if (!intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) showLookup()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false) && !shownForCurrentIntent) {
            shownForCurrentIntent = true
            showLookup()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shownForCurrentIntent = false
        setFinishOnTouchOutside(AppPrefs.getCloseOnOutsideTouch(this))
        if (!intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) showLookup()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            finish()
        } catch (_: Exception) {
        }
    }

    private fun showLookup() {
        val selected = if (intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            if (clipboard.hasPrimaryClip()) clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty() else ""
        } else {
            intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
        }
        val initialWord = selected.split(Regex("""\s+""")).firstOrNull().orEmpty()
            .trim(' ', '.', ',', ';', ':', '!', '?', '“', '”', '"', '(', ')', '[', ']')

        val dark = AppPrefs.isDarkEffective(this)
        val scale = if (AppPrefs.isLargeText(this)) 1.18f else 1.0f

        val outerBg = if (dark) Color(0xFF121926) else Color(0xFFEDF4FC)
        val cardColor = if (dark) Color(0xFF1D2738) else Color.White
        val borderColor = if (dark) Color(0xFF425673) else Color(0xFFBDD6F2)
        val accentColor = if (dark) Color(0xFF7DD3FC) else Color(0xFF114A82)
        val textColor = if (dark) Color(0xFFF1F5F9) else Color(0xFF1E293B)
        val mutedColor = if (dark) Color(0xFFA0AEC0) else Color(0xFF64748B)
        val chipBg = if (dark) Color(0xFF26354D) else Color(0xFFE3EFFC)

        setContent {
            var ttsReady by remember { mutableStateOf(false) }
            val tts = remember {
                var engine: TextToSpeech? = null
                engine = TextToSpeech(this@LookupActivity) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val res = engine?.setLanguage(Locale.ITALIAN)
                        ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                    }
                }
                engine
            }

            DisposableEffect(Unit) {
                onDispose {
                    tts?.stop()
                    tts?.shutdown()
                }
            }

            fun speakWord(wordToSpeak: String) {
                if (wordToSpeak.isBlank()) return
                if (!ttsReady) {
                    Toast.makeText(this@LookupActivity, "Sintesi vocale italiana non disponibile sul dispositivo.", Toast.LENGTH_SHORT).show()
                    return
                }
                tts?.speak(wordToSpeak, TextToSpeech.QUEUE_FLUSH, null, "lookup_activity_tts")
            }

            val colors = if (dark) {
                darkColorScheme(
                    primary = accentColor,
                    surface = outerBg,
                    surfaceVariant = chipBg,
                    onSurface = textColor,
                    onSurfaceVariant = mutedColor
                )
            } else {
                lightColorScheme(
                    primary = accentColor,
                    surface = outerBg,
                    surfaceVariant = chipBg,
                    onSurface = textColor,
                    onSurfaceVariant = mutedColor
                )
            }

            var currentWord by remember { mutableStateOf(initialWord) }
            val entry = remember(currentWord) {
                val found = Dictionary.find(this, currentWord)
                val toSave = found?.word ?: currentWord
                if (toSave.isNotBlank()) SearchHistory.add(this, toSave)
                found
            }
            val searchTerm = entry?.word ?: currentWord
            var copiedFeedback by remember { mutableStateOf(false) }

            LaunchedEffect(copiedFeedback) {
                if (copiedFeedback) {
                    delay(2000)
                    copiedFeedback = false
                }
            }

            MaterialTheme(colorScheme = colors) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = outerBg,
                    border = BorderStroke(1.5.dp, borderColor)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 580.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "DIZIONARIO POPUP",
                                    fontSize = (10 * scale).sp,
                                    color = accentColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Approfondisci la parola mentre leggi…",
                                    fontSize = (12 * scale).sp,
                                    color = mutedColor
                                )
                            }
                            if (entry != null) {
                                Button(
                                    onClick = {
                                        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Definizione", "${entry.word}: ${entry.definition}"))
                                        copiedFeedback = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (copiedFeedback) Color(0xFF16A34A) else cardColor,
                                        contentColor = if (copiedFeedback) Color.White else accentColor
                                    ),
                                    border = if (copiedFeedback) null else BorderStroke(1.5.dp, borderColor),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        if (copiedFeedback) "✓ Copiato" else "Copia definizione",
                                        fontSize = (12 * scale).sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cardColor,
                                border = BorderStroke(1.5.dp, borderColor),
                                modifier = Modifier.clickable { finish() }
                            ) {
                                Text(
                                    "✕",
                                    fontSize = 15.sp,
                                    color = mutedColor,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cardColor,
                            border = BorderStroke(1.5.dp, borderColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                val displayWord = (entry?.word ?: currentWord.ifBlank { "Nessuna parola copiata" })
                                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        displayWord,
                                        fontSize = (24 * scale).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (searchTerm.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = chipBg,
                                            border = BorderStroke(1.dp, borderColor),
                                            modifier = Modifier.clickable { speakWord(searchTerm) }
                                        ) {
                                            Text(
                                                "🔊 Ascolta",
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                fontSize = (12 * scale).sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accentColor
                                            )
                                        }
                                    }
                                }
                                if (entry != null && entry.word.lowercase() != currentWord.lowercase() && currentWord.isNotBlank()) {
                                    Text(
                                        "Forma cercata: $currentWord",
                                        fontSize = (12 * scale).sp,
                                        color = mutedColor
                                    )
                                }
                                if (entry?.pos?.isNotBlank() == true) {
                                    Spacer(Modifier.height(6.dp))
                                    Surface(color = chipBg, shape = RoundedCornerShape(8.dp)) {
                                        Text(
                                            entry.pos,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            fontSize = (12 * scale).sp,
                                            color = accentColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (entry != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardColor,
                                border = BorderStroke(1.5.dp, borderColor),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("SIGNIFICATO", fontSize = (10 * scale).sp, color = accentColor, fontWeight = FontWeight.Bold)
                                    Text(entry.definition, fontSize = (16 * scale).sp, color = textColor)
                                }
                            }

                            if (entry.synonyms.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = cardColor,
                                    border = BorderStroke(1.5.dp, borderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "SINONIMI E TERMINI AFFINI (TOCCA PER CERCARE)",
                                            fontSize = (10 * scale).sp,
                                            color = accentColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                        @OptIn(ExperimentalLayoutApi::class)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            entry.synonyms.distinct().take(15).forEach { syn ->
                                                Surface(
                                                    color = chipBg,
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, borderColor),
                                                    modifier = Modifier.clickable { currentWord = syn }
                                                ) {
                                                    Text(
                                                        syn,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                        fontSize = (13 * scale).sp,
                                                        color = textColor
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (entry.examples.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = cardColor,
                                    border = BorderStroke(1.5.dp, borderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            if (entry.examples.size == 1) "ESEMPIO" else "ESEMPI",
                                            fontSize = (10 * scale).sp,
                                            color = accentColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                        entry.examples.take(3).forEach {
                                            Text("“$it”", fontSize = (14 * scale).sp, color = textColor)
                                        }
                                    }
                                }
                            }

                            if (entry.encyclopedia.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = cardColor,
                                    border = BorderStroke(1.5.dp, borderColor),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                if (entry.hasEtymology) "PRONUNCIA ED ETIMOLOGIA" else "PRONUNCIA",
                                                fontSize = (10 * scale).sp,
                                                color = accentColor,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = chipBg,
                                                border = BorderStroke(1.dp, borderColor),
                                                modifier = Modifier.clickable { speakWord(entry.word) }
                                            ) {
                                                Text(
                                                    "🔊 Ascolta",
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                                    fontSize = (11 * scale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = accentColor
                                                )
                                            }
                                        }
                                        Text(entry.encyclopedia, fontSize = (13 * scale).sp, color = mutedColor)
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardColor,
                                border = BorderStroke(1.5.dp, borderColor),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (currentWord.isBlank()) "Copia prima una singola parola in JW Library o in un'altra app, poi tocca l'icona blu."
                                    else "La parola '$currentWord' non è presente nel dizionario offline. Puoi cercarla online qui sotto.",
                                    modifier = Modifier.padding(14.dp),
                                    fontSize = (14 * scale).sp,
                                    color = mutedColor
                                )
                            }
                        }

                        if (searchTerm.isNotBlank()) {
                            val encoded = Uri.encode(searchTerm)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cardColor,
                                border = BorderStroke(1.5.dp, borderColor),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("APPROFONDISCI ONLINE", fontSize = (10 * scale).sp, color = accentColor, fontWeight = FontWeight.Bold)

                                    SourceDirectRow(
                                        title = "Google",
                                        subtitle = "Cerca significato e dizionari online",
                                        mark = "G",
                                        badgeBg = if (dark) Color(0xFF1E3A5F) else Color(0xFFE3F2FD),
                                        badgeText = if (dark) Color(0xFF90CAF9) else Color(0xFF1565C0),
                                        textColor = textColor,
                                        mutedColor = mutedColor,
                                        scale = scale
                                    ) {
                                        openUrl("https://www.google.com/search?q=" + Uri.encode("$searchTerm significato"))
                                    }

                                    SourceDirectRow(
                                        title = "JW.ORG",
                                        subtitle = "Cerca direttamente sul sito ufficiale",
                                        mark = "JW",
                                        badgeBg = if (dark) Color(0xFF283059) else Color(0xFFE8EAF6),
                                        badgeText = if (dark) Color(0xFF9FA8DA) else Color(0xFF283593),
                                        textColor = textColor,
                                        mutedColor = mutedColor,
                                        scale = scale
                                    ) {
                                        openUrl("https://www.jw.org/it/cerca/?q=$encoded")
                                    }

                                    SourceDirectRow(
                                        title = "Biblioteca Online",
                                        subtitle = "Cerca nelle pubblicazioni su wol.jw.org",
                                        mark = "WOL",
                                        badgeBg = if (dark) Color(0xFF4A3B18) else Color(0xFFFFF8E1),
                                        badgeText = if (dark) Color(0xFFFFE082) else Color(0xFFB27B00),
                                        textColor = textColor,
                                        mutedColor = mutedColor,
                                        scale = scale
                                    ) {
                                        openUrl("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_READ_CLIPBOARD = "read_dictionary_clipboard"
    }
}

@Composable
private fun SourceDirectRow(
    title: String,
    subtitle: String,
    mark: String,
    badgeBg: Color,
    badgeText: Color,
    textColor: Color,
    mutedColor: Color,
    scale: Float,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = badgeBg,
            border = BorderStroke(1.dp, badgeText.copy(alpha = 0.45f)),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    mark,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeText
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold, color = textColor)
            Text(subtitle, fontSize = (11 * scale).sp, color = mutedColor)
        }
        Text("↗", fontSize = 17.sp, color = mutedColor)
    }
}
