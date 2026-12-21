package it.francesco.dizionariopopup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private var overlayGranted by mutableStateOf(false)

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overlayGranted = Settings.canDrawOverlays(this)
        DictionaryUpdater.autoCheck(this)

        setContent {
            val dark = isSystemInDarkTheme()
            val colors = if (dark) {
                darkColorScheme(
                    primary = Color(0xFF6EA8FE),
                    secondary = Color(0xFFD4AA4A),
                    background = Color(0xFF181B22),
                    surface = Color(0xFF222630),
                    surfaceVariant = Color(0xFF2A3448)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF1652A8),
                    secondary = Color(0xFFB68B2D),
                    background = Color(0xFFFCFDFF),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFEEF4FD)
                )
            }

            MaterialTheme(colorScheme = colors) {
                val prefs = remember { getSharedPreferences("dictionary_update_settings", Context.MODE_PRIVATE) }
                var wifiOnly by remember { mutableStateOf(prefs.getBoolean("wifi_only", true)) }
                var installedVersion by remember {
                    mutableStateOf(prefs.getString("installed_release_tag", "Base (integrato)") ?: "Base (integrato)")
                }
                var query by remember { mutableStateOf("") }
                var recentWords by remember { mutableStateOf(listOf<String>()) }
                var availableAppUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
                var isDownloadingApp by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    AppUpdater.checkForAppUpdate(this@MainActivity, silentIfUpToDate = true) { info ->
                        availableAppUpdate = info
                    }
                }

                val result = remember(query, installedVersion) { Dictionary.find(this, query) }
                val isWideTablet = LocalConfiguration.current.screenWidthDp >= 600

                // Dialog automatico se c'è un nuovo aggiornamento dell'app
                availableAppUpdate?.let { updateInfo ->
                    AlertDialog(
                        onDismissRequest = { if (!isDownloadingApp) availableAppUpdate = null },
                        title = { Text("Nuovo aggiornamento disponibile (${updateInfo.versionName})") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(updateInfo.notes)
                                if (isDownloadingApp) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text("Scaricamento in corso…", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = !isDownloadingApp,
                                onClick = {
                                    AppUpdater.downloadAndInstall(this@MainActivity, updateInfo) { downloading ->
                                        isDownloadingApp = downloading
                                        if (!downloading) availableAppUpdate = null
                                    }
                                }
                            ) { Text("Aggiorna ora") }
                        },
                        dismissButton = {
                            TextButton(enabled = !isDownloadingApp, onClick = { availableAppUpdate = null }) {
                                Text("Più tardi")
                            }
                        }
                    )
                }

                Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
                    Column(
                        Modifier
                            .padding(padding)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "DIZIONARIO POPUP",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text("Dizionario Popup", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    "Approfondisci la parola mentre leggi…",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (AppUpdater.ENABLE_SELF_UPDATE) {
                                OutlinedButton(onClick = {
                                    AppUpdater.checkForAppUpdate(this@MainActivity, silentIfUpToDate = false) { info ->
                                        availableAppUpdate = info
                                    }
                                }) { Text("Aggiorna App") }
                            }
                        }

                        Text(
                            "Consulta le parole mentre leggi su qualsiasi app (browser, PDF, e-book o app di studio), senza interrompere la lettura. Funziona completamente offline.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Su tablet (schermo largo) affianca Pulsante Mobile e Aggiornamento Dizionario
                        if (isWideTablet) {
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                FloatingControlCard(
                                    overlayGranted = overlayGranted,
                                    onGrantOrStart = {
                                        if (!Settings.canDrawOverlays(this@MainActivity)) {
                                            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                        } else {
                                            ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, FloatingButtonService::class.java))
                                        }
                                    },
                                    onStop = { stopService(Intent(this@MainActivity, FloatingButtonService::class.java)) },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                DictionaryUpdateCard(
                                    installedVersion = installedVersion,
                                    wifiOnly = wifiOnly,
                                    onToggleWifi = {
                                        wifiOnly = it
                                        prefs.edit().putBoolean("wifi_only", it).apply()
                                    },
                                    onManualCheck = {
                                        DictionaryUpdater.checkManually(this@MainActivity, wifiOnly)
                                        installedVersion = prefs.getString("installed_release_tag", installedVersion) ?: installedVersion
                                    },
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        } else {
                            FloatingControlCard(
                                overlayGranted = overlayGranted,
                                onGrantOrStart = {
                                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                    } else {
                                        ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, FloatingButtonService::class.java))
                                    }
                                },
                                onStop = { stopService(Intent(this@MainActivity, FloatingButtonService::class.java)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            DictionaryUpdateCard(
                                installedVersion = installedVersion,
                                wifiOnly = wifiOnly,
                                onToggleWifi = {
                                    wifiOnly = it
                                    prefs.edit().putBoolean("wifi_only", it).apply()
                                },
                                onManualCheck = {
                                    DictionaryUpdater.checkManually(this@MainActivity, wifiOnly)
                                    installedVersion = prefs.getString("installed_release_tag", installedVersion) ?: installedVersion
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Ricerca di prova
                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("RICERCA RAPIDA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = {
                                        query = it
                                        val cleanW = it.trim()
                                        if (cleanW.length >= 3 && Dictionary.find(this@MainActivity, cleanW) != null && cleanW !in recentWords) {
                                            recentWords = (listOf(cleanW) + recentWords).take(5)
                                        }
                                    },
                                    label = { Text("Cerca una parola") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (recentWords.isNotEmpty()) {
                                    @OptIn(ExperimentalLayoutApi::class)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        recentWords.forEach { w ->
                                            AssistChip(onClick = { query = w }, label = { Text(w) })
                                        }
                                    }
                                }

                                if (result != null) {
                                    Text(result.word, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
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
                                    Text(result.definition, style = MaterialTheme.typography.bodyLarge)

                                    if (result.synonyms.isNotEmpty()) {
                                        Text("Sinonimi e termini affini (tocca per cercare):", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                                        result.examples.take(3).forEach { Text("“$it”", style = MaterialTheme.typography.bodyMedium) }
                                    }

                                    if (result.encyclopedia.isNotBlank()) {
                                        HorizontalDivider()
                                        Text(result.encyclopedia, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else if (query.isNotBlank()) {
                                    Text("Nessun risultato offline. Puoi cercarla online qui sotto.")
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
                                            onClick = { openUrl("https://www.jw.org/it/ricerca/?q=$encoded") },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("JW.ORG") }
                                        FilledTonalButton(
                                            onClick = { openUrl("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded") },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Biblioteca") }
                                    }
                                }
                            }
                        }

                        // Come si usa
                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("COME SI USA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text("1. In JW Library (e in altre app), tieni premuta la parola che vuoi cercare.")
                                Text("2. Tocca Copia nel menu.")
                                Text("3. Tocca il libro rosso: la scheda appare sopra l’app che stai usando.")
                                Text("4. Tocca un sinonimo per approfondirlo o Chiudi per tornare alla lettura.")
                            }
                        }

                        // Riquadro discreto: Offerto da JW Notizie
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().clickable { openUrl("https://t.me/jwnotizie") }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("📖", style = MaterialTheme.typography.titleMedium)
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            "Offerto da JW Notizie",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            "Leggi, ascolta, scopri · Tocca per aprire il canale Telegram",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text("↗", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }

                        // Note legali e licenze open
                        Text(
                            "Database offline basato su dati liberi Wikizionario (licenza CC BY-SA 4.0). I collegamenti esterni aprono i rispettivi siti ufficiali nel browser senza copiare contenuti protetti.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        overlayGranted = Settings.canDrawOverlays(this)
    }
}

@Composable
private fun FloatingControlCard(
    overlayGranted: Boolean,
    onGrantOrStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("PULSANTE MOBILE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(
                if (overlayGranted) "Finestra mobile autorizzata e pronta."
                else "Serve il permesso 'Mostra sopra altre app'.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onGrantOrStart, modifier = Modifier.weight(1f)) {
                    Text(if (overlayGranted) "Attiva" else "Autorizza")
                }
                OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
                    Text("Disattiva")
                }
            }
        }
    }
}

@Composable
private fun DictionaryUpdateCard(
    installedVersion: String,
    wifiOnly: Boolean,
    onToggleWifi: (Boolean) -> Unit,
    onManualCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("DIZIONARIO OFFLINE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Versione: $installedVersion", style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Solo Wi-Fi", style = MaterialTheme.typography.bodySmall)
                Switch(checked = wifiOnly, onCheckedChange = onToggleWifi)
            }
            Button(onClick = onManualCheck, modifier = Modifier.fillMaxWidth()) {
                Text("Aggiorna dizionario")
            }
        }
    }
}
