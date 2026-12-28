# Nexora 0.9 — diseño nativo, no una maqueta

Rediseño sobre el código Android existente. No se usa una interfaz web incrustada ni se reemplazan las funcionalidades del asistente.

## Identidad
El nuevo monograma N usa un único trazo curvo interconectado, dos acentos jade/pervinca, un punto de presencia y un círculo de grafito. Icono adaptable Android 8+, variante redonda y capa monocroma para iconos temáticos compatibles de Android 13+. La marca de cabecera utiliza el icono circular propio, no un emoji o un cuadrado. La esfera de bienvenida comparte la geometría del icono; respeta las animaciones desactivadas del sistema y se detiene cuando deja de verse. No simula que escucha o usa IA.

## Experiencia adaptable
- Fondo grafito cálido, superficies suaves delineadas, texto claro con jerarquía reducida de pesos, acciones principales jade y secundarias separadas mediante bordes. Contrastes de textos verificados en la suite JVM.
- Cabecera compacta, indicador de sesión veraz, perfil con icono de línea. Dock con cuatro iconos nativos, estados seleccionados y áreas táctiles de al menos 48dp, nombre accesible de cada destino. Se oculta al abrir el teclado en Android 11+ para conservar el área del compositor.
- Inicio más corto, sin botón de voz grande duplicado. El compositor conserva micrófono, envío y texto sin enviar al cambiar el diseño; accesos directos Mi día y Modo reunión visibles en un teléfono compacto. El panel de conexión conserva el estado real sin vincular.
- Límite de 580dp para lectura en dispositivos anchos, márgenes según tamaño y cuadrícula de acciones según ancho/escala de texto. Pantallas desplazables con espacio al final, acciones en grupo y tarjetas táctiles compactas.
- Mi día muestra conteo y progreso juntos, acciones de creación/proactividad agrupadas si hay espacio, y conserva todos los recordatorios/seguimientos. Flujos, Conexiones, sugerencias, conversaciones, reglas y configuración conservan sus funciones originales.

## Modo reunión (texto, no llamadas)
Escribir «estoy en una reunión», «modo reunión» o dictar esas frases exactas abre Mensajería para escoger una conversación explícita; **no activa ni envía nada**. En una notificación de WhatsApp/Business compatible e individual, Modo reunión ofrece un texto editable con prefijo fijo «Hola, soy Nexora, su asistente. ». El usuario revisa destinatario, texto literal y duración 15 min/1 h/4 h antes de autorizar. Revalida la notificación, la identidad y el permiso. Es la misma regla local de una conversación, con solo mensajes nuevos, 15 min entre respuestas, máximo tres por hora y parada inmediata. Cambiar reglas sustituye la anterior; no usa IA ni otros chats. No recibe ni habla por teléfono, no representa al propietario y no hace llamadas.

## Evidencia y límites
- Se compiló el código Java y enlazaron recursos con el SDK oficial API 35 en el equipo de trabajo; formato y etiqueta 0.9 comprobados con aapt2. La suite JVM ampliada cubre contrastes, restricciones de pantalla, áreas táctiles, comandos exactos y prefijo del asistente.
- CI del APK distribuible ejecuta regresiones previas y el fixture sintético de conversación individual: consulta sin vínculo, cancelar una respuesta no despacha nada, propuesta proactiva, reunión explícitamente autorizada con una sola respuesta local al receptor QA cuyo prefijo se verifica, detener y revocar. No se usa WhatsApp real.
- Smoke visual adicional sobre el mismo APK en Android 15 a 320/390/720dp: capturas Inicio, Flujos, Mi día, Conexiones, modelos y seguimiento; teclado/compositor, comando local guardado, navegación al modo reunión sin activación, escala de texto 1.3 y área de icono. Intenta capturar el icono real del launcher sin fabricar una imagen si la interfaz del launcher no permite encontrarlo. CI también conserva el paquete separado de QA acelerada de recordatorios.
- La compilación Gradle integrada, lint y capturas reales de la versión final todavía deben verificarse en CI; estas pruebas no sustituyen un dispositivo físico ni una cuenta real de IA o WhatsApp. No se afirma atención automatizada de llamadas, envío autónomo IA, ni activación por palabra permanente.
