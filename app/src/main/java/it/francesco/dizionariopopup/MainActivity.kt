package it.francesco.dizionariopopup

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var overlayGranted by mutableStateOf(false)
    private var serviceRunning by mutableStateOf(false)

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun isFloatingServiceActive(): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.className == FloatingButtonService::class.java.name
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overlayGranted = Settings.canDrawOverlays(this)
        serviceRunning = isFloatingServiceActive()

        DictionaryUpdater.autoCheck(this)
        AppUpdater.checkForUpdate(this, manual = false)

        setContent {
            var ttsReady by remember { mutableStateOf(false) }
            val tts = remember {
                var engine: TextToSpeech? = null
                engine = TextToSpeech(this@MainActivity) { status ->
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
                    Toast.makeText(this@MainActivity, "Sintesi vocale italiana non disponibile sul dispositivo.", Toast.LENGTH_SHORT).show()
                    return
                }
                tts?.speak(wordToSpeak, TextToSpeech.QUEUE_FLUSH, null, "main_activity_tts")
            }

            var themePref by remember { mutableStateOf(AppPrefs.getTheme(this)) }
            var textSizePref by remember { mutableStateOf(AppPrefs.getTextSize(this)) }
            var closeOutsidePref by remember { mutableStateOf(AppPrefs.getCloseOnOutsideTouch(this)) }
            var settingsExpanded by remember { mutableStateOf(false) }

            val systemDark = isSystemInDarkTheme()
            val dark = when (themePref) {
                AppPrefs.THEME_DARK -> true
                AppPrefs.THEME_LIGHT -> false
                else -> systemDark
            }

            val colors = if (dark) {
                darkColorScheme(
                    primary = Color(0xFF7DD3FC),
                    background = Color(0xFF0E1525),
                    surface = Color(0xFF1A2438),
                    surfaceVariant = Color(0xFF25334D),
                    onSurface = Color(0xFFF1F5F9),
                    onSurfaceVariant = Color(0xFFA8B8D0)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF114A82),
                    background = Color(0xFFF7FAFF),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFE8F1FC),
                    onSurface = Color(0xFF1E293B),
                    onSurfaceVariant = Color(0xFF475569)
                )
            }

            val skyCardBg = if (dark) Color(0xFF16283E) else Color(0xFFEAF3FF)
            val skyCardBorder = if (dark) Color(0xFF2B4C75) else Color(0xFFBFDBFE)
            val skyAccent = if (dark) Color(0xFF7DD3FC) else Color(0xFF1D4ED8)

            val mintCardBg = if (dark) Color(0xFF132E26) else Color(0xFFEAF8F1)
            val mintCardBorder = if (dark) Color(0xFF245747) else Color(0xFFA7F3D0)
            val mintAccent = if (dark) Color(0xFF6EE7B7) else Color(0xFF047857)

            val amberCardBg = if (dark) Color(0xFF2F2516) else Color(0xFFFEF6E7)
            val amberCardBorder = if (dark) Color(0xFF5C4726) else Color(0xFFFDE68A)
            val amberAccent = if (dark) Color(0xFFFCD34D) else Color(0xFFB45309)

            val lavenderCardBg = if (dark) Color(0xFF231D38) else Color(0xFFF3EEFF)
            val lavenderCardBorder = if (dark) Color(0xFF43386B) else Color(0xFFDDD6FE)
            val lavenderAccent = if (dark) Color(0xFFC4B5FD) else Color(0xFF5B21B6)

            val neutralCardBg = if (dark) Color(0xFF1A2438) else Color(0xFFFFFFFF)
            val neutralCardBorder = if (dark) Color(0xFF334155) else Color(0xFFCBD5E1)

            MaterialTheme(colorScheme = colors) {
                val prefs = remember { getSharedPreferences("dictionary_update_settings", Context.MODE_PRIVATE) }
                var dictUpdateAvailable by remember { mutableStateOf(false) }
                var appUpdateInfo by remember { mutableStateOf<AppReleaseInfo?>(null) }
                var checkingUpdates by remember { mutableStateOf(false) }

                var query by remember { mutableStateOf("") }
                var history by remember { mutableStateOf(SearchHistory.getAll(this)) }
                var copiedFeedback by remember { mutableStateOf(false) }

                val result = remember(query) {
                    val found = Dictionary.find(this, query)
                    val toSave = found?.word ?: query.trim()
                    if (toSave.length >= 2) {
                        SearchHistory.add(this, toSave)
                        history = SearchHistory.getAll(this)
                    }
                    found
                }

                LaunchedEffect(Unit) {
                    AppUpdater.fetchLatestRelease(this@MainActivity) { release ->
                        appUpdateInfo = release
                    }
                    DictionaryUpdater.hasRemoteUpdate(this@MainActivity) { hasNew ->
                        dictUpdateAvailable = hasNew
                    }
                }

                LaunchedEffect(copiedFeedback) {
                    if (copiedFeedback) {
                        delay(2000)
                        copiedFeedback = false
                    }
                }

                Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
                    BoxWithConstraints(
                        Modifier
                            .padding(padding)
                            .fillMaxSize()
                    ) {
                        val isTablet = maxWidth >= 600.dp

                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // INTESTAZIONE
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    "DIZIONARIO POPUP",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Dizionario Popup",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Approfondisci la parola mentre leggi…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // 1. IN CIMA (TUTTA LARGHEZZA): COME SI USA (Pastello Azzurro Cielo)
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = skyCardBg,
                                border = BorderStroke(1.5.dp, skyCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "COME SI USA",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = skyAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "1. Attiva l'icona mobile qui sotto (se Android la blocca, usa il tasto «Sblocca permesso»).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "2. Apri JW Library (o qualsiasi altra app di lettura) e tieni premuta una parola.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "3. Tocca Copia nel menu che appare.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "4. Tocca l'icona blu dell'app Dizionario Popup per vedere la definizione ed altri approfondimenti.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "5. Tocca ✕ (oppure tocca fuori dalla finestra) per tornare alla lettura.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "Nota: puoi cercare anche selezionando una parola e scegliendo Dizionario Popup dal menu contestuale di Android, oppure usando la Ricerca di prova qui sotto.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // 2. SUBITO SOTTO (BARRA ORIZZONTALE COMPATTA A TUTTA LARGHEZZA): PULSANTE MOBILE (Pastello Menta)
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = mintCardBg,
                                border = BorderStroke(1.5.dp, mintCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    "PULSANTE MOBILE",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = mintAccent,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (serviceRunning) Color(0xFF16A34A) else mintAccent.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        if (serviceRunning) "ATTIVO" else "SPENTO",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (serviceRunning) Color.White else mintAccent,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                if (!overlayGranted) {
                                                    "Concedi il permesso 'Mostra sopra altre app' per attivare l'icona mobile."
                                                } else {
                                                    "Nascondibile anche trascinandola su ✕ Nascondi in basso o dalla notifica."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                                                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                                    } else if (serviceRunning) {
                                                        stopService(Intent(this@MainActivity, FloatingButtonService::class.java))
                                                        serviceRunning = false
                                                    } else {
                                                        ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, FloatingButtonService::class.java))
                                                        serviceRunning = true
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (serviceRunning) Color(0xFF475569) else mintAccent,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                            ) {
                                                Text(
                                                    if (!overlayGranted) "Concedi permesso"
                                                    else if (serviceRunning) "Disattiva"
                                                    else "Attiva",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp
                                                )
                                            }

                                            if (!overlayGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                OutlinedButton(
                                                    onClick = {
                                                        startActivity(
                                                            Intent(
                                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                                Uri.fromParts("package", packageName, null)
                                                            )
                                                        )
                                                    },
                                                    border = BorderStroke(1.dp, mintAccent),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        "Sblocca permesso (Android 13/14/15)",
                                                        color = mintAccent,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (!overlayGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        Text(
                                            "Se l'opzione è in grigio: tocca Sblocca permesso → menu ⋮ in alto a destra → Consenti impostazioni con restrizioni.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            // 3. AL CENTRO (TUTTA LARGHEZZA, PROTAGONISTA): RICERCA DI PROVA (Pastello Lavanda)
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = lavenderCardBg,
                                border = BorderStroke(1.5.dp, lavenderCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        "RICERCA DI PROVA",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = lavenderAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    OutlinedTextField(
                                        value = query,
                                        onValueChange = { query = it },
                                        label = { Text("Scrivi una parola da cercare…") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = neutralCardBg,
                                            unfocusedContainerColor = neutralCardBg,
                                            focusedBorderColor = lavenderAccent
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (history.isNotEmpty()) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Ultime 5 parole cercate:",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                "Cancella",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = lavenderAccent,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clickable {
                                                    SearchHistory.clear(this@MainActivity)
                                                    history = emptyList()
                                                }
                                            )
                                        }
                                        @OptIn(ExperimentalLayoutApi::class)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            history.take(5).forEach { item ->
                                                Surface(
                                                    color = neutralCardBg,
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, lavenderCardBorder),
                                                    modifier = Modifier.clickable { query = item }
                                                ) {
                                                    Text(
                                                        item,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (result != null) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = neutralCardBg,
                                            border = BorderStroke(1.dp, lavenderCardBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        result.word,
                                                        style = MaterialTheme.typography.headlineSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = lavenderCardBg,
                                                        border = BorderStroke(1.dp, lavenderCardBorder),
                                                        modifier = Modifier.clickable { speakWord(result.word) }
                                                    ) {
                                                        Text(
                                                            "🔊 Ascolta",
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = lavenderAccent
                                                        )
                                                    }
                                                    Button(
                                                        onClick = {
                                                            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                                            clipboard.setPrimaryClip(ClipData.newPlainText("Definizione", "${result.word}: ${result.definition}"))
                                                            copiedFeedback = true
                                                        },
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = if (copiedFeedback) Color(0xFF16A34A) else lavenderCardBg,
                                                            contentColor = if (copiedFeedback) Color.White else lavenderAccent
                                                        ),
                                                        border = if (copiedFeedback) null else BorderStroke(1.dp, lavenderCardBorder),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            if (copiedFeedback) "✓ Copiato" else "Copia definizione",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }

                                                if (result.pos.isNotBlank()) {
                                                    Surface(color = lavenderCardBg, shape = RoundedCornerShape(8.dp)) {
                                                        Text(
                                                            result.pos,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = lavenderAccent,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                Text(result.definition, style = MaterialTheme.typography.bodyMedium)

                                                if (result.synonyms.isNotEmpty()) {
                                                    Text("Sinonimi e termini affini:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                    @OptIn(ExperimentalLayoutApi::class)
                                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        result.synonyms.distinct().take(15).forEach { syn ->
                                                            Surface(
                                                                color = lavenderCardBg,
                                                                shape = RoundedCornerShape(8.dp),
                                                                modifier = Modifier.clickable { query = syn }
                                                            ) {
                                                                Text(syn, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
                                                            }
                                                        }
                                                    }
                                                }

                                                if (result.examples.isNotEmpty()) {
                                                    Text("Esempi:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                    result.examples.take(3).forEach { Text("“$it”", style = MaterialTheme.typography.bodySmall) }
                                                }

                                                if (result.encyclopedia.isNotBlank()) {
                                                    HorizontalDivider()
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            if (result.hasEtymology) "Pronuncia ed etimologia:" else "Pronuncia:",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = lavenderCardBg,
                                                            border = BorderStroke(1.dp, lavenderCardBorder),
                                                            modifier = Modifier.clickable { speakWord(result.word) }
                                                        ) {
                                                            Text(
                                                                "🔊 Ascolta",
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = lavenderAccent
                                                            )
                                                        }
                                                    }
                                                    Text(result.encyclopedia, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    } else if (query.isNotBlank()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "Nessun risultato offline. Puoi cercarla online qui sotto.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = neutralCardBg,
                                                border = BorderStroke(1.dp, lavenderCardBorder),
                                                modifier = Modifier.clickable { speakWord(query.trim()) }
                                            ) {
                                                Text(
                                                    "🔊 Ascolta",
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = lavenderAccent
                                                )
                                            }
                                        }
                                    }

                                    val searchTerm = (result?.word ?: query.trim()).ifBlank { "parola" }
                                    val encoded = Uri.encode(searchTerm)
                                    HorizontalDivider(color = lavenderCardBorder)
                                    Text(
                                        if (query.isBlank()) "APPROFONDISCI ONLINE (ESEMPIO)" else "APPROFONDISCI ONLINE: «$searchTerm»",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = lavenderAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SourcePillButton(
                                            mark = "G",
                                            label = "Google",
                                            badgeBg = if (dark) Color(0xFF1E3A5F) else Color(0xFFE3F2FD),
                                            badgeText = if (dark) Color(0xFF90CAF9) else Color(0xFF1565C0),
                                            cardBg = neutralCardBg,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            openUrl("https://www.google.com/search?q=" + Uri.encode("$searchTerm significato"))
                                        }
                                        SourcePillButton(
                                            mark = "JW",
                                            label = "JW.ORG",
                                            badgeBg = if (dark) Color(0xFF283059) else Color(0xFFE8EAF6),
                                            badgeText = if (dark) Color(0xFF9FA8DA) else Color(0xFF283593),
                                            cardBg = neutralCardBg,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            openUrl("https://www.jw.org/it/cerca/?q=$encoded")
                                        }
                                        SourcePillButton(
                                            mark = "WOL",
                                            label = "Biblioteca",
                                            badgeBg = if (dark) Color(0xFF4A3B18) else Color(0xFFFFF8E1),
                                            badgeText = if (dark) Color(0xFFFFE082) else Color(0xFFB27B00),
                                            cardBg = neutralCardBg,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            openUrl("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded")
                                        }
                                    }
                                }
                            }

                            // 4. SUBITO SOTTO RICERCA DI PROVA: AGGIORNAMENTI E IMPOSTAZIONI
                            val updateCard: @Composable (Modifier) -> Unit = { mod ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = amberCardBg,
                                    border = BorderStroke(1.5.dp, amberCardBorder),
                                    modifier = mod
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "AGGIORNAMENTI",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = amberAccent,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = amberAccent.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    "App v${AppUpdater.currentVersionName(this@MainActivity)}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = amberAccent,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }

                                        val dictTag = prefs.getString("installed_release_tag", "") ?: ""
                                        Text(
                                            if (dictTag.isNotBlank()) "Dizionario offline pronto ($dictTag)"
                                            else "Dizionario offline integrato e pronto",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )

                                        OutlinedButton(
                                            onClick = {
                                                checkingUpdates = true
                                                DictionaryUpdater.checkManually(this@MainActivity, wifiOnly = false)
                                                AppUpdater.checkForUpdate(this@MainActivity, manual = true)
                                                AppUpdater.fetchLatestRelease(this@MainActivity) { release ->
                                                    appUpdateInfo = release
                                                    checkingUpdates = false
                                                }
                                                DictionaryUpdater.hasRemoteUpdate(this@MainActivity) { hasNew ->
                                                    dictUpdateAvailable = hasNew
                                                }
                                            },
                                            border = BorderStroke(1.dp, amberAccent),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (checkingUpdates) "Verifica in corso…" else "Controlla ora",
                                                color = amberAccent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }

                                        val pendingApp = appUpdateInfo
                                        if (pendingApp != null || dictUpdateAvailable) {
                                            Button(
                                                onClick = {
                                                    if (pendingApp != null) {
                                                        AppUpdater.downloadAndInstall(this@MainActivity, pendingApp)
                                                    } else if (dictUpdateAvailable) {
                                                        DictionaryUpdater.checkManually(this@MainActivity, wifiOnly = false)
                                                        dictUpdateAvailable = false
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color(0xFF16A34A),
                                                    contentColor = Color.White
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    if (pendingApp != null) "Aggiorna ora (App v${pendingApp.versionName})"
                                                    else "Aggiorna ora (Nuovo dizionario)",
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            val settingsCard: @Composable (Modifier) -> Unit = { mod ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = neutralCardBg,
                                    border = BorderStroke(1.dp, neutralCardBorder),
                                    modifier = mod
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { settingsExpanded = !settingsExpanded },
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "IMPOSTAZIONI",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                if (settingsExpanded) "▲" else "▼",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        if (settingsExpanded) {
                                            HorizontalDivider(color = neutralCardBorder)

                                            Text("Tema di lettura", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OptionChip("Sistema", themePref == AppPrefs.THEME_SYSTEM, Modifier.weight(1f)) {
                                                    themePref = AppPrefs.THEME_SYSTEM
                                                    AppPrefs.setTheme(this@MainActivity, AppPrefs.THEME_SYSTEM)
                                                }
                                                OptionChip("Chiaro", themePref == AppPrefs.THEME_LIGHT, Modifier.weight(1f)) {
                                                    themePref = AppPrefs.THEME_LIGHT
                                                    AppPrefs.setTheme(this@MainActivity, AppPrefs.THEME_LIGHT)
                                                }
                                                OptionChip("Scuro", themePref == AppPrefs.THEME_DARK, Modifier.weight(1f)) {
                                                    themePref = AppPrefs.THEME_DARK
                                                    AppPrefs.setTheme(this@MainActivity, AppPrefs.THEME_DARK)
                                                }
                                            }

                                            Text("Dimensione testo popup", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OptionChip("Normale", textSizePref == AppPrefs.TEXT_NORMAL, Modifier.weight(1f)) {
                                                    textSizePref = AppPrefs.TEXT_NORMAL
                                                    AppPrefs.setTextSize(this@MainActivity, AppPrefs.TEXT_NORMAL)
                                                }
                                                OptionChip("Grande", textSizePref == AppPrefs.TEXT_LARGE, Modifier.weight(1f)) {
                                                    textSizePref = AppPrefs.TEXT_LARGE
                                                    AppPrefs.setTextSize(this@MainActivity, AppPrefs.TEXT_LARGE)
                                                }
                                            }

                                            Text("Chiusura al tocco esterno", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OptionChip("Sì (tocco fuori)", closeOutsidePref, Modifier.weight(1f)) {
                                                    closeOutsidePref = true
                                                    AppPrefs.setCloseOnOutsideTouch(this@MainActivity, true)
                                                }
                                                OptionChip("No (solo ✕)", !closeOutsidePref, Modifier.weight(1f)) {
                                                    closeOutsidePref = false
                                                    AppPrefs.setCloseOnOutsideTouch(this@MainActivity, false)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (isTablet) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    updateCard(Modifier.weight(1f))
                                    settingsCard(Modifier.weight(1f))
                                }
                            } else {
                                updateCard(Modifier.fillMaxWidth())
                                settingsCard(Modifier.fillMaxWidth())
                            }

                            // 5. IN FONDO: NOTE LEGALI / TRASPARENZA E BADGE PROMOZIONALE JW NOTIZIE
                            Text(
                                "I dati offline provengono da Wikizionario (licenza libera CC BY-SA). I link esterni aprono i siti ufficiali nel browser senza copiare contenuti protetti.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = neutralCardBg,
                                    border = BorderStroke(1.5.dp, if (dark) Color(0xFF475569) else Color(0xFF114A82)),
                                    modifier = Modifier.clickable { openUrl("https://t.me/jwnotizie") }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.logo_jwnotizie),
                                            contentDescription = "JW Notizie",
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                        Column {
                                            Text(
                                                "Un progetto di JW Notizie",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                "Scopri il canale ↗",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        overlayGranted = Settings.canDrawOverlays(this)
        serviceRunning = isFloatingServiceActive()
    }
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.clickable { onClick() }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SourcePillButton(
    mark: String,
    label: String,
    badgeBg: Color,
    badgeText: Color,
    cardBg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cardBg,
        border = BorderStroke(1.dp, badgeText.copy(alpha = 0.4f)),
        modifier = modifier.clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = badgeBg,
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(mark, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = badgeText)
                }
            }
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
