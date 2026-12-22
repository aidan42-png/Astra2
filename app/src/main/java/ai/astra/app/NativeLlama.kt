package ai.astra.app
object NativeLlama {
 init { System.loadLibrary("astra_jni") }
 external fun load(path: String): Boolean
 external fun generate(prompt: String, maxTokens: Int): String
}
