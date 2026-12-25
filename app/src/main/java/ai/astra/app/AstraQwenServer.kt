package ai.astra.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** Morrow-style local inference using llama.cpp's isolated server process. */
object AstraQwenServer {
    @Volatile private var port = 0
    private val baseUrl: String get() = "http://127.0.0.1:$port"
    @Volatile private var serverProcess: Process? = null
    @Volatile private var activeModel: String? = null
    @Volatile private var activeBackend = ""

    @Synchronized
    fun start(context: Context, modelPath: String): String {
        if (serverProcess?.isAlive == true && activeModel == modelPath && isHealthy()) {
            return if (activeBackend == "cpu") "OK_SERVER_CPU" else "OK_SERVER_GPU"
        }
        stopLocked()
        val executable = File(context.applicationInfo.nativeLibraryDir, "libastra-qwen.so")
        if (!executable.isFile) throw IllegalStateException("Astra's local Qwen server executable is missing from the APK.")
        val model = File(modelPath)
        if (!model.isFile || model.length() < 1_000_000_000L) throw IllegalStateException("The selected Qwen GGUF file is missing or incomplete.")
        val log = File(context.filesDir, "astra-qwen-server.log")
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 8).toString()
        var lastFailure = "The local Qwen server did not start."

        for ((backend, gpuLayers) in listOf("gpu" to "99", "cpu" to "0")) {
            stopLocked()
            try {
                port = ServerSocket(0).use { it.localPort }
                val command = listOf(
                    executable.absolutePath, "--model", model.absolutePath,
                    "--alias", "astra-qwen", "--host", "127.0.0.1",
                    "--port", port.toString(), "--ctx-size", "3072",
                    "--parallel", "1", "--threads", threads,
                    "--n-gpu-layers", gpuLayers, "--no-ui",
                    "--no-ui-mcp-proxy", "--no-warmup", "--reasoning", "on"
                )
                val builder = ProcessBuilder(command)
                    .directory(context.filesDir)
                    .redirectErrorStream(true)
                    .redirectOutput(log)
                val nativeDir = context.applicationInfo.nativeLibraryDir
                val inheritedLibraryPath = builder.environment()["LD_LIBRARY_PATH"].orEmpty()
                builder.environment()["LD_LIBRARY_PATH"] = listOf(nativeDir, inheritedLibraryPath).filter { it.isNotBlank() }.joinToString(":")
                builder.environment()["HOME"] = context.filesDir.absolutePath
                builder.environment()["TMPDIR"] = context.cacheDir.absolutePath
                serverProcess = builder.start()
                activeModel = modelPath
                activeBackend = backend
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(240)
                while (System.nanoTime() < deadline) {
                    val process = serverProcess
                    if (process == null || !process.isAlive) {
                        lastFailure = log.tailText()
                        break
                    }
                    if (isHealthy()) return if (backend == "cpu") "OK_SERVER_CPU" else "OK_SERVER_GPU"
                    Thread.sleep(500)
                }
                if (serverProcess?.isAlive == true) lastFailure = "Qwen server startup timed out. " + log.tailText()
            } catch (e: Exception) {
                lastFailure = e.message ?: e.javaClass.simpleName
            }
        }
        stopLocked()
        throw IllegalStateException(lastFailure.take(1200))
    }

    fun chat(history: List<Pair<String, String>>): String {
        if (serverProcess?.isAlive != true || !isHealthy()) throw IllegalStateException("The Qwen server is no longer running. Load the model again.")
        val messages = JSONArray()
        val recent = history.takeLast(7).toMutableList()
        if (recent.firstOrNull()?.first == "assistant") recent.removeAt(0)
        recent.forEachIndexed { index, (role, text) ->
            if ((role == "user" || role == "assistant") && text.isNotBlank()) {
                val limit = if (index == recent.lastIndex) 3000 else 720
                messages.put(JSONObject().put("role", role).put("content", text.take(limit)))
            }
        }
        val body = JSONObject().put("model", "astra-qwen").put("messages", messages)
            .put("max_tokens", 1024).put("temperature", 0.7).put("stream", false)
        val connection = (URL("$baseUrl/v1/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 600_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val detail = runCatching { JSONObject(responseText).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IllegalStateException("Local Qwen HTTP $code: ${detail?.takeIf { it.isNotBlank() } ?: responseText.take(500)}")
            }
            val message = JSONObject(responseText).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                ?: throw IllegalStateException("Qwen server returned no chat message.")
            val content = message.optString("content")
            val thinkEnd = content.lastIndexOf("</think>", ignoreCase = true)
            val visible = if (thinkEnd >= 0) content.substring(thinkEnd + "</think>".length).trim()
                else if (content.contains("<think>", ignoreCase = true)) "" else content.trim()
            if (visible.isBlank()) throw IllegalStateException("Qwen returned no visible final answer after its private reasoning.")
            return visible
        } finally {
            connection.disconnect()
        }
    }

    @Synchronized fun stop() = stopLocked()

    private fun stopLocked() {
        val old = serverProcess
        serverProcess = null
        activeModel = null
        activeBackend = ""
        port = 0
        if (old != null) {
            old.destroy()
            if (!old.waitFor(2, TimeUnit.SECONDS)) old.destroyForcibly()
        }
    }

    private fun isHealthy(): Boolean = try {
        val c = (URL("$baseUrl/health").openConnection() as HttpURLConnection).apply {
            connectTimeout = 700
            readTimeout = 700
        }
        try { c.responseCode == 200 } finally { c.disconnect() }
    } catch (_: Exception) { false }

    private fun File.tailText(): String = runCatching { if (isFile) readText().takeLast(1000) else "" }.getOrDefault("")
}
