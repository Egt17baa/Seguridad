# 3.0, parte 2, tarea 2.9: las firmas de texto y de archivo en el núcleo

23-12-2026. Rama local `local/parte-2-pk`. Código: `1d2fc95c`. Antes, en su propio commit (`4c329e6b`), la ronda de la revisión de la 2.8. No cambia ningún formato ni ningún texto de la app. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado.

## La ronda de la 2.8

- **B-1:** `anadir_bytes` da `Interno` si no hay sitio reservado (`jni/mod.rs`, `hay_sitio`). Con la reserva de `n + m` cambiada a `n`, fallan ahora 14 tests de la JVM; antes, ninguno.
- **B-2:** `elMensajeSeBorra` firma y comprueba 1 MiB y cuenta los bytes borrados. El contador, `NucleoNativo.probarBorrados`, es el de la ronda de la 2.6, copiado igual para que la unión no choque. `laSemillaSeBorra` exige en la fuente `copiar_fijo` y sus dos `Zeroizing`. Con `mem::forget` en el mensaje, al firmar o al comprobar, falla `elMensajeSeBorra`.
- **I-1, I-4 e I-5:** en los planes, donde se pidió.
- **Ed25519ph:** abajo, `losArchivosDeOrdenMixto`.

## Qué hay

- **`pk/texto_firmado.rs`:** normaliza (NFC, saltos de línea, espacios de los extremos, en ese orden), firma y comprueba. Mide primero y escribe después en una sola reserva.
- **`pk/archivo_firmado.rs`:** el resumen de un archivo, que se termina una vez (I-2). La cabecera, el tamaño y la clave de un `.sgsig` se miran antes de leer el archivo, como en la 2.1.2.
- **Kotlin:** `signText`, `verifySignedText`, `signFile` y `verifyFileSignature` llaman al núcleo. Se quedan los textos de los errores y la lectura del archivo; un fallo de lectura sale tal cual (R18-2).
- `fileSigner`, `fileVerifier`, `kemKeyPair` y `hpkeSuite` siguen con Bouncy Castle hasta la 2.11 y la 2.12.

## El NFC (R16-10, R25)

`nfcComoLaJvm` encontró marcas nuevas del hebreo y del árabe, y volvió al director. El código no cambia. Las cifras, con su Java, y la tabla por Android están en `medidas-parte-2.md`.

- **Es 80 y no 79** con Java 21: el 79 de mi mensaje, y el de R25, era una cuenta mía mal hecha. Con Java 17, 130. El test pasa con los dos.
- La aserción de R25-3 (lo que emite el núcleo no lo cambia el NFC de la JVM) pasa con los dos.
- R25-4 y los textos O-1 y O-2 de `abogado-2.9-nfc.md` están en los planes. El README no se ha tocado: su párrafo entra con la 2.12, y la 2.15 lo comprueba.

## Pruebas

| Criterio | Resultado |
|---|---|
| Texto: 3 003 textos, igual byte a byte que la 2.1.2 y comprobado en las dos direcciones | pasa |
| Las firmas guardadas de `seguridad-pk.json` | pasa |
| Los 272 casos frontera de Ed25519ph, como firmas de archivo: mismo resultado y mismo error que la 2.1.2 donde coinciden; donde no, «firma no válida» | pasa |
| `losArchivosDeOrdenMixto`: 4 992 firmas con A y R de orden primo, mixto y pequeño y S correcta, con L sumada y equivocada, contra la regla calculada aparte | pasa |
| De ellas: 47 normales y 291 raras valen; 2 773 las rechaza Rust de más; **ninguna** la acepta Rust y la rechaza la 2.1.2 | |
| Los errores en su orden, la identidad cerrada, el archivo que se termina una vez, 70 archivos cortados sin dejar ninguno abierto | pasa |
| Lo copiado del texto y del archivo se borra (`loFirmadoSeBorra`) | pasa |

- **El rojo:** 5 fallos en la JVM antes de conectar el puente. `elTextoQueViaja`, `conLaIdentidadCerrada`, `ningunArchivoQuedaAbierto` y `nfcComoLaJvm` pasaban ya, porque comparan con lo que hacía Kotlin.
- **Mutaciones en Rust:** 10 en `texto_firmado.rs` y `archivo_firmado.rs`, y tres más por la JVM (`verify_prehashed` sin la regla estricta, y sin borrar la copia del archivo ni la del mensaje). Caen todas.
- Las suites enteras de las dos tareas están en `tarea-2.10-informe.md`.

## Desvíos del plan

- **`firmaArchivoNuevaVerificar(sgsig)` y `firmaArchivoVerificar(id)`**, en lugar de `firmaArchivoVerificar(id, sgsig)`: así un `.sgsig` malo se rechaza antes de leer el archivo, como hoy.
- Los bits que sobran en el Base64url de la firma viajan como `MARCAS_DESCONOCIDAS`, para no añadir un código a los archivos comunes. El texto que se ve es el de siempre.
- «No se ha podido firmar el archivo» ya no puede salir, y se ha quitado.
- `medidas-parte-2.md` ya existe en el carril A: al unir, la sección de la 2.9 va detrás de las suyas.

## Límites con nombre

- El crate guarda una fila de marcas seguidas en memoria propia. El asignador del núcleo la borra al soltarla, pero no pasa por `reservar`: si ahí falta memoria, el proceso se cierra. En un texto normal son cuatro marcas como mucho, están en la pila y no se borran.
- Si la identidad se cierra mientras se lee el archivo que se firma, sale `IllegalStateException` («La identidad está cerrada») y no hay firma; la 2.1.2 la terminaba, porque tomaba la clave antes de leer. La app no llega: cada operación abre su identidad y la cierra al acabar.
- El NFC se calcula dos veces al firmar, para reservar una sola.

## Revisión experto-seguridad-cripto

La regla de la DD-1 llega a las firmas de archivo (`pk/archivo_firmado.rs`, por `pk/firma.rs`). El contexto de Ed25519ph y la etiqueta del texto son los de la 2.1.2. Una firma no puede pasar por otra de otro tipo: lo miran la cabecera y la etiqueta. Sin primitivas ni crates nuevos. La curva escrita en `PuntoDeEd25519.kt` está solo en los tests, para fabricar los casos.

## Revisión Ingeniero Móvil Senior

Cada archivo se suelta con `conManejador`, también si la lectura falla. Todos los usos de las pantallas van en `Dispatchers.Default`. El archivo se lee por bloques de 64 KiB y no entero.

## Revisión Doctor Rust PhD

`clippy -D warnings` limpio con todas las *features* y sin ninguna. Ocho entradas nuevas en `jni/pk.rs`, cada registro con su `SAFETY`; ningún otro `unsafe`. Un `con` nunca va dentro de otro: al firmar un archivo sale primero el resumen y después se entra en la identidad.

## Textos para el Abogado Digital (revisión final)

Ningún texto de la app cambia. Los del README (2.12) y las notas (parte 7) son sus literales O-1 y O-2 de `abogado-2.9-nfc.md`.
