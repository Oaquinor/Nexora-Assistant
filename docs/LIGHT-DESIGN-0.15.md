# Nexora 0.15: diseño claro
Solicitado por Oliver: la interfaz oscura parecía una aplicación genérica de inteligencia artificial. Se cambia el tema nativo completo, no sólo el fondo de la pantalla inicial.

- Superficies marfil suave, blanco, texto verde oscuro de alto contraste, acciones jade y acento azul discreto.
- Tarjetas, navegación, burbujas, estados, progreso, ajustes, formularios, botones, diálogos Android y barras del sistema comparten el mismo sistema claro. Los iconos de inicio y launcher conservan el monograma Nexora. Sustituimos el orbe brillante animado por una marca plana y tranquila, sin simular escucha.
- La disposición responsiva y los controles de accesibilidad se conservan. Pruebas de contraste WCAG 4.5:1 para textos principales/secundarios, estados y acciones sobre cada superficie definida, toque 48dp, y capturas de emulador de 320/390/720dp. El tema del sistema oscuro no debe cambiar Nexora a una interfaz oscura.
- El piloto de PC administrada de 0.14 sigue disponible mediante configuración de compilación, sin exponer el motor ni secretos. La variante QA genérica sin origen no implica un despliegue real: la APK de PC se construye después de verificar el host HTTPS privado y la cuenta autorizada. No publicar hostname privado.
