# Nexora Assistant

**Tu inteligencia, conectada.** Asistente personal nativo para Android + OpenClaw. Preview 0.10 para pruebas privadas.

## Lo que incluye
- Asistente conversacional con texto, dictado por el reconocedor de voz de Android (según disponibilidad del dispositivo) y lectura TTS.
- Nombre del asistente configurable, interfaz en español, acciones rápidas, historial temporal y desconexión.
- Conexión HTTPS a Nexora Bridge, que llama al endpoint oficial OpenClaw `/v1/chat/completions`.
- Acciones locales con confirmación: ajustes, Wi-Fi, Bluetooth, cámara, calculadora, contactos, correo, WhatsApp, calendario, marcador, temporizador y alarma, búsqueda, mapas, compartir y borradores de correo/SMS/WhatsApp/evento.
- Token separado del Gateway, cifrado con Android Keystore. No se solicita acceso universal a pantalla, contactos, SMS ni micrófono de fondo.

**Importante:** la cuenta ChatGPT/Codex se autentica de forma oficial desde OpenClaw en el equipo/servidor, mediante las opciones de OpenClaw que admita tu cuenta. Una suscripción de ChatGPT no equivale a crédito API ilimitado ni garantiza todos los modelos. Nexora nunca pide contraseña, cookie, ni token OAuth de ChatGPT. Actualmente la app utiliza el agente y modelo configurado en el servidor; no lee conversaciones existentes de ChatGPT.

## Instalar y conectar
1. Instala la APK preview validada de GitHub Actions en un dispositivo Android 8 o superior. Es una compilación de pruebas, no una publicación en Google Play.
2. En tu equipo/servidor con OpenClaw, configura el proveedor por los mecanismos documentados: https://docs.openclaw.ai/providers/openai/setup y https://docs.openclaw.ai/providers/openai/authentication. Para iniciar sesión con Codex: `openclaw models auth login --provider openai --method oauth` (o la opción Sign in with ChatGPT cuando esté disponible para tu cuenta). Verifica el agente con `openclaw models status`.
3. Habilita el endpoint HTTP de Chat Completions en el Gateway **solo en una instancia que controles** mediante `gateway.http.endpoints.chatCompletions.enabled: true`. Mantén el Gateway en loopback; utiliza un agente dedicado con acceso limitado y aprobación para acciones con efectos externos. La credencial del Gateway es de operador y no debe entregarse a teléfonos.
4. Ejecuta Nexora Bridge con Python 3.11+ en el mismo equipo. Revisa [la guía de conexión](docs/SETUP.md). El bridge limita modelo y campos, exige token separado, rechaza redirecciones y limita concurrencia y frecuencia. No es un servidor multiusuario ni sustituye permisos de herramientas OpenClaw.
5. El operador utiliza HTTPS de confianza en una red privada y crea una invitación NX1 temporal siguiendo [el piloto privado](docs/PRIVATE-PILOT.md). El usuario solo introduce esa invitación desde **Conexiones → Vincular cuenta de IA**. El token de Gateway nunca llega al teléfono.
6. Enviar «Hola» verifica la conversación real. Las acciones locales funcionan sin conexión; escribe «abre bluetooth», «navega a Santo Domingo» o «pon un temporizador de 5 minutos» y confirma.

## Compilar
JDK 17+, Android SDK 35, Gradle 8.9, AGP 8.7.3:
```bash
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python -m unittest discover -s bridge -p 'test_*.py' -v
```
APK en `app/build/outputs/apk/debug/app-debug.apk`.

## Límites y próximos bloques
- La voz requiere pulsar el micrófono. Invocación permanente por palabra personalizada, rol de asistente del sistema con servicio de interacción, notificaciones y control granular de apps requieren pruebas adicionales con dispositivos reales y consentimiento.
- No se leen correos o WhatsApp sin conectores autorizados en OpenClaw; la app abre el cliente y prepara borradores, no intercepta mensajes ni los envía en secreto.
- No se habilitan herramientas de alto privilegio, automatizaciones irreversibles, pagos, claves personales ni acceso a información privada por defecto.
- Faltan pruebas en teléfono real, emparejamiento de dispositivo, configuración de proveedores múltiples, permisos para cada integración, almacenamiento de historial cifrado optativo y distribución firmada de producción.

## Fuentes
- OpenClaw HTTP API: https://docs.openclaw.ai/gateway/openai-http-api
- OpenClaw OAuth: https://docs.openclaw.ai/concepts/oauth
- Android voice service: https://developer.android.com/reference/android/service/voice/VoiceInteractionService

## 0.2 preview: experiencia administrada
Nexora ofrece Inicio / Acciones / Mi día / Perfil. El usuario no configura OpenClaw. En esta prueba, el operador autoriza el proveedor en una instancia dedicada y entrega una invitación temporal. Consulte [Operación administrada](docs/MANAGED-PREVIEW.md). La APK debug 0.2 usa el paquete `com.ojunny.nexora.preview` para instalar al lado de 0.1 sin conflicto de firma. No representa la versión final ni un servicio SaaS ya desplegado.

## 0.3 Preview: conexiones y automatizaciones
- Un centro de conexiones distingue cuenta de IA, acceso real a notificaciones y capacidades propias de Android.
- Bandeja local de avisos de WhatsApp, WhatsApp Business, Gmail, Mensajes, Telegram y Signal, con consentimiento del usuario. La bandeja local por sí sola no guarda ni transmite el contenido a servidor alguno; desde 0.7 sólo se comparte un mensaje si el usuario autoriza expresamente un borrador con IA.
- Respuesta manual con revisión; regla temporal opt-in para **una conversación individual WhatsApp inequívocamente identificada por Android** (API 30+, MessagingStyle, shortcut, remitente estable y respuesta directa). Requiere nueva notificación, nunca grupos, adjuntos, mensajes previos o dudosos. Una respuesta cada 15 minutos y máximo 3/hora. Límite 15 min, 1 o 4 horas; detener o revocar en cualquier momento.
- Control de volumen multimedia y linterna con permiso y confirmación, ajustes de batería y No molestar, invocación por asistente digital estándar si el SO la admite. No hay servicio de accesibilidad ni control arbitrario de otras apps.
- La recepción real de WhatsApp y disponibilidad de metadatos varían por versión/Android, y todavía deben verificarse en un Android físico; si la app no ofrece atributos inequívocos, Nexora no automatiza. La confirmación de Android no acredita entrega por WhatsApp. El motor de IA sigue pendiente de servidor administrado y autorización oficial.

### Nexora 0.4 Preview — local reminders
Create a task in **Mi día**, then schedule an approximate personal notification for a relative time or selected date/time. Android notification permission is requested only when scheduling; denied permission does not schedule an alert. Changing the time replaces the previous alarm, and cancelling, completing or deleting the task removes the pending alert. Scheduled reminders are restored after reboot/next launch if still valid; Android may delay delivery in battery-saving modes or cancel it after a force-stop until the application is reopened. Reminders overdue more than 24 hours are marked expired. Task content remains on-device; the lock-screen public preview is generic. No exact-alarm permission, background microphone, remote action or external message is involved. This is a separate QA package, not an update of the 0.3 installation.

### 0.5 Preview — selección de modelos
El panel Conexiones permite escoger un agente del catálogo de la instancia vinculada o activar modo automático (bloquea la selección manual). El catálogo de pruebas no acredita disponibilidad de un proveedor ni de un modelo en el plan ChatGPT.

### 0.6 Preview — rutinas locales y privacidad
Crea y edita rutinas de hasta cinco pasos desde **Flujos → Mis rutinas**. Revisa y confirma cada acción, observa el progreso y detén la ejecución. No requieren cuenta de IA. Puedes acceder mediante el acceso directo del launcher; no ejecuta por sí solo. Cada aplicación para la bandeja de notificaciones debe habilitarse individualmente, incluso después del permiso global de Android. Consulta [el benchmark y roadmap](docs/MARKET-AND-ROADMAP.md). No se afirma la conexión real de proveedor, hotword permanente ni WhatsApp físico.

Prueba del Gateway real con proveedor sintético: [informe QA del 28 de diciembre](docs/OPENCLAW-GATEWAY-QA-2026-12-28.md).

### 0.7 Preview — borradores contextuales con IA
En **Flujos → Mensajería inteligente**, elige una notificación individual de WhatsApp/Business compatible y reciente (Android 11+). Nexora permite seleccionar el agente manual o automático, introducir tono y contexto opcionales, revisar exactamente el texto que se compartirá y solicitar un borrador a través del bridge privado. Se puede editar, cancelar o confirmar el envío; se verifica nuevamente el mensaje activo y el permiso antes de compartir y enviar. No se consulta el historial, no se usan reglas de plantilla para construir el borrador y no se envía nada sin revisión. Si la identidad, el contenido o el permiso cambian, se descarta la revisión.

El endpoint nuevo se habilita sólo para agentes de texto explícitamente autorizados por el operador, según [piloto privado](docs/PRIVATE-PILOT.md). Las respuestas distintas y la abstención fueron probadas con un proveedor local sintético por medio del Gateway real; no representan calidad de un modelo real ni recepción real de WhatsApp. La automatización de texto fijo de 0.3 sigue siendo independiente. La 0.7 no ofrece respuestas dinámicas desatendidas.

### 0.8 Preview — asistencia proactiva local
En **Mi día → Configurar seguimiento**, Nexora ofrece avisos personales y hasta dos o tres repeticiones acotadas (cada 15 o 60 minutos), con botones de Android para posponer y dar por terminada la tarea. Se puede pausar el seguimiento y establecer silencio. Los avisos son aproximados y su emisión no significa lectura. En **Asistente proactivo** se sugieren pendientes sin fecha o todavía abiertos; una opción separada permite detectar solicitudes explícitas de notificaciones recientes de aplicaciones previamente permitidas, presentar una propuesta revisable y, si se autoriza, emitir un aviso genérico limitado. No se crean tareas ni se ejecutan acciones para terceros sin aprobación. No usa cuota de IA para estas funciones locales. Consulta [alcance, controles y pruebas](docs/ANDROID-PROACTIVE.md) y [benchmark internacional](docs/MARKET-AND-ROADMAP.md).

### 0.9 Preview — nueva identidad y modo reunión

Interfaz nativa revisada con icono adaptativo (círculo y forma del launcher de Android), jerarquía más ligera, navegación compacta, márgenes responsivos y soporte de tipografía ampliada. Se conservan las acciones, permisos, modelos, rutinas, recordatorios y borradores anteriores. La APK de prueba usa un paquete independiente, no migra datos ni configura cuentas automáticamente.

En **Inicio → Modo reunión** se elige una conversación de WhatsApp compatible que esté activa y autorizada. Nexora se presenta como asistente antes de la respuesta exacta revisada por el usuario; se define duración (15 min, 1 o 4 horas) y se puede detener en cualquier momento. No se habilita para todos los contactos, no atiende llamadas de voz desde la APK ni genera automáticamente respuestas contextuales con IA. La prueba física y el proveedor real siguen pendientes.

La recepción de telefonía se desarrolla como una ruta independiente, apagada y sin servicio desplegado. El piloto de voz por turnos permite al llamante aceptar la transcripción y dejar un mensaje cuando el dueño ha activado la recepción. Requiere número autorizado y configuración, y todavía no existe conexión Android→operador de telefonía. Documentación y escenarios de pruebas: [Recepción de llamadas](docs/VOICE-RECEPTION-PILOT.md).

### 0.10 Preview — continuar con ChatGPT sin invitación

El inicio de sesión principal usa la autorización oficial de ChatGPT para el cliente personal/local. Pulsa **Continuar con ChatGPT**, autoriza en el navegador del sistema y vuelve a Nexora. No necesitas conseguir invitaciones ni configurar el motor para conversar directamente en el teléfono. La autorización de identidad y permiso de uso del plan son independientes. El catálogo se solicita a la cuenta autorizada, no se suponen modelos disponibles ni se utilizan otros proveedores automáticamente. También se pueden solicitar borradores de una notificación compatible mediante revisión del texto exacto y confirmación posterior antes del envío. Las acciones locales funcionan sin cuenta IA.

OpenClaw permanece disponible como conexión privada avanzada para tareas remotas, sin transmitirle credenciales de ChatGPT desde el teléfono. La recepción de llamadas sigue siendo piloto separado, no una llamada real desde la APK. Consulta [inicio de sesión, privacidad y QA](docs/ANDROID-LOGIN-010.md). La integración se prueba con fixtures sintéticos; la cuenta real requiere autorización del propio usuario. Esta preview local no habilita un servicio comercial alojado.
