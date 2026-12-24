package ai.astra.app
object NativeLlama {
    fun interface TokenCallback {
        fun onToken(text: String)
    }

    init { System.loadLibrary("astra_jni") }
    external fun load(path: String): Boolean
    external fun generate(prompt: String, maxTokens: Int, callback: TokenCallback): String
}
