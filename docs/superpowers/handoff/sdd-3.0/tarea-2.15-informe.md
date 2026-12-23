# 3.0, parte 2, tarea 2.15: los textos y los pendientes (pasos 1, 1 bis y 6 en parte)

23-12-2026. Rama local `local/parte-2-pk`. Faltan los pasos 2 a 5, que van sobre el último código de la parte: la CI entera, otro *fuzzing*, la subida en el emulador, las revisiones y el Abogado.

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

## Revisión experto-seguridad-cripto

Solo documentos. Ningún texto promete más de lo que hace el código.

## Revisión Ingeniero Móvil Senior

No toca la app ni la CI.

## Revisión Doctor Rust PhD

Las versiones de la §10 del diseño salen de `nucleo/Cargo.lock`.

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
