# Vexia (Android · Kotlin + Jetpack Compose)

Asistente personal de inteligencia artificial con voz en español, modo **Live**, mapa conceptual de razonamiento en vivo y acciones reales del teléfono, reescrita como una aplicación Android moderna con **Kotlin**, **Jetpack Compose**, **Material 3** y **Gradle (Kotlin DSL)** preservando el sistema visual **MARK · HUD**.

## Características principales

- **Arranque reactor y Orbe 3D (`BootSequence` + `ReactiveOrb`)** — Secuencia de despertar fiel al diseño original, esfera Fibonacci 3D de tres capas (oro, cian y blanco) con filamentos sinápticos, bobinas radiales, 3 cometas orbitales, giro con inercia al arrastrar y ondas al tocar.
- **Sistema de 6 agentes y sub-agentes (`AgentOrchestrator`)** — **Planificador**, **Red Neuronal**, **Memoria Semántica**, **Investigador** (Wikipedia y DuckDuckGo gratuitos sin API), **Sistema** y **Crítico** de calidad.
- **Red neuronal local real (`VexiaNeuralNet`)** — Perceptrón multicapa (MLP `64 → 32 → 16 → 12`, ReLU + Softmax) en Kotlin puro con aprendizaje continuo (SGD) mediante botones 👍 / 👎 y refuerzo manual desde el panel de Agentes.
- **Cerebro en cascada sin pagar API (`NovaBrain`)** — Prioriza:
  1. Modelo local `.gguf` vía `libnova_llm.so` (JNI conservado en `com.nova.asistente.engine.NativeLlm` para `arm64-v8a`).
  2. Endpoint opcional compatible con OpenAI (Groq, OpenAI, OpenRouter, Gemini, n8n o servidor propio).
  3. IA en línea gratuita (Pollinations POST OpenAI-compatible + GET fallback) enriquecida con Wikipedia, DuckDuckGo y recuerdos relevantes.
  4. Núcleo conversacional local en español con 11 planes paso a paso, 12 temas de conocimiento offline y manejo de seguimientos.
- **Micrófono robusto en Android (`SttEngine`)** — Usa contexto de `Activity`, extras `Long` correctos para silencio, pausa de audio tras TTS, reconstrucción automática ante errores, reconocimiento on-device en Android 12+ y fallback automático al diálogo nativo `RecognizerIntent`.
- **Mapa conceptual espacial (`FlowMapStage`)** — Grafo 2D sobre rejilla de puntos con cables bezier curvos y chispas animadas conectando la instrucción, agentes, crítico y respuesta en vivo.
- **Guía de usuario interactiva (`UserGuideSheet`)** — Integrada con la identidad **MARK · HUD**, comandos ejecutables de un toque y solución rápida de micrófono.
- **Acciones reales del dispositivo (`DeviceActions`)** — Linterna, volumen, control multimedia, batería, info del dispositivo, alarmas, temporizadores, recordatorios (`AlarmManager` + `ReminderReceiver`), memoria persistente, notificaciones, clima en vivo (Open-Meteo), conversión de divisas (`open.er-api.com`), calculadora segura, lectura de pantalla (Accesibilidad), listar/abrir apps, llamadas/WhatsApp y búsqueda web.
- **Servicios del sistema** — `GuardianService`, `FloatingOrbService`, `NovaTileService`, `NovaNotificationListener`, `NovaAccessibilityService` y `BootReceiver`.
- **Ajustes completos** — Voz (selector, ritmo, tono, sonidos, Live continuo), Diagnóstico (incluyendo prueba de dictado del sistema), Cerebro, Presencia, Accesos, Memoria/Historial e Identidad.

## Notas y limitaciones

- El archivo binario `gemma-3-1b-it-Q4_K_M.gguf` (~769 MiB) no estaba incluido en `Vexia-3.1.0-fuente.zip`; puede cargarse manualmente desde **Ajustes › Cerebro › Modelo local (.gguf)** en dispositivos `arm64-v8a`.
- `libnova_llm.so` está compilado para `arm64-v8a`. En emuladores `x86_64` o sin modelo local, Vexia opera automáticamente con sus 6 agentes, la red neuronal local, IA gratuita en línea (Wikipedia/DuckDuckGo/Pollinations) o su núcleo conversacional offline.
