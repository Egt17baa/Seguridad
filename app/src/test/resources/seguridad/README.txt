Exportación JSON real escrita por el código de la etiqueta v1.0.2 (VaultStore.exportText) con KdfParams(1024, 1, 1).
Contraseña maestra: maestra-de-prueba. Entradas: «Banco» (LOGIN, usuario ana, contraseña clave-1.0.2) y «Correo» (TOTP JBSWY3DPEHPK3PXP).
Bóveda real escrita por el código de la etiqueta v1.1.1 (el vault.bin de VaultStore, formato seguridad-vault v2) con KdfParams(1024, 1, 1): vault-1.1.json.
Contraseña maestra: maestra-de-prueba. Entradas: «Banco» (LOGIN, usuario ana, contraseña clave-1.1, con el adjunto hola.txt, texto «hola») y «Correo» (TOTP JBSWY3DPEHPK3PXP). Reloj fijo: masterCheckedAt = 1790000000000 (los tests que desbloquean con clave inyectan un `now` cercano).
Copia real escrita por el código de la etiqueta v1.1.1 (VaultStore.exportBackup, seguridad-backup v1) de esa misma bóveda: backup-1.1.sgbak. Lleva el mismo vault.json (idéntico byte a byte a vault-1.1.json) y el adjunto cifrado en att/.
Bóveda escrita por el código de la 1.4.3 (main en a3ac942: VaultCrypto.create y VaultCrypto.write, formato seguridad-vault v3) con KdfParams(1024, 1, 1): vault-1.4.3.json (2.0, tarea 1).
Contraseña maestra: maestra-de-prueba-143. Datos inventados. Reloj fijo: masterCheckedAt = 1800000000000, revision 1. Entradas, en este orden:
«Foro de ejemplo» (e1, LOGIN, usuaria / clave-actual-143, https://foro.example, nota «nota del acceso», favorita, etiqueta «trabajo», passwordHistory: clave-vieja-2 en 1799999998000 y clave-vieja-1 en 1799999997500),
«Nota de prueba» (e2, NOTE, «texto de la nota»), «Correo de ejemplo» (e3, TOTP JBSWY3DPEHPK3PXP, emisor Ejemplo, cuenta usuaria@example.org)
y «Cartera de prueba» (e4, SEED, la frase de prueba pública de BIP-39 «abandon … about»). Ninguna tiene adjuntos.
Bóveda escrita por el código de la v2.1.2 en la JVM (el oráculo de los tests, app.seguridad.oraculo.vault: VaultCrypto.create y VaultCrypto.write, formato seguridad-vault v4): vault-2.1.2.json (3.0, parte 1, R8-18). Se escribió una sola vez y no se vuelve a generar. No es una bóveda exportada de ningún teléfono.
Coste por defecto de la 2.1.2: KdfParams(65536, 3, 1), 64 MiB y 3 pasadas. Contraseña maestra: maestra-de-prueba-212. Datos inventados. Reloj fijo: masterCheckedAt = 1800000000000, revision 1. Nombre: «Bóveda de prueba 212». Carpetas: «Trabajo» (f1) y, dentro, «Proyectos» (f2). Entradas, en este orden:
«Foro de ejemplo» (e1, LOGIN, usuaria / clave-actual-212, en f2, passwordHistory: clave-vieja-2 en 1799999998000 y clave-vieja-1 en 1799999997500; una versión anterior en su historial; el adjunto notas.txt, «línea de prueba 212» 250 veces),
«Correo de ejemplo» (e2, TOTP JBSWY3DPEHPK3PXP), «Cartera de prueba» (e3, SEED, la frase de prueba pública de BIP-39 «abandon … about») y «Nota borrada» (e4, NOTE, en la papelera desde 1799999999000).
Copia de esa bóveda, escrita a la vez por el mismo código (writeBackup, seguridad-backup con marcador 3): backup-2.1.2.sgbak. Lleva el mismo vault.json (idéntico byte a byte a vault-2.1.2.json) y el adjunto cifrado en att/.
Copias reales de cada 2.x (3.0, parte 3, tarea 3.6), hechas el 1-1-2027 por su APK publicado, en un emulador con Android 16, con scripts/emulador/copias-2x.sh (CI #223, y la #224 la de la 2.1.2; trabajo copias-2x) y datos inventados. Contraseña maestra y contenido, en CopiasReales2xTest. No se vuelven a generar.
apk-2.0.0.sgbak: a20aa88d3fabb8ec20938ce346243b43416f0fbbc81d4c890137c90995f6b22c
apk-2.1.0.sgbak: c6fef86f63b98b26189a76576c48862c8e2ce091a29d420ea4232bebcfd1773d
apk-2.1.1.sgbak: ccea5ae2d636d80aa4bbd287886dc1dd3186d2bd930d4a57eafd1e216cc77c93
apk-2.1.2.sgbak: 114df66107b91ff12042ea1107a64a4093e778d566a99ec4a9c0d13e8aef4d03
Copia rota de verdad (3.0, parte 3, tarea 3.6, R81), hecha el 27-12-2026 en un emulador con Android 13 por el APK publicado de la 2.0.0, con scripts/emulador/copias-2x.sh y datos inventados. Contraseña maestra, en CopiasReales2xTest. En Android 13, la 2.x estropeaba el primer adjunto de cada copia; este lleva uno solo. Lo demás está entero. No se vuelve a generar.
apk-2.0.0-android13.sgbak: fcc03a6c7b6495b7f5796eebaee29b546ca35649f074e35b37600ed9a28deda6
La misma rota, con tres adjuntos (3.0, parte 3, tarea 3.6, R81), hecha el 1-1-2027 por el APK publicado de la 2.1.2 en un emulador con Android 13 y el mismo guion. De los tres, está roto el primero. No se vuelve a generar.
apk-2.1.2-android13.sgbak: 108d29b4c9d840fe7c04b34bdcc8d89dfec2c1e4b5e02f971e6935ec896be91c
