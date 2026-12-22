# Auditoría de la parte 1, zona 1: el núcleo y el puente

**Rango:** `0df4ac9..b078e0b9a94d6297eb0387eff63a831b8f33c2d1` (el HEAD que anoté al empezar), rama `ccr-ad702c64-hbv0n0`. Durante la auditoría la rama avanzó hasta `d77ea7b4`. `git diff --stat b078e0b9..HEAD` no da ningún cambio en `nucleo/`, `scripts/`, `gradle/`, `app/proguard-rules.pro` ni `app/src/main/java/app/seguridad/nucleo/`, así que el informe vale también para ese HEAD.

Es una auditoría hecha por el propio proyecto.

## Resumen

- **0 Críticos, 0 Altos, 0 Medios, 2 Bajos y 2 Info.** Nada impide cerrar la parte por esta zona, una vez hecha la ronda.
- **AU1-1 (Bajo):** `comprobar-so.sh` se salta a veces la comprobación de AES y GHASH de arm64 y dice «OK». Reproducido: aceptó 3 de 60 veces una `.so` de arm64 compilada a propósito sin esas instrucciones. En las ejecuciones de la CI que he mirado no ha pasado.
- **AU1-2 (Bajo):** tras cifrar o abrir quedan en la pila copias de la **clave de cifrado entera** (AES, ChaCha20, Serpent y la de la Cascada), y de contraseñas al calcular el SHA-1 de HIBP. R-23 y los comentarios solo nombran la clave de un solo uso de Poly1305. Falta decirlo.
- Las primitivas, los topes, el puente, los códigos, el cierre sin informe y las tres `.so` de *release* están bien en lo comprobado.

## Hallazgos

| # | Gravedad | Dónde | Problema | Arreglo |
|---|---|---|---|---|
| AU1-1 | Bajo | `scripts/nucleo/comprobar-so.sh:103` (reproducido) y `:62` (mismo patrón, sin fallo visto) | Con `pipefail`, `if llvm-readelf … \| grep -q …` falla abierto: se salta el control | Guardar la salida en una variable y usar `grep -q … <<< "$variable"` |
| AU1-2 | Bajo | `nucleo/src/prim/aead.rs:89-90`, `:700-705`, `:735-737`; `nucleo/src/prim/resumen.rs:58-59`, `:103-105`; diseño, R-23 (`:369`) | Quedan en la pila copias de claves de cifrado y de contraseñas que ningún texto nombra | Ampliar R-23 y esos comentarios; llevar la lista a la parte 3 (I-5) |
| AU1-3 | Info | `nucleo/README.md:5`, `:23-24`, `:39` | Textos atrasados sobre Miri y sobre lo que hay en `src/` | Actualizarlos |
| AU1-4 | Info | `scripts/nucleo/licencias-crates.sh:9-10` | Dice que `libc` solo entra en aarch64; desde la 1.6 entra en las tres ABI | Corregir el comentario; el resultado del script es correcto |

### AU1-1. El control de AES y GHASH de arm64 se salta a veces (Bajo)

- **Causa:** `llvm-readelf -hW` hace 17 escrituras. `grep -q` termina en cuanto encuentra «Machine: AArch64». Si `readelf` aún escribe, recibe un error de tubería y sale con 74. Con `set -o pipefail` la condición es falsa y el paso 6 no se ejecuta. El script acaba en «OK» con código 0; solo falta el final «AES y GHASH con aese, aesmc y pmull».
- **Escenario:** un cambio de un crate o de `RUSTFLAGS` deja AES-GCM por software en arm64, y la ejecución que debía verlo sale en verde. El efecto sería lentitud, no un cifrado incorrecto, y otra ejecución probablemente lo vería. Por eso es Bajo.
- **Evidencia** (en esta máquina, cargada con otros trabajos; el porcentaje depende de la carga):

| Prueba | Resultado |
|---|---|
| La tubería sola, 200 veces | 18 veces `74 0` |
| El script sobre la `.so` buena de arm64, 60 veces | 14 sin comprobar AES, todas con «OK» |
| El script sobre una `.so` de arm64 con `aes_backend="soft"` y `polyval_backend="soft"`, 60 veces | **3 aceptada**, 57 rechazada |
| El mismo script con el arreglo, sobre la misma `.so`, 40 veces | 40 rechazada |
| La línea 62 (`liblog`), 200 veces con una `.so` que sí la necesita | 200 detectada; hay que cambiarla igual |

- **En la CI no ha ocurrido:** miré los registros de `nucleo` y `build` de las ejecuciones #164 a #167, #170 y #171. Las 12 comprobaciones de arm64 llevan el final completo.
- **Arreglo probado para `:103`:**

```bash
cabecera="$("$readelf" -hW "$so")"
if grep -E -q 'Machine:[[:space:]]+AArch64' <<< "$cabecera"; then
```

- El proyecto ya conoce este problema: `scripts/emulador/comun.sh:137` lo explica y lo evita.
- **Fuera de mi zona, para quien lleve la ronda:** `scripts/check-manifest.sh:215` (`if printf … | grep -qE uses-library`) tiene el mismo patrón y también falla abierto. Con un árbol inventado de 55 KB se le escapó 4 de 300 veces. No lo he probado con un manifiesto real. La zona 3 no lo menciona.
- `build-apk.yml:175` tiene el patrón con `!`, así que falla cerrado: como mucho, un rojo falso.

### AU1-2. Copias de claves y contraseñas en la pila, sin nombrar (Bajo)

- **Medida:** un test propio, en *release*, en un hilo nuevo. Pinta la pila, llama a la primitiva con el secreto en el montón y busca el secreto en la pila abandonada. Lo corrí en x86_64 y en arm64 con qemu, compilado para linux con el perfil de *release*, no sobre la `.so` de Android. «Entera» es el secreto seguido; «a trozos», todos sus trozos de 8 bytes.

| Operación | Qué queda | x86_64 | arm64 (qemu) |
|---|---|---|---|
| AES-256-GCM, sellar y abrir | La clave | 1 entera | 1 entera |
| ChaCha20-Poly1305, sellar y abrir | La clave de cifrado | 1 entera | A trozos |
| Serpent-256-GCM | La clave | 2 enteras | 1 entera |
| Cascada | La clave de entrada | 1 entera | 1 entera |
| Cascada | La clave de la capa de Serpent | 2 a 4 enteras | 1 entera |
| Cascada, al abrir | La clave de la capa de AES | 3 enteras | 3 enteras |
| SHA-1 de HIBP | La contraseña en UTF-8 | 80 % | 1 entera |
| Argon2id | H0, el primer resumen de contraseña, sal y parámetros | 2 enteras | No vista |
| Argon2id | La contraseña y la clave derivada | No vistas enteras (20 % de la contraseña) | No vistas |
| Twofish y Camellia | La clave | No vista | No vista |

- **Más copias:** los datos de entrada de SHA-512, SHA3, BLAKE2b y BLAKE3, y el resultado de BLAKE3 y SHA3, aparecen según la arquitectura. Lo de HKDF ya está nombrado en `resumen.rs`.
- **Origen:** los crates construyen, mueven o copian el estado por valor. El `Drop` borra el objeto final, no las copias anteriores. El código propio borra lo que puede.
- **Por qué es Bajo:** solo se lee con acceso a la memoria del proceso. Con la bóveda abierta, la clave ya está en la memoria de la JVM. El cierre sin informe quita la vía del informe de fallo donde está medido. El diseño ya prevé borrar la zona de pila y comprobarla con el canario en la parte 3 (I-5, `:501`; R-13).
- **Qué falla hoy:**
  - R-23 dice que lo que queda «no es la [clave] de cifrado». Es cierto de la clave de Poly1305, pero quien lo lea creerá que la de cifrado no queda, y queda.
  - `aead.rs:89` dice que la clave expandida «se borra al soltarse», sin el límite.
  - H0 importa porque permitiría probar contraseñas con un solo BLAKE2b en lugar de un Argon2id entero.
- **Arreglo:** un límite con nombre, sin tocar las primitivas. Texto propuesto para R-23: «Tras cada operación del núcleo quedan en la pila copias que los crates no borran: la clave de cifrado de AES, ChaCha20, Serpent y la Cascada, la clave de un solo uso de Poly1305, el primer resumen de Argon2id y la contraseña al calcular el SHA-1 de HIBP. Solo se leen con acceso a la memoria del proceso. La parte 3 borra la zona de pila usada y lo comprueba con el canario (I-5).»

### AU1-3. `nucleo/README.md` está atrasado (Info)

- `:23-24` y `:39` hablan de Miri solo para el asignador y `secreto.rs`. La CI también lo pasa a `prim::kdf` y a los tests de borrado (`build-apk.yml:529`), y hay `unsafe` en `kdf.rs` y en los tests de `aead.rs`.
- `:5` presenta la lista como lo que puso la parte 0 y no nombra `src/prim/`.

### AU1-4. Un comentario sobre `libc` (Info)

`cargo tree` da `libc` en aarch64, armv7 y x86_64, porque `cierre.rs` la usa. La lista del script coincide con `NOTICE`.

## Lo comprobado y cómo

En un clon propio del scratchpad, ya borrado, con 2 hilos y sin Gradle.

| Comprobación | Resultado |
|---|---|
| `cargo test --locked` y en `--release` | 87 tests en cada una, 0 fallos |
| Con `--features canario` | 88, 0 fallos |
| Con `--features prueba-abort` | 90, 0 fallos |
| `cargo fmt --check` y `cargo clippy --all-targets --all-features -- -D warnings` | Sin avisos |
| `clippy::pedantic` y `undocumented_unsafe_blocks` | Sin avisos |
| `cargo deny --locked check` | Todo en verde |
| `comprobar-twofish.sh --tests` | OK: twofish 0.8.0 más el parche, y sus 6 tests |
| `comprobar-blake3.sh` | OK: 6 salidas, nada enlazado |
| `barrido-cabeceras.sh` | OK: 80 archivos revisados |
| `licencias-crates.sh` frente a `NOTICE` | Iguales |

**Las tres `.so` de *release*** (NDK 30.0.16248370, los mismos *flags* que Gradle y la CI):

- `comprobar-so.sh` las acepta. Solo exportan `JNI_OnLoad` y solo necesitan `libc.so` y `libdl.so`.
- Los segmentos LOAD van alineados a 0x4000. Tienen RELRO, enlace inmediato (BIND_NOW), pila no ejecutable y ninguna reubicación en el código (TEXTREL).
- No llevan marcadores de prueba ni rutas de la máquina. La única cadena con «probar» es el vector público de la autoprueba.
- arm64 no lleva la nota de BTI/PAC. Es una defensa añadida que no se exige hoy; solo lo apunto.

**La autoprueba,** recalculada con Python (`hashlib` y `cryptography`):

- Coinciden 15 de los 21 casos: SHA-1, SHA-256, SHA-512, SHA3, BLAKE2b, los dos HMAC, HKDF, scrypt, PBKDF2, AES-GCM, ChaCha20-Poly1305, Argon2id y los dos vectores largos.
- No recalculé la contraseña, BLAKE3, Twofish, Serpent, Camellia ni la Cascada.

**Miri,** en lo que la CI no cubre. Sin comportamiento indefinido en lo que terminó:

- `prim::contrasena` (9 tests, con 8 casos por propiedad), `asignador::` (2), `prim::resumen` (15) y el test `canario` (1);
- un test propio que sella, abre y rechaza con los 6 AEAD, con 0, 41 y 300 bytes;
- con `-Zmiri-tree-borrows`: `--test asignador`, `secreto` y `borra`.

**Por lectura:**

- **Topes:** se comprueban antes de reservar (HKDF, `salida_de` y `comprobar`), y los largos son los reales de la JVM.
- **Puente:** las firmas registradas son las de `NucleoNativo.kt` y los códigos 1 a 8 son iguales en Rust y en Kotlin. Las entradas, `soltar` y `JNI_OnLoad` capturan los *panics*. R8 conserva los métodos nativos y el constructor de `NucleoException`.
- **`cierre.rs`:** el manejador solo hace una suma y `_exit`, que es seguro en una señal. Cubre las ocho señales de `debuggerd`, usa la pila alternativa con todas las señales bloqueadas y se instala antes de registrar las entradas.
- **Asignador y parche de Twofish:** correctos.

**Refutado:**

- **Que la autoprueba pase si no se puede lanzar la excepción:** la clase se fija antes de registrar las entradas.
- **Que `decidirCarga` no capture `OutOfMemoryError`:** el estado no se fija y la llamada siguiente lo intenta de nuevo; nunca queda `LISTO`.
- **Que un `RUSTFLAGS` del entorno quite los *flags* de Gradle:** `comprobar-so.sh` vería las páginas y las rutas.

## Filas de `security-review` muestreadas

1. **Texto claro antes de la etiqueta:** cierta. `aes-gcm` 0.11.1 y `chacha20poly1305` 0.11.0 comparan la etiqueta y solo después descifran. Leído en su código.
2. ***Panic* que cruza la frontera:** cierta. `with_env` de `jni` 0.22.4 llama a `catch_unwind`.
3. **`prueba-abort` en el APK de *release*:** cierta para mis `.so`, que no llevan el marcador, y para `app/build.gradle.kts:91-94`. No compilé el APK.

## Riesgos con nombre cuyo texto he contrastado

| Riesgo | ¿Es cierto el texto? |
|---|---|
| R-11 | La parte de `aead` (la copia de entrada y el resultado; la Cascada en el mismo búfer), sí. No repetí las cifras |
| R-14 | Sí en el código. No repetí la medida de las copias de 4 KiB ni las velocidades |
| R-15 | Sí: `scrypt` 0.12.0 reserva con `vec!`, no comprueba N < 2^(16·r) y no acota N·r·p; el test `nadieLlamaAlScryptDelNucleo` existe |
| R-16 | Sí, y coincide con `fa0-10-abort.md` §5. Sin medir: arm64, armv7 y Android 8 a 15 |
| R-22 | Coherente con el estado de la rama; no hay nada que medir aquí |
| R-23 | Cierto en lo que dice, **incompleto** (AU1-2) |
| R-24 | Es de la interfaz: solo leído |

## Lo no comprobado

- Ningún móvil ni emulador. El cierre sin informe en arm64 y armv7 sigue sin medir.
- AU1-2 en armv7, en la `.so` de Android y a través del puente.
- El APK, R8 aplicado y los tests de la JVM: no lancé Gradle.
- Miri sobre `jni::tests` y sobre `etiqueta_mala_no_da_texto` no acabó: lo paré por tiempo, sin ningún aviso hasta entonces. Miri no ejecuta las llamadas a la JVM ni las señales.
- El tiempo constante de los crates, con medidas.

## Revisión experto-seguridad-cripto

- **AEAD:** cifrado autenticado en todos los casos, con *nonce* de 96 bits y etiqueta de 128, comparada antes de descifrar. Cada capa de la Cascada tiene su clave por HKDF (`nucleo/src/prim/aead.rs:80-85`).
- **Argon2id:** topes antes de reservar (`nucleo/src/prim/kdf.rs:76`), y su vector de la RFC 9106 coincide.
- **CRY-A03 (borrado):** se cumple en el montón y en los objetos soltados; en la pila, no del todo (AU1-2).
- **Sin criptografía propia:** la única excepción, Twofish con tablas, es el crate más su parche, comprobado.
- **Controles que fallan abiertos:** uno, AU1-1.

## Revisión Ingeniero Móvil Senior

- **Carga:** un intento por proceso con resultado y falla cerrada (`app/src/main/java/app/seguridad/nucleo/Nucleo.kt:57-83`). `SeguridadApp.kt:58` corre la autoprueba en otro hilo, pero espera con `runBlocking`: el arranque aguarda esos milisegundos.
- **16 KB y ABI:** las tres `.so` cumplen.
- **Variante de prueba:** separada en `app/build.gradle.kts:91-94`.
- **Diagnóstico:** el cierre sin informe quita las trazas nativas, y R-16 lo dice.

## Revisión Doctor Rust PhD

- **`unsafe`:** solo en `asignador.rs`, `secreto.rs`, `kdf.rs`, `jni.rs`, `cierre.rs`, `prueba_abort.rs` y los tests de `aead.rs`. Todos comentados, según `undocumented_unsafe_blocks`.
- **Frontera:** sin punteros ni manejadores cruzando, solo copias. `panic = "unwind"` está fijado y `compile_error!` impide lo contrario (`nucleo/src/lib.rs`).
- **Movimientos:** `ZeroizeOnDrop` no cubre los valores movidos (AU1-2). Los `assert_impl_all!` de `aead.rs:707-714` prueban el tipo, no la pila.
- **Mejora opcional para la CI:** añadir a Miri `--lib prim::contrasena` y `--lib prim::resumen`. Aquí tardaron 34 y 40 s con `PROPTEST_CASES=8`.

## Textos para el Abogado Digital (revisión final)

- **R-23:** el texto ampliado de AU1-2. Es un documento técnico, no de la interfaz.
- Al revisar la política, el README y las notas de la 3.0, ningún texto debe decir que las claves o las contraseñas «se borran de la memoria» sin matiz: en la pila quedan copias hasta que se reutiliza. No he encontrado ninguna frase así en la zona 1.
- Ningún texto nuevo de la interfaz.

---

## Repaso de la zona 1, parte 1

**Commit repasado:** `708b55e45c3490e608d9da578944cb0274c78cfc`, en un clon propio, ya borrado. De ahí a `dd966724` solo cambian dos documentos (`final-audit-parte-1-ronda.md` y `progress.md`).

## Veredicto

**Aprobado. No se reabre nada (R14-34 y R14-35).** Los cuatro hallazgos, el paso de Miri, CS-1 y el comentario de `jni.rs` están resueltos. No he encontrado regresiones ni textos falsos en mi zona, ni nada nuevo que mandar a las partes 2 o 3.

| # | Estado | Rojo y verde |
|---|---|---|
| AU1-1, `.so` real | **Cerrado** | `.so` de arm64 compilada sin AES ni GHASH: el script de antes la acepta **8 de 60** veces; el nuevo la rechaza **150 de 150**. La buena pasa 60 de 60, siempre con la comprobación completa |
| AU1-1, los otros sitios y el test | **Cerrado** | `EarlyExitPipeTest` con los scripts y flujos de `b078e0b9`: 4 de sus 5 tests fallan (AES, `liblog`, `uses-library` y el detector). Con los nuevos, pasan los 5 |
| AU1-2 | **Cerrado** | R-23, los comentarios de `aead.rs` y `resumen.rs` y `CAMBIOS.md` dicen lo medido. La tabla y el método están en el plan, «Pendientes para la parte 3», con su control |
| AU1-3 | **Cerrado** | `nucleo/README.md` nombra `src/prim/` y las seis órdenes de Miri |
| AU1-4 | **Cerrado** | `cargo tree` confirma el comentario: `libc` en las tres ABI; `cpufeatures`, no en armv7. La lista de crates es igual a la de `NOTICE` |
| Miri | **Cerrado** | El paso tal cual, con el aislamiento puesto: 6, 5, 8, 6, 9 y 15 tests, 0 fallos |
| CS-1 | **Cerrado** | Abajo |
| Comentario de `jni.rs` | **Cerrado** | Cierto: en `app/src/main`, `Nucleo.conSecreto` solo tiene sus dos definiciones |

### CS-1

- **La reserva que falla es real.** El test lanza una JVM hija con 64 MB, llena el montón y pide un resultado de 8 MiB. La que falla es la llamada `NewByteArray` de la JVM; no hay ninguna excepción puesta a mano.
- **Rojo y verde,** ejecutando ese mismo proceso hijo 25 veces con cada `.so` de linux:

| `.so` | Resultado |
|---|---|
| Sin la línea nueva de `jni.rs` | 25 veces `INTERNO` |
| Con ella | 25 veces `SIN_MEMORIA` |

- En los dos casos, la segunda llamada, ya con sitio, devuelve sus 8 388 624 bytes.
- **La conversión es correcta:** `jni` 0.22.4 da `NoMemory` solo cuando la JVM lanza `OutOfMemoryError` (o devuelve `JNI_ENOMEM`). `Nucleo.traducir` lo convierte en el error de memoria de siempre.

## Regresiones buscadas

- Núcleo: 87 tests, `clippy -D warnings` y `fmt`, bien.
- Las tres `.so` de *release*, compiladas de nuevo, pasan `comprobar-so.sh`.
- `comprobar-twofish.sh` y `check-cabeceras.sh`, bien. `WorkflowHardeningTest`, bien (13 tests).
- `comun.sh`: el `awk` nuevo da el bloque correcto con una salida de ejemplo de tres cierres.

## Lo no comprobado

- **CS-1 en ART:** límite con nombre, ya apuntado en R14-34.
- **Los cambios de `comun.sh`** en un emulador de verdad.
- **La CI #174, sobre `dd966724`:** `jvm-check` y `dependency-metadata` en verde. `nucleo` (en su paso de Miri), `build` y `medidas-arm64` seguían en curso cuando miré. Es el punto 5 de R14-35.
- **Gradle:** estaba ocupado por otro trabajo y no lo lancé. Ejecuté los tests de arriba directamente, con las clases ya compiladas del árbol principal, que leí y copié. No comprobé la fecha de esa compilación; sus fuentes de `nucleo/` y `NucleoPuenteTest.kt` no han cambiado desde `708b55e4`.
- **Las suites enteras** de la app y de `jvm-check`.

## Revisión experto-seguridad-cripto

- Los tres controles que fallaban abiertos ahora leen la salida entera (`scripts/nucleo/comprobar-so.sh:64`, `:106`; `scripts/check-manifest.sh:216`).
- Ninguna primitiva, formato ni byte cambia en `nucleo/src`: solo la conversión de error y comentarios.
- El borrado de la pila sigue sin hacerse. Está nombrado (R-23) y asignado a la parte 3, con una condición medible para darlo por hecho.

## Revisión Ingeniero Móvil Senior

- Una falta de memoria al devolver un resultado llega ahora como tal: `OutOfMemoryError`, o el texto de memoria de Argon2id en una derivación (`app/src/main/java/app/seguridad/nucleo/Nucleo.kt:172`).
- La carga del núcleo no cambia. Las `.so` siguen con páginas de 16 KB.

## Revisión Doctor Rust PhD

- `impl From<jni::errors::Error> for Codigo` (`nucleo/src/jni.rs:43-52`) distingue solo `JniCall(NoMemory)`; lo demás sigue siendo `Interno`. Sin `unsafe` nuevo.
- El paso de Miri conserva el aislamiento y falla si un filtro no encuentra tests.

## Textos para el Abogado Digital (revisión final)

- Ninguno nuevo de pantalla ni de licencia en esta zona. La frase de `CAMBIOS.md` (O-5) coincide con el código: se borran las tablas, no las copias de la pila.
