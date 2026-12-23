package ai.astra.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val AstraBackground = Color(0xFF070B14)
private val AstraPanel = Color(0xFF101827)
private val AstraPanelRaised = Color(0xFF152236)
private val AstraCyan = Color(0xFF55E6F2)
private val AstraBlue = Color(0xFF648CFF)
private val AstraText = Color(0xFFEAF2FF)
private val AstraMuted = Color(0xFF91A2B9)

private val AstraColors = darkColorScheme(
    primary = AstraCyan,
    onPrimary = Color(0xFF041117),
    secondary = AstraBlue,
    background = AstraBackground,
    onBackground = AstraText,
    surface = AstraPanel,
    onSurface = AstraText,
    surfaceVariant = AstraPanelRaised,
    onSurfaceVariant = AstraMuted,
    outline = Color(0xFF2B3B52)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AstraScreen(this) }
    }
}

@Composable
private fun AstraScreen(activity: MainActivity) {
    var obliterated by remember { mutableStateOf(false) }
    var reasoning by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("Choose a local model to get started.") }
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var modelReady by remember { mutableStateOf(false) }
    var modelLoaded by remember { mutableStateOf(false) }
    var selectedOnlineAi by remember { mutableStateOf("On-device Qwen") }
    var aiMenuExpanded by remember { mutableStateOf(false) }

    val filename = if (obliterated) "Qwen3.5-9B-OBLITERATED.Q4_K_M.gguf" else "Qwen3.5-9B-Q4_K_M.gguf"
    val url = if (obliterated) {
        "https://huggingface.co/mradermacher/Qwen3.5-9B-OBLITERATED-GGUF/resolve/main/Qwen3.5-9B-OBLITERATED.Q4_K_M.gguf"
    } else {
        "https://huggingface.co/SoAIHQ/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_K_M.gguf"
    }
    val modelFile = File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "models/$filename")
    LaunchedEffect(modelFile.absolutePath) {
        modelReady = isValidGguf(modelFile)
        modelLoaded = false
    }

    MaterialTheme(colorScheme = AstraColors) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0D1A2B), AstraBackground, Color(0xFF080D18))))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                Brush.linearGradient(listOf(AstraCyan, AstraBlue)),
                                RoundedCornerShape(15.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("A", color = Color(0xFF06111D), fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineMedium)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ASTRA", color = AstraText, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                        Text("PERSONAL AI SYSTEM", color = AstraCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .background(Color(0xFF102A2D), CircleShape)
                            .border(1.dp, Color(0xFF24535A), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("LOCAL", color = AstraCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Your intelligence.", color = AstraText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Private on-device AI, built around your workflow.", color = AstraMuted, style = MaterialTheme.typography.bodyMedium)
                }

                AstraPanelCard(title = "BEHAVIOR", subtitle = "Tune how Astra responds") {
                    SettingLine(
                        title = "Reasoning mode",
                        description = "Ask the model to think through responses.",
                        checked = reasoning,
                        onCheckedChange = { reasoning = it }
                    )
                    HorizontalDivider(color = Color(0xFF26364B))
                    SettingLine(
                        title = "Obliterated model",
                        description = "Use the alternate Qwen model when enabled.",
                        checked = obliterated,
                        onCheckedChange = {
                            obliterated = it
                            modelReady = false
                            modelLoaded = false
                            answer = ""
                            status = if (it) "Selected obliterated Qwen. Download and load it to continue." else "Selected standard Qwen. Download and load it to continue."
                        }
                    )
                }

                AstraPanelCard(title = "LOCAL MODEL", subtitle = "Run Qwen directly on this device") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Qwen 3.5 · 9B", color = AstraText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("GGUF · Q4_K_M", color = AstraCyan, style = MaterialTheme.typography.labelMedium)
                        }
                        Box(
                            modifier = Modifier
                                .background(AstraPanelRaised, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text("~5.8 GB", color = AstraText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text(
                        "Make sure your phone has enough free storage and memory. Large models may not run on every device.",
                        color = AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = {
                            busy = true
                            modelReady = false
                            modelLoaded = false
                            status = "Starting model download…"
                            modelFile.parentFile?.mkdirs()
                            if (modelFile.exists()) modelFile.delete()
                            activity.lifecycleScope.launch {
                                try {
                                    val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                    val request = DownloadManager.Request(Uri.parse(url))
                                        .setTitle("Astra Qwen model")
                                        .setDescription("Downloading $filename (large file)")
                                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                                        .setAllowedOverMetered(true)
                                        .setAllowedOverRoaming(false)
                                        .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, "models/$filename")
                                    val id = manager.enqueue(request)
                                    var finished = false
                                    while (!finished) {
                                        val result = withContext(Dispatchers.IO) {
                                            manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                                                if (!cursor.moveToFirst()) null else {
                                                    val state = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                                                    val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                                                    val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                                                    val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                                                    Triple(state, if (total > 0) (downloaded * 100 / total).toInt() else -1, reason)
                                                }
                                            }
                                        }
                                        when (result?.first) {
                                            DownloadManager.STATUS_SUCCESSFUL -> {
                                                modelReady = isValidGguf(modelFile)
                                                status = if (modelReady) "Download verified. You can load the model." else "Download finished, but the file is incomplete or invalid. Please download again."
                                                finished = true
                                            }
                                            DownloadManager.STATUS_FAILED -> {
                                                status = "Download failed (code ${result.third}). Check your connection and try again."
                                                finished = true
                                            }
                                            DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> {
                                                status = if (result.second >= 0) "Downloading model… ${result.second}%" else "Downloading model…"
                                            }
                                            else -> status = "Waiting for download…"
                                        }
                                        if (!finished) delay(1000)
                                    }
                                } catch (e: Exception) {
                                    status = "Download error: ${e.message ?: "unknown error"}"
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text("Download selected model", modifier = Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            busy = true
                            status = "Loading model…"
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                val ok = runCatching { NativeLlama.load(modelFile.absolutePath) }.getOrDefault(false)
                                withContext(Dispatchers.Main) {
                                    modelLoaded = ok
                                    status = if (ok) "Model loaded. Ready to chat." else "Model load failed; check the download, storage, and available RAM."
                                    busy = false
                                }
                            }
                        },
                        enabled = modelReady && !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text("Load model", modifier = Modifier.padding(vertical = 3.dp))
                    }
                }

                AstraPanelCard(title = "CHAT", subtitle = "Talk to your local model") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 240.dp, max = 380.dp)
                            .background(Color(0xFF0B1421), RoundedCornerShape(14.dp))
                            .border(1.dp, Color(0xFF263B52), RoundedCornerShape(14.dp))
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("ASTRA RESPONSE", color = AstraCyan, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            Box {
                                TextButton(
                                    onClick = { aiMenuExpanded = true },
                                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(selectedOnlineAi, color = AstraCyan, style = MaterialTheme.typography.labelSmall)
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose AI", tint = AstraCyan)
                                }
                                DropdownMenu(
                                    expanded = aiMenuExpanded,
                                    onDismissRequest = { aiMenuExpanded = false }
                                ) {
                                    listOf("On-device Qwen", "DeepSeek", "Qwen Chat", "Gemini", "Claude", "Kimi").forEach { aiName ->
                                        DropdownMenuItem(
                                            text = { Text(aiName) },
                                            onClick = {
                                                selectedOnlineAi = aiName
                                                aiMenuExpanded = false
                                                status = if (aiName == "On-device Qwen") "Selected local Qwen model." else "$aiName selected. Website access is free where offered; direct in-app replies need an official free API or supported sign-in integration."
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (answer.isBlank()) {
                            Text(
                                "Astra's replies will appear here.",
                                color = AstraMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            Text(answer, color = AstraText, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        label = { Text("Message Astra") },
                        placeholder = { Text("What would you like help with?") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        shape = RoundedCornerShape(13.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AstraCyan,
                            unfocusedBorderColor = Color(0xFF33445B),
                            focusedLabelColor = AstraCyan,
                            cursorColor = AstraCyan
                        )
                    )
                    Button(
                        enabled = !busy && modelLoaded && prompt.isNotBlank(),
                        onClick = {
                            busy = true
                            val currentPrompt = prompt
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                val result = runCatching {
                                    NativeLlama.generate(
                                        (if (reasoning) "Think carefully and reason step by step.\n" else "") + currentPrompt,
                                        768
                                    )
                                }.getOrElse { "Inference error: ${it.message ?: "unknown error"}" }
                                withContext(Dispatchers.Main) {
                                    answer = result
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text("Send message", modifier = Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold)
                    }
                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Astra is working…", color = AstraCyan, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                AstraPanelCard(title = "ONLINE MODELS", subtitle = "Cloud provider connections") {
                    Text("Claude  ·  GPT  ·  Gemini 3.1 Pro", color = AstraText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "These providers are not connected in this build. Secure provider access will be needed before they can respond.",
                        color = AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0C1420), RoundedCornerShape(12.dp))
                        .border(1.dp, Color(0xFF26364B), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Box(Modifier.size(7.dp).background(AstraCyan, CircleShape))
                    Text(status, color = AstraMuted, style = MaterialTheme.typography.bodySmall)
                }
                Text("ASTRA AI  •  ON-DEVICE INTELLIGENCE", color = Color(0xFF53657D), style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun AstraPanelCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF263A52), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = AstraPanel),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = AstraCyan, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(subtitle, color = AstraMuted, style = MaterialTheme.typography.bodySmall)
            }
            content()
        }
    }
}

@Composable
private fun SettingLine(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = AstraText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(description, color = AstraMuted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}


private fun isValidGguf(file: File): Boolean {
    if (!file.isFile || file.length() < 1_000_000_000L) return false
    return runCatching {
        file.inputStream().use { input ->
            val magic = ByteArray(4)
            input.read(magic) == 4 &&
                magic[0] == 'G'.code.toByte() &&
                magic[1] == 'G'.code.toByte() &&
                magic[2] == 'U'.code.toByte() &&
                magic[3] == 'F'.code.toByte()
        }
    }.getOrDefault(false)
}
