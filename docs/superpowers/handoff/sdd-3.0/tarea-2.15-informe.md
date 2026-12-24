# 3.0, parte 2, tarea 2.15: los textos y los pendientes (pasos 1, 1 bis y 6 en parte)

23-12-2026. Rama local `local/parte-2-pk`. Faltan los pasos 2 a 5, que van sobre el último código de la parte: la CI entera, la subida en el emulador, las revisiones y el Abogado. El *fuzzing* y las medidas de cierre están hechos, abajo.

## Los textos, comprobados

- **El NFC** (R25-2): O-1 de `abogado-2.9-nfc.md` está igual, letra a letra, en el párrafo «Formatos nuevos de la 1.2.0» de `README.md`; O-2, en los pendientes de la parte 7 del plan general, para las notas. Los literales de antes («Dos casos raros…») ya no están.
- **La línea de la DD-1** (I-5): va dentro de esos dos textos («fabricada a propósito…»).
- **«Viven solo en Rust»** (I-4): ningún texto publicado ni de la app lo dice, y sería falso. Las claves privadas viven en el núcleo, pero la semilla de la que salen está en los datos de la bóveda y pasa por Kotlin (`crypto/pk/Identity.kt`). Queda apuntado para la parte 3.

## Lo que se deja a otras partes, añadido hoy al plan general

| Parte | Qué |
|---|---|
| 3 | Dos filas en la tabla de copias en la pila: la clave derivada al abrir la bóveda y las claves de la identidad |
| 3 | El JSON de la bóveda, si pasa a Rust: los bytes que no son UTF-8 y los números raros, como hoy |
| 3 | La semilla de la identidad |
| 4 | Una regla propia para el manejador de un campo, que dura más que un bloque |
| 7 | Los tres textos que llaman borrador a X-Wing cambian a la vez |
| 7 | La clave pública y la autoprueba, medidas en un arm64 real |

Lo demás ya estaba: la 2.7, M-14, los errores por falta de memoria, las versiones de los crates y los textos de las notas. De «Pendientes para la parte 2» solo queda abierta R6-8, la subida en el emulador.

## El *fuzzing* de cierre (paso 2 bis)

El 23 y el 24-12-2026 (UTC), sobre `5fffad25`. **Los ocho objetivos, 1 801 segundos cada uno y ningún fallo:** ni un *panic*, ni una reserva de más, ni una entrada lenta, ni una de las comprobaciones de `tarea-2.13-informe.md`.

| Objetivo | Ejecuciones | Cobertura, al empezar y al acabar | Rasgos, al empezar y al acabar | Corpus, al empezar y al acabar |
|---|---|---|---|---|
| `cabecera` | 58 543 717 | 74 → 92 | 309 → 1 021 | 4 → 430 (55 KB) |
| `texto_sg1` | 1 720 546 | 1 799 → 2 549 | 5 124 → 14 495 | 5 → 1 713 (512 KB) |
| `flujo_abrir` | 109 712 | 1 674 → 2 456 | 5 373 → 14 645 | 3 → 1 000 (71 KB) |
| `tarjeta` | 1 458 475 | 1 970 → 2 269 | 9 055 → 17 770 | 5 → 3 129 (338 KB) |
| `mensaje` | 207 910 | 2 608 → 2 778 | 11 042 → 19 257 | 6 → 2 259 (617 KB) |
| `texto_firmado` | 654 461 | 1 928 → 2 562 | 7 618 → 18 677 | 4 → 2 897 (300 KB) |
| `archivo_contacto` | 223 198 | 2 803 → 3 005 | 11 840 → 22 514 | 6 → 2 322 (742 KB) |
| `sobre` | 1 993 032 | 826 → 1 045 | 3 270 → 7 740 | 5 → 1 188 (272 KB) |

Cobertura y rasgos son los contadores `cov` y `ft` de libFuzzer. Sirven para comparar, no son un porcentaje del código.

- **Cómo:** `scripts/nucleo/fuzz.sh <objetivo> 1800`, con `cargo-fuzz` 0.13.2 y `nightly-2026-11-15`, dos o tres a la vez y con `nice -n 15`. Memoria: 2 GB como mucho por proceso (el tope de libFuzzer); el que más usó, 510 MB.
- **El corpus de la 2.13 no se pudo usar.** Estaba en `nucleo/fuzz/target`, que git ignora, y se borró al limpiar. Se empezó por las 38 semillas. El de ahora está en el mismo sitio, y una limpieza también lo borraría.
- **El control ya estaba hecho** en la 2.13 (`tarea-2.13-informe.md`, «Controles»): un *panic* puesto a propósito, encontrado en unos 21 s. No se ha repetido.

**Lo que no cubre:**
- El puente JNI, y lo que hace Kotlin antes de llamar: el Base64, el JSON y la URI de los contactos.
- Entradas largas. Nada pasa de 4 096 bytes, y `flujo_abrir` se quedó en 143, con archivos de hasta tres registros.
- Los costes reales de Argon2id: siempre 8 KiB y una pasada.
- arm64 y armv7. Esto es x86_64, con AddressSanitizer.
- El tiempo constante, el borrado de las claves y los fallos de lógica que ninguna comprobación mira.
- Treinta minutos sin fallos no prueban que no los haya. `flujo_abrir`, `mensaje` y `archivo_contacto` son los que menos ejecuciones hacen, porque cifran en cada una.

Se repite antes del PR final (R16-7).

## Las medidas de cierre (R40-3)

El 24-12-2026, sobre `a4b2de6d`, en x86_64, con el cierre de la parte 1 (`cff93244`) medido en la misma sesión y la máquina callada. **V1, V3 y V4 pasan.** El detalle está en la última sección de `medidas-parte-2.md`.

| | Límite | Resultado |
|---|---|---|
| V1 | 1,10 veces la parte 1 | De 0,53 a 0,98 en los doce casos |
| V3 | 1 MiB | 70 042 bytes; la Cascada, 78 970; igual con cualquier tamaño |
| V4 | 1 MiB más que la parte 1 | 3 MiB, los mismos |

- **Una sesión anterior, con ruido,** dio 1,095 en la Cascada al cifrar. Con la máquina callada, 0,92.
- **La tabla que no valía:** la bóveda tarda 1,15 veces la `v2.1.2` al guardar y 1,22 al leer; el archivo para un contacto, 0,40 y 0,41.
- **arm64 (CI #207):** abrir un mensaje, 1,22; el archivo para un contacto, 0,52 y 0,51. V2 queda como cifra: 1,52 y 1,71.
- **Un límite de `Medidas.kt`:** la búsqueda del montón mínimo no baja de 5 MiB, así que no puede ver una subida por debajo de esa cifra. Aquí se midió con el suelo en 2. El archivo del repositorio no se ha tocado.

## Revisión experto-seguridad-cripto

El *fuzzing* no encuentra fallos, y no prueba que no los haya. Las medidas usan claves y datos inventados. Lo demás son documentos. Ningún texto promete más de lo que hace el código.

## Revisión Ingeniero Móvil Senior

No toca la app ni la CI. Las medidas son de una JVM de escritorio, no de ART.

## Revisión Doctor Rust PhD

Las versiones de la §10 del diseño salen de `nucleo/Cargo.lock`. V3 usa el banco del repositorio sin cambios.

## Textos para el Abogado Digital (revisión final)

Lo que han dejado los informes de la parte:

1. **Licencias y `NOTICE`:** los 17 crates de la 2.1. A confirmar: `curve25519-dalek`, `src/constants.rs:96`, dice «Table adapted from <https://cr.yp.to/ecdh.html>». Es una lista pública de números, y está sin atribuir en `avisos-revisados.txt` (`tarea-2.1-informe.md`).
2. **La nota de Bouncy Castle** en Licencias, sin las firmas, HPKE ni X-Wing (2.12).
3. **`README.md`,** «Formatos nuevos de la 1.2.0» (2.12), y la frase de lo que solo se usa al compilar o al probar, con `libfuzzer-sys`, `arbitrary` y `jobserver` (2.13).
4. **«Cifrado / exportación»,** que la parte P ha llevado a `docs/PUBLICAR-PLAY.md`. Es su literal con una coma más, detrás de «en el IETF».
5. **La tarjeta que ya no se lee** (`ContactDetailScreen.kt`): el texto no cambia y vale para los dos casos, la firma fabricada y el nombre con marcas nuevas (2.10).
6. **Las notas de la 3.0** (O-2), en la parte 7.
7. **La frase de R31-1 en `README.md`, «Lo que no protege»: resuelta.** Puesta con el texto definitivo del Abogado (`abogado-android-13.md`, §5), justo antes de «No hay auditoría independiente.»:

   > La firma usa Ed25519, que no es poscuántica: lo diseñado para resistir también a ordenadores cuánticos futuros es el cifrado para un contacto, no la firma. Quien pudiera romperla podría firmar como tú.

   La ficha de Google Play ya lo dice en las novedades de la 1.2.0: «Las firmas no: usan Ed25519» (`docs/ficha-google-play.md:97`).
8. **Dos maneras de decir lo mismo de X-Wing:** «en proceso de estandarización» en `README.md:79` y en la ficha (`:39` y `:97`), y «publicado como borrador» en el resto. Las dos son ciertas. Que diga si se unifican.
