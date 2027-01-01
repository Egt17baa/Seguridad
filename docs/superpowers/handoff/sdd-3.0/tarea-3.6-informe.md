# Tarea 3.6, paso 2: las copias de la 2.x, a medias (1-1-2027)

- **La 2.0.0 en Android 16, sin copia todavía.** En el contenedor, sin KVM, el guion tarda 2 h 8 min y llega hasta «Exportar bóveda», con todas las entradas guardadas. Ahí falla: el botón está desactivado, y la 2.0.0 solo lo desactiva con la bóveda bloqueada (`SettingsScreen.kt:698` de la `v2.0.0`).
- **Causa probable, sin demostrar:** el bloqueo a los 5 minutos sin usar la bóveda (`Settings.kt:42` de la `v2.0.0`). Desde el último guardado hasta el botón hay diez lecturas de la pantalla, de unos 25 a 30 s cada una sin KVM. Con KVM son de unos 4 s.
- **El guion no está visto entero:** faltan por ver la exportación, el selector al guardar y la comparación de la copia con su bóveda.
- **Las cuatro, también la 2.0.0,** en la CI, con el trabajo `copias-2x`, que solo corre si se marca `copias_2x`. Usa la imagen entera de AOSP de Android 16 (`arrancar.sh aosp`): el guion copia la tarjeta desde el buscador de AOSP, `com.android.quicksearchbox`, y la imagen de Google, la de `emulador-subida`, no lo trae (mirado en su `system.img`, r07).
- **La rota de Android 13 con tres adjuntos,** de la 2.1.2, es la quinta fila de `copias-2x` (`arrancar.sh aosp33`). La de la 2.0.0, con uno solo, ya está en los recursos: la leyó y la comprobó la 3.0 con `BACKUP_DAMAGED`, y fuera de ese adjunto está entera.
- **Falta:** las cuatro copias, la rota de Android 13 con tres adjuntos, las sumas en `README.txt`, el paso 2 bis y las medidas del paso 3 (`boveda3`, ya escrita).
- **Hasta que entren las copias,** `CopiasReales2xTest` (4 de 4) y `DatosAnterioresPorRustTest.cadaArchivoRealTieneSusTests` están en rojo en esta rama: los archivos que piden no están.
