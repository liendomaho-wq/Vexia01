# Keep JNI callback and native bridge symbols intact for libnova_llm.so
-keep class com.nova.asistente.engine.NativeLlm { *; }
-keep interface com.nova.asistente.engine.TokenCallback { *; }
