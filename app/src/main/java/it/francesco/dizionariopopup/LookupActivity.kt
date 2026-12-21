package it.francesco.dizionariopopup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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

    private fun showLookup(overrideWord: String? = null) {
        val selected = overrideWord ?: if (intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) {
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
            val dark = isSystemInDarkTheme()
            val colors = if (dark) {
                darkColorScheme(
                    primary = Color(0xFF6EA8FE),
                    background = Color(0xFF181B22),
                    surface = Color(0xFF222630),
                    surfaceVariant = Color(0xFF2A3448)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF1652A8),
                    background = Color(0xFFFCFDFF),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFEEF4FD)
                )
            }

            MaterialTheme(colorScheme = colors) {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 580.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                entry?.word ?: word.ifBlank { "Nessuna parola copiata" },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (entry != null) {
                                TextButton(onClick = {
                                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(entry.word, "${entry.word}: ${entry.definition}"))
                                    Toast.makeText(this@LookupActivity, "Definizione copiata", Toast.LENGTH_SHORT).show()
                                }) { Text("Copia") }
                            }
                        }

                        if (entry != null) {
                            if (entry.pos.isNotBlank()) {
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        entry.pos,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text("VOCABOLARIO", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text(entry.definition, style = MaterialTheme.typography.bodyLarge)

                            if (entry.synonyms.isNotEmpty()) {
                                Text("Sinonimi e termini affini (tocca per cercare)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    entry.synonyms.distinct().take(15).forEach { syn ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.clickable { showLookup(syn) }
                                        ) {
                                            Text(syn, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                            if (entry.examples.isNotEmpty()) {
                                Text("Esempi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                entry.examples.take(3).forEach { Text("“$it”") }
                            }
                            if (entry.encyclopedia.isNotBlank()) {
                                HorizontalDivider()
                                Text("PRONUNCIA ED ETIMOLOGIA", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text(entry.encyclopedia, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Text(if (word.isBlank()) "Copia prima una singola parola, poi apri Dizionario Popup." else "La parola '$word' non è presente nel dizionario offline.")
                        }

                        if (searchTerm.isNotBlank()) {
                            val encoded = Uri.encode(searchTerm)
                            HorizontalDivider()
                            Text("APPROFONDISCI ONLINE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { openUrl("https://www.google.com/search?q=" + Uri.encode("$searchTerm significato")) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Google") }
                                Button(
                                    onClick = { openUrl("https://www.jw.org/it/ricerca/?q=$encoded") },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("JW.ORG") }
                                FilledTonalButton(
                                    onClick = { openUrl("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded") },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Biblioteca Online") }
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
