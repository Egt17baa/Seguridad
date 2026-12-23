# Repaso de la ronda de la parte 2, zona 2

**Commit:** `702f9b0a`. Trabajé en una copia, ya borrada, y no escribí en el árbol.

## Veredicto

**La ronda no está lista: CR-1 sigue abierto (Bajo).** El aviso nuevo no sale en el caso real que lo motivó. Todo lo demás de mi zona está cerrado, y la ronda no mete ningún fallo nuevo. Queda un comentario viejo (Info).

| Hallazgo | Estado |
|---|---|
| Z2-1 | Cerrado en la JVM. En ART, sin medir |
| Z2-2, Z2-3, Z2-4, Z2-5 | Cerrados |
| **CR-1 (R35-3)** | **No cerrado: RZ2-1, Bajo** |
| CR-2 a CR-6 | Cerrados |

## RZ2-1 (Bajo). El aviso de CR-1 no sale cuando la causa es el NFC

**Escenario.** Una marca es demasiado nueva para el Unicode del móvil.
1. La 2.1.2 guardó la tarjeta con las marcas en el orden en que venían. La 3.0 no la lee, porque el núcleo usa Unicode 18.
2. Llega otra tarjeta con el mismo nombre y otras claves. Si la 3.0 la lee, su nombre ya va en el orden del núcleo.
3. `contactNameKey` compara con la NFKC de la plataforma (`vault/Contacts.kt:270`, `imports/ImportModel.kt:185`). La plataforma no conoce esa marca, así que no reordena el título guardado. Las dos claves salen distintas y el resultado es `CardCheck.New`, sin aviso.

**Evidencia, con Java 21.** Fabriqué tarjetas bien firmadas que el lector de la 2.1.2 acepta y la 3.0 rechaza:

| Título guardado | Nombre de la tarjeta nueva | Resultado |
|---|---|---|
| `0628 0897 0650` (árabe) | `0628 0650 0897` | `New` |
| `Bea` + `0897 0323` | `Be` + `1EA1 0897` | `New` |
| `a` + `1AE0 0323` | `1EA1 1AE0` | `New` |
| `Bea` + `1612F 0301` | `Be` + `00E1 1612F` | `New` |

- Fallan los cuatro casos. Tampoco avisa si es la tarjeta de la misma persona, vuelta a enviar.
- El test de la ronda no lo ve, porque usa una tarjeta rota (`card = "AAAA"`) con un nombre corriente (`ContactsTest.kt:454`).
- **Lo que sí debería cubrir la ronda** (por lectura): las marcas que el móvil actual conoce, como las de una copia hecha en Android 8 y abierta en uno más nuevo. En Android no lo he medido.

**Arreglo propuesto, sin programar.**
- Pasar los nombres por el NFC del núcleo antes de `contactNameKey`. `Nombre::de` ya lo hace (`nucleo/src/pk/tarjeta.rs:87`), pero falta una entrada del puente que lo ofrezca sin identidad.
- Con eso, las claves de la tabla coinciden, porque el nombre nuevo es justo el NFC del núcleo del título guardado.
- Test: estos cuatro casos, con tarjetas firmadas de verdad.
- Si no se arregla, pide un Ruling del director que nombre el límite.

**El resto de CR-1 está bien, ejecutado:**
- **Coinciden:** NFD, mayúsculas, espacios dobles, de no separación, U+2003 y U+3000, espacios en los extremos, U+200D, U+FE0F y ancho completo.
- **Rechazados al hacer la tarjeta:** U+2060, U+180E, U+00AD y U+034F.
- **No coinciden, como dice el límite con nombre:** sin tilde o con una «о» cirílica.
- **Homónimo legible:** gana, esté antes o después, y enseña su huella.
- **Contacto que no se lee:** ninguna huella guardada. El único botón es «Guardar como contacto nuevo». La huella de la tarjeta que llega sí se enseña, y es lo correcto.
- **Texto del aviso:** es el del Abogado, con R-1.

## Z2-1, repetido

Proceso hijo con `-Xmx64m`. La primera llamada que falla se hace en el hilo principal y, aparte, en otro hilo creado después de cargar. Los dos dan lo mismo.

| KiB libres | G1, ronda | Serial, ronda | G1, sin el arreglo | Serial, sin el arreglo |
|---|---|---|---|---|
| 0 | `OutOfMemoryError` | `OutOfMemoryError` | cae | cae |
| 1, 4, 16, 64, 128 | `OutOfMemoryError` | `SIN_MEMORIA` | cae | `SIN_MEMORIA` |
| 512 | `SIN_MEMORIA` | `SIN_MEMORIA` | `SIN_MEMORIA` | `SIN_MEMORIA` |

- **¿Queda para todos los hilos?** Sí. Es un `OnceLock` estático con una referencia global (`jni-macros`, `bind_java_type.rs:1813`), y la prueba con otro hilo lo confirma.
- **¿Y si la búsqueda falla en `JNI_OnLoad`?** Simulé una clase que no existe en ese punto. `cargar()` da `false`, el estado es `NO_CARGA` con un solo intento, y las llamadas dan `INTERNO`. No se cae, tampoco con `-Xcheck:jni`. La app enseña su pantalla de «sin núcleo».
- **¿Tratan igual las derivaciones los dos errores?** Sí, en los cinco contextos que probé:
  - en `Derivacion`, los dos dan el mismo `CryptoFailure` con el texto de memoria;
  - en `OTRA`, `AEAD` y `Formato`, los dos dan `OutOfMemoryError`.
- **`jni/mod.rs`, leído entero:** la búsqueda va antes de registrar nada. HKDF pasa a ser solo de `test-rng`, y `probar_error` solo existe con `test-rng` o `prueba-abort`. No veo ningún problema.

## Z2-2 a Z2-5 y CR-2 a CR-6

- **Z2-2:** comentar `exception_clear()` pone en rojo `laExcepcionPendienteSeQuitaAntesDeCrearLaNuestra`. Vigila el texto; el comportamiento en ART lo tiene que medir la variante `pruebaAbort`.
- **Z2-3 y CR-2:** quitar `conSecreto` de `verifySignedText` pone en rojo `ningunTextoSeCopiaSinBorrarse`.
- **Z2-4 y CR-3:** los comentarios señalados están corregidos.
- **Z2-5:** 38 semillas sin fallos, con las dos nuevas.
  - **`archivo_contacto`, visto en rojo:** si `nombre` devuelve cambiada la clave de quien firma, falla la comparación nueva (`objetivos.rs:486`).
  - Si se acepta una firma de archivo mala, también falla («no tenía que aceptarse»).
  - En `mensaje`, perder al firmante falla ya en el modo de ida y vuelta (`:428`), así que no he visto en rojo la comparación nueva. El autor sí.
- **CR-4:** `streamNonce`, `pkHeader`, `labelPrefix` y `hkdfSha256` ya no están en la app.
- **CR-5:** una sola `monton` (`jni/mod.rs:245`).
- **CR-6:** el KDoc dice «nunca lanza por los datos».
- **Resto (Info):** `Nucleo.kt:151` aún dice «the digests, HKDF» en `Contexto.OTRA`, y HKDF ya no se llama desde la app.

## Ejecutado

- 215 tests de Kotlin con JUnit directo (puente, carga, fuentes, contactos y los diferenciales de la zona): 0 fallos. Usé las clases ya compiladas de la rama y una `.so` compilada por mí.
- Tres tests propios, la tabla de Z2-1 (56 procesos) y siete alteraciones. Seis las cazan los tests; la séptima era la simulación del fallo al cargar.

## No comprobado

- ART, un emulador, un móvil, arm64 y armv7.
- La variante `pruebaAbort` y `ComprobarArt`.
- Las suites enteras y el *fuzzing* largo.
- La pantalla de «Añadir contacto», solo leída.

## Revisión experto-seguridad-cripto

Ninguna primitiva ni formato cambia en lo revisado. RZ2-1 es un aviso que se pierde, no una comprobación de claves o firmas que falle. El contacto nuevo sigue saliendo «sin verificar» si se pega.

## Revisión Ingeniero Móvil Senior

Con el montón lleno, el error llega a Kotlin en los dos recolectores (`Nucleo.kt:203`). RZ2-1 depende de la versión de Unicode de cada Android: cuanto más viejo, más marcas afectadas.

## Revisión Doctor Rust PhD

Sin `unsafe` de otro tipo en el puente: solo el registro de métodos, con su firma comprobada. El `OnceLock` de `jni` evita la recursión en todo el proceso.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. El arreglo de RZ2-1 no cambia el aviso.

## Para `progress.md`

- Repaso de la ronda, zona 2 (`702f9b0a`): cerrados Z2-1 a Z2-5 y CR-2 a CR-6. `archivo_contacto` ya visto en rojo.
- **CR-1 no cerrado (RZ2-1, Bajo):** si el contacto deja de leerse por marcas que el Unicode del móvil no conoce, el título y el nombre nuevo quedan en distinto orden y sale `New`, sin aviso (4 de 4 casos). Arreglo: comparar con el NFC del núcleo, con un test de tarjetas firmadas; o un Ruling del director.
- Z2-1: siete tamaños, G1 y Serial, en el hilo principal y en otro: no se cae. Sin el arreglo, sí. En ART, sin medir.
- Info: `Nucleo.kt:151` aún nombra HKDF.
