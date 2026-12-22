# Revisión de la rama, parte 1, zona A

Rango `0df4ac9..62814cdd`, 22-12-2026. No he tocado el repositorio. Las pruebas se hicieron en el clon `/tmp/claude-0/s/660241588741/scratchpad/rama-A`, sin Gradle ni emuladores.

## Resumen

- **0 Críticos, 0 Importantes, 2 Menores y 4 Info.** El cifrado, el puente y el borrado no tienen hallazgos nuevos.
- **RA-1 es lo único que pide una decisión.** La revisión semanal de avisos de seguridad de los crates se decidió para esta parte y no está hecha ni apuntada como pendiente.
- **Provisional por R14-16:** RA-3, RA-4 y todo lo que digo de `cierre.rs`, del trabajo `nucleo` y de los scripts del emulador. No repito el caso «pila» de la CI #169, y su arreglo queda para el repaso del delta.

| Id | Severidad | Asunto | Dónde |
|---|---|---|---|
| RA-1 | Menor | Falta la revisión semanal de avisos (fila 3 de `director-1.7-y-plan.md`) | `.github/workflows/build-apk.yml:3-11`, `:520` |
| RA-2 | Menor | Dos comentarios del puente no coinciden con el núcleo | `NucleoNativo.kt:124`, `Crypto.kt:126` |
| RA-3 (provisional) | Info | Miri no cubre los `unsafe` de los tests de `aead.rs`; pasan | `nucleo/src/prim/aead.rs:722`, `:727`; `build-apk.yml:525-527` |
| RA-4 (provisional) | Info | Un filtro de Miri que no encuentra tests sale en verde | `build-apk.yml:526-527` |
| RA-5 | Info | `build-firma` no espera a `jvm-check` | `build-apk.yml`, `needs: [nucleo]` de `build-firma` |
| RA-6 | Info | scrypt y PBKDF2 no tienen tope de tiempo | `nucleo/src/prim/kdf.rs`, `scrypt` y `pbkdf2` |

## Hallazgos

### RA-1 (Menor). La revisión semanal de avisos no se ha hecho

- **Qué pasa:**
  - `director-1.7-y-plan.md:263` la adopta: un `schedule` con `cargo deny check advisories` y `cargo audit`, en la «1.10, paso 2».
  - `:351` la repite entre lo de la 1.10, y `tarea-1.7ter-informe.md:78` la deja para entonces.
  - El único flujo del repositorio no tiene `schedule`.
  - No está en la lista del cierre (`director-1.6-cierre.md` §6.2), ni en el plan de la parte 1 (`:598`), ni en `tarea-1.10-informe.md`.
- **Escenario:** sale un aviso sobre un crate de la `.so` y nadie toca el repositorio en semanas. Nada lo dice hasta la siguiente ejecución de la CI. Es la mitad de AD-09 que sigue abierta; la configuración de `deny.toml` sí se hizo.
- **Reproducido:** sí, por lectura; `grep` de `schedule` y `cron` no da nada.
- **Alcance:** un `schedule` solo corre desde la rama por defecto. Con un solo PR al final, no servirá hasta fusionar la 3.0, así que no hay exposición hoy.
- **Arreglo:** una de dos.
  - Hacerlo ahora, en un flujo aparte (por ejemplo `avisos.yml`), con `permissions: contents: read` y las mismas versiones fijadas. No conviene ponerlo en `build-apk.yml`, porque lanzaría también sus otros trabajos.
  - Que el director lo pase con nombre a la parte P y se apunte en `progress.md`.

### RA-2 (Menor). Dos comentarios que no coinciden con el núcleo

- `app/src/main/java/app/seguridad/nucleo/NucleoNativo.kt:124` dice que el caso va de «0 to 18». `CASOS` es 21 (`nucleo/src/prim/autoprueba.rs`), así que es de 0 a 20. Quedó viejo con los dos vectores largos de R8-14.
- `app/src/main/java/app/seguridad/crypto/Crypto.kt:126` cita `Uso::Reemplazo`. El nombre es `Uso::Reemplazando` (`nucleo/src/prim/contrasena.rs`).
- **Efecto:** ninguno en el código.
- **Arreglo:** corregir los dos textos. Son archivos de la zona B, pero el desajuste es del puente.

### RA-3 (Info, provisional). Los `unsafe` de los tests de `aead.rs`, bajo Miri

- `tarea-1.10-informe.md` dejó este punto para la revisión de `unsafe-ffi`. `tras_soltar` suelta un valor en un `MaybeUninit` y lee después sus bytes; si alguno quedara sin inicializar, sería comportamiento indefinido.
- **Ejecutado:** `cargo +nightly-2026-11-15 miri test --locked --lib borra`. Pasan 6 de 6 en unos 10 s, con los de Poly1305 y Twofish. **El punto queda cerrado.**
- **Mejora opcional:** añadir esa línea al paso de Miri, para que una versión nueva de `poly1305` no lo cambie sin avisar.

### RA-4 (Info, provisional). Un filtro vacío pasa

- `miri test --lib secreto` y `--lib prim::kdf` filtran por nombre. Si un módulo cambia de nombre, se ejecutan 0 tests y el paso sale bien.
- `WorkflowHardeningTest.kt:291-293` fija las órdenes, no que encuentren algo.
- **Reproducido** con `cargo test --lib prim::no_existe`: «0 passed», salida 0. Hoy los dos filtros sí encuentran tests.
- **Arreglo:** exigir que la salida no diga «0 passed» en esas dos líneas.

### RA-5 (Info). `build-firma` solo espera a `nucleo`

- Las cabeceras de licencia y la etiqueta `apache-2.0-final` se comprueban en `jvm-check`. Una ejecución a mano desde `main` podría dejar un `Clavero-apk` firmado con `jvm-check` en rojo.
- **No se alcanza en la práctica:**
  - `main` exige `jvm-check`;
  - `release-apk` y `play-bundle` sí lo esperan;
  - RP-22 no permite aprobar firmas hasta la parte P.
- **Arreglo:** poner `needs: [nucleo, jvm-check]` en el trabajo de firma nuevo de la parte P.

### RA-6 (Info). Sin tope de tiempo en scrypt y PBKDF2

- `scrypt` acota la memoria (128·N·r y 128·r·p), pero no el producto N·r·p. `pbkdf2` acepta hasta `u32::MAX` iteraciones. Una llamada nativa no se puede cancelar, y la de scrypt retiene la guarda.
- **Hoy no se alcanza:** ningún código de la app los llama, salvo la autoprueba con costes mínimos.
- **Arreglo:** apuntarlo junto a R-15, para decidirlo antes de dar esos valores desde un archivo importado (parte 5).

## Lo que he mirado y está bien

- **Puente:** las firmas registradas coinciden con `NucleoNativo.kt`. Todas las entradas de producción pasan por `entrada`, que captura el *panic*. Los largos se comprueban antes de reservar, y las copias de la AAD y los datos se sueltan antes de crear el array de Kotlin.
- **Caminos de error:** las copias de secretos en el montón son `Zeroizing` o `Secreto`, y el asignador borra lo que se suelta. Los restos en la pila son los límites ya con nombre (R-14, R-23, `hmac` y `hkdf`).
- **Códigos:** un `OutOfMemoryError` de la JVM durante una llamada llega como `SIN_MEMORIA`, no como `INTERNO`. Un fallo de etiqueta y un argumento de AEAD inválido dan el mismo `CryptoFailure()`, a propósito.
- **Formatos:** los identificadores 1 a 6, el orden de la cascada y sus etiquetas coinciden con Kotlin. `comprobar` da el mismo orden que `checkSane` de la `v2.1.2`.
- **Secretos de firma:** solo existen en el paso que empaqueta, con el núcleo ya compilado y `-x :app:cargoAndroid`. El riesgo de compilar en el mismo *runner* es AD-10, sustituido por RP-22 y la parte P.
- **Licencias:** `licencias-crates.sh` da 52 crates, los mismos que `NOTICE`. `NOTICE` y `notice.txt` son iguales.

## Lo ejecutado

| Prueba | Resultado |
|---|---|
| `cargo fmt --check` y `clippy` pedante, con todas las *features* | Sin avisos |
| `cargo test --locked` en *dev* y en *release* | 87 y 87, 0 fallos |
| Lo mismo con todas las *features* | 91, 0 fallos |
| En *release* con los *backends* por software | 87, 0 fallos |
| Miri, `--lib borra` | 6 de 6 |
| `cargo deny --locked --offline check` | OK, con la base de avisos local, sin actualizar |
| `comprobar-twofish.sh` (sin `--tests`), `check-cabeceras.sh`, `check-etiqueta-licencia.sh` | OK |
| Las tres `.so` de *release* con `comprobar-so.sh` | OK las tres |
| Mutación (provisional): sin `cierre::instalar()` | `comprobar-so.sh` rechaza las tres, así que su comprobación de la guarda no es vacía |

**Sin comprobar:**
- **No ejecutado:** los tests de ARM bajo qemu, `cargo audit`, Miri de `asignador` y `prim::kdf`, la suite de Kotlin, los scripts del emulador y la CI.
- **Leído solo en parte:** el diseño, el plan de la parte 1 y `director-1.9-cascada.md` (por búsquedas). De los informes y revisiones por tarea he leído los resúmenes, salvo los de la 1.6 (cierre) y la 1.10.
- **No mirado:** el foco de R14-16 sobre un `INTERNO` en cada `catch (e: CryptoFailure)`. Es de la zona B.

## Veredicto

**La zona A se puede dar por revisada, con cambios menores.** Nada de lo encontrado afecta a datos, claves ni formatos.

1. **Antes de cerrar la parte 1:** decidir RA-1 y corregir RA-2.
2. **Con el arreglo del caso «pila»:** RA-3 y RA-4, porque tocan el trabajo `nucleo`.
3. **Apuntar para después:** RA-5 en la parte P y RA-6 junto a R-15.

La parte no se cierra hasta que la CI esté en verde y salga el «después» de FA0-10.

## Revisión experto-seguridad-cripto

- Solo hay primitivas de la lista aprobada, más la excepción de Twofish, comprobada contra el crate publicado (`scripts/nucleo/comprobar-twofish.sh`).
- La etiqueta se comprueba antes de descifrar, y ningún texto en claro sale de Rust si falla (`nucleo/src/prim/aead.rs`, `nucleo/src/jni.rs`, `aead`).
- La autoprueba cubre AES y ChaCha20 por lotes. Los otros cuatro cifrados largos quedan en los tests, como decidió R8-14 (`nucleo/src/prim/autoprueba.rs`).
- Pendiente de la cadena de suministro: RA-1.

## Revisión Ingeniero Móvil Senior

- Las tres ABI salen con páginas de 16 KB, sin `liblog` y con `JNI_OnLoad` como única exportación (ejecutado).
- La variante `pruebaAbort` tiene su propio directorio de `.so` y no se mezcla con la de *release* (`gradle/nucleo.gradle.kts`). `comprobar-so.sh` la rechazaría por su marcador.
- Publicación: `release-apk` y `play-bundle` esperan a los tres trabajos obligatorios. `build-firma`, no (RA-5).

## Revisión Doctor Rust PhD

- Los `unsafe` de `asignador.rs`, `secreto.rs`, `prim/kdf.rs` y `jni.rs` que he leído llevan un SAFETY correcto. No he encontrado comportamiento indefinido.
- `tras_soltar` (`nucleo/src/prim/aead.rs:722`, `:727`) queda comprobado con Miri.
- El único aborto conocido con un secreto vivo es la carrera de scrypt (R-15), sin llamante en la app. Los demás tamaños que dependen de la entrada pasan por `reservar`.
- `nucleo/src/cierre.rs`: sin hallazgos nuevos, provisional hasta el delta.

## Textos para el Abogado Digital (revisión final)

- Ningún hallazgo cambia un texto visible ni una licencia.
- Los literales de `NOTICE` sobre `twofish-tablas` son ciertos según lo comprobado: es el crate publicado más el parche.
- Si algún texto dice que los avisos de seguridad se revisan cada semana, hoy no sería cierto (RA-1).

---

## Delta del caso «pila»

Commit `0dfa7f75`, 22-12-2026. **Aprobado, sin hallazgos nuevos.** Solo cambian `mod tests` de `nucleo/src/cierre.rs` y el §9 del informe; el código de la `.so` es el mismo. No he tocado el repositorio.

## 1. La causa se sostiene

- **glibc:** `nptl/allocatestack.c` de la 2.42 pide la guarda con `MADV_GUARD_INSTALL` (`:203`, `:263`). La 2.41 no tiene esa llamada. La fuente de la 2.43 no la he podido bajar.
- **QEMU:** `target_madvise` de la 10.2.1 devuelve 0 ante un consejo que no conoce, sin hacer nada (`linux-user/mmap.c:1203-1276`). La 8.2.2 tampoco nombra `MADV_GUARD_INSTALL`.
- **Reproducido** con el QEMU 10.2.1 y la glibc 2.43 que dejó el implementador, 30 veces por combinación, `-cpu max`:

| Test | aarch64, QEMU 10.2.1 y glibc 2.43 | Las otras 7 combinaciones (dos QEMU, dos glibc, aarch64 y armv7) |
|---|---|---|
| El de antes | **15 con la señal 11**, 15 bien | Bien |
| El nuevo | 30 bien | Bien |

No he repetido el `gdb` que muestra que la recursión pisa la pila de QEMU. Es del informe, y cuadra con que falle unas veces sí y otras no.

## 2. El test sigue probando el manejador

- **Sin `SA_ONSTACK`**, el caso queda en rojo (señal 11) las 8 veces en cada una de las 8 combinaciones, y también en x86_64. Así que el manejador corre de verdad en la pila alternativa con la pila desbordada.
- **Si `mprotect` falla**, el hijo sale con 0 y el test se pone en rojo (probado en x86_64). El motivo no se ve en el mensaje, porque `join` descarta el *panic*; no hace falta cambiarlo.
- **Si `mprotect` dijera que bien sin poner la zona**, el caso podría salir con 139 por la guarda de glibc o por memoria sin mapear más abajo. No sería un verde falso: ese 139 sale del `_exit` del manejador. Una muerte por señal, también la de QEMU, sigue siendo rojo.
- **La recursión no puede saltarse la zona:** cada marco ronda 1 KB y la zona mide 64 KB.
- `fmt`, `clippy` pedante (x86_64 y aarch64) y los tests de `cierre` (5, y 6 con `prueba-abort`): bien.

## 3. El `unsafe`

Correcto. La zona empieza entre 512 y 576 KB por debajo del marco, dentro de una pila de 1 MB, alineada a 64 KB. Nadie la lee ni la escribe antes del fallo. El hilo no vuelve con la zona puesta: el proceso acaba en `_exit`. El puntero sin procedencia solo va a la llamada al sistema. El SAFETY dice lo necesario.

## 4. Lo que dice de Android

Cuadra con las fuentes, leídas en `android-16.0.0_r1`, `android-8.0.0_r1` y Linux 6.12:

- **La guarda es `PROT_NONE` de verdad.** Android 16 reserva todo así y abre solo la parte de la pila; Android 8 usa `mprotect`.
- **La pila alternativa** mide 32 KB en 64 bits y 16 KB en 32 bits en Android 16, y 16 KB en Android 8, con su guarda aparte.
- **El marco de la señal:** mis cuentas dan lo mismo, unos 4,6 KB sin SVE, 7,5 KB con SME de 512 bits, 21,6 KB con 1 024 y unos 75 KB con 2 048.
- **Precisión, sin cambio necesario:** en Android 8 la pila alternativa es de 16 KB, así que 21,6 KB no cabrían. El informe da las dos cifras, pero solo compara con 32 KB. No conozco ningún móvil con Android 8 y SME.

Sigue sin medir en un ARM con Android, y el informe lo dice.

## 5. Lo provisional

| Qué | Queda |
|---|---|
| `nucleo/src/cierre.rs` | **Definitivo:** sin hallazgos |
| Mutación sin `cierre::instalar()` | **Definitiva:** `comprobar-so.sh` rechaza las tres `.so` |
| RA-3, Miri y `aead.rs` | **Confirmado, Info.** El punto está cerrado; añadir la línea a la CI es opcional |
| RA-4, filtro de Miri vacío | **Confirmado, Info.** El delta no toca el trabajo `nucleo` |
| Scripts del emulador, hasta `50c6c9d9` | **Definitivo, por lectura:** sin hallazgos nuevos. CSI-1, CSI-2, CSI-4 y CSI-8 están aplicados, y `bash -n` pasa en los seis |

**Límite conocido de los scripts:** `sin_informe` sigue contando los tombstones y las entradas de DropBox de cualquier proceso. El cierre de un servicio ajeno en esos segundos daría un rojo falso, nunca un verde falso, y el mensaje ya dice cuántos son del paquete.

RA-1, RA-2, RA-5 y RA-6 no cambian.

## Veredicto

**El delta se acepta.** No se da ningún motivo de parada de R14-16: el test no salta ni relaja el caso, la guarda actúa en aarch64 bajo QEMU y el código de la `.so` no cambia. Para cerrar la parte 1 siguen faltando la CI en verde, con `nucleo`, `prueba-abort` y `emulador`, y el «después» de FA0-10.

## Revisión experto-seguridad-cripto

La guarda no cambia, y el caso que la prueba con la pila desbordada vuelve a ser fiable (`nucleo/src/cierre.rs`, `desbordar_la_pila`).

## Revisión Ingeniero Móvil Senior

Las afirmaciones sobre bionic son ciertas en las dos versiones citadas. La prueba en un arm64 real sigue siendo puerta de la etiqueta `v3.0.0`.

## Revisión Doctor Rust PhD

Un `unsafe` nuevo, solo en tests, con SAFETY correcto. `cierre.rs` queda fuera de Miri, como ya estaba dicho.

## Textos para el Abogado Digital (revisión final)

Ninguno.
