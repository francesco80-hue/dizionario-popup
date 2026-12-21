package it.francesco.dizionariopopup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private var overlayGranted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overlayGranted = Settings.canDrawOverlays(this)
        DictionaryUpdater.autoCheck(this)

        setContent {
            MaterialTheme {
                val prefs = remember { getSharedPreferences("dictionary_update_settings", Context.MODE_PRIVATE) }
                var wifiOnly by remember { mutableStateOf(prefs.getBoolean("wifi_only", true)) }
                var installedVersion by remember { mutableStateOf(prefs.getString("installed_release_tag", "Base (integrato)") ?: "Base (integrato)") }
                var query by remember { mutableStateOf("") }
                val result = remember(query, installedVersion) { Dictionary.find(this, query) }

                Scaffold { padding ->
                    Column(
                        Modifier
                            .padding(padding)
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Dizionario Popup", style = MaterialTheme.typography.headlineLarge)
                        Text("Consulta le parole mentre leggi, senza interrompere la lettura. Il dizionario funziona offline; gli approfondimenti online sono facoltativi. Nessun account o pubblicità.")
                        HorizontalDivider()

                        Text("PULSANTE MOBILE", style = MaterialTheme.typography.titleMedium)
                        Text(if (overlayGranted) "Permesso finestra mobile autorizzato." else "Per mostrare l'icona sopra JW Library serve il permesso Android 'Mostra sopra altre app'.")
                        Button(onClick = {
                            if (!Settings.canDrawOverlays(this@MainActivity)) {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                            } else {
                                ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, FloatingButtonService::class.java))
                            }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (overlayGranted) "Attiva icona mobile" else "Concedi permesso")
                        }
                        OutlinedButton(onClick = {
                            stopService(Intent(this@MainActivity, FloatingButtonService::class.java))
                        }, modifier = Modifier.fillMaxWidth()) { Text("Disattiva icona mobile") }

                        HorizontalDivider()
                        Text("AGGIORNAMENTO DIZIONARIO", style = MaterialTheme.typography.titleMedium)
                        Text("Versione installata: $installedVersion", style = MaterialTheme.typography.bodySmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Scarica solo con Wi-Fi")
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

                        HorizontalDivider()
                        Text("COME SI USA")
                        Text("1. In JW Library, tieni premuta la parola che vuoi cercare.")
                        Text("2. Tocca Copia nel menu.")
                        Text("3. Tocca il libro rosso: la scheda appare sopra l’app che stai usando.")
                        Text("4. Tocca Chiudi per continuare la lettura.")
                        Text("Puoi spostare il pulsante rosso trascinandolo sul bordo dello schermo.")

                        HorizontalDivider()
                        Text("RICERCA DI PROVA", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Cerca una parola") }, modifier = Modifier.fillMaxWidth())
                        if (result != null) {
                            Text(result.word, style = MaterialTheme.typography.headlineMedium)
                            if (result.pos.isNotBlank()) Text("(${result.pos})", style = MaterialTheme.typography.labelLarge)
                            Text(result.definition)
                            if (result.synonyms.isNotEmpty()) Text("Sinonimi: " + result.synonyms.joinToString(", "))
                            if (result.examples.isNotEmpty()) Text("Esempio: " + result.examples.first())
                            if (result.encyclopedia.isNotBlank()) Text(result.encyclopedia, style = MaterialTheme.typography.bodySmall)
                        } else if (query.isNotBlank()) {
                            Text("Nessun risultato. Prova un'altra parola.")
                        }
                        Text("Google, Wikipedia e altre fonti si aprono solo su richiesta e richiedono Internet. Il dizionario continua a funzionare offline.", style = MaterialTheme.typography.bodySmall)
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
