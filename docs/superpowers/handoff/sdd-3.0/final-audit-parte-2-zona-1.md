# Auditoría de la parte 2, zona 1: los formatos y la bóveda

**Alcance:** `git diff dc15843d 1d5b925d`, en lo que toca a `SG1:`, `.sgenc`, la bóveda v2 a v4 y sus copias, y sus entradas JNI. Hay commits «parte 2» anteriores a `dc15843d` (`157eb116`, `2ad7c644`, `fd7fb2bb`, `8b56be91`, `7fa9b154` y la fusión `d53b3001`). Traen crates, licencias, vectores y guardas. De los formatos o la bóveda no cambian código. Todo se ejecutó en una copia, ya borrada.

## Veredicto

**Aprobada, sin Críticos, Altos ni Medios.** Quedan un Bajo (tests que faltan) y un Info. Un segundo Bajo, U+180E, ya lo tenía el director (R35-1).

- **Compatibilidad:** en 608 604 comparaciones aleatorias con la 2.1.2, en la JVM, las 569 diferencias son todas la I-2 ya aceptada (una clave de datos de 0 bytes). La 3.0 no abrió nada que la 2.1.2 rechazara.
- **En Android, con el código de `1d5b925d`,** hay además una diferencia que la JVM no puede enseñar: U+180E.

## Hallazgos

### Z1-1 · Bajo · Cuatro borrados de `Vault.kt` no los vigila ningún test
- **Dónde** (`app/src/main/java/app/seguridad/vault/Vault.kt`):
  - `:481`, `json.fill(0)` en `read`: el JSON entero de la bóveda;
  - `:257`, `conSecreto(plain)` en `openVersion`: lo mismo, en la huella y en `resolve`;
  - `:400`, `dek.fill(0)` si falla crear la bóveda;
  - `:653`, `newDek.fill(0)` si falla cambiar la maestra.
- **Escenario:** un cambio posterior quita uno y la CI sigue verde. La bóveda en claro, o su clave, queda en el montón de Java hasta que pase el recolector. **El código de hoy sí borra**, así que no hay fallo en la app.
- **Evidencia:** quité cada borrado por separado, recompilé `Vault.kt` y pasaron los 186 tests de 11 clases. En esas mismas 11 clases, otras cuatro alteraciones de `Vault.kt` sí hicieron fallar tests. Busqué en el resto de `app/src/test` y no hay otro test que nombre estos borrados. `ErrorCleanupSourceTest` mira que el `catch` sea de `Throwable`, no que falte el borrado.
- **Relación con lo ya sabido:** es el resto de la B-2 de la 2.6. Su ronda probó `sealData` y apuntó que `openVersion` queda sin test (`tarea-2.6-informe.md:54`). No dice nada de `read`, que la revisión también nombraba, ni de las dos claves.
- **Arreglo:** cuatro filas en una lista de fuente como la de `NucleoFuenteTest.kt:464-465`, que ya vigila así los borrados de la clave pública.

### Z1-2 · Bajo, ya conocido (R35-1) · U+180E en un `SG1:` pegado
- **Dónde:** `nucleo/src/formato/texto.rs:17-33`. El comentario dice que la lista de espacios es la de la JVM y la de Android, y no es así.
- **Escenario:** en Android, U+180E también es un espacio. La 2.1.2 lo quitaba al abrir un texto cifrado; `1d5b925d` da «incompleto o dañado». No cambia qué bytes se autentican.
- **Estado:** resuelto en `director-u180e-cr1.md`, con el arreglo en curso. Mi comparación lo incluía, pero en la JVM los dos lados coinciden. **Confirma que la guarda tiene que correr en ART.** No pido nada más.

### Z1-3 · Info · Borrado redundante entre registros al abrir
- **Dónde:** el `batch.fill(0)` de detrás de `output.write`, en `decryptStream` (`FileCrypto.kt`).
- **Evidencia:** quitarlo no hace fallar ningún test. El `finally` borra igual y sí tiene test (`StreamingMemoryTest`). Solo acorta el tiempo que un registro sigue en claro.
- **Arreglo:** ninguno obligatorio.

## Lo que he comprobado sin encontrar fallo

- **Nonces:** la sal y los nonces salen nuevos en cada envoltura y en cada guardado. El contador de `.sgenc` nunca usa `u32::MAX` ni se repite. Tras un error, el flujo queda terminado.
- **Claro antes de autenticar:** el lote solo se escribe cuando han autenticado todos sus registros (`flujo.rs`, `registros`). Con un error, `salida` no cambia.
- **Datos asociados:** son los bytes recibidos, no los recodificados. El número de campos es fijo, así que un byte 0 dentro de la sal no permite otra lectura.
- **Topes:** el largo, el sitio y el número de registros se miran antes de leer o reservar. Las sumas que dependen del dato usan `checked_*` o tienen cota.
- **Fallos a mitad:** el manejador se suelta siempre; quitar `soltar` hace fallar 28 tests.
- **Tests de Rust:** ninguna de mis 21 alteraciones pasa inadvertida.

## Qué he ejecutado

| Prueba | Resultado |
|---|---|
| `cargo test --lib`, filtros `formato prim jni manejador asignador` | 121 bien, 0 fallos (64 casos de `proptest`) |
| `cargo test --test semillas` | 36 semillas, sin fallos |
| `clippy --lib -D warnings -W clippy::pedantic` | Sin avisos |
| JUnit directo con mi `.so`: 8 clases de formatos, autoprueba y `SealDataTest` | 70 bien, 0 fallos |
| Comparación aleatoria con la 2.1.2: `SG1:`, `.sgenc`, JSON de la bóveda, maestras que no son texto y costes raros | 601 232 comparaciones, 569 diferencias, todas la I-2 |
| Lo mismo, solo `.sgenc` con la Cascada | 7 372 comparaciones, 0 diferencias |
| Entradas aleatorias propias contra los objetivos del *fuzzing*, 60 s cada uno | 0 fallos: `cabecera` 120 153 803, `texto_sg1` 1 027 406, `flujo_abrir` 35 025, `sobre` 2 932 643 |
| 21 alteraciones en Rust | Las 21, cazadas: 14 por los tests de Rust y 7 solo por los de Kotlin |
| 8 alteraciones en `FileCrypto.kt`, con 67 tests | 5 cazadas. De las otras 3, una es Z1-3 y dos son equivalentes, porque el núcleo rechaza lo mismo |
| 8 alteraciones en `Vault.kt`, con 186 tests | 4 cazadas; las otras 4 son Z1-1 |

- Los tests de Kotlin usaron clases ya compiladas en otro árbol, con las fuentes de `app/src` y `nucleo` idénticas a `1d5b925d`.
- **Cuatro alteraciones de `Uso`** (contraseña nueva o existente en `SG1:` y `.sgenc`) solo las caza `PasswordBytesTest`. `CaracterizacionTest` no las ve, porque su contraseña («a» y un sustituto alto al final) la rechazan los dos usos. No es un hueco, pero ese test no se puede quitar.

## Qué no he comprobado

- **Nada en Android:** ni ART, ni emulador, ni móvil. Tampoco armv7 ni arm64: los 32 bits, solo por lectura (la CI pasa `cargo test` en los dos con qemu).
- Miri, el *fuzzing* guiado por cobertura (`cargo-fuzz` no está instalado), las suites enteras, Gradle y las `.so` de publicación.
- El borrado de la pila (R-23) y abrir la bóveda sin memoria (I-1), aceptados para la parte 3.
- El ZIP de las copias y el JSON, que siguen en Kotlin: solo a través de las comparaciones. Los adjuntos, solo con los datos fijos.
- La ronda en curso, posterior a `1d5b925d` (`es_espacio`, `jni/mod.rs`, `monton`): la vi de pasada, sin auditarla.

## Revisión experto-seguridad-cripto

**Conforme.** Solo primitivas de la lista aprobada, y STREAM y el sobre sin cambios frente a la 2.1.2. Contraseña mala y dato tocado dan el mismo error (`sobre.rs`, `abrir_clave`). La maestra que no es texto se rechaza al crear y sigue abriendo lo antiguo. La autoprueba cubre las primitivas; los formatos los cubren los datos fijos y las comparaciones. Pendiente: Z1-1.

## Revisión Ingeniero Móvil Senior

**Conforme.** `KdfLock` cubre las derivaciones de los archivos: quitarlo al cifrar o al abrir hace fallar `KdfLockTest`. Los búferes en claro se borran en `finally` (`FileCrypto.kt`). MASVS-STORAGE y CRYPTO, sin hallazgos de código. Queda fijar los borrados de la bóveda (Z1-1).

## Revisión Doctor Rust PhD

**Conforme.** He leído las firmas JNI de `jni/formatos.rs` y `jni/boveda.rs` contra sus descriptores y coinciden. No vi ningún `unwrap` ni índice sin cota alcanzable con datos hostiles, y no saltó ningún *panic* en unos 124 millones de entradas aleatorias. Las claves viajan en `Zeroizing`, y las reservas que dependen de la entrada pueden fallar sin cerrar la app.

## Textos para el Abogado Digital (revisión final)

Ninguno. Z1-1 y Z1-3 no cambian textos visibles.

## Para `progress.md`

- Auditoría de la parte 2, zona 1 (formatos y bóveda, sobre `1d5b925d`): **aprobada**, 0 Críticos, 0 Altos, 0 Medios. Z1-1 (Bajo): cuatro borrados de `Vault.kt` (`:257`, `:400`, `:481`, `:653`) sin test que los vigile; es el resto de la B-2 de la 2.6. Z1-2 es la R35-1, ya decidida. Z1-3, Info, sin arreglo obligatorio.
- 608 604 comparaciones aleatorias con la 2.1.2: 569 diferencias, todas la I-2 aceptada. 37 alteraciones: las 21 de Rust, cazadas; de las 16 de Kotlin, 9 cazadas, 4 son Z1-1, 1 es Z1-3 y 2 son equivalentes.
- Sin comprobar por esta auditoría: Android, arm64, armv7, Miri y el *fuzzing* con cobertura.

## Apartado confidencial (versión publicada, 2.1.2)

Nada explotable encontrado en la 2.1.2 en esta zona.
