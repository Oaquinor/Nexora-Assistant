# Nexora Assistant — arquitectura y puerta de publicación

Revisión de producto del 28 de diciembre de 2026. Separa la preparación técnica de un servicio comercial operativo. No hay credenciales auténticas, claves de firma, proveedor telefónico, backend público ni tienda de producción dados de alta en este cambio.

## Producto y experiencia

El usuario debe empezar conversando, no configurando el motor. La misma conversación permite escribir o dictar, seguir el resultado, revisar las acciones y cancelarlas cuando todavía no se hayan ejecutado. Las tareas, las rutinas y las conexiones son herramientas auxiliares, no cuatro asistentes distintos. Mostrar el estado verdadero de cada integración es parte de la funcionalidad.

Patrones contrastados, no diseños copiados:
- [Gemini: asistencia del dispositivo](https://support.google.com/gemini/answer/15235441): pedido conversacional, acción concreta, permiso específico y respeto a las capacidades del sistema. Nexora separa las acciones locales de las remotas, y no simula privilegios del asistente de Google.
- [Gemini: aplicaciones conectadas](https://support.google.com/gemini/answer/13695044): ajustes de cada integración y acciones desde el chat. Nexora debe explicar qué dato se compartirá y qué ocurre sin permiso.
- [ChatGPT Voice](https://help.openai.com/en/articles/20001274-chatgpt-voice): voz y texto en el mismo contexto. Nexora utiliza dictado y TTS hoy; llevar conversación de audio continua y manos libres es un bloque distinto, no una promesa de la vista de micrófono.
- [Tasker](https://tasker.joaoapps.com/userguide/en/activity_main.html): rutinas, perfiles, acciones y condiciones separadas con estado visible. Nexora conserva rutinas locales y confirmación. Los disparadores persistentes no son equivalentes a ejecutar manualmente una rutina.

## Cuatro entornos, sin atajos

| Entorno | Identidad y datos | Alcance |
|---|---|---|
| QA | Fixtures sintéticos; emulador; build debug independiente | UI, pruebas unitarias y Android, sin login ni pago real |
| Piloto personal | Una cuenta y un dispositivo del propietario | Login directo oficial con autorización real; prueba física de permisos y WhatsApp |
| Candidato de publicación | Identificador definitivo, configuración release, APK/AAB sin firma en CI | Verificación de empaquetado, no distribución ni acceso comercial |
| Producción | Firma de propietario/Play, servicios aprobados, pruebas de privacidad, monitoreo y soporte | Lanzamiento controlado a usuarios reales |

### Flujo e identidad del piloto

```
Android Nexora
    ├── Estado y acciones locales → APIs/Intents Android + revisión + registro privado
    ├── Cuenta propia elegible → navegador oficial + PKCE → credencial cifrada local
    │       └── OpenAI Responses para chat y borrador revisado (sin transferir token)
    ├── Opcional: sesión remota de Nexora → HTTPS privado → Bridge → Gateway privado
    └── Opcional futuro: central telefónica autorizada → recepción de voz separada
```

[Sign in with ChatGPT](https://developers.openai.com/siwc/quickstart) diferencia clientes locales/código abierto y productos comerciales en prueba limitada con socios. Para uso local/personal, un usuario elegible puede conceder tanto identidad como inferencia de su plan. Free/Plus no implican un catálogo concreto ni uso ilimitado. El cliente obtiene la lista oficial, respeta el límite, no cambia automáticamente a API de pago. El permiso de inferencia no entrega historial de conversaciones de ChatGPT a Nexora.

**Producción comercial administrada:** no escalar usando una sola cuenta de Oliver, reenviando el token del móvil o copiando sesiones entre clientes. Requiere ruta de autenticación comercial aprobada (o contratos/API propia debidamente autorizados), identidad estable, entornos separados por usuario, aislamiento de herramientas y datos, credenciales en almacén de secretos del operador, revocación, límites y retención definidos. El bridge actual es **sólo de piloto personal aislado**, no SaaS multiusuario. No se debe exponer su gateway por Internet ni instalarlo en el VPS de Encore, que pertenece a otro proyecto. No se piden claves personales al usuario desde el chat.

El futuro plano de control administrado deberá separar autenticación/provisión de cuenta, autorización y políticas por herramienta, trabajos durables con estado e idempotencia, auditoría y revocación, exploración de catálogo de capacidades, y adaptadores de proveedor. Las acciones externas requieren el alcance autorizado por el usuario. Ningún texto del modelo ni texto recibido por notificación se convierte por sí mismo en un comando. La app móvil recibe sólo las acciones tipadas de su catálogo, mantiene un botón de pausa y presenta revisión antes de cualquier envío.

## Lista de liberación

1. **Calidad de producto:** comprobar inicio, conversación, teclado y voz, acción local, permisos denegados/revocados, cancelación, error de red, pérdida de proceso, reapertura y persistencia a 320/390/720 dp y texto ampliado. Ningún conteo o estado de IA se inventa. Controlar el historial; no meter avisos de otros contactos automáticamente en contexto de modelo.
2. **Cuenta real del piloto:** una autorización del propietario en su teléfono, revisar alcance (identidad e inferencia), catálogo, una petición pequeña y revocación. Sin usar cookies, contraseña ni créditos no autorizados. Probar WhatsApp físico con conversación consentida: revisar, cancelar, confirmar, comprobar recepción, revocar regla. La aceptación del intent o RemoteInput no acredita entrega.
3. **Servicios remotos:** comprobar conexión HTTPS de confianza, instancia y red privada autorizadas, límites de herramientas, expiración/revocación, sin compartir cuentas. Telefonía requiere proveedor y número/consentimiento aprobados; [Android](https://developer.android.com/media/platform/sharing-audio-input) no concede audio de llamada SIM ordinaria a una app normal. El piloto de recepción actual no conversa en tiempo real ni está desplegado.
4. **Configuración de la app:** firma estable del propietario (no debug), package com.ojunny.nexora definitivo, versión creciente, release no debuggable, desactivar variante de QA rápida, política de privacidad y controles de datos, revisión de permisos y compatibilidad OEM, pruebas de migración. Las previews se instalan con paquetes distintos; no pueden actualizarse a la app definitiva conservando datos automáticamente.
5. **Distribución:** crear APK/AAB release, comprobar paquete, etiqueta, variante, ausencia de firma de debug y estructura del AAB. El workflow **Release readiness** genera artefactos deliberadamente SIN FIRMA, para verificar el empacado; no se distribuyen a usuarios. No incluir keystore, tokens ni contraseñas. El propietario debe custodiar y respaldar la clave de firma, autorizar la firma y verificar huella, versión y SHA-256 del candidato firmado. [App signing](https://developer.android.com/studio/publish/app-signing).
6. **Play Console:** si se elige Play, configurar documentación y declaración de seguridad de datos, permisos, publicación en pista interna/cerrada, revisar políticas, soporte y condiciones. Las cuentas personales nuevas sujetas a la regla de Play necesitan 12 testers inscritos continuamente 14 días y solicitar acceso a producción; comprobar si la cuenta de Oliver está sujeta al requisito. [Requisitos de prueba](https://support.google.com/googleplay/android-developer/answer/14151465). No llamar producción a la aprobación de CI o al APK de descargas.
7. **Operación:** respaldo, rollback/promoción gradual, monitoreo sin registrar prompts/tokens/mensajes privados, gastos autorizados y pruebas de aislamiento. Ninguna activación de proveedor, compra, contacto externo o publicación en tienda se realiza como parte de esta revisión.

## Prioridades que no se resuelven sólo con diseño

- Conectores oficiales para agenda y correo, selección de permisos por servicio y revisión de envíos. Leer notificaciones no equivale a integrar toda la cuenta Gmail.
- IA para interpretar tareas compuestas con herramientas estrictamente tipadas, revisión y estados durables, sin acceso arbitrario al dispositivo.
- Voz continua y asistente del sistema donde Android lo admite, control de escucha/batería y aprobación de permisos; no forzar hotword siempre activo.
- Recepción de llamadas real (incluyendo disponibilidad del proveedor en el país), explicación al llamante, consentimiento de transcripción, transferencia al humano, separación WhatsApp Business/personal y límites de retención.
- Identidad comercial, dominio, backend operado, claves y firma de distribución únicamente cuando se tenga la ruta autorizada; definir condiciones comerciales de proveedores sin inventar integración.

Cada entrega debe distinguir código implementado, prueba automatizada, prueba física, conexión de proveedor y lanzamiento autorizado. Este documento no reemplaza ninguno de esos pasos.

## Delegación de encargos (candidato 0.13)
El motor de propuestas consume una sola solicitud explícita de texto, valida que el resultado corresponda a una familia de acciones acotada y solicita confirmación en Nexora. No se utiliza texto libre como código ni instrucciones de interfaz. Rechaza tipos no permitidos, información adicional inesperada, fechas inválidas, duplicados dentro del lote y propuestas con más de cinco tareas. Ante una interrupción no repite el plan. Si no todos los avisos se programan, muestra los que quedaron sin aviso y conserva las tareas ya guardadas.

El SDK de Android no acredita el envío de mensajes ni el guardado de eventos por otros clientes; esas acciones son borradores o entregas a la interfaz del dispositivo. Para uso comercial, este motor todavía requiere un entorno de producción con identidad autorizada y pruebas físicas. El piloto OpenClaw separado permite configurar agentes text-only mediante `NEXORA_PLAN_AGENTS` y rechaza solicitudes de planificación si el operador no configuró la lista. Las herramientas deben quedar denegadas en la instancia, no sólo en el prompt.

## Agenda del dispositivo
El permiso READ_CALENDAR se solicita únicamente al abrir la agenda y se puede retirar en Ajustes. Consulta un calendario visible elegido, limita a hoy o siete días, no guarda detalles ni los comparte con el modelo; no solicita WRITE_CALENDAR. Para citas con horario se utiliza ACTION_INSERT con título, inicio y fin tras revisión. El usuario confirma y guarda en su calendario; no se crean invitados ni se garantiza sincronización. Validar calendarios Google/Exchange/local en teléfono real, revocación, evento recurrente y cambios de zona horaria antes del lanzamiento.

Para firma local únicamente después de la aceptación y custodia de clave por el propietario, consulta [OWNER-RELEASE.md](OWNER-RELEASE.md). El verificador no firma en CI ni publica.

**Prueba real de proveedor desde Conexiones:** una cuenta con inferencia concedida puede ejecutar voluntariamente «Verificar IA real». Se envía exactamente una solicitud pequeña sin historial ni datos personales, se valida una respuesta de control y agente seleccionado; se muestra resultado y hora en la sesión local. Esta acción podría consumir cuota y exige confirmación; no ejecuta herramientas, no reintenta ni recurre a API de pago. Un resultado de control comprueba inferencia, no certifica calidad general, WhatsApp ni disponibilidad futura. No afirmar conexión real por el mero alcance autorizado.

El rol de asistente digital se solicita mediante el selector oficial de Android donde esté disponible; se informa como activo únicamente si RoleManager confirma que Nexora es titular. La aplicación admite invocación por gesto/botón y dictado explícito. No afirma escucha de palabra personalizada permanente ni audio de llamadas.

## IA contextual temporal de mensajería (alcance controlado)
El propietario selecciona una conversación individual inequívoca, autoriza el envío de texto de futuros saludos/preguntas simples de disponibilidad a su cuenta ChatGPT elegible, aprueba un estado factual exacto y elige 15 minutos o una hora. El modelo compone un acuse variable limitado por una gramática local de saludos/agradecimientos; Nexora añade el prefijo de identificación y el estado aprobado localmente. Cualquier otro mensaje, resultado no permitido o situación ambigua queda sin respuesta automática para revisión. No envía números, enlaces, aceptación de citas, consejos, compromisos ni información no aprobada generada por IA. Las reglas consumen como máximo una consulta por 15 minutos y tres por hora, sin reintento ni fallback. No se comparte historial ni identificadores. El proveedor procesa el texto bajo sus condiciones y configuración de datos; no prometemos eliminarlo del proveedor.

El estado autorizado, el modelo y la vinculación de cuenta permanecen solamente en memoria del servicio; desaparecen al detenerlo o perder el proceso. Antes de llamar al proveedor y antes de entregar una respuesta a Android se verifica cuenta, regla, notificación activa, permiso y vigencia. Se rechaza una renovación de credencial si una cuenta o modelo cambian mientras hay una solicitud en vuelo. La regla por texto fijo permanece independiente; las respuestas amplias requieren revisión humana. El puente OpenClaw no se usa para esta automatización directa hasta disponer de una autorización operativa separada. Se necesita comprobar la cuenta y una conversación WhatsApp real consentida; la recepción por Android no certifica recepción de WhatsApp.

Si el propietario marca «Avisarme» al activar la regla contextual, Nexora puede publicar un aviso genérico privado cuando un mensaje requiere revisión. No muestra remitentes ni contenido; se limita a uno por quince minutos y tres durante la regla, respeta pausa/silencio del seguimiento personal y los permisos de notificaciones. La regla caduca y descarta su estado autorizado en memoria; ni la regla IA ni la generación pendiente se recuperan después de perder el proceso.
