package com.nova.asistente.engine

/**
 * Puente JNI con libnova_llm.so (llama.cpp compilado para arm64-v8a).
 * Conserva exactamente el nombre de paquete, clase y firmas nativas.
 */
object NativeLlm {
    private val loaded: Boolean = try {
        System.loadLibrary("nova_llm")
        true
    } catch (_: Throwable) {
        false
    }

    @JvmStatic
    fun isAvailable(): Boolean = loaded

    @JvmStatic
    external fun nativeLoadModel(path: String, nCtx: Int, nThreads: Int): Long

    @JvmStatic
    external fun nativeFreeModel(handle: Long)

    @JvmStatic
    external fun nativeSetThreads(handle: Long, nThreads: Int)

    @JvmStatic
    external fun nativeCancel(handle: Long)

    @JvmStatic
    external fun nativeCountTokens(handle: Long, text: String): Int

    @JvmStatic
    external fun nativeClearKv(handle: Long)

    @JvmStatic
    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float,
        seed: Int,
        callback: TokenCallback
    ): Int
}
