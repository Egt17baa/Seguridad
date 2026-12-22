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
