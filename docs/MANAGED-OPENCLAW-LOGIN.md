# Nexora: OpenClaw interno, sin códigos ni direcciones para el usuario

## Qué queda oculto
La APK publicada contiene **sólo el origen HTTPS público** de Nexora, configurado por nosotros durante la compilación. El usuario pulsa «Continuar con ChatGPT» y autoriza su identidad en el navegador oficial. Nexora recibe una sesión propia y consulta a la instancia OpenClaw que el operador ha asignado internamente; no recibe tokens de OpenClaw, credenciales del proveedor, puertos internos ni invitaciones NX1. Un build sin origen no simula un servicio administrado: conserva el piloto local y la autenticación oficial de cliente OSS.

```
Teléfono ─HTTPS─> Nexora Control (sesión móvil opaca)
                  ├─ OAuth identidad oficial (PKCE, nonce, state)
                  └─ ruta interna verificada y aislada por cuenta
                      └─ bridge loopback de su instancia
                          └─ OpenClaw loopback -> proveedor IA autorizado
```

El build administrado usa un cliente OIDC comercial registrado de Sign in with ChatGPT, **sólo identidad**, no el token de inferencia del teléfono. [Guía oficial](https://developers.openai.com/siwc/website): el acceso de socios comerciales es una prueba limitada; necesitamos el cliente aprobado y callback registrado. El código abierto de OpenClaw no concede por sí mismo hosting, cuotas o acceso de ChatGPT Plus de terceros. El operador debe autorizar cada proveedor de IA en su propia instancia (o un proveedor facturado explícitamente como parte de una membresía), sin reenviar credenciales móviles ni compartir la sesión personal de Oliver.

## Instalación del piloto de propietario
1. Elegir una VM/VPS **dedicada a Nexora**, no el servidor de Encore ni un equipo que contenga archivos o navegadores personales. Antes de comprar o activar servicios, confirmar coste, dominio y modalidad elegida.
2. Crear usuario de servicio `nexora-control`, entorno Python y directorio privado `/var/lib/nexora/control` modo 0700 (propiedad del usuario de servicio); instalar `bridge/managed/requirements.txt`. Mantener el archivo real `/etc/nexora/managed.json` modo 0600 y bajo custodia del operador. `deploy/managed/managed.example.json` es ejemplo no operativo.
3. Configurar un dominio HTTPS propio, proxy sólo a 127.0.0.1:8795, sin logs de parámetros/cuerpos de OAuth; registrar el callback exacto `https://<dominio>/auth/openai/callback` en el cliente OpenAI comercial aprobado. Configurar el método oficial de autenticación del cliente, y si es confidencial, su secreto exclusivamente en el servidor. Las credenciales nunca se incluyen en el APK. La fábrica de producción falla cerrada sin esta configuración.
4. Preparar OpenClaw de acuerdo con [PRIVATE-PILOT.md](PRIVATE-PILOT.md): usuarios/estado, tokens y puertos loopback independientes, política de herramientas, catálogo explícito, autorización real de cada cuenta. No habilitar un acceso automático a otra cuenta ni proveedor facturado por defecto. No montar datos del cliente en un workspace compartido.
5. Iniciar Control con `uvicorn managed.server:production_app --factory --app-dir bridge --host 127.0.0.1 --port 8795 --workers 1 --no-access-log --no-proxy-headers` o la unidad de servicio de ejemplo. Usar un único proceso para los límites locales en este piloto; para escalar a SaaS, migrar límites y estado operacional a almacenamiento compartido y establecer aislamiento por proceso/contenedor y observabilidad sin datos sensibles.
6. Compilar con `gradle :app:assembleRelease -PnexoraManagedOrigin=https://<dominio>`. Probar primero variante debug privada. El usuario inicia sesión normalmente; si su instancia aún no está asignada, muestra «identidad confirmada, pendiente activación». No pide una invitación. Tras comprobar la identidad del piloto en canal autorizado, listar las inscripciones opacas con `PYTHONPATH=bridge python -m managed.admin --config /etc/nexora/managed.json enrollments`, asignar su identificador de cuenta a su instancia autorizada en `routes` e iniciar nuevamente el servicio. Ejemplo de campo: `"routes":{"<subject_sha256>":{"origin":"http://127.0.0.1:<port>","token":"<sesión bridge de esa instancia>"}}`. **No** reutilizar puerto/token entre cuentas y no permitir que el cliente elija una ruta. La activación manual es sólo de operador; la autoprovisión de un SaaS con recursos aislados requiere un plano de provisión aparte.
7. El propietario vuelve a iniciar sesión desde la APK, verifica catálogo y una consulta pequeña de IA. Prueba segundo dispositivo, revocación, expiración, denegación de proveedor, y cruce de cuentas (tiene que fallar). El usuario no ve detalles internos.

## Seguridad y evidencia
SQLite guarda los intentos con TTL, hashes de prueba móvil y estado, consumo de navegador una vez, cookie vinculada al navegador, verifier S256 y nonce, y consume el callback atómicamente antes de intercambiar código. Verificación OIDC sólo JWKS oficial, RS256, issuer/audience/authorized party, horas y nonce. Nunca guarda tokens de identidad/proveedor de OpenAI; la sesión móvil es un secreto aleatorio, persistido sólo como hash en backend. Los tokens de sesión tienen TTL de 24 h, revocación y ruta del usuario verificada en cada petición; se limita la API a chat, modelos, salud, borradores y propuestas, sin URLs arbitrarias ni saltos HTTP. El origen y token internos son exclusivos por cuenta, no se devuelven al APK.

El piloto se prueba mediante identidad sintética y dos instancias de bridge simuladas con JWT de fixture, repetición de callback/ticket, prueba móvil equivocada, cuenta sin provisionar, expiración, revocación y cruce de rutas. Esto no equivale a una autorización comercial ni a un servicio en Internet. La IA contextual automática del preview personal sigue requiriendo cuenta directa hasta que se integre una ruta administrada específica con los mismos controles.

## Puesta en producción pendiente de factores externos
- Horario 24/7 y certificado del host, dominio y presupuesto aprobados; control de logs, actualizaciones, respaldo, monitorización y recuperación.
- Cliente de identidad comercial OpenAI registrado y credenciales del operador; o, si el propietario decide otra identidad, configurar la integración oficial correspondiente sin afirmar que sea ChatGPT. La autenticación de uso del plan y el consentimiento de cada proveedor siguen siendo separados.
- Instancia de OpenClaw de propietario configurada y aprobada, prueba de cuenta real y número de instancias que puede soportar el host. Autoprovisión comercial e integración de proveedor requieren diseño de cuotas y separación de datos.
- Firma del propietario, pruebas Android físicas, publicación autorizada. No se hicieron compras ni se conectó un servidor real del usuario durante este cambio.
