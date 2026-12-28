# Nexora 0.10: inicio de sesión sin códigos técnicos

## Decisión de producto

Una persona que instala Nexora no tiene que conocer OpenClaw, copiar claves de API, pedir una invitación ni configurar un servidor para conversar con IA. La experiencia principal para la instalación personal/local es **Continuar con ChatGPT**. Se abre el navegador del sistema, el usuario elige su cuenta y revisa las autorizaciones en el sitio oficial, y vuelve a Nexora. Las acciones de Android, recordatorios, rutinas y el modo reunión local siguen siendo utilizables sin iniciar sesión.

La ruta directa utiliza la integración publicada por OpenAI para clientes locales/open-source (no es una sesión de la web de ChatGPT ni una API key). La autorización de identidad y la autorización de consumo del plan son decisiones separadas. La aplicación no tiene derecho a activar consumo si solamente recibió identidad. El catálogo procede de la cuenta autorizada: no hay modelos, suscripciones, cuotas ni acceso ilimitado inventados. Una cuenta gratuita o no elegible puede continuar usando funciones locales; no se solicita una tarjeta, se compran créditos ni se cambia a una API de pago de forma automática.

**Alcance de distribución:** esta preview se prueba como cliente de uso personal instalado en el teléfono. No se afirma que Nexora sea un socio comercial aprobado ni que una futura edición de pago o servicio multiusuario remotamente alojado pueda utilizar este mecanismo. Esa modalidad requiere la integración/participación comercial que indique OpenAI. La conexión del motor OpenClaw remoto permanece independiente, administrada por el operador con aislamiento y acceso explícito. No se copian credenciales del teléfono al servidor; no se usan identificadores OAuth de otros productos, contraseñas, cookies ni endpoints internos.

## Flujo de experiencia

1. Inicio: acción principal `Continuar con ChatGPT`, explicación breve de que la IA puede usar solicitudes elegibles de tu plan con tu consentimiento. Lo local sigue disponible.
2. Al pulsar: navegador del sistema en `auth.openai.com`. No formularios de credenciales propios, no WebView. El código OAuth es interno y no se muestra ni se solicita copiar.
3. Regreso: Nexora comprueba el resultado en el dispositivo. Si el usuario cancela, deniega, pierde conexión, expira la transacción o el navegador no vuelve, debe poder seguir en modo local y volver a intentarlo, no quedar bloqueado.
4. Identidad verificada: mostrar cuenta de forma reconocible, indicar si otorgó plan para inferencia o no. Si hay consentimiento de uso, confirmarlo por primera vez y dar acceso a **Gestionar uso** en [los ajustes oficiales](https://chatgpt.com/settings/usage).
5. Obtener catálogo disponible autenticado, respetar orden y mostrar únicamente opciones ofrecidas. Manual/automático siguen visibles, sin presentar un modelo predeterminado inventado. Si catálogo no disponible/empty, no llamar al modelo.
6. Mostrar el modo activo (local, cuenta ChatGPT o conexión privada de equipo). Si se cambia de cuenta o modo, no reutilizar historia o resultados pendientes del otro contexto. El borrador con IA conserva revisión explícita antes de enviar el mensaje a un tercero.
7. Salir/revocar desde Perfil. No bloquear la agenda local ni borrar tareas sin petición. Si no se confirma revocación remota, detener solicitudes, borrar tokens locales, informar acceso no confirmado y ofrecer gestionar las conexiones del proveedor desde los ajustes descritos en la [guía oficial](https://help.openai.com/en/articles/20001542-using-your-chatgpt-plan-in-other-apps-and-sites).

La opción de OpenClaw gestionado sigue siendo útil para las herramientas remotas; se presenta como una capacidad adicional y no como requisito técnico del usuario común. La instalación real del motor, verificación de cuenta y permisos remotos se realizan con autorización y no con un acceso simulado.

## Contrato técnico de referencia

- [OpenAI: inicio para una app local/open-source](https://developers.openai.com/siwc/token-sharing-open-source/sign-in). Descubrimiento oficial: [OIDC metadata](https://auth.openai.com/.well-known/openid-configuration). Primera autorización: identificador dinámico del cliente, nombre real Nexora Assistant, identificador opaco de host estable y diferente por instalación; nunca usar correo como host ni el identificador de un proveedor distinto.
- El navegador devuelve un código a `http://127.0.0.1:<puerto>/auth/callback`; listener sólo en loopback, conexión breve; estado aleatorio y consumido una vez; PKCE S256, nonce y URI exacta. No escribir ese callback ni el código en logs. Registrar el identificador emitido de esa cuenta, no el identificador dinámico de entrada.
- Intercambio por HTTPS directo con el token endpoint de OpenAI; validar ID token con JWKS publicados, firma RS256, issuer exacto, audiencia del cliente emitido, nonce, expiración y sujeto; conservar registro independiente por cliente y sujeto, no por correo. No aceptar endpoints o JWT de una página no confiable.
- Permisos de plan reales salen del token response. Proteger access, refresh e ID tokens mediante Android Keystore, ningún token de plan se envía al bridge de Nexora. Mantener el mismo cliente en reautorización, renuevo serializado y reemplazo atómico. [Gestión de cuentas y sesiones](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions).
- [Catálogo e inferencia](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference): GET del catálogo oficial de modelos usando el token consentido, catalog entries con visibility apta para mostrar; POST al endpoint público de Responses con contexto de conversación acotado, almacenamiento desactivado y stream; no considerar una respuesta exitosa hasta evento terminal completado. No usar endpoints privados, no enviar herramientas remotas no habilitadas. Rechazar respuestas incompletas/fallidas, sin fallback de pago ni repetición automática. [Restricciones de preview](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations).
- [Guía experencial](https://developers.openai.com/siwc/ui-ux-guidelines) y [uso de plan en otras apps](https://help.openai.com/en/articles/20001542-using-your-chatgpt-plan-in-other-apps-and-sites): diferenciar identidad, permiso de uso y modelo elegible, mostrar la vía a ajustes oficiales; no afirmar métricas/planes ficticios.

## Gates de calidad

| Caso | Evidencia necesaria |
| -- | -- |
| APK recién instalada | Acción principal disponible sin invitación, pantalla sin cuenta veraz, rutinas y tareas locales funcionan. |
| Inicio/cancelación | Navegador real abre sólo endpoint oficial; QA usa fixture sin cuentas; cancelar/restablecer vuelve a estado anterior, no emite solicitudes IA. |
| Callback | Estado incorrecto/duplicado/expirado, error de usuario, URI y datos inesperados, código reutilizado; ningún token sin validación. |
| Identidad | Firma falsa, issuer/audience/nonce incorrecto, exp, sujeto ausente, registro distinto; rechazo y preservación del registro anterior. |
| Plan | Identidad sola no habilita inferencia, autorización correcta requiere scopes, modelos sin acceso no seleccionables, catálogo no disponible bloquea inferencia. |
| Renovación/salida | Rotación controlada, expiración, revocación confirmada o aviso de no confirmada; ningún acceso tras cancelar sesión. |
| Inferencia | Fixture con catálogo y respuesta stream completa; EOF, error/limit/incomplete sin éxito ficticio; ausencia de llamadas a proveedor real en CI. |
| Responsivo | 320/390/720dp y navegación accesible, teclado, estados de login, mantener regresiones 0.9 y pulido visual. |

La prueba física final requiere que Oliver elija autorizar su cuenta en el sitio oficial **desde su propio teléfono**; no se debe recoger su contraseña, código de seguridad, token ni reenviar información de su cuenta. El resultado de fixture demuestra el contrato de integración, no el acceso real ni el límite de su cuenta. Si el usuario desea una edición comercial alojada, revisar requisitos de la plataforma y plan antes de distribuirla.
