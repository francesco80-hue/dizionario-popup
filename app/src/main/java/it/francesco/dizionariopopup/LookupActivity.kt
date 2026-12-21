package it.francesco.dizionariopopup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import kotlinx.coroutines.delay

class LookupActivity : ComponentActivity() {
    private var shownForCurrentIntent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFinishOnTouchOutside(true)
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

        setContent {
            val dark = isSystemInDarkTheme()
            val colors = if (dark) {
                darkColorScheme(
                    primary = Color(0xFF60A5FA),
                    surface = Color(0xFF141A24),
                    surfaceVariant = Color(0xFF24344A)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF114A82),
                    surface = Color(0xFFFCFDFF),
                    surfaceVariant = Color(0xFFEFF6FF)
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
                Surface(shape = RoundedCornerShape(22.dp)) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 580.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                entry?.word ?: currentWord.ifBlank { "Nessuna parola copiata" },
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (entry != null) {
                                Button(
                                    onClick = {
                                        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Definizione", "${entry.word}: ${entry.definition}"))
                                        copiedFeedback = true
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (copiedFeedback) Color(0xFF16A34A) else MaterialTheme.colorScheme.primary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (copiedFeedback) "✓ Copiato" else "Copia definizione", style = MaterialTheme.typography.labelMedium)
                                }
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
                            Text(entry.definition)

                            if (entry.synonyms.isNotEmpty()) {
                                Text("Sinonimi e termini affini (tocca per cercare)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    entry.synonyms.distinct().take(15).forEach { syn ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.clickable { currentWord = syn }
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
                            Text(if (currentWord.isBlank()) "Copia prima una singola parola in JW Library o in un'altra app, poi tocca l'icona blu." else "La parola '$currentWord' non è presente nel dizionario offline.")
                        }

                        if (searchTerm.isNotBlank()) {
                            val encoded = Uri.encode(searchTerm)
                            HorizontalDivider()
                            Text("APPROFONDISCI ONLINE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { openUrl("https://www.google.com/search?q=" + Uri.encode("$searchTerm significato")) },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Google") }
                                Button(
                                    onClick = { openUrl("https://www.jw.org/it/cerca/?q=$encoded") },
                                    modifier = Modifier.weight(1f)
                                ) { Text("JW.ORG") }
                            }
                            OutlinedButton(
                                onClick = { openUrl("https://wol.jw.org/it/wol/s/r6/lp-i?q=$encoded") },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Biblioteca Online (WOL)") }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { finish() }) { Text("✕ Chiudi") }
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
