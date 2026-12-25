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
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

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

    override fun onDestroy() {
        AstraQwenServer.stop()
        super.onDestroy()
    }
}

@Composable
private fun AstraScreen(activity: MainActivity) {
    var obliterated by remember { mutableStateOf(false) }
    var smallerModel by remember { mutableStateOf(false) }
    var reasoning by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("Choose a local model to get started.") }
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var chatHistory by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var busy by remember { mutableStateOf(false) }
    var modelReady by remember { mutableStateOf(false) }
    var modelLoaded by remember { mutableStateOf(false) }
    var modelBytes by remember { mutableLongStateOf(0L) }
    var selectedOnlineAi by remember { mutableStateOf("On-device Qwen") }
    var aiMenuExpanded by remember { mutableStateOf(false) }
    var showConnectionSettings by remember { mutableStateOf(false) }
    val providerNames = listOf("DeepSeek", "Qwen Chat", "Gemini", "Claude", "Kimi")
    val apiKeys = remember {
        mutableStateMapOf<String, String>().apply {
            providerNames.forEach { put(it, SecureApiKeys.get(activity, it)) }
        }
    }

    val filename = when {
        smallerModel -> "Qwen3.5-4B-Q4_K_M.gguf"
        obliterated -> "Qwen3.5-9B-OBLITERATED.Q4_K_M.gguf"
        else -> "Qwen3.5-9B-Q4_K_M.gguf"
    }
    val url = when {
        smallerModel -> "https://huggingface.co/Canfield/Qwen3.5-4B-Q4_K_M-GGUF/resolve/main/Qwen3.5-4B-Q4_K_M.gguf"
        obliterated -> "https://huggingface.co/mradermacher/Qwen3.5-9B-OBLITERATED-GGUF/resolve/main/Qwen3.5-9B-OBLITERATED.Q4_K_M.gguf"
        else -> "https://huggingface.co/SoAIHQ/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_K_M.gguf"
    }
    val modelFile = File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "models/$filename")
    LaunchedEffect(modelFile.absolutePath) {
        modelBytes = modelFile.length()
        modelLoaded = false
        if (modelFile.exists()) status = "Checking downloaded model file…"
        val verification = withContext(Dispatchers.IO) { verifySelectedModel(modelFile, obliterated, smallerModel) }
        modelReady = verification.first
        modelBytes = modelFile.length()
        if (modelFile.exists()) status = verification.second
    }

    fun downloadModel(use4B: Boolean) {
        if (busy) return
        smallerModel = use4B
        obliterated = false
        modelReady = false
        modelLoaded = false
        answer = ""
        busy = true
        val downloadName = if (use4B) "Qwen3.5-4B-Q4_K_M.gguf" else "Qwen3.5-9B-Q4_K_M.gguf"
        val downloadUrl = if (use4B)
            "https://huggingface.co/Canfield/Qwen3.5-4B-Q4_K_M-GGUF/resolve/main/Qwen3.5-4B-Q4_K_M.gguf"
        else
            "https://huggingface.co/SoAIHQ/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_K_M.gguf"
        val target = File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "models/$downloadName")
        status = "Starting Qwen 3.5 ${if (use4B) "4B" else "9B"} download…"
        target.parentFile?.mkdirs()
        if (target.exists()) target.delete()
        activity.lifecycleScope.launch {
            try {
                val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val request = DownloadManager.Request(Uri.parse(downloadUrl))
                    .setTitle("Astra Qwen 3.5 ${if (use4B) "4B" else "9B"}")
                    .setDescription("Downloading $downloadName")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(false)
                    .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, "models/$downloadName")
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
                                DownloadProgress(state, downloaded, total, reason)
                            }
                        }
                    }
                    when (result?.state) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            status = "Download finished. Verifying Qwen ${if (use4B) "4B" else "9B"}…"
                            val verification = withContext(Dispatchers.IO) { verifySelectedModel(target, false, use4B) }
                            modelReady = verification.first
                            modelBytes = target.length()
                            status = verification.second
                            finished = true
                        }
                        DownloadManager.STATUS_FAILED -> {
                            status = "Download failed (code ${result.reason}). Received ${formatBytes(result.downloaded)} of ${formatBytes(result.total)}."
                            finished = true
                        }
                        DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> {
                            modelBytes = result.downloaded
                            val totalText = if (result.total > 0) formatBytes(result.total) else "unknown total"
                            val percent = if (result.total > 0) " (${(result.downloaded * 100 / result.total).coerceIn(0, 100)}%)" else ""
                            status = "Downloading Qwen ${if (use4B) "4B" else "9B"}… ${formatBytes(result.downloaded)} / $totalText$percent"
                        }
                        else -> status = "Waiting for Qwen download…"
                    }
                    if (!finished) delay(1000)
                }
            } catch (e: Exception) {
                status = "Download error: ${e.message ?: "unknown error"}"
            } finally {
                busy = false
            }
        }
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
                        title = "Qwen 3.5 · 4B model",
                        description = "Use the lighter ~2.71 GB model instead of the 9B model.",
                        checked = smallerModel,
                        onCheckedChange = {
                            smallerModel = it
                            if (it) obliterated = false
                            modelReady = false
                            modelLoaded = false
                            answer = ""
                            status = if (it) "Selected Qwen 3.5 4B. Download and load this smaller model to continue." else "Selected the 9B model. Download and load it to continue."
                        }
                    )
                    HorizontalDivider(color = Color(0xFF26364B))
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
                            if (it) smallerModel = false
                            modelReady = false
                            modelLoaded = false
                            answer = ""
                            status = if (it) "Selected obliterated Qwen 9B. Download and load it to continue." else "Selected standard Qwen 9B. Download and load it to continue."
                        }
                    )
                }

                AstraPanelCard(title = "LOCAL MODEL", subtitle = "Run Qwen directly on this device") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (smallerModel) "Qwen 3.5 · 4B" else "Qwen 3.5 · 9B", color = AstraText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("GGUF · Q4_K_M", color = AstraCyan, style = MaterialTheme.typography.labelMedium)
                        }
                        Box(
                            modifier = Modifier
                                .background(AstraPanelRaised, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(if (smallerModel) "~2.71 GB" else "~5.8 GB", color = AstraText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text(
                        if (smallerModel) "The 4B model downloads separately from the APK. Expected size: about 2.71 GB. It is stored in Astra app data, so the APK size will not increase." else "The 9B model downloads separately from the APK. Expected size: about 5.78 GB. It is stored in Astra app data, so the APK size will not increase.",
                        color = AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Model stored: ${formatBytes(modelFile.length())}${if (modelReady) " · verified" else if (modelFile.exists()) " · not verified" else " · not downloaded"}",
                        color = if (modelReady) AstraCyan else AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Each model has its own download file. Downloading one does not replace or delete the other.", color = AstraMuted, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { downloadModel(true) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(13.dp)
                        ) {
                            Text("Download 4B", modifier = Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { downloadModel(false) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(13.dp)
                        ) {
                            Text("Download 9B", modifier = Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "4B file: ${formatBytes(File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "models/Qwen3.5-4B-Q4_K_M.gguf").length())} stored",
                        color = AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "9B file: ${formatBytes(File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "models/Qwen3.5-9B-Q4_K_M.gguf").length())} stored",
                        color = AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = {
                            busy = true
                            status = "Loading model…"
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                val loadResult = runCatching { AstraQwenServer.start(activity, modelFile.absolutePath) }
                                    .getOrElse { "ASTRA_SERVER_ERROR: ${it.message ?: it.javaClass.simpleName}" }
                                val gpuLoaded = loadResult == "OK_SERVER_GPU"
                                val cpuLoaded = loadResult == "OK_SERVER_CPU"
                                val ok = gpuLoaded || cpuLoaded
                                withContext(Dispatchers.Main) {
                                    modelLoaded = ok
                                    chatHistory = emptyList()
                                    status = when {
                                        gpuLoaded -> "Qwen server is ready with GPU acceleration."
                                        cpuLoaded -> "Qwen server is ready using CPU fallback."
                                        else -> loadResult.removePrefix("ASTRA_SERVER_ERROR: ")
                                    }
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

                AstraPanelCard(title = "CHAT", subtitle = "Choose a local or connected online AI") {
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
                        enabled = !busy && prompt.isNotBlank() && (selectedOnlineAi == "On-device Qwen" && modelLoaded || selectedOnlineAi != "On-device Qwen" && !apiKeys[selectedOnlineAi].isNullOrBlank()),
                        onClick = {
                            busy = true
                            val currentPrompt = prompt.trim()
                            prompt = ""
                            val chosenProvider = selectedOnlineAi
                            val chosenKey = apiKeys[chosenProvider].orEmpty()
                            val previousHistory = chatHistory
                            status = if (chosenProvider == "On-device Qwen") "Running Qwen locally. The first reply may take several minutes…" else "Contacting $chosenProvider…"
                            answer = if (chosenProvider == "On-device Qwen") "Thinking… Qwen's private reasoning is hidden while it prepares the final answer." else ""
                            activity.lifecycleScope.launch(Dispatchers.IO) {
                                val result = runCatching {
                                    if (chosenProvider == "On-device Qwen") {
                                        AstraQwenServer.chat(previousHistory + ("user" to currentPrompt))
                                    } else {
                                        OnlineAiClient.reply(chosenProvider, chosenKey, currentPrompt, reasoning)
                                    }
                                }.getOrElse { "Astra error: " + (it.message ?: it.javaClass.simpleName) }
                                withContext(Dispatchers.Main) {
                                    answer = result
                                    if (chosenProvider == "On-device Qwen" && !result.startsWith("Astra error:")) {
                                        chatHistory = (previousHistory + ("user" to currentPrompt) + ("assistant" to result)).takeLast(14)
                                    }
                                    val failed = result.startsWith("Astra error:") || result.startsWith("Connection error:") || result.startsWith("Could not ") || result.startsWith("Load a model first.") || result.startsWith("That message is too long") || result.startsWith("Prompt evaluation failed")
                                    status = if (failed) "Could not get a reply from $chosenProvider. See the response panel for details." else "Reply received from $chosenProvider."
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

                AstraPanelCard(title = "ONLINE MODELS", subtitle = "Connect provider accounts with your own API keys") {
                    Text(
                        "Add a provider key below to let Astra send your message to that AI and show its reply above. Provider API usage may be paid; Astra does not provide or pay for these keys.",
                        color = AstraMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = { showConnectionSettings = !showConnectionSettings },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (showConnectionSettings) "Hide provider connections" else "Connect / manage online AIs")
                    }
                    if (showConnectionSettings) {
                        providerNames.forEach { provider ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = apiKeys[provider].orEmpty(),
                                    onValueChange = { apiKeys[provider] = it },
                                    label = { Text("$provider API key") },
                                    placeholder = { Text("Paste your $provider key") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            SecureApiKeys.save(activity, provider, apiKeys[provider].orEmpty())
                                            status = if (apiKeys[provider].orEmpty().isBlank()) "$provider key cleared." else "$provider key saved securely on this device."
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Save key") }
                                    OutlinedButton(
                                        onClick = {
                                            apiKeys[provider] = ""
                                            SecureApiKeys.save(activity, provider, "")
                                            status = "$provider key removed from this device."
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Remove") }
                                }
                            }
                        }
                    }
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


private data class DownloadProgress(val state: Int, val downloaded: Long, val total: Long, val reason: Int)

private const val STANDARD_QWEN_SHA256 = "ef6f244d63abcba4f8d30b7cbd9369e9e798fc33cf21109889373f59af329c93"
private const val QWEN_4B_SHA256 = "25082a7dd3776cc3c741c6347d3bd04523f05796607b3fbc32fa3a25dfa1418c"

private fun formatBytes(bytes: Long): String = String.format(java.util.Locale.US, "%.2f GB", bytes / 1_000_000_000.0)

private fun hasGgufHeader(file: File): Boolean {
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

private fun isValidGguf(file: File): Boolean = hasGgufHeader(file)

private fun verifySelectedModel(file: File, obliterated: Boolean, smallerModel: Boolean): Pair<Boolean, String> {
    if (!hasGgufHeader(file)) return false to "Download is incomplete or not a valid GGUF model. Download it again."
    if (obliterated) return true to "GGUF file detected (${formatBytes(file.length())}). Alternate model signature and size checked."
    val expectedHash = if (smallerModel) QWEN_4B_SHA256 else STANDARD_QWEN_SHA256
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(8 * 1024 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    return if (actual.equals(expectedHash, ignoreCase = true)) {
        true to "Model verified: ${formatBytes(file.length())}. SHA-256 matches the selected Qwen model. You can load it."
    } else {
        false to "Model checksum mismatch. The file is corrupted or incomplete. Download it again."
    }
}

private fun visibleModelAnswer(raw: String): String {
    // Qwen may emit private reasoning inside <think> tags. Never show that content in the chat UI.
    val close = raw.lastIndexOf("</think>", ignoreCase = true)
    if (close >= 0) return raw.substring(close + "</think>".length).trim()
    if (raw.contains("<think>", ignoreCase = true)) return ""
    return raw.replace(Regex("</?\\|?\\s*(analysis|final|assistant)\\s*\\|?>", RegexOption.IGNORE_CASE), "").trim()
}

private fun generateLocalWithTimeout(prompt: String, onPartial: (String) -> Unit): String {
    val task = FutureTask<String> {
        // Qwen can spend a substantial part of its output budget on private reasoning.
        // Give it enough room to reach the final answer while keeping the reasoning hidden.
        NativeLlama.generate(prompt, 1024, NativeLlama.TokenCallback { partial ->
            val visible = visibleModelAnswer(partial)
            onPartial(if (visible.isBlank()) "Thinking… Qwen's private reasoning is hidden." else visible)
        })
    }
    Thread(task, "AstraLocalInference").apply { isDaemon = true }.start()
    val result = try {
        task.get(600, TimeUnit.SECONDS)
    } catch (e: TimeoutException) {
        task.cancel(true)
        throw IllegalStateException("Local Qwen did not finish within 10 minutes. The model may be too slow for this device or memory may be constrained. Try the 4B model.")
    }
    if (result.startsWith("ASTRA_NATIVE_ERROR:")) {
        throw IllegalStateException(result.removePrefix("ASTRA_NATIVE_ERROR: ").trim())
    }
    val visible = visibleModelAnswer(result)
    if (visible.isBlank()) throw IllegalStateException("Qwen generated no visible final answer. The native engine returned text, but no final answer was found after filtering reasoning.")
    return visible
}

private object OnlineAiClient {
    fun reply(provider: String, apiKey: String, prompt: String, reasoning: Boolean): String {
        require(apiKey.isNotBlank()) { "Add and save the $provider API key in Connect / manage online AIs." }
        val message = (if (reasoning) "Please reason carefully before answering.\\n\\n" else "") + prompt
        return when (provider) {
            "DeepSeek" -> requestOpenAi("https://api.deepseek.com/chat/completions", "deepseek-flash", apiKey, message)
            "Qwen Chat" -> requestOpenAi("https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions", "qwen-plus", apiKey, message)
            "Kimi" -> requestOpenAi("https://api.moonshot.ai/v1/chat/completions", "kimi-k2.5", apiKey, message)
            "Gemini" -> requestGemini(apiKey, message)
            "Claude" -> requestClaude(apiKey, message)
            else -> error("Unsupported provider: $provider")
        }
    }

    private fun requestOpenAi(endpoint: String, model: String, key: String, prompt: String): String {
        val body = JSONObject().put("model", model)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            .put("stream", false)
        return post(endpoint, key, body, mapOf("Content-Type" to "application/json", "Authorization" to "Bearer $key"))
            .getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
            .ifBlank { error("The provider returned an empty response.") }
    }

    private fun requestGemini(key: String, prompt: String): String {
        val body = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        ))
        val json = post(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            key, body, mapOf("Content-Type" to "application/json", "x-goog-api-key" to key)
        )
        val parts = json.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        return (0 until parts.length()).joinToString("\\n") { parts.getJSONObject(it).optString("text") }
            .ifBlank { error("Gemini returned an empty response.") }
    }

    private fun requestClaude(key: String, prompt: String): String {
        val body = JSONObject().put("model", "claude-sonnet-4-5").put("max_tokens", 1024)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        val json = post(
            "https://api.anthropic.com/v1/messages", key, body,
            mapOf("Content-Type" to "application/json", "anthropic-version" to "2023-06-01", "x-api-key" to key)
        )
        val blocks = json.optJSONArray("content") ?: JSONArray()
        return (0 until blocks.length()).mapNotNull { blocks.optJSONObject(it)?.optString("text") }
            .filter { it.isNotBlank() }.joinToString("\\n").ifBlank { error("Claude returned an empty response.") }
    }

    private fun post(endpoint: String, key: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 90000
            doOutput = true
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(response).optJSONObject("error")?.optString("message") }.getOrNull()
                error("HTTP $code: ${detail?.takeIf { it.isNotBlank() } ?: response.take(300).ifBlank { "Provider request failed." }}")
            }
            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }
}

private object SecureApiKeys {
    private const val PREFS = "astra_secure_keys"
    private const val ALIAS = "AstraProviderKeyEncryption"

    fun save(context: Context, provider: String, value: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (value.isBlank()) {
            prefs.edit().remove(provider).apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(provider, Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }

    fun get(context: Context, provider: String): String {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(provider, null) ?: return ""
        return runCatching {
            val packed = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
}
