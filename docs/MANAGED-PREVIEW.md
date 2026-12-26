# Nexora 0.2 — operación administrada

## Qué obtiene el usuario
- Android nativo con inicio, orbe animado (respeta reducción de movimiento), conversación, acciones, Mi día y perfil.
- Dictado y reproducción, diecisiete acciones locales, alta de tareas por voz/texto, lista local y evento de calendario a revisar.
- Vinculación con invitación de un solo uso, no campos de servidor, modelo, ni token. El usuario confirma el dominio del servicio.
- Sesión cifrada en Android Keystore y revocable; no significa que la credencial del proveedor ya haya sido probada.

## Qué configura Nexora internamente
OpenClaw no es un límite de aislamiento seguro entre clientes no confiables. Uno por cliente, bajo usuario de SO separado o contenedor/VM con aislamiento real, directorio de datos y credenciales exclusivos, red y herramientas limitadas. No ejecutar varios clientes sobre el Gateway personal de Oliver. Para la prueba de un solo individuo, preparar únicamente un Gateway de QA dedicado. No publicar el puerto 18789. El Bridge queda en loopback y el proxy HTTPS publica únicamente rutas de Nexora al cliente asignado.

1. Instalar OpenClaw desde su repositorio oficial en este entorno aislado.
2. Ejecutar `openclaw models auth login --provider openai --method oauth` para obtener la autorización oficial de Codex mediante código de dispositivo; el usuario introduce el código solo en la página oficial de autorización que muestre OpenClaw. Si la cuenta y versión admiten Sign in with ChatGPT, usar `--method siwc`. Nunca capturar contraseña, cookies ni tokens del navegador de ChatGPT. La suscripción no equivale a API ilimitada.
3. Verificar que la cuenta es la de ese cliente y una consulta real autorizada funciona. Configurar modelo/agent y habilitar chat HTTP de OpenClaw; deshabilitar capacidades de shell, archivos, red o comunicaciones que no correspondan al producto. **No automatizar a partir de texto del modelo el envío de mensajes, compras o cambios en Android**.
4. Operaciones establece una URL HTTPS dedicada y un directorio privado, ej. `/srv/nexora/tenant-opaque/state`. Iniciar bridge con `NEXORA_SESSION_DB` (ruta absoluta privada a SQLite), `OPENCLAW_GATEWAY_TOKEN` (solo servidor), `OPENCLAW_ORIGIN` (loopback) y `NEXORA_AGENT` (fijo por instancia). No configurar `NEXORA_MOBILE_TOKEN` en modo administrado, excepto migración explícita.
5. Generar invitación con `python3 bridge/create_invitation.py --origin https://<ORIGEN-DEL-CLIENTE> --db /srv/nexora/tenant-opaque/state/sessions.sqlite`. Esta usa el mismo DB del servicio. Entregar el código por canal privado al cliente; expira en 10 min por defecto. La app lo canjea por una sesión individual (30 días), no por la credencial de Gateway ni OpenAI. Rate limit, TLS, no redirecciones o tokens en logs. El servicio debe disponer de proxy con timeout, límites de petición y rate limit por cliente.
6. Abrir Perfil → Vincular mi cuenta. Probar sesión, consulta de texto y revocación. No afirmar OAuth validado hasta que el usuario haya autorizado y funcionen las consultas; verificar la falta de acceso del otro cliente.

## Próxima fase de producto
Cuenta Nexora con inicio OIDC autorizado y provisioning automático de instancia, entrega de código de dispositivo desde un flujo oficial del proveedor, estados/reintentos/cancelación, borrado de cuenta y retención, recuperación de sesión, soporte, cuota y facturación. Proteger orquestación con límites y auditoría. Ninguna credencial se codifica en APK. En este preview el operador realiza la autorización oficial y entrega invitación; no se simula un botón de login exitoso. No hay servidor público Nexora provisionado, dominio ni autorización de proveedor real todavía. Verificar Android físico, modo asistente, permisos y rendimiento, antes de distribución estable.

Referencias: https://docs.openclaw.ai/providers/openai/authentication y https://docs.openclaw.ai/gateway/security
