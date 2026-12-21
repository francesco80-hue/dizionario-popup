package it.francesco.dizionariopopup

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class LookupActivity : ComponentActivity() {
    private var shownForCurrentIntent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        if (!intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) showLookup()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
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
        val word = selected.split(Regex("\\s+")).firstOrNull().orEmpty()
            .trim(' ', '.', ',', ';', ':', '!', '?', '“', '”', '"', '(', ')', '[', ']')
        val entry = Dictionary.find(this, word)
        val searchTerm = entry?.word ?: word

        setContent {
            var showMoreSources by remember { mutableStateOf(false) }

            MaterialTheme {
                Surface {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 580.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(entry?.word ?: word.ifBlank { "Nessuna parola copiata" }, style = MaterialTheme.typography.headlineMedium)

                        if (entry != null) {
                            if (entry.pos.isNotBlank()) {
                                Text(entry.pos, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Text("VOCABOLARIO", style = MaterialTheme.typography.labelLarge)
                            Text(entry.definition)

                            if (entry.synonyms.isNotEmpty()) {
                                Text("Sinonimi e termini affini", style = MaterialTheme.typography.titleSmall)
                                Text(entry.synonyms.joinToString(" · "))
                            }
                            if (entry.examples.isNotEmpty()) {
                                Text("Esempi", style = MaterialTheme.typography.titleSmall)
                                entry.examples.forEach { Text("“$it”") }
                            }
                            if (entry.encyclopedia.isNotBlank()) {
                                HorizontalDivider()
                                Text("PRONUNCIA ED ETIMOLOGIA", style = MaterialTheme.typography.labelLarge)
                                Text(entry.encyclopedia, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Text(if (word.isBlank()) "Copia prima una singola parola in JW Library, poi tocca l'icona D." else "La parola '$word' non è presente nel dizionario offline.")
                        }

                        if (searchTerm.isNotBlank()) {
                            val encoded = Uri.encode(searchTerm)
                            val slug = Uri.encode(searchTerm.lowercase())

                            HorizontalDivider()
                            Text("APPROFONDISCI ONLINE", style = MaterialTheme.typography.labelLarge)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { openUrl("https://google.com") },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Google")
                                }
                                Button(
                                    onClick = { openUrl("https://jw.org") },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("JW.ORG")
                                }
                            }

                            Box(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    onClick = { showMoreSources = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Altre fonti (Wikipedia, Treccani, Zingarelli) ▾")
                                }
                                DropdownMenu(
                                    expanded = showMoreSources,
                                    onDismissRequest = { showMoreSources = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Wikipedia") },
                                        onClick = {
                                            showMoreSources = false
                                            openUrl("https://wikipedia.org")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Treccani (Vocabolario)") },
                                        onClick = {
                                            showMoreSources = false
                                            openUrl("https://treccani.it")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Zingarelli (Zanichelli)") },
                                        onClick = {
                                            showMoreSources = false
                                            openUrl("https://google.com")
                                        }
                                    )
                                }
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { finish() }) { Text("Chiudi") }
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
