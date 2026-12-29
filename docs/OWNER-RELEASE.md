# Entrega estable bajo firma del propietario

La APK estable conserva el identificador `com.ojunny.nexora`; las APK preview usan otros identificadores y no pueden migrar sus datos automáticamente. No se ha generado una clave de publicación en nombre de Oliver ni registrado una nueva app en Play.

Antes de distribuir, completar las pruebas del candidato exacto y descargar el artefacto CI Release readiness (unsigned), con APK, AAB y release-readiness.json. Guardarlo fuera de control de versiones. Verificar la procedencia y los hashes del commit y del artefacto. El APK estable debe estar firmado por una clave que Oliver custodie y pueda respaldar; si ya existe una aplicación con este identificador, conservar su linaje de firma. Si todavía no existe, elegir entre distribución privada y Play App Signing antes de crear/autorizar la clave. Play puede usar una clave de firma distinta a la clave de carga; una APK firmada con la clave de carga no necesariamente puede actualizar la instalada por Play.

En una terminal local del propietario (Java y Android SDK disponibles), después de comprobar la huella SHA-256 del **certificado público** autorizado:

```bash
python3 scripts/sign_owner_release.py \
  --apk app-release-unsigned.apk --bundle app-release.aab \
  --evidence release-readiness.json \
  --keystore /ruta/privada/clave-del-propietario.jks --alias ALIAS_PROPIO \
  --expected-cert-sha256 HUELLA_PUBLICA_CONFIRMADA \
  --aapt2 /ruta/sdk/build-tools/35.0.0/aapt2 \
  --apksigner /ruta/sdk/build-tools/35.0.0/apksigner \
  --out nueva-carpeta-release
```

Los firmadores solicitan contraseña en la terminal. No subir archivos JKS, contraseñas ni tokens al repositorio, chat, CI o enlaces de descarga. El script exige el certificado esperado, verifica identidad y hashes contra el candidato sin firma, vuelve a verificar el APK y AAB firmados y no publica. La salida incluye un informe con huella y hashes públicos, no la clave.

La firma no certifica conectores externos ni sustituye la autorización de prueba real. Realizar instalación en dispositivo de prueba, actualizar sobre una instalación de firma idéntica, revocar permisos y comprobar datos; después decidir publicación interna/cerrada. [Documentación oficial de firma Android](https://developer.android.com/studio/publish/app-signing).

**Ensayo 29 dic. 2026:** el script se ejecutó sobre los APK/AAB sin firma de 0.13 del commit 5be15129cc572d979aca07470f55c9d053658038 con una clave efímera de QA creada sólo para el ensayo. Validó identidad, huella y firmas de ambos paquetes. Se eliminaron el keystore y las salidas firmadas de ese ensayo; nunca se distribuyeron. La clave real todavía debe quedar bajo custodia del propietario.
