# Clavero 3.0, parte 2: medidas

## Tarea 2.9: el NFC del núcleo y el del móvil (23-12-2026)

El núcleo normaliza con las tablas de Unicode 18.0 de `unicode-normalization` 0.1.26, y la 2.1.x con las del móvil (R16-10, R25). Esto es lo que da `FirmasDiferencialTest.nfcComoLaJvm`: cada punto de código solo, detrás de una letra y entre marcas.

| Java | Su Unicode | Puntos que conoce | De ellos, con otro NFC | De los que no conoce, con otro NFC | En escrituras de uso corriente |
|---|---|---|---|---|---|
| 21 | 15.0 | 286 717 | 0 | **80** | 20: hebreo 2, árabe 1, árabe extendido C 17 |
| 17 | 13.0 | 281 390 | 0 | **130** | 41: hebreo 2, árabe 18, árabe extendido C 20, telugu 1 |

En los dos, lo que emite el núcleo no cambia al pasarlo por el `Normalizer` de esa JVM (R25-3).

**Por Android.** Es una **cuenta sacada de las propiedades de Unicode, no medida en Android**: los puntos añadidos después de cada versión con clase de combinación distinta de 0, en `DerivedAge.txt` y `UnicodeData.txt` de la 18.0. Con la 13.0 y la 15.0 da lo mismo que las dos JVM.

| Android del móvil que firmó | Su Unicode | Marcas que no conocía |
|---|---|---|
| 8.0 y 8.1 | 9.0 | 188 |
| 9 | 10.0 | 176 |
| 10 | 11.0 | 153 |
| 11 y 12 | 13.0 | 130 |
| 13 | 14.0 | 90 |
| 14 | 15.0 | 80 |
| 15 | 15.1 | 80 |
| 16 | 16.0 | 68 |

- El Unicode de cada Android es el de `director-2.9-nfc.md`; el de Android 15 y 16, de memoria. La tabla del director daba cifras aproximadas («unos 189») a partir de 79; el número medido es 80.
- Aparte, 20 letras y vocales nuevas de la 16.0 se componen de otras dos nuevas (todhri, tulu-tigalari, gurung khema y kirat rai), y una más desde la 13.0. El test no las cuenta.
