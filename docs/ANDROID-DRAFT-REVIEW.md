# Nexora 0.7 — borradores IA supervisados en Android

## Flujo de usuario
En **Flujos → Configurar respuestas**, habilita voluntariamente el acceso de notificaciones de Android y selecciona individualmente WhatsApp o WhatsApp Business. En una notificación compatible, reciente, individual, con texto completo y acción Android de respuesta inequívoca, pulsa **Generar borrador con IA**. Si no hay cuenta vinculada, no se solicita al servidor y se ofrece ir a Conexiones.

1. Revisa la notificación visible (aplicación, destinatario y texto); añade tono y contexto escritos por ti si lo deseas.
2. Revisa exactamente el modelo/modo, mensaje, tono y contexto que compartirás a través del servicio Nexora vinculado. El botón **Compartir y generar** autoriza exclusivamente esa solicitud; cancelar no llama al proveedor. Se puede consumir cuota del proveedor. No se realizan reintentos ni sustituciones.
3. El resultado del servidor es solo una sugerencia. Si no hay borrador válido o requiere revisión, no se inventa texto.
4. Edita el borrador, de hasta 1200 caracteres recibidos. La respuesta de Android admite hasta 500; si supera ese límite el editor conserva los cambios hasta que la acortes. **Revisar** muestra destinatario concreto y respuesta final; **Enviar** es un segundo consentimiento independiente.
5. Android vuelve a localizar la notificación activa antes de generar, al recibir el borrador, antes de revisar y antes de despachar. Si cambió su identidad, mensaje, fecha, permiso o disponibilidad, se descarta. El mismo token se verifica de nuevo contra el bridge tras generar; si se revocó en el servidor, cambió la credencial local o falló la comprobación, no se muestra el borrador. La identidad local de sesión también se comprueba al confirmar. La ventana de frescura es de dos minutos (tolerancia de desfase futuro de cinco segundos). Si sales a segundo plano, navegas fuera o descartas, se invalida el resultado (la solicitud al proveedor, si ya se autorizó y comenzó, puede terminar).
6. Se exige detener una regla temporal automática antes de utilizar IA, para reducir conflictos de respuesta. Las reglas de texto fijo continúan independientes y nunca reciben salida de IA. La aceptación de una acción RemoteInput por Android no demuestra que el mensaje haya llegado a WhatsApp.

## Contrato Android
El cliente realiza POST /v1/replies/draft sobre HTTPS con el token de sesión Nexora. Únicamente envía:

    {"model":"auto","message":"Texto individual que se revisó","style":"Tono opcional","context":"Contexto opcional escrito por el usuario"}

Nunca envía el nombre de contacto, la clave de notificación, el identificador de remitente o conversación, historial, adjuntos ni contenido de otros mensajes. La bandeja y borrador no se persisten ni se añaden a la conversación de IA general. Model solo acepta auto o un destino permitido de OpenClaw, sujeto además al catálogo real del servidor. La notificación debe aportar su texto completo (máximo 1200 caracteres de lectura local), no texto truncado o de adjunto. Tono máximo 200, contexto máximo 1000. Un resultado needs_review:true requiere draft:null; cualquier respuesta incompatible se rechaza. No hay ejecución de acciones por contenido generado.

## Validación y límites
- Suite JVM de 23 pruebas (incluye identidad, frescura, límites y abstención) ejecutada localmente con JUnit 4.13.2; datos sintéticos.
- Smoke del proyecto 0.7 actualizado: usa una APK de fixture separada y sin red, instalada exclusivamente en el emulador desechable de GitHub CI (nunca en un teléfono personal ni incluida en el APK distribuido), que publica un aviso MessagingStyle sintético directo e inequívoco. Comprueba que aparece una opción de borrador solo para ese aviso permitido, que sin vincular se bloquea, que cancelar la revisión de una respuesta no despacha nada al receptor sintético y que revocar el permiso elimina su acceso. Se mantienen las pruebas de rutinas, recordatorios, modelo y selección de apps.
- Pendiente CI Android integrada exacta con el bridge, y luego una prueba en teléfono físico con conversación de prueba consentida. No se usó cuenta real de OpenAI ni se envió WhatsApp. No se añadió un servicio de accesibilidad, un bot de envío autónomo ni lectura del historial.
