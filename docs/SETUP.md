# Conexión a tu OpenClaw
Este es un entorno privado de pruebas. No publiques el puerto del Gateway en Internet.
1. Instala OpenClaw del proyecto oficial y completa su configuración oficial.
2. Crea un agente dedicado con las herramientas deshabilitadas inicialmente; autoriza las herramientas que realmente necesites después de revisarlas. No alojes un agente con acceso irrestricto a archivos y shell para clientes de red.
3. En la configuración de OpenClaw combina (no sobreescribas tu configuración completa) la opción `gateway.http.endpoints.chatCompletions.enabled: true`. El Gateway debe usar autenticación y permanecer en loopback.
4. En una terminal privada exporta secretos nuevos. Ejemplo Linux/macOS:
```bash
export OPENCLAW_ORIGIN=http://127.0.0.1:18789
# Solicita al operador el token del Gateway, evita escribirlo en el historial:
read -rs OPENCLAW_GATEWAY_TOKEN; export OPENCLAW_GATEWAY_TOKEN
export NEXORA_MOBILE_TOKEN="$(python -c 'import secrets; print(secrets.token_urlsafe(40))')"
export NEXORA_AGENT=openclaw/default
python bridge/nexora_bridge.py
```
En PowerShell establece las mismas variables de entorno usando un gestor de secretos o una entrada protegida. Conserva el token móvil en tu gestor de contraseñas; no lo publiques ni lo envíes por chat.
5. Configura HTTPS con un proxy que controles, ligado al bridge en `127.0.0.1:8788` (ejemplo Caddy si ya tienes DNS, TLS y red privada configurados):
```
nexora.example.com {
    reverse_proxy 127.0.0.1:8788
}
```
Restringe por VPN o firewall; no expongas directamente el Gateway. Nexora rechaza HTTP y redirecciones. No desactives verificación TLS; usa certificados de confianza.
6. Abre Nexora, Conexión, escribe el origen HTTPS del bridge sin una ruta y el token móvil. El modelo debe coincidir con `NEXORA_AGENT`. Guardar no prueba la conexión; envía una consulta. El token de operador no se entrega al navegador ni a la app.
7. Si tienes 401, revisa el token móvil. Si 502, revisa el Gateway, su endpoint y el modelo; si 429, espera o revisa la cuota. No hay fallback facturable automático.
8. Revoca la conexión rotando el token móvil en tu servidor y reiniciando el bridge. Desconectar en la app elimina las credenciales locales, pero no invalida la credencial del servidor.
