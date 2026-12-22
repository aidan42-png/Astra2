package ai.astra.app
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { AstraScreen(this) } }
}
@Composable private fun AstraScreen(activity: MainActivity) {
 var obliterated by remember { mutableStateOf(false) }
 var reasoning by remember { mutableStateOf(true) }
 var status by remember { mutableStateOf("Choose a local model to download.") }
 var prompt by remember { mutableStateOf("") }
 var answer by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 val filename=if(obliterated) "Qwen3.5-9B-OBLITERATED.Q4_K_M.gguf" else "Qwen3.5-9B-Q4_K_M.gguf"
 val url=if(obliterated) "https://huggingface.co/mradermacher/Qwen3.5-9B-OBLITERATED-GGUF/resolve/main/Qwen3.5-9B-OBLITERATED.Q4_K_M.gguf" else "https://huggingface.co/SoAIHQ/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_K_M.gguf"
 val modelFile=File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),"models/$filename")
 MaterialTheme { Surface(Modifier.fillMaxSize()) { Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
  Text("ASTRA AI",style=MaterialTheme.typography.headlineLarge)
  Text("Local intelligence · private on-device inference")
  Row { Text("Reasoning enabled"); Spacer(Modifier.width(8.dp)); Switch(reasoning,{reasoning=it}) }
  Row { Text("Obliterated Mode"); Spacer(Modifier.width(8.dp)); Switch(obliterated,{obliterated=it;status="Selected $filename"}) }
  Text("Qwen 3.5 · 9B · Q4_K_M",style=MaterialTheme.typography.titleMedium)
  Text("The model is approximately 5.8 GB. Ensure sufficient free storage and memory.")
  Button(enabled=!busy,onClick={busy=true;status="Download queued";val dir=modelFile.parentFile!!;dir.mkdirs();val req=DownloadManager.Request(Uri.parse(url)).setTitle("Astra Qwen model").setDescription("Downloading $filename").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setDestinationUri(Uri.fromFile(modelFile));(activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req);busy=false}) { Text("Download selected model") }
  Button(enabled=modelFile.exists()&&!busy,onClick={busy=true;status="Loading model…";activity.lifecycleScope.launch(Dispatchers.IO){val ok=runCatching{NativeLlama.load(modelFile.absolutePath)}.getOrDefault(false);withContext(Dispatchers.Main){status=if(ok)"Model loaded." else "Model load failed; check RAM and file.";busy=false}}}) { Text("Load model") }
  OutlinedTextField(prompt,{prompt=it},label={Text("Message Astra")},modifier=Modifier.fillMaxWidth(),minLines=3)
  Button(enabled=!busy&&prompt.isNotBlank(),onClick={busy=true;val p=prompt;activity.lifecycleScope.launch(Dispatchers.IO){val result=runCatching{NativeLlama.generate((if(reasoning)"Think carefully and reason step by step.\n" else "")+p,768)}.getOrElse{"Inference error"};withContext(Dispatchers.Main){answer=result;busy=false}}}) { Text("Send") }
  if(busy) CircularProgressIndicator()
  Text(answer)
  HorizontalDivider()
  Text("Online models",style=MaterialTheme.typography.titleLarge)
  Text("Claude · GPT · Gemini 3.1 Pro")
  Text("Not connected yet. Secure provider access is required; these services are not active in this build.")
  Text(status,style=MaterialTheme.typography.bodySmall)
 } } }
}
