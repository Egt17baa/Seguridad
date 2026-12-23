# 3.0, parte 2, tarea 2.13: el *fuzzing* de los analizadores

23-12-2026. Rama local `local/parte-2-pk`. A mano, sin trabajo en la CI (R16-7). No cambia nada de `nucleo/src`.

## Qué hay

- **`nucleo/fuzz/`:** ocho objetivos con `libfuzzer-sys` 0.4.13, con su `Cargo.lock`. Compila los módulos de `nucleo/src` con `#[path]`, una sola vez para todos.
- **`scripts/nucleo/fuzz.sh <objetivo|todos> <segundos>`:** antes de empezar comprueba que las dependencias, sus *features* y sus versiones son las del núcleo.
- **`nucleo/tests/semillas.rs`:** pasa las 36 semillas por los mismos objetivos en cada `cargo test`. Las que se llaman `vale-…` se tienen que aceptar y las `mal-…`, rechazar: si un formato cambia y las semillas dejan de llegar al fondo, falla.
- **Los corpus y los fallos** quedan en `nucleo/fuzz/target`, fuera de git (O-8).

## Qué se comprueba

Ningún *panic*, y ninguna reserva de una vez mayor de cuatro veces la entrada más 1 MiB (lo mira el asignador). Además:

| Objetivo | Entrada tal cual | Detrás de la autenticación |
|---|---|---|
| `cabecera` | Lo que se lee se escribe igual | No tiene |
| `texto_sg1` | Decodificar y abrir, en UTF-16 y en bytes | Ida y vuelta con los seis cifrados, partido por espacios; un bit cambiado no se abre |
| `flujo_abrir` | Un `.sgenc` entero | Ida y vuelta por lotes, hasta tres registros; cortado o con un bit cambiado no se abre; con un error no sale nada |
| `tarjeta` | Leer | Nombres y claves cualesquiera con la firma buena; lo que se lee se escribe igual |
| `mensaje` | Abrir | Un interior cualquiera bien sellado; ida y vuelta |
| `texto_firmado` | Comprobar | Firmar y comprobar, y con una letra más no vale |
| `archivo_contacto` | Un archivo entero | Registro 0, datos y final cualesquiera bien sellados; ida y vuelta |
| `sobre` | Los campos y los datos del archivo de la bóveda | Los datos y la clave, ida y vuelta, también sin versión; con un número del archivo, un bit o la maestra cambiados no se abre |

Argon2id va siempre con 8 KiB y una pasada.

## Controles

- **Un *panic* tras la magia,** con dos bytes concretos a la vez: con las opciones de siempre no se encontró en 60 s. Con `-use_value_profile=1`, sí, en 632 249 ejecuciones (unos 21 s). Esa opción se queda en `fuzz.sh`.
- **Las semillas ven un fallo:** sin mirar el NFC de la tarjeta, sin mirar la firma del archivo, con una reserva de 2 MB de más y con las pasadas mal escritas en la cabecera, falla `semillas.rs`.

## Los 30 minutos

El 23-12-2026, sobre `cfc4fa39`. Después, en `nucleo/src` solo ha entrado la autoprueba (`908ea833`), que no la llama ningún analizador. **Los ocho, 30 minutos cada uno y ningún fallo.**

| Objetivo | Segundos | Ejecuciones |
|---|---|---|
| `cabecera` | 1 800 | 43 935 640 |
| `texto_sg1` | 1 801 | 1 752 759 |
| `flujo_abrir` | 1 801 | 57 966 |
| `tarjeta` | 1 801 | 1 032 749 |
| `mensaje` | 1 802, en dos tramos | 144 304 |
| `texto_firmado` | 1 802, en dos tramos | 695 355 |
| `archivo_contacto` | 1 801 | 179 012 |
| `sobre` | 1 802 | 1 854 430 |

- **Dos se cortaron** para dejar medir con la máquina callada, y siguieron con el corpus que tenían.
- **`flujo_abrir` es el que menos hace,** unas 32 por segundo: cada entrada cifra y abre archivos de varios registros.

## Límites

- `sobre` no estaba entre los objetivos del plan, que lo dice ya: el sobre lee lo que trae un archivo de fuera. El JSON y el Base64 de ese archivo son de Kotlin y no pasan por aquí.
- El interior de un mensaje se sella con el crate `hpke` desde el objetivo, porque `pk/hpke.rs` es privado. R17-1 habla de `nucleo/src`, donde sigue siendo el único.
- La decodificación de Base64 de un mensaje y de una tarjeta la hace Kotlin y no pasa por aquí.
- Se repite entero al cerrar la parte (2.15) y antes del PR final.

## Revisión experto-seguridad-cripto

A ciegas no se pasa nunca una etiqueta ni una firma; por eso cada objetivo tiene modos que sellan o firman con sus claves, y llegan a los analizadores de dentro. Las claves y las semillas son inventadas, y nada de esto va en la `.so`.

## Revisión Ingeniero Móvil Senior

No toca la app, el APK ni la CI. `.bin` entra en la lista de archivos sin cabecera de `check-cabeceras.sh`.

## Revisión Doctor Rust PhD

El único `unsafe` es el del asignador que cuenta (`fuzz/src/reservas.rs`), que delega en `System`, con su `SAFETY`. `semillas.rs` va sin arnés, como los bancos, para no repetir los tests de `src/`. Compila con AddressSanitizer y con las comprobaciones de desbordamiento.

## Textos para el Abogado Digital (revisión final)

`README.md`, la frase de lo que solo se usa al compilar o al probar: añade `libfuzzer-sys`, con `arbitrary` y `jobserver`, del *fuzzing*. `libfuzzer-sys` lleva la NCSA además de MIT o Apache-2.0, y no entra en `nucleo/deny.toml` (DA-4).
