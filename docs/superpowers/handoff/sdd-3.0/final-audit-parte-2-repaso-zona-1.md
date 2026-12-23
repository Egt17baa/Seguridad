# Repaso de la ronda de la parte 2, zona 1

Sobre `702f9b0a`, en una copia propia ya borrada. La rama ha avanzado después (`0c36231b` cuando lo miré); eso no lo he visto.

## Veredicto

**Los hallazgos de mi zona quedan cerrados en el código. Ningún Crítico, Alto ni Medio nuevo.** Hay cuatro cosas nuevas: tres Bajos y un Info. Ninguna afecta a lo que hace la app.

- **Lo más importante es R1-1.** El fallo del oráculo de la CI #198 se reproduce también en x86_64 y **sin el núcleo**. Las pruebas apuntan al compilador de la JVM.
- **El cierre sigue pendiente de la CI en Android.** Nada de la ronda se ha medido allí.

## Por hallazgo

| Hallazgo | Estado | Evidencia |
|---|---|---|
| Z1-2, U+180E (R35-1) | **Cerrado en la JVM**. Falta ART | Abajo |
| Inventario (R35-2) | **Completo en lo portado**. Falta medirlo y una fila (R1-4) | He leído las funciones de plataforma del oráculo de `crypto/`, `pk/` y `Vault.kt` |
| Z1-1 | **Cerrado** | Quité los cuatro borrados, uno a uno: `BorradosTest` falla las cuatro veces |
| Z1-3 | **Cerrado** | Quitar el borrado entre registros también falla |
| `jni/boveda.rs` y `jni/formatos.rs` | **Bien** | Solo cambia `monton`, ahora una sola. Si un negativo pasa a ser «infinito», fallan 3 tests |
| `jni/mod.rs` (Z2-1) | **Cerrado en la JVM** | Sin la búsqueda de la clase falla `conElMontonLlenoNoSeCae`. Las 10 entradas de prueba cuadran y `probar_error` no se compila sin su *feature* |

### Las siete guardas de R35-1

1. **ART sin excepciones:** `ComprobarArt` compara las 65 536 unidades. Su copia de la lista está atada al núcleo: quitar o añadir un valor falla. **Sin medir con la lista nueva, ni en la API 36 ni en la 33.**
2. **Medida previa:** consta en `progress.md:691` (CI #200, solo U+180E). No he visto la ejecución.
3. **Excepción cerrada:** cumple. Sin U+180E fallan 4 tests; con U+200B de más, 3.
4. **Las 29 unidades:** cumple. El test de Rust falla al quitar una.
5. **Los once casos:** hay tests para todos los que la JVM puede ejecutar. El de un texto que firma la 2.1.2 en Android no se puede reproducir allí.
6. **Oráculo sin tocar:** cumple, diff vacío.
7. **Comentario:** corregido.

Además hice una comparación aleatoria de firmas de texto: el U+180E de hoy contra U+2009 en el oráculo, que es como lo trata Android. **37 776 comparaciones, 0 diferencias** en las pasadas sin R1-1.

### `ComprobarArt` y `ComprobarPlataforma`

**Comparan de verdad.** Las respuestas de la JVM están escritas como constantes y ART calcula las suyas. Cambié la plataforma de cuatro maneras y las cuatro se detectan, con el nombre de la función:
- un lector de UTF-8 que sustituye en vez de rechazar;
- un escritor que pone «?»;
- un Base64 que rechaza los bits sobrantes;
- un Base64 que quita los saltos.

### `fa0-10.sh`

Ejecuté el tramo nuevo con un `adb` simulado:
- **Pasa** cuando todo va bien.
- **Falla** si la propiedad no se pone, si el resultado es malo o si la app se cierra.
- Los textos se leen bien del código.
- Según AOSP (Android 16), `debug.checkjni` a 1 sí activa CheckJNI en una app no depurable.

## Lo nuevo

### R1-1 · Bajo · El oráculo rechaza firmas buenas en x86_64, a ratos
- **Qué pasa:** en algunos procesos, tras miles de vueltas, `verifySignedText` del oráculo (Bouncy Castle 1.87) empieza a decir «La firma no es válida» a firmas buenas. **Pasa igual firmando y comprobando solo con el oráculo**, sin llamar al núcleo, así que no es memoria estropeada por Rust.
- **Medido** (JVM 21.0.13.1, procesador con AVX-512, unas 38 000 comparaciones por proceso):

| Opciones | Procesos que fallan |
|---|---|
| Por defecto | 11 de 12 |
| Por defecto, sin `_JAVA_OPTIONS` | 1 de 8 |
| `-XX:-UseSuperWord` | 3 de 6 |
| `-XX:UseAVX=3` | 3 de 8 |
| **`-XX:UseAVX=2`** | **0 de 16** |
| **`-XX:TieredStopAtLevel=1`** | **0 de 6** |
| Sin compilar `rfc8032` de Bouncy Castle | 0 de 6 |

- **Lectura:** todo apunta a código mal generado por el segundo compilador (C2). No he encontrado el método ni un aviso público. Que sea la misma causa que en arm64 es probable, no demostrado.
- **Consecuencia:** un test diferencial puede dar un rojo falso. También puede pasar en falso uno que espere un rechazo del oráculo. La app no usa esta JVM.
- **Corrige** lo que dice `tarea-2.14-informe.md:60` («no se reproduce en x86_64») y su línea 63.
- **Para repetirlo:** en un proceso, 20 000 vueltas de `signText` del oráculo con un texto corto, meter de 1 a 3 espacios U+2009 o saltos en sitios al azar y llamar a `verifySignedText`. Un bucle simple de firmar y verificar (40 000 vueltas, 10 procesos) **no** lo muestra.
- **Arreglo propuesto:** `-XX:UseAVX=2` en los tests de la JVM en x86_64, o `-XX:TieredStopAtLevel=1`, que vale para las dos arquitecturas pero es más lento. Avisar a OpenJDK es decisión del dueño.

### R1-2 · Bajo · `BorradosTest` no ve un borrado que sigue escrito y no se ejecuta
- **Evidencia:** de 18 alteraciones caza 13. Estas 5 pasan:
  - `throw e` delante de `newDek.fill(0)`;
  - un `if (false)` en la línea de antes, con el mismo margen;
  - el borrado dentro de un comentario `/* */` en líneas aparte;
  - un bloque `if` nuevo alrededor del borrado de `lock` en `VaultStore.kt`;
  - lo mismo con el de `decryptStream`.
- **Por qué:** solo guarda si va en `finally` o `catch`. En los demás, el bloque que lo rodea no cuenta.
- **Arreglo:** guardar siempre la línea que abre el bloque, y fallar si la línea anterior es un `if` sin llaves, un `throw`, un `return` o abre un comentario. Si no se hace, añadirlo al límite que ya declara el informe. No bloquea.

### R1-3 · Bajo · La prueba del puente puede dar un rojo falso en el emulador
- **Dónde:** `scripts/emulador/fa0-10.sh:174-175`.
- **Qué pasa:** tras pulsar el botón, `espera_texto` lanza `uiautomator dump` una y otra vez. Eso pide datos a la app justo mientras su montón está lleno; si algo reserva memoria en ese momento, la app se cierra. La espera de 2 s de `PruebaAbortActivity` no lo evita.
- **Evidencia:** leído, no medido. No puede dar un verde falso.
- **Arreglo:** un `sleep 15` entre `toca "$puente"` y `espera_texto`.

### R1-4 · Info · Falta una fila en el inventario
- El UTF-8 **no** estricto (`toByteArray` y `toString(UTF_8)`) no aparece. Lo usan el texto de un `SG1:`, el nombre de un `.sgenc` y los datos asociados de la bóveda.
- Sigue en Kotlin (`Crypto.kt:443` y `:489`, `FileCrypto.kt:95` y `:167`, `Vault.kt:225-226`), así que en Android no cambia nada. Basta con nombrarlo en «Sigue en Kotlin».

## Qué he ejecutado

| Prueba | Resultado |
|---|---|
| JUnit directo, 9 clases de la zona, con mi `.so` | 112 bien, 0 fallos |
| `InformeDeCierreTest` | 16 bien, 0 fallos |
| `cargo test --lib` (`formato::texto`, `jni`, `prim::kdf`) | 25 bien, 0 fallos |
| `clippy --lib -D warnings`, sin *features*, con `prueba-abort` y con `test-rng` | Limpio |
| Alteraciones: 18 de borrados, 4 de plataforma, 2 de la copia de la lista y 4 de Rust | 23 de 28 cazadas; las otras 5 son R1-2 |

Los tests de Kotlin usaron las clases ya compiladas del árbol; la `.so` la compilé yo.

## Qué no he comprobado

- **Android:** ni ART, ni emulador, ni móvil. Tampoco arm64 ni armv7.
- `fa0-10.sh` completo: solo su tramo nuevo, simulado.
- Las suites enteras, Gradle, Miri y el *fuzzing*.
- Si R1-1 ha afectado a alguna CI de x86_64.
- Lo de la zona 2 (CR-1, CR-2, Z2-5), salvo lo que cruza con la mía.

## Revisión experto-seguridad-cripto

**Conforme.** U+180E solo cambia qué espacios se quitan antes de leer (`nucleo/src/formato/texto.rs:28`); los bytes autenticados son los mismos. R1-1 afecta a la fiabilidad del oráculo, no a la criptografía de la app.

## Revisión Ingeniero Móvil Senior

**Conforme en el código.** Las comprobaciones nuevas viven solo en `pruebaAbort`. Antes de cerrar falta la CI en el emulador, mejor con R1-3 arreglado.

## Revisión Doctor Rust PhD

**Conforme.** Sin `unsafe` nuevo salvo los registros de prueba, con su firma correcta. La clase se busca antes de registrar los métodos. `lanzar` limpia la excepción pendiente antes de crear la nuestra.

## Textos para el Abogado Digital (revisión final)

Ninguno en esta zona.

## Para `progress.md`

- Repaso de la ronda, zona 1, sobre `702f9b0a`: Z1-1, Z1-2 y Z1-3, **cerrados** en el código. Las guardas de R35-1 se cumplen en la JVM; falta ART con la lista nueva (API 36 y 33). Inventario R35-2 completo en lo portado, sin medir en Android.
- **R1-1 (Bajo):** el fallo del oráculo de la #198 se reproduce en x86_64 y sin el núcleo: Bouncy Castle rechaza firmas buenas (11 de 12 procesos). Con `-XX:UseAVX=2`, 0 de 16; sin C2, 0 de 6. Apunta al compilador de la JVM. Propuesta: fijar esa opción en los tests y corregir `tarea-2.14-informe.md:60` y `:63`.
- **R1-2 (Bajo):** `BorradosTest` no ve un borrado escrito que no se ejecuta (5 de 18 alteraciones).
- **R1-3 (Bajo):** `fa0-10.sh:174` mira la pantalla con el montón lleno y puede dar un rojo falso; poner una espera.
- **R1-4 (Info):** falta nombrar el UTF-8 no estricto en el inventario.
