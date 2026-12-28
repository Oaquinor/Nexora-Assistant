# Nexora Assistant: benchmark and release 0.6

Revisión de documentación pública oficial, 28 de diciembre de 2026. No se instaló software de terceros, no se clonaron diseños/código, no se probó una cuenta de pago y no se afirma paridad completa con estos productos.

| Referente | Capacidad comprobada en su documentación | Decisión para Nexora |
|---|---|---|
| [Gemini Device assistance](https://support.google.com/android/answer/15235441) y [tareas en apps](https://support.google.com/gemini/answer/16940971) | Acciones de dispositivo, permisos específicos de apps, progreso y detener/tomar control en equipos compatibles | Acciones locales ya existentes; 0.6 incorpora revisión, progreso y detención explícita de rutinas y selección de apps para notificaciones. No simula control de pantallas. |
| [Tasker](https://tasker.joaoapps.com/userguide/en/activity_main.html) y [MacroDroid](https://macrodroid.com/) | Tareas, contextos, acciones, disparadores y condiciones | 0.6 agrega rutinas editables de 1–5 pasos locales y manuales; no hay disparadores en segundo plano ni ejecución de intent arbitrario. |
| [Auto Text](https://doitlater.co/) | Respuestas y automatización de mensajería programada | Nexora conserva sus reglas limitadas y temporales para un chat individual compatible; no añade envíos masivos, scraping, historial ni envío autónomo mediante IA. |
| [Alexa Routines](https://developer.amazon.com/en-US/alexa/alexa-haus/routines) | Agrupación de acciones, rutinas | Acceso a rutinas desde Flujos y acceso directo del launcher; no requiere modelo o cuenta. |
| [ChatGPT Voice](https://help.openai.com/en/articles/20001274-chatgpt-voice) | Comunicación por voz, compartir cámara/pantalla en planes elegibles | Nexora mantiene dictado y lectura disponibles en Android. Conversación continua, audio en tiempo real y pantalla/cámara siguen pendientes, no se etiquetan como activas. |
| [OpenClaw Android](https://docs.openclaw.ai/platforms/android), [Voice Wake](https://docs.openclaw.ai/voicewake) | Nodo móvil, permisos y comandos, invocación por voz cuando se admite | Piloto privado administrado y catálogo autorizado existentes como preflight. Pendiente instalación real, OAuth oficial y prueba de nodo. No se abre gateway al público ni se almacenan contraseñas de ChatGPT. |

## Entrega 0.6
- Rutinas nombradas, guardadas, editables y eliminables en este teléfono. Máximo 20 rutinas y cinco pasos cada una.
- Volumen multimedia a 20/50/80% (redondeado a niveles del dispositivo), añadir una tarea local, abrir ajustes Wi-Fi/Bluetooth/ahorro de batería o calendario/calculadora como último paso. No alteran ajustes sensibles, no envían mensajes, no ejecutan instrucciones de IA. Cada paso confirmado; en caso de fallo o salida a segundo plano se detiene. El progreso de una ejecución no se reanuda tras cierre. Los cambios completados no se deshacen.
- Acceso directo de Android al panel de rutinas (solo navegación, depende del launcher).
- Acceso a notificaciones desactivado originalmente; aun después de habilitar el permiso global, ninguna app se incluye hasta que el propietario la seleccione. Revocar una app elimina sus entradas de la vista y detiene su regla. El interruptor general elimina la lista de consentimiento. Los mensajes no se transmiten a IA. No se requiere permiso experimental.
- Pantalla de conexiones muestra estado real de permiso y sesión; selector automático/manual se conserva. El plan Free/Plus de ChatGPT no implica automáticamente disponibilidad de un modelo específico en OpenClaw.

## Validación de entrega
El workflow Android QA usa una VM con emulador Android 15 API 35, captura UI nativa y prueba guardado/persistencia, cancelación, tarea realmente creada en Mi día, lectura del volumen aplicado en Android, navegación desde shortcut y selección/revocación de aplicaciones en dispositivo sintético. Además ejecuta JUnit, tests Python, lint y compilación. No equivale a prueba en el teléfono físico ni a WhatsApp/Google/OpenClaw de producción.

## Próximas entregas priorizadas (no implementadas)
1. Piloto privado de OpenClaw aislado, OAuth oficial cuando la cuenta/proveedor lo admita, lista de modelos realmente disponibles y verificación de cuota sin compras ni uso de API de pago no autorizado.
2. Dictado local cuando Android tenga motor compatible; conversación continua y wake word opt-in con indicador de micrófono, pausa, consumo de batería y revisión de políticas. No fingir escucha permanente.
3. Rutinas ampliables con disparadores permitidos por Android; acción visible, límites, registro local sin textos sensibles, pausa global, permisos mínimos y ejecución idempotente. No disparadores remotos arbitrarios.
4. Gmail/calendario y otras integraciones mediante scopes oficiales y revisión explícita antes de comunicar. WhatsApp: prueba física consentida de RemoteInput; evaluar integración oficial sin prometer acceso personal al historial.
5. Compartir pantalla/cámara con autorización puntual, vista previa y parada; evaluar capacidades del dispositivo y proveedor, sin acceso de fondo invisible ni copiar datos ajenos.
6. Instalación y actualización con clave de firma estable controlada por el propietario, migración de datos de previews, auditoría de accesibilidad, idiomas, batería, hardware y Google Play.
