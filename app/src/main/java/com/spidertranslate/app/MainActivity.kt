package com.spidertranslate.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.TranslateLanguage

private data class Language(val label: String, val code: String)

private val languages = listOf(
    Language("English", TranslateLanguage.ENGLISH),
    Language("Hindi", TranslateLanguage.HINDI),
    Language("Spanish", TranslateLanguage.SPANISH),
    Language("French", TranslateLanguage.FRENCH),
    Language("German", TranslateLanguage.GERMAN),
    Language("Italian", TranslateLanguage.ITALIAN),
    Language("Portuguese", TranslateLanguage.PORTUGUESE),
    Language("Russian", TranslateLanguage.RUSSIAN),
    Language("Japanese", TranslateLanguage.JAPANESE),
    Language("Korean", TranslateLanguage.KOREAN),
    Language("Chinese", TranslateLanguage.CHINESE),
    Language("Arabic", TranslateLanguage.ARABIC),
    Language("Bengali", TranslateLanguage.BENGALI),
    Language("Gujarati", TranslateLanguage.GUJARATI),
    Language("Marathi", TranslateLanguage.MARATHI),
    Language("Tamil", TranslateLanguage.TAMIL),
    Language("Telugu", TranslateLanguage.TELUGU),
    Language("Urdu", TranslateLanguage.URDU),
    Language("Turkish", TranslateLanguage.TURKISH),
    Language("Dutch", TranslateLanguage.DUTCH)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SpiderTranslateScreen() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpiderTranslateScreen() {
    var source by remember { mutableStateOf(languages.first { it.code == TranslateLanguage.ENGLISH }) }
    var target by remember { mutableStateOf(languages.first { it.code == TranslateLanguage.HINDI }) }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Translation models download automatically when needed.") }
    var busy by remember { mutableStateOf(false) }
    var sourceExpanded by remember { mutableStateOf(false) }
    var targetExpanded by remember { mutableStateOf(false) }
    var translator by remember { mutableStateOf<Translator?>(null) }
    val clipboard = LocalClipboardManager.current

    DisposableEffect(source.code, target.code) {
        translator?.close()
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(source.code)
            .setTargetLanguage(target.code)
            .build()
        val newTranslator = Translation.getClient(options)
        translator = newTranslator
        onDispose {
            newTranslator.close()
            if (translator === newTranslator) translator = null
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF8B7CFF),
            secondary = Color(0xFF50D8C2),
            background = Color(0xFF0B0D14),
            surface = Color(0xFF171A26)
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B0D14)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Translate, null, tint = Color(0xFF8B7CFF), modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("SPIDER", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Text(" TRANSLATE", fontSize = 26.sp, fontWeight = FontWeight.Light, color = Color(0xFF8B7CFF))
                }
                Text("Your words, across languages", color = Color.LightGray, fontSize = 13.sp)
                Spacer(Modifier.height(28.dp))

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) {
                        LanguagePicker("From", source.label, sourceExpanded, { sourceExpanded = it }) {
                            source = it; output = ""
                        }
                    }
                    IconButton(onClick = {
                        val oldSource = source
                        source = target
                        target = oldSource
                        output = ""
                    }) {
                        Icon(Icons.Default.SwapHoriz, "Swap languages", tint = Color(0xFF50D8C2))
                    }
                    Box(Modifier.weight(1f)) {
                        LanguagePicker("To", target.label, targetExpanded, { targetExpanded = it }) {
                            target = it; output = ""
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF171A26)),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Text("TEXT TO TRANSLATE", color = Color(0xFFAAA6C8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 17.sp, lineHeight = 25.sp),
                            decorationBox = { inner ->
                                Box {
                                    if (input.isEmpty()) Text("Type or paste your text here…", color = Color.Gray, fontSize = 16.sp)
                                    inner()
                                }
                            }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { input = ""; output = "" }) { Text("Clear") }
                            Text("${input.length}/5000", color = Color.Gray, modifier = Modifier.align(Alignment.CenterVertically), fontSize = 11.sp)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        val active = translator
                        if (input.isBlank()) {
                            status = "Please enter some text first."
                        } else if (active == null) {
                            status = "Translator is preparing. Try again."
                        } else {
                            busy = true
                            output = ""
                            status = "Preparing language model…"
                            active.downloadModelIfNeeded(DownloadConditions.Builder().build())
                                .addOnSuccessListener {
                                    status = "Translating…"
                                    active.translate(input.trim())
                                        .addOnSuccessListener { result ->
                                            output = result
                                            status = "Translation complete"
                                            busy = false
                                        }
                                        .addOnFailureListener { error ->
                                            status = "Translation failed: ${error.localizedMessage ?: "Unknown error"}"
                                            busy = false
                                        }
                                }
                                .addOnFailureListener { error ->
                                    status = "Model download failed. Check your internet connection."
                                    busy = false
                                }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7565E8))
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    else {
                        Icon(Icons.Default.Translate, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Translate Now", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(status, color = Color(0xFFB7B4C8), fontSize = 12.sp)

                if (output.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF172923)),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("TRANSLATION", color = Color(0xFF50D8C2), fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                IconButton(onClick = { clipboard.setText(AnnotatedString(output)) }) {
                                    Icon(Icons.Default.ContentCopy, "Copy translation", tint = Color(0xFF50D8C2))
                                }
                            }
                            Text(output, color = Color.White, fontSize = 18.sp, lineHeight = 27.sp)
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                Text("Powered by on-device ML Kit translation", color = Color.Gray, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun LanguagePicker(
    title: String,
    selected: String,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    onSelected: (Language) -> Unit
) {
    Column {
        Text(title, color = Color.Gray, fontSize = 11.sp)
        Spacer(Modifier.height(5.dp))
        OutlinedButton(
            onClick = { onExpanded(true) },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            shape = RoundedCornerShape(13.dp)
        ) {
            Text(selected, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpanded(false) }) {
            languages.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.label) },
                    onClick = {
                        onSelected(language)
                        onExpanded(false)
                    }
                )
            }
        }
    }
}
