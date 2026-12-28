# Nexora: recepción de llamadas y modo reunión

## Alcance y decisiones

Nexora debe responder en nombre del usuario, **declarando que es su asistente virtual**, no fingiendo ser la propia persona. El modo reunión tiene duración explícita y puede detenerse. No se asume acceso a todos los contactos, llamadas o aplicaciones.

| Canal | Ruta técnica | Estado |
| --- | --- | --- |
| WhatsApp personal / Business instalado en Android | Respuesta compatible con RemoteInput a una conversación individual autorizada y una notificación reciente. | Existe el mecanismo local de plantilla y borrador revisado. La entrega con una cuenta real todavía requiere prueba física. |
| Llamada celular entrante | Desvío del operador (si lo admite) o número de prueba dedicado de telefonía con API de voz; el proveedor conduce el audio. | Adaptador de recepción firmado probado en HTTP de loopback. Ningún número, desvío, llamada, voz o transcripción real activado. |
| Llamada de WhatsApp | API oficial de WhatsApp Business Calling para número empresarial elegible, con permisos y configuración explícitos. | No implementada ni equivalente a la cuenta personal instalada. |
| Conversación abierta en tiempo real con IA | Canal de audio del proveedor (p. ej. ConversationRelay) ↔ agente aislado, sin herramientas, con consentimiento y escalamiento a humano. | Siguiente fase; no se implementa con grabación clandestina, altavoz/micrófono como atajo ni API simulada de Android. |

Android permite usar el rol de identificación/filtrado de llamadas para permitir, silenciar o rechazar, pero no entrega los dos canales de audio de una llamada SIM a una app ordinaria. No sustituir el marcador telefónico ni solicitar permisos de contactos o registros para aparentar este acceso. Véanse [CallScreeningService](https://developer.android.com/reference/android/telecom/CallScreeningService) y [Sharing audio input](https://developer.android.com/media/platform/sharing-audio-input).

## Recepción telefónica opt-in

El módulo independiente `bridge/voice_pilot` utiliza TwiML [Say](https://www.twilio.com/docs/voice/twiml/say) y [Gather](https://www.twilio.com/docs/voice/twiml/gather). Es una recepción de voz **por turnos**, no una conversación de IA de formato libre:
1. Operador activa 15, 30, 60 o 120 minutos.
2. La llamada al número dedicado recibe una presentación hablada de Nexora y aviso de que el proveedor transcribirá el mensaje si acepta. Se pide marcar 1 (aceptar) o 2 (terminar).
3. Únicamente después de marcar 1 se abre el Gather de voz: motivo, nombre que el llamante decida mencionar y urgencia. No solicita claves, códigos, pagos o datos sensibles.
4. Si el texto llegó y existe capacidad, Nexora lo guarda en memoria privada por un máximo de 24h. No graba audio, no retiene automáticamente el número de origen, no envía a IA ni promete devolución. El propietario puede consultar y borrar. El contenido es declaración no verificada del llamante.
5. Desactivar o expirar invalida sesiones. CallSid usado no se procesa otra vez en 24h; 30 llamadas, 20 notas, límite de 1000 caracteres por nota, sesión máxima 3 min, fail closed. Reiniciar el proceso elimina notas y desactiva.

### Configuración del piloto privado (NO desplegar automáticamente)

Requiere una cuenta/número dedicado ya autorizado, presupuesto de telefonía aprobado, soporte del país y del operador para desvío, un endpoint HTTPS controlado y pruebas de voz. No utilizar el número personal ni configurar desvío automáticamente. El proyecto no compra ni configura números, no llama a Twilio ni expone puertos públicos.
- Entorno aislado, una sola persona, Python 3 y `python -m pip install -r bridge/voice_pilot/requirements.txt`. Credenciales separadas y fuera de Git por variables de entorno: `NEXORA_VOICE_OWNER`, `NEXORA_VOICE_ORIGIN` (HTTPS exacto), `NEXORA_VOICE_ACCOUNT_SID`, `NEXORA_VOICE_NUMBER` (E.164 dedicado), `NEXORA_VOICE_PROVIDER_TOKEN`, `NEXORA_VOICE_OPERATOR_TOKEN` (32+ caracteres).
- `python bridge/voice_pilot/run.py` escucha **sólo 127.0.0.1:8790**, arranca siempre desactivado, sin ninguna salida de red. Rutas de telefonía POST `/voice/incoming`, `/voice/consent`, `/voice/note`, validan `X-Twilio-Signature` con el SDK oficial, origen fijo y cuenta/número. No se confía en Host o cabeceras de proxy. [Secure webhooks](https://www.twilio.com/docs/usage/webhooks/webhooks-security).
- Rutas **exclusivamente privadas** con token independiente: POST `/operator/arm` JSON `{"minutes":30}`, POST `/operator/stop` JSON vacío, GET `/operator/notes` y POST `/operator/clear` JSON vacío. Nunca publicar /operator detrás de un webhook público; usar acceso separado y autenticado. No enviar secretos a un dispositivo o proveedor distinto.
- Antes de piloto externo: validar TLS y proxy que permita sólo las 3 rutas del proveedor; cuotas, control de acceso y retención del proveedor, requisitos legales de la jurisdicción, consentimientos de participantes, aislamiento, supervisión, ruta de fallback y coste total. No usar en llamadas de emergencia ni líneas críticas. El modo local Android no está conectado todavía a este operador de telefonía.

### QA reproducible

`python -m unittest discover -s bridge/voice_pilot -v` simula HTTP de Twilio mediante firmas del SDK oficial y evalúa la respuesta XML y el estado. Incluye 8 escenarios: entrada→consentimiento→mensaje→consulta, firma inválida/cuenta incorrecta/destino extraño, rechazo, expiración, detener y replay, retención/borrado, duración inválida, callback fuera de orden. No se conecta con Twilio ni se consume IA. Una llamada de prueba real y revisión de audio son gates posteriores, nunca deducibles de este test.

## Fase IA conversacional

[ConversationRelay](https://www.twilio.com/docs/voice/twiml/connect/conversationrelay) y [WebSocket messages](https://www.twilio.com/docs/voice/conversationrelay/websocket-messages) permiten STT/TTS, interrupción y conversación dinámica con un servidor de modelo. Mantener el canal separado del OpenClaw Gateway interno; comprobar firma, consentimiento, sesión, contexto permitido, límite de tiempo/coste, abstención de compromisos, botón de detener, y retorno humano. No dar al agente tools para contactos/pagos/calendario por defecto. El usuario configura qué se puede decir y a quién; no suplantar voz del dueño. Al terminar, generar nota/acción sugerida, nunca ejecutar peticiones del llamante automáticamente. Meta documenta su [plataforma WhatsApp Business](https://developers.facebook.com/documentation/business-messaging/whatsapp/overview), con elegibilidad independiente; el permiso de notificaciones Android no autoriza esa API ni una llamada.

No afirmar que Free/Plus de ChatGPT incluye telefonía o API. La cuenta real del motor sigue pendiente; costes de telefonía y STT/TTS son distintos de la suscripción ChatGPT.
