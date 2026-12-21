package it.francesco.dizionariopopup

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
            val dark = isSystemInDarkTheme()
            val colors = if (dark) {
                darkColorScheme(
                    primary = Color(0xFF60A5FA),
                    background = Color(0xFF0F172A),
                    surface = Color(0xFF1E293B),
                    surfaceVariant = Color(0xFF24344A)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF114A82),
                    background = Color(0xFFF8FAFC),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFEFF6FF)
                )
            }

            MaterialTheme(colorScheme = colors) {
                val prefs = remember { getSharedPreferences("dictionary_update_settings", Context.MODE_PRIVATE) }
                var wifiOnly by remember { mutableStateOf(prefs.getBoolean("wifi_only", true)) }
                var installedVersion by remember {
                    mutableStateOf(prefs.getString("installed_release_tag", "Aggiornato") ?: "Aggiornato")
                }
                var dictUpdateAvailable by remember { mutableStateOf(false) }
                var appUpdateInfo by remember { mutableStateOf<AppUpdater.ReleaseInfo?>(null) }

                var query by remember { mutableStateOf("") }
                var history by remember { mutableStateOf(SearchHistory.getAll(this)) }
                var copiedFeedback by remember { mutableStateOf(false) }

                val result = remember(query, installedVersion) {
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
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Intestazione snella
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "DIZIONARIO POPUP",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text("Dizionario Popup", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Approfondisci la parola mentre leggi…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (appUpdateInfo != null) {
                                    Button(
                                        onClick = { AppUpdater.downloadAndInstall(this@MainActivity, appUpdateInfo!!) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                                    ) {
                                        Text("Aggiorna App (${appUpdateInfo!!.versionName})")
                                    }
                                }
                            }

                            // Card Pulsante Mobile + Card Aggiornamenti (affiancate su Tablet!)
                            val bubbleCard: @Composable (Modifier) -> Unit = { mod ->
                                ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = mod) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("PULSANTE MOBILE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                        Text(
                                            if (!overlayGranted) "Concedi il permesso 'Mostra sopra altre app' per mostrare l'icona mobile."
                                            else if (serviceRunning) "Icona mobile attiva sullo schermo. Trascinala su ✕ in basso per nasconderla."
                                            else "Attiva l'icona mobile per cercare parole sopra le altre app.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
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
                                            colors = if (serviceRunning) ButtonDefaults.outlinedButtonColors() else ButtonDefaults.buttonColors(),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (!overlayGranted) "Concedi permesso"
                                                else if (serviceRunning) "Disattiva icona mobile"
                                                else "Attiva icona mobile"
                                            )
                                        }
                                    }
                                }
                            }

                            val updateCard: @Composable (Modifier) -> Unit = { mod ->
                                ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = mod) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("AGGIORNAMENTI", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                            Text(
                                                "Controlla ora",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.clickable {
                                                    DictionaryUpdater.checkManually(this@MainActivity, wifiOnly)
                                                    AppUpdater.checkForUpdate(this@MainActivity, manual = true)
                                                    installedVersion = prefs.getString("installed_release_tag", installedVersion) ?: installedVersion
                                                    dictUpdateAvailable = false
                                                }
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Solo Wi-Fi", style = MaterialTheme.typography.bodySmall)
                                            Switch(
                                                checked = wifiOnly,
                                                onCheckedChange = {
                                                    wifiOnly = it
                                                    prefs.edit().putBoolean("wifi_only", it).apply()
                                                }
                                            )
                                        }
                                        if (dictUpdateAvailable) {
                                            Button(
                                                onClick = {
                                                    DictionaryUpdater.checkManually(this@MainActivity, wifiOnly)
                                                    dictUpdateAvailable = false
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("Nuovo dizionario disponibile — Aggiorna")
                                            }
                                        } else {
                                            Text(
                                                "Dizionario offline pronto (v. ${BuildConfig.VERSION_NAME})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (isTablet) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    bubbleCard(Modifier.weight(1f))
                                    updateCard(Modifier.weight(1f))
                                }
                            } else {
                                bubbleCard(Modifier.fillMaxWidth())
                                updateCard(Modifier.fillMaxWidth())
                            }

                            // Ricerca rapida + Ultime 5 parole cercate
                            ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("RICERCA RAPIDA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    OutlinedTextField(
                                        value = query,
                                        onValueChange = { query = it },
                                        label = { Text("Cerca una parola") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (history.isNotEmpty()) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("Ultime parole cercate:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                "Cancella",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.clickable {
                                                    SearchHistory.clear(this@MainActivity)
                                                    history = emptyList()
                                                }
                                            )
                                        }
                                        @OptIn(ExperimentalLayoutApi::class)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            history.forEach { item ->
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.clickable { query = item }
                                                ) {
                                                    Text(item, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.bodySmall)
                                                }
                                            }
                                        }
                                    }

                                    if (result != null) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(result.word, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                            OutlinedButton(
                                                onClick = {
                                                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("Definizione", "${result.word}: ${result.definition}"))
                                                    copiedFeedback = true
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(if (copiedFeedback) "✓ Copiato" else "Copia definizione", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }

                                        if (result.pos.isNotBlank()) {
                                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                                                Text(
                                                    result.pos,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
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
                                                        color = MaterialTheme.colorScheme.surfaceVariant,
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
                                            Text(result.encyclopedia, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    } else if (query.isNotBlank()) {
                                        Text("Nessun risultato offline. Puoi cercarla online qui sotto.", style = MaterialTheme.typography.bodySmall)
                                    }

                                    val searchTerm = result?.word ?: query.trim()
                                    if (searchTerm.isNotBlank()) {
                                        val encoded = Uri.encode(searchTerm)
                                        HorizontalDivider()
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { openUrl("https://www.google.com/search?q=" + Uri.encode("$searchTerm significato")) },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Google") }
                                            Button(
                                                onClick = { openUrl("https://www.jw.org/it/cerca/?q=$encoded") },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("JW.ORG") }
                                            OutlinedButton(
                                                onClick = { openUrl("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded") },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Biblioteca") }
                                        }
                                    }
                                }
                            }

                            // Guida rapida
                            ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("COME SI USA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    Text("1. In JW Library (e in altre app), tieni premuta la parola che vuoi cercare.", style = MaterialTheme.typography.bodySmall)
                                    Text("2. Tocca Copia nel menu.", style = MaterialTheme.typography.bodySmall)
                                    Text("3. Tocca l'icona blu dell'app Dizionario Popup per vedere la definizione ed altri approfondimenti.", style = MaterialTheme.typography.bodySmall)
                                    Text("4. Tocca ✕ (oppure tocca fuori dalla finestra) per tornare alla lettura.", style = MaterialTheme.typography.bodySmall)
                                }
                            }

                            // Footer: Note legali a sinistra + Badge "Offerto da JW Notizie" compatto in basso a destra
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Dati offline: Wikizionario (CC BY-SA).
Link esterni a siti ufficiali nel browser.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF114A82),
                                    modifier = Modifier.clickable { openUrl("https://t.me/jwnotizie") }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.logo_jwnotizie),
                                            contentDescription = "JW Notizie",
                                            modifier = Modifier.size(30.dp)
                                        )
                                        Column {
                                            Text("Offerto da", style = MaterialTheme.typography.labelSmall, color = Color(0xFFE5C158))
                                            Text("JW Notizie", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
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
