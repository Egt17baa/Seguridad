# Tarea 3.6: las copias de la 2.x y el punto de partida, a medias (1-1-2027)

**Hecho**
- **Copias de la 2.0.0, la 2.1.0, la 2.1.1 y la 2.1.2 en Android 16,** por su APK publicado, en la CI #223 y, la última, en la #224 (`copias-2x`). Sus sumas, en `README.txt`. La 3.0 las lee, las comprueba y las importa enteras, y el oráculo lee lo mismo.
- **La rota de Android 13 de la 2.0.0,** con un adjunto: `BACKUP_DAMAGED`, y fuera de ese adjunto está entera.
- **Las medidas de `boveda3`,** en `medidas-parte-3.md`. Con 24 MiB ninguna de las dos versiones cabe en 256 MiB.

**Falta**
- **La rota de la 2.1.2 en Android 13, con tres adjuntos.** Falló en la CI #223 y en la #224, al crear la bóveda. Causa, reproducida en un emulador con Android 13 (`android-33;default`) con el mismo error:
  - El guion apaga el teclado recién arrancado Android, y Android 13 lo vuelve a encender a los pocos segundos.
  - `cierra_teclado` no lo veía: Android 13 escribe `mInputShown` en medio de una línea, y el guion lo buscaba en una línea suya.
  - El volcado de la pantalla no enseña el teclado. El toque en «Crear bóveda» caía en una tecla y añadía una letra a «Repítela».
- **El paso 2 bis** y `medidas-arm64`: en la CI.

**Los guiones, tras los fallos de la #223 y la #224:**
- **El teclado:** se apaga hasta que sigue apagado unos segundos después, se reconoce en las dos formas de decirlo y se cierra antes de tocar «Crear bóveda». En el emulador con Android 13 y el teclado encendido, el guion viejo falla y el nuevo crea la bóveda a la primera.
- **Las maestras:** una lectura fallida ya no vale por «coinciden», y se miran otra vez antes de tocar el botón. Si difieren, se dice el largo, el sitio y la clase del primer carácter distinto, nunca el texto (`MaestraDelEmuladorTest`).
- **El aviso:** si es de otra app, se toca «Wait», cinco veces como mucho, y se dice. Si es de Clavero, falla. Si Android no dice de quién es, no se toca.
- **La calma:** antes de empezar se espera, 180 s como mucho, a que la carga baje del número de procesadores.
- **Las teclas:** no se escribe sin que una lectura diga que el campo tiene el foco. Un campo con otro largo se vacía y se escribe otra vez, y las dos maestras también si la app dice «No coinciden»: dos repeticiones como mucho. El registro dice los largos y el teclado de Android, nunca el texto.
- **La matriz de `copias-2x`** tiene ya solo la fila de la rota.

**`seCompruebanYSeImportan`** esperaba `true` de `importReplace`, que dice si se descartó una petición pendiente, no si ha ido bien (`VaultStore.kt:1702`). En una bóveda nueva es `false`. El test no había corrido nunca con copias.

**En rojo hasta que entre la rota de la 2.1.2:** dos tests de `CopiasReales2xTest` (`laRotaDeAndroid13` y `susSumasSonLasDelReadme`) y `DatosAnterioresPorRustTest.cadaArchivoRealTieneSusTests`. Sin ella en la lista, los 4 tests del primero pasan en la app y en `jvm-check`.
