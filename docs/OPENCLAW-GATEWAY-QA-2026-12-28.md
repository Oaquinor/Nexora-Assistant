# Nexora – QA del Gateway de OpenClaw (2026-12-28)

## Resultado
Prueba del puente existente sobre commit base `dfac0df6fd5251f9064e3ad36af0fc71bd24e91e` con el Gateway **real** OpenClaw 2026.12.22 (4c846a0), paquete npm oficial, Node 24.24.0. El proveedor fue un servidor HTTP local sintético de respuesta constante, no un modelo de IA ni cuenta de OpenAI. No se consumió cuota ni se usaron credenciales reales; no se publicó ningún servicio.

| Comprobación | Resultado |
|---|---|
| Configuración CLI válida y arranque real en loopback | PASS |
| Acceso anónimo al catálogo del Gateway rechazado | PASS |
| Preflight confirma un destino de agente permitido | PASS |
| Invitación de un solo uso y rechazo al reutilizarla | PASS |
| Catálogo Nexora autenticado y agente fuera de allowlist rechazado | PASS |
| Bridge -> OpenClaw -> proveedor sintético -> respuesta de vuelta | PASS |
| El proveedor recibe cero herramientas y no se invoca ninguna | PASS |
| Revocación y rechazo posterior de token móvil | PASS |
| Cierre de procesos y puertos loopback sin escucha | PASS |

## Hallazgo importante de seguridad
En las dos primeras pruebas, el proveedor de fixture rechazó el request porque OpenClaw seguía anunciando 3 herramientas de descubrimiento (`dispatch_action`, `tool_describe`, `tool_search`), incluso con `tools.gatewayPolicy.allow=[]` y posteriormente `tools.deny=["*"]`. No ejecutó herramientas. La prueba de texto sin herramientas pasó únicamente después de desactivar Tool Search y declarar explícitamente que el modelo sintético no soporta tools. Esta configuración no garantiza aislamiento de runtimes nativos (especialmente Codex). La advertencia del propio proceso fue que la delegación de aislamiento de ejecución por systemd no estaba disponible en el entorno de prueba. **No se habilitaron cuentas reales**, y el siguiente piloto deberá usar aislamiento comprobado de SO/VM, usuario dedicado y sin montajes de datos personales, además de la política de herramientas y autorización de cuenta.

## Configuración reproducible de fixture
Instalar la versión exacta en un directorio dedicado mediante npm, no daemon global. Configurar ruta de estado privada, token aleatorio y distinto al token móvil, entorno de proceso sin credenciales del host y sólo los puertos loopback 19789 (Gateway) y 19790 (fixture). Usar un solo modelo sintético `qa-fixture/echo`, API compatible OpenAI, base URL `http://127.0.0.1:19790/v1`. El fixture devuelve una respuesta constante y rechaza cualquier request con tools; no guarda prompts.

Fragmento de políticas probadas (no es configuración de producción completa):
```json
{
  "gateway": {
    "mode": "local",
    "bind": "loopback",
    "auth": {"mode": "token", "allowTailscale": false},
    "controlUi": {"enabled": false},
    "http": {"endpoints": {"chatCompletions": {"enabled": true}}}
  },
  "tools": {
    "profile": "minimal",
    "deny": ["*"],
    "gatewayPolicy": {"allow": []},
    "toolSearch": false
  },
  "cron": {"enabled": false},
  "discovery": {"mdns": {"mode": "off"}}
}
```
En el modelo del proveedor personalizado añadir `"compat":{"supportsTools":false}`. Validar configuración por CLI, no aplicar a un Gateway existente ni cambiar el servicio del usuario. Primero ejecutar preflight sin probe real; luego crear un SessionStore de fixture e invitar/revocar un cliente ficticio y comprobar respuesta de texto por el Bridge, sin publicar puertos. Terminar procesos y verificar sockets cerrados.

Pendiente: OpenAI/Codex OAuth real y lista de modelos autorizados por cuenta, TLS privado Android→Bridge, prueba en teléfono físico. No confundir los destinos de agentes `openclaw/default` con modelos autorizados por un proveedor.

Fuentes: https://docs.openclaw.ai/gateway/openai-http-api ; https://docs.openclaw.ai/gateway/config-tools/tool-policy ; https://docs.openclaw.ai/gateway/config-tools/custom-providers ; https://docs.openclaw.ai/tools/tool-search .

## Segundo ensayo: selección real de destino en el Gateway
Tras crear dos agentes de prueba `openclaw/fast` y `openclaw/advanced` con dos IDs de modelo sintético independientes, configurados en `agents.entries` con `agents.ownership="explicit"`, `agents.defaults.systemAgent.agentId` y `authInheritance.agentId` apuntando a fast, sin fallbacks, la CLI validó el esquema. El preflight confirmó dos destinos de agente y el bridge realizó exactamente tres solicitudes al fixture (cero tools cada una), en este orden:
- Manual `openclaw/advanced` → `echo-advanced`: PASS.
- Automático, saludo breve → `openclaw/fast` → `echo-fast`: PASS.
- Automático, análisis de arquitectura ficticia → `openclaw/advanced` → `echo-advanced`: PASS.
También se rechazó un ID de agente no autorizado, se revocó la sesión, y se verificó cierre de ambos puertos. No prueba elegibilidad de planes ni modelos de pago; los nombres de fixture no son modelos comerciales.

## Tercer ensayo: borradores contextualizados (0.7)

Sobre una instalación aislada nueva del mismo paquete npm oficial 2026.12.22, se ejecutó una prueba HTTP del endpoint `/v1/replies/draft` contra el **Gateway real** y un proveedor sintético local. La configuración fue validada por la CLI. El puente recibió tres solicitudes distintas, sin IDs de contactos, con un agente permitido. El Gateway transmitió la instrucción fija de borrador, el contenido de prueba y un límite de 800 tokens de completado; el fixture observó cero herramientas en las tres peticiones. Se obtuvieron HTTP 200 para los dos borradores diferenciados (reunión y saludo) y para la abstención solicitada (petición ficticia de contraseña). El acceso anónimo fue rechazado con 401, el agente no permitido con 403. Exactamente tres solicitudes al proveedor sintético. Ambos procesos y puertos loopback cerrados al terminar.

**No se probó la conducta de un modelo de IA:** el fixture devolvió resultados de prueba deterministas; no prueba que un modelo real comprenda el tono o se abstenga correctamente. Tampoco se enviaron mensajes ni se accedió a cuentas, datos de WhatsApp o credenciales reales. La prueba de conducta y consentimiento del dispositivo sigue siendo un requisito del piloto. El puente rechaza por defecto borradores hasta que el operador habilite los agentes específicos de texto, tras validar aislamiento y políticas reales. La instrucción de borrador no es sustituto del aislamiento de herramientas.

## Planificación de encargos (29 de diciembre, 0.13)
En una instalación aislada del paquete npm oficial 2026.12.22 (4c846a0), con configuración validada, Gateway enlazado a loopback, herramienta denegada y un proveedor HTTP de fixture que rechaza herramientas, se ejecutó `POST /v1/plans/propose` del código 0.13. Se verificó acceso anónimo 401, agente no autorizado 403, dos solicitudes reales Bridge → Gateway → fixture que devolvieron un conjunto de tareas y una pregunta, con cero herramientas en ambas. No se consumió cuota de IA, no se usaron credenciales ni se expuso un servidor. Se cerraron los procesos. Esto valida la ruta y el contrato, no el comportamiento de un modelo real ni un servicio comercial.
