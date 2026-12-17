package com.voxora.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val VoxoraBackground = Color(0xFF0B1118)
private val VoxoraPanel = Color(0xFF111C26)
private val VoxoraPanelAlt = Color(0xFF172431)
private val VoxoraAccent = Color(0xFF31D0B0)
private val VoxoraText = Color(0xFFE9F0F5)
private val VoxoraMuted = Color(0xFF90A2B1)
private val VoxoraDanger = Color(0xFFFF6B74)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(platform: VoxoraPlatform) {
    val scope = rememberCoroutineScope()
    var engineReady by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var modelStatus by remember { mutableStateOf("Loading the embedded Persian-English model…") }
    var status by remember { mutableStateOf("Preparing offline engine") }
    var selectedLanguage by remember { mutableStateOf("Auto") }
    var recording by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var committedText by remember { mutableStateOf("") }
    var partialText by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    var wordCount by remember { mutableStateOf(0) }

    val languageCodes = when (selectedLanguage) {
        "Persian" -> "fa"
        "English" -> "en"
        else -> "fa,en"
    }

    fun refreshTranscript() {
        transcript = listOf(committedText, partialText).filter { it.isNotBlank() }.joinToString(" ").trim()
        wordCount = transcript.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    fun acceptEvents(raw: String) {
        TranscriptParser.events(raw).forEach { event ->
            when (event.type) {
                "commit" -> {
                    if (event.words.isNotEmpty()) {
                        committedText = listOf(committedText, TranscriptParser.joinWords(event.words))
                            .filter { it.isNotBlank() }.joinToString(" ")
                    }
                    partialText = ""
                }
                "replace" -> {
                    committedText = TranscriptParser.joinWords(event.words)
                    partialText = ""
                }
                "partial" -> partialText = TranscriptParser.joinWords(event.words)
            }
        }
        refreshTranscript()
    }

    LaunchedEffect(platform) {
        loading = true
        modelStatus = "Loading the embedded Persian-English model…"
        status = "Preparing offline engine"
        val result = withContext(Dispatchers.IO) { runCatching { platform.loadModels() } }
        result.onSuccess { raw ->
            val languages = TranscriptParser.modelLanguages(raw).orEmpty()
            if (languages.contains("fa") && languages.contains("en")) {
                engineReady = true
                modelStatus = "Ready · Persian + English · stored on this device"
                status = "Ready to transcribe"
            } else {
                engineReady = false
                modelStatus = TranscriptParser.modelError(raw)?.let { "Model setup failed: $it" }
                    ?: "The bundled model did not report both Persian (fa) and English (en). Found: ${languages.joinToString()}"
                status = "Engine unavailable"
            }
        }.onFailure { error ->
            engineReady = false
            modelStatus = "Model setup failed: ${error.message ?: "unknown error"}"
            status = "Engine unavailable"
        }
        loading = false
    }

    suspend fun startRecording() {
        if (!engineReady || recording || working) return
        working = true
        status = "Starting microphone…"
        try {
            val start = withContext(Dispatchers.Default) { platform.startSession(languageCodes) }
            if (start != "OK") error(start)
            committedText = ""
            partialText = ""
            refreshTranscript()
            val started = platform.startMicrophone { pcm ->
                val events = runCatching { platform.pushAudio(pcm) }
                    .getOrElse { "[{\"type\":\"error\",\"message\":\"${it.message ?: "Audio processing failed"}\"}]" }
                scope.launch { acceptEvents(events) }
            }
            if (!started) {
                withContext(Dispatchers.Default) { platform.finishSession() }
                status = "Microphone permission was not granted"
                working = false
                return
            }
            recording = true
            status = "Listening · Audio is processed locally"
        } catch (error: Throwable) {
            status = "Could not start recording: ${error.message ?: "unknown error"}"
            recording = false
        } finally {
            working = false
        }
    }

    suspend fun stopRecording() {
        if (!recording) return
        working = true
        status = "Finalizing the current sentence…"
        try {
            platform.stopMicrophone()
            val finalEvents = withContext(Dispatchers.Default) { platform.finishSession() }
            acceptEvents(finalEvents)
            recording = false
            status = "Transcription complete · Nothing was uploaded"
        } catch (error: Throwable) {
            status = "Could not finish recording: ${error.message ?: "unknown error"}"
            recording = false
        } finally {
            working = false
        }
    }

    suspend fun transcribeFile() {
        if (!engineReady || recording || working) return
        working = true
        status = "Choose an uncompressed WAV file…"
        try {
            val bytes = platform.pickWavFile()
            if (bytes == null) {
                status = "File selection cancelled"
                return
            }
            status = "Decoding audio locally…"
            val pcm = withContext(Dispatchers.Default) { WavDecoder.decode(bytes) }
            status = "Transcribing audio…"
            val raw = withContext(Dispatchers.Default) { platform.transcribeFile(pcm, languageCodes) }
            val text = TranscriptParser.fileTranscript(raw)
            committedText = text
            partialText = ""
            refreshTranscript()
            status = "File transcription complete · ${pcm.size / 16_000}s of audio samples processed"
        } catch (error: Throwable) {
            status = "File transcription failed: ${error.message ?: "unknown error"}"
        } finally {
            working = false
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = VoxoraAccent,
            onPrimary = Color(0xFF061712),
            background = VoxoraBackground,
            surface = VoxoraPanel,
            onSurface = VoxoraText,
            onBackground = VoxoraText,
            secondary = Color(0xFF8A9CAA),
            error = VoxoraDanger,
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = VoxoraBackground) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(14.dp), color = VoxoraAccent, modifier = Modifier.size(42.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("V", color = Color(0xFF071A16), fontSize = 25.sp, fontFamily = FontFamily.SansSerif)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Voxora", color = VoxoraText, fontSize = 25.sp)
                            Text("ON-DEVICE SPEECH RECOGNITION", color = VoxoraMuted, fontSize = 9.sp, letterSpacing = 1.2.sp)
                        }
                    }
                    Surface(shape = CircleShape, color = if (engineReady) Color(0xFF153B35) else VoxoraPanelAlt) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(if (engineReady) VoxoraAccent else VoxoraMuted, CircleShape))
                            Spacer(Modifier.width(7.dp))
                            Text(if (engineReady) "OFFLINE READY" else "INITIALIZING", color = if (engineReady) VoxoraAccent else VoxoraMuted, fontSize = 10.sp)
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = VoxoraPanel),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Live dictation", color = VoxoraText, fontSize = 20.sp)
                        Spacer(Modifier.height(5.dp))
                        Text("Speak naturally. Your voice never leaves this device.", color = VoxoraMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("Auto", "Persian", "English").forEach { language ->
                                FilterChip(
                                    selected = selectedLanguage == language,
                                    onClick = { if (!recording && !working) selectedLanguage = language },
                                    label = { Text(language, fontSize = 12.sp) },
                                    enabled = !recording && !working,
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Surface(
                            onClick = {
                                scope.launch { if (recording) stopRecording() else startRecording() }
                            },
                            enabled = engineReady && !working,
                            shape = CircleShape,
                            color = if (recording) Color(0xFF4A2029) else VoxoraAccent,
                            modifier = Modifier.size(104.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (loading || working) {
                                    CircularProgressIndicator(modifier = Modifier.size(35.dp), color = if (recording) VoxoraDanger else Color(0xFF071A16), strokeWidth = 3.dp)
                                } else {
                                    Text(if (recording) "■" else "●", fontSize = 34.sp, color = if (recording) VoxoraDanger else Color(0xFF071A16))
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            when {
                                recording -> "TAP TO STOP"
                                working -> "PLEASE WAIT"
                                else -> "TAP TO RECORD"
                            },
                            color = if (recording) VoxoraDanger else VoxoraMuted,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Surface(color = VoxoraPanelAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("●", color = if (recording) VoxoraAccent else VoxoraMuted, fontSize = 12.sp)
                                Spacer(Modifier.width(9.dp))
                                Text(status, color = VoxoraMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(modelStatus, color = if (engineReady) VoxoraAccent else VoxoraMuted, fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }

                Spacer(Modifier.height(18.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = VoxoraPanel),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Text("Transcript", color = VoxoraText, fontSize = 18.sp)
                                Text("$wordCount words · Stored locally", color = VoxoraMuted, fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = { scope.launch { transcribeFile() } }, enabled = engineReady && !recording && !working) {
                                Text("Open WAV", fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = transcript,
                            onValueChange = { transcript = it; committedText = it; partialText = ""; wordCount = it.split(Regex("\\s+")).count { word -> word.isNotBlank() } },
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            placeholder = { Text("Your words will appear here…", color = VoxoraMuted) },
                            textStyle = TextStyle(color = VoxoraText, fontSize = 15.sp, lineHeight = 24.sp),
                            shape = RoundedCornerShape(14.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { if (transcript.isNotBlank()) platform.copyToClipboard(transcript) },
                                enabled = transcript.isNotBlank(),
                                modifier = Modifier.weight(1f),
                            ) { Text("Copy text") }
                            OutlinedButton(
                                onClick = {
                                    committedText = ""
                                    partialText = ""
                                    transcript = ""
                                    wordCount = 0
                                },
                                enabled = transcript.isNotBlank() && !recording,
                                modifier = Modifier.weight(1f),
                            ) { Text("Clear") }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Persian + English", color = VoxoraMuted, fontSize = 11.sp)
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.width(3.dp).height(3.dp).background(VoxoraMuted, CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Text("No network permission", color = VoxoraMuted, fontSize = 11.sp)
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.width(3.dp).height(3.dp).background(VoxoraMuted, CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Text("GPL-3.0-or-later", color = VoxoraMuted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
