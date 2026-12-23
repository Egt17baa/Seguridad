Datos fijos de la 3.0, parte 2, tarea 2.2 (DatosFijosTest). Datos inventados; no salen de ningún teléfono.
Escritos por el oráculo de los tests (app.seguridad.oraculo, el código de la v2.1.2) con el aleatorio fijo AleatorioFijo(212) y KdfParams(1024, 1, 1).
boveda-v4-contactos.json: una bóveda (formato seguridad-vault v4), revision 1, masterCheckedAt = 1800000000000. Contraseña maestra: maestra-de-prueba-contactos. Nombre: «Bóveda con contactos». Entradas, en este orden:
«Foro de ejemplo» (e1, LOGIN, usuaria / clave-de-prueba), «Mi identidad» (yo, IDENTITY, la semilla 0x11, 0x12… de 32 bytes),
«Ana» (ana, CONTACT, verificada por QR, la tarjeta de la semilla 0x21, 0x22…), «Bea» (bea, CONTACT, sin verificar, semilla 0x31, 0x32…)
y dos contactos con una tarjeta guardada que ya no se lee: «Cea» (cea, semilla 0x41, 0x42…; la tarjeta está bien firmada, pero su nombre no está en NFC) y «Dea» (dea; no es Base64).
boveda-v4-contactos.sgbak: la copia de esa bóveda (seguridad-backup con marcador 3), escrita a la vez por el mismo código. Lleva el mismo vault.json; no hay adjuntos.
Se leen para siempre y no se vuelven a generar. losDatosFijosSonLosDelOraculo comprueba que son, byte a byte (la copia, archivo a archivo, porque el ZIP lleva la hora), los que escribe el generador, DatosFijosTest.escribirDatosFijos.
Para rehacerlos en otra carpeta: CLAVERO_ESCRIBIR_FORMATOS=<carpeta> ./gradlew -p jvm-check test --tests '*DatosFijosTest' --no-daemon --max-workers=1
