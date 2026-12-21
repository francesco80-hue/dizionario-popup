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
                    primary = Color(0xFFEB5F73),
                    background = Color(0xFF1C191E),
                    surface = Color(0xFF262229),
                    surfaceVariant = Color(0xFF372A30)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFFBE2B41),
                    background = Color(0xFFFFFDFA),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFF9F1F1)
                )
            }

            MaterialTheme(colorScheme = colors) {
                val prefs = remember { getSharedPreferences("dictionary_update_settings", Context.MODE_PRIVATE) }
                var wifiOnly by remember { mutableStateOf(prefs.getBoolean("wifi_only", true)) }
                var installedVersion by remember {
                    mutableStateOf(prefs.getString("installed_release_tag", "Base (integrato)") ?: "Base (integrato)")
                }
                var query by remember { mutableStateOf("") }
                var showMoreSources by remember { mutableStateOf(false) }
                val result = remember(query, installedVersion) { Dictionary.find(this, query) }

                Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
                    Column(
                        Modifier
                            .padding(padding)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            "DIZIONARIO POPUP",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text("Dizionario Popup", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Consulta le parole mentre leggi su JW Library, senza interrompere la lettura. Funziona completamente offline.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("PULSANTE MOBILE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text(
                                    if (overlayGranted) "Permesso finestra mobile autorizzato."
                                    else "Per mostrare l'icona sopra JW Library serve il permesso Android 'Mostra sopra altre app'.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            if (!Settings.canDrawOverlays(this@MainActivity)) {
                                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                            } else {
                                                ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, FloatingButtonService::class.java))
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (overlayGranted) "Attiva icona" else "Concedi permesso")
                                    }
                                    OutlinedButton(
                                        onClick = { stopService(Intent(this@MainActivity, FloatingButtonService::class.java)) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Disattiva")
                                    }
                                }
                            }
                        }

                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("AGGIORNAMENTO DIZIONARIO", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text("Versione database: $installedVersion", style = MaterialTheme.typography.bodySmall)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Scarica solo con Wi-Fi", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = wifiOnly,
                                        onCheckedChange = {
                                            wifiOnly = it
                                            prefs.edit().putBoolean("wifi_only", it).apply()
                                        }
                                    )
                                }
                                Button(
                                    onClick = {
                                        DictionaryUpdater.checkManually(this@MainActivity, wifiOnly)
                                        installedVersion = prefs.getString("installed_release_tag", installedVersion) ?: installedVersion
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Aggiorna dizionario")
                                }
                            }
                        }

                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("RICERCA DI PROVA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    label = { Text("Cerca una parola") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (result != null) {
                                    Text(result.word, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                                    if (result.pos.isNotBlank()) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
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
                                    val slug = Uri.encode(searchTerm.lowercase())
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
                                    }
                                    Box(Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { showMoreSources = true }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Altre fonti (Wikipedia, Treccani, Zingarelli) ▾")
                                        }
                                        DropdownMenu(expanded = showMoreSources, onDismissRequest = { showMoreSources = false }) {
                                            DropdownMenuItem(text = { Text("Wikipedia") }, onClick = {
                                                showMoreSources = false
                                                openUrl("https://it.wikipedia.org/w/index.php?search=$encoded")
                                            })
                                            DropdownMenuItem(text = { Text("Treccani (Vocabolario)") }, onClick = {
                                                showMoreSources = false
                                                openUrl("https://www.treccani.it/vocabolario/$slug/")
                                            })
                                            DropdownMenuItem(text = { Text("Zingarelli (Zanichelli)") }, onClick = {
                                                showMoreSources = false
                                                openUrl("https://www.google.com/search?q=" + Uri.encode("site:dizionaripiu.zanichelli.it OR Zingarelli $searchTerm"))
                                            })
                                        }
                                    }
                                }
                            }
                        }

                        ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("COME SI USA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text("1. In JW Library, tieni premuta la parola che vuoi cercare.")
                                Text("2. Tocca Copia nel menu.")
                                Text("3. Tocca il libro rosso: la scheda appare sopra l’app che stai usando.")
                                Text("4. Tocca un sinonimo per approfondirlo o Chiudi per tornare alla lettura.")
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
    }
}
