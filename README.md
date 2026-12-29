# Nexora Assistant

**Tu inteligencia, conectada.** Asistente personal nativo para Android + OpenClaw. Previews privadas de desarrollo; todavía no es una distribución comercial.

## Empieza sin configurar servidores

1. Instala la APK de prueba publicada y abre Nexora.
2. Para usar IA, pulsa **Continuar con ChatGPT**. Autoriza en el navegador oficial de OpenAI y vuelve a Nexora. El acceso a identidad y el permiso para usar el plan de ChatGPT son independientes. Si tu cuenta no concede inferencia, la app no inventará una conexión ni un modelo.
3. Consulta el catálogo de modelos que realmente devuelve la cuenta. Puedes elegir un modelo o dejar que Nexora seleccione uno de los disponibles en automático. La aplicación puede ejecutar acciones y recordatorios locales sin cuenta de IA.

La conexión directa **no necesita tu PC, una invitación NX1 ni una API key**. El inicio de sesión utiliza el flujo oficial de cliente local/código abierto para cuentas elegibles. No accede a chats previos de ChatGPT ni ofrece créditos ilimitados. No se ha certificado una sesión de proveedor real en CI: las pruebas usan una cuenta sintética sin consumir créditos. [Guía de inicio de sesión](docs/ANDROID-LOGIN-010.md).

## Qué funciona y qué necesita una conexión adicional

| Función | Requisito real |
|---|---|
| Tareas, recordatorios, temporizador, alarma, ajustes y acciones compatibles | Android, permiso específico cuando corresponda; algunas acciones se delegan a otra app |
| Conversación de texto con IA y borrador contextual revisable | Permiso de inferencia de una cuenta elegible o conexión remota autorizada |
| Dictado y lectura | Reconocimiento de voz/TTS de Android disponible; no es audio continuo ni activación por palabra permanente |
| Bandeja de notificaciones y respuestas a un chat compatible | Permiso de notificaciones, aplicación seleccionada y acción de respuesta disponible; el usuario controla el alcance |
| Modo reunión | Texto exacto previamente autorizado, una conversación individual, duración limitada y pausa |
| OpenClaw / tareas en otro equipo | Piloto privado separado, instancia y red HTTPS autorizadas por el operador |
| Comunicación telefónica como recepcionista | Número/proveedor autorizado y servicio de telefonía todavía no desplegado |

OpenClaw es una conexión avanzada opcional, no un requisito de la conversación directa. El operador instala una instancia dedicada, autoriza sus cuentas mediante métodos oficialmente soportados, mantiene el Gateway en loopback y utiliza Nexora Bridge con HTTPS privado. La configuración técnica está en [piloto privado](docs/PRIVATE-PILOT.md) y [conexión avanzada](docs/SETUP.md). Nunca se transmite al bridge la credencial del proveedor obtenida por la sesión directa de Android.

**Estado de distribución:** APK preview para pruebas privadas, no lanzamiento en Google Play ni backend comercial desplegado. Consulta [arquitectura y promoción de release](docs/PRODUCTION-READINESS.md) para distinguir qué se puede usar, qué falta validar y cómo crear un candidato real de distribución.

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
- Faltan pruebas en teléfono real de cada capacidad, servicio remoto administrado, proveedores adicionales autorizados y distribución estable firmada por el propietario. Consulta los requisitos de cada conector antes de habilitarlo.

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

### 0.11 Preview — una conversación, tareas y acciones en contexto

Inicio ahora es una conversación con compositor fijo para texto y dictado; Flujos, Mi día y Conexiones siguen disponibles sin convertir la pantalla inicial en un tablero de mosaicos. Las órdenes locales reconocidas se presentan en lenguaje claro, requieren la revisión que corresponde y muestran el resultado de Android o el registro de tarea. Una petición a IA muestra progreso, permite cancelar y, si falla, recuperar el texto para un nuevo envío deliberado; una respuesta parcial no se presenta como resultado final. No se ejecuta contenido generado por IA como comando de dispositivo.

Las conversaciones finalizadas pueden guardarse cifradas localmente por cuenta/entorno, con borrado y opción de desactivar almacenamiento en Perfil. Las solicitudes de IA incluyen sólo pares de conversación completados y limitados, no resultados de acciones locales ni notificaciones de otros contactos. Un cierre interrumpe solicitudes pendientes, no las vuelve a ejecutar. Los recordatorios y tareas se mantienen aparte. Para pruebas se usan fixtures y dispositivos virtuales sin una sesión real del propietario.

La nueva APK privada sigue siendo una preview independiente. La variante release tiene identificador definitivo, etiqueta Nexora Assistant y no usa la configuración de QA rápida; el workflow de preparación comprueba APK y AAB sin firma. No es una publicación de producción. Antes de publicar se necesitan pruebas físicas y autorizaciones de cuenta, firma estable y revisión de [los requisitos de lanzamiento](docs/PRODUCTION-READINESS.md).

### 0.12 Preview — instrucciones naturales y preguntas de seguimiento

La conversación reconoce expresiones concretas de reunión, incluida «Mira, estoy en una reunión, contéstame un mensaje». Abre Mensajería para seleccionar la conversación y revisar la respuesta temporal; no activa ni envía respuestas por sí sola. Las preguntas y negaciones reconocidas no ejecutan acciones. No es un sistema de interpretación ilimitada del lenguaje.

Los recordatorios locales conservan el título mientras solicitan la fecha u hora faltante. Admiten hoy, mañana, pasado mañana, fecha explícita y horas inequívocas de 24 horas o a.m./p.m.; ofrecen una revisión con la fecha y hora calculadas según la zona local antes de programar. Las aclaraciones pueden cancelarse y se interrumpen si se cambia de cuenta, se sale de la conversación o se cierra el proceso. El dictado vuelve al compositor editable en lugar de enviar automáticamente. No se necesita una cuenta de IA para estos flujos.

La prueba de Android incluye entrada escrita y resultado de reconocimiento simulado por actividad de prueba aislada (no una prueba del micrófono físico) y comprueba permiso, identidad y fecha del recordatorio restaurado. Esta preview independiente no migra los datos de las previews anteriores. Las condiciones de producción y la validación real del proveedor/WhatsApp siguen pendientes.

### 0.13 — delegación interpretada por el modelo

**Delegar con IA** acepta una petición natural, incluso varias tareas en una sola frase. A diferencia de reconocer solamente comandos exactos, el modelo autorizado interpreta el encargo y propone datos tipados: hasta cinco tareas con avisos opcionales, una acción Android permitida o una pregunta para completar información. Nexora muestra exactamente qué se creará y la fecha local; no guarda ni ejecuta ninguna propuesta sin que el usuario la confirme. Las tareas del lote se guardan en una única escritura; cada aviso se verifica y programa por separado, y se identifican los que no pudieron programarse. No se reintenta automáticamente un encargo interrumpido.

Con ChatGPT se usa el catálogo y sesión elegibles ya autorizados, sin otra plataforma ni API de pago. Con OpenClaw el operador debe habilitar explícitamente agentes de planificación de solo texto mediante `NEXORA_PLAN_AGENTS`, separados del chat general: se usa `/v1/plans/propose` y se rechazan llamadas a herramientas. Si no está habilitado, la app muestra el bloqueo, no redirige a otro proveedor ni invoca un agente no autorizado. Sólo se envía el texto del encargo explícito y sus aclaraciones, con la zona y hora locales; no se adjuntan contactos, avisos ni el historial.

No es ejecución arbitraria ni planificación remota de acciones sensibles. Se prueban el esquema, la ruta HTTP con agente sintético y una prueba de instrumentación independiente en Android: revisión, cancelación y confirmación del lote, tareas guardadas y alarma. La autorización real del proveedor, WhatsApp físico y servicios de telefonía siguen sujetos a validación real.

**Agenda real del teléfono:** Mi día → Consultar mi agenda permite conceder lectura a Android, elegir un calendario visible y consultar el resto de hoy o los próximos siete días. Utiliza el Calendar Provider oficial, incluyendo las ocurrencias recurrentes. Sólo el calendario seleccionado se lee; se mantiene en memoria y se descarta al salir. No se envía a IA, no pide credenciales de Google ni se modifica el calendario. Un encargo de IA para un evento con fecha, inicio y fin puede preparar el editor nativo con esos datos; el usuario elige la cuenta y guarda. Así se evita asumir sincronización o confirmación de guardado. [Documentación de Android](https://developer.android.com/identity/providers/calendar-provider).

**IA contextual temporal en WhatsApp:** selecciona una conversación individual compatible, vincula ChatGPT con el permiso de inferencia, aprueba el estado que Nexora puede comunicar y una duración. La IA redacta saludos/agradecimientos variables, la app valida el resultado y añade el estado autorizado; el resto requiere revisión. El usuario puede detener la regla inmediatamente. No equivale a permitir conversaciones autónomas sin límites: no contesta temas sensibles ni acepta compromisos por ti.
