package com.nova.asistente.engine

/** Callback nativo usado por libnova_llm.so (mantiene nombre y firma exactos para JNI). */
fun interface TokenCallback {
    fun onToken(piece: String)
}
