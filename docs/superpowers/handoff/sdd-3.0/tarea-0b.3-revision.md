# Revisión de la tarea 0b.3

**Commits:** `d7471e21` y `70973be5`. Trabajé en un clon propio, ya borrado, y no he escrito en el árbol principal. Entre `70973be5` y el HEAD que vi al acabar (`f64e11f5`) no cambia nada en `nucleo`, `app`, `gradle`, `scripts` ni `.github`.

## Veredicto

**Aprobada.** No hay hallazgos Críticos, Altos ni Medios. No encontré ningún fallo en el código del puente, ni restos del texto, ni nada ejecutable de la variante en lo publicado.

Hay tres hallazgos Bajos, los tres de pruebas que no ven un defecto. **H-1 y H-2 conviene cerrarlos antes de la 0b.6**, porque el campo se pintará con `leer` y B1 depende de él. H-3 puede ir en la misma ronda.

| # | Gravedad | Dónde | Qué |
|---|---|---|---|
| H-1 | Baja | `prueba_campo.rs:41`, `:148`; `BuferNativoTest.kt:117` | Seis defectos en `leer` pasan todos los tests |
| H-2 | Baja | `campo.rs:203` | Ningún test ve si `soltar` borra de verdad el texto |
| H-3 | Baja | `WorkflowHardeningTest.kt:401-426` | La prueba del trabajo `prueba-campo` no ve pasos apagados ni un `exit 0` |
| H-4 | Info | `build.gradle.kts:101-104`, `nucleo.gradle.kts`, `build-apk.yml:163` | Que la `.so` de prueba no entre en *release* lo comprueba la CI sobre el APK, no los tests de la JVM |
| H-5 | Info | `BuferDelCampo.kt:74-78` | `close()` marca el campo como cerrado antes de soltarlo |

## Hallazgos

### H-1. Lo que `BuferNativoTest` no caza en `leer` (desvío 2)
Puse 13 defectos en `leer`, uno a uno, y ejecuté los ocho tests con la `.so` alterada. Los 102 tests de la biblioteca de Rust siguieron en verde con los 13, porque `tramo` y `leer` no tienen ninguno.

| Defecto en `leer` | ¿Lo caza `BuferNativoTest`? |
|---|---|
| Fuera de rango da 0; negativo da 0; sin recorte al destino; escribe en la posición `desde`; devuelve el tamaño del destino; no copia; pone a cero el resto del destino | Sí, los siete |
| **Termina la composición al leer** | No |
| **Vacía el campo tras una lectura larga** | No |
| **Como mucho 1 024 unidades por llamada** | No |
| **Un sustituto suelto sale como U+FFFD** | No |
| **No parte un par al final del destino** | No |
| **Copia intermedia en Rust sin borrar** | No |

- **Escenario:** el primero es el que importa. Si pintar terminara la composición, el siguiente `componer` añadiría en vez de sustituir, y la contraseña saldría mal sin que se viera.
- **Arreglo**, un test más:
  - componer «ca», llamar a `leer`, `largo` y `resumen`, componer «cañ», y que quede «cañ»;
  - leer 4 096 unidades, dos veces;
  - leer `U+D83D` suelto;
  - leer «x😀» con un destino de 2.
- La copia intermedia no se puede ver desde Kotlin. La cubre la lectura del código, y el canario de la parte 3.

### H-2. Soltar sin borrar no lo ve nadie
- **Evidencia:** cambié `campo.map(drop)` por `campo.map(core::mem::forget)`. El número deja de valer, pero el texto se queda en memoria hasta que acaba el proceso. Pasan los 8 tests de Kotlin y los 102 de la biblioteca de Rust.
- **El código actual está bien:** es `drop`, y el asignador borra al liberar.
- **Arreglo**, probado en mi copia (pasa con el código actual y falla con `forget`):
```rust
#[test]
fn soltar_libera_y_borra_el_bloque() {
    let t = Tabla::nueva();
    let id = t.crear().unwrap();
    t.con(id, |c| c.confirmar(&[0x61; TOPE])).unwrap();
    let antes = crate::asignador::pruebas::borrados();
    t.soltar(id).unwrap();
    assert!(crate::asignador::pruebas::borrados() - antes >= TOPE * 2);
}
```

### H-3. El trabajo `prueba-campo` se podría vaciar sin que falle un test
**Hoy ningún paso sale verde sin ejecutar nada.** Extraje el paso «Check the test app» y lo ejecuté:

| APK que recibe | Resultado |
|---|---|
| El bueno | pasa |
| El de *release* en su lugar | falla, por el paquete |
| El de prueba con la `.so` de armv7 cambiada por la de *release* | falla, por el marcador |
| Ninguno | falla |

Estos cambios en el YAML, en cambio, dejan en verde los 55 tests de `WorkflowHardeningTest`, `AppNameTest`, `NucleoFuenteTest` y `SourceTextsTest`:
- `if: false` en el paso de tests o en el de comprobación;
- `exit 0` al principio de ese paso, o en lugar del `exit 1` de la `.so`;
- `cp` de otro APK al artefacto;
- quitar la comprobación del *wrapper*;
- en `nucleo`, quitar el `exit 1` de «ha aceptado una .so de release».

**Arreglo:** fijar enteros el paso de comprobación y el bucle de marcadores, como ya se hace con `nucleoSteps`, y prohibir `if:` en los pasos de este trabajo.

### H-4. Dónde está la guarda de la `.so`
- **Los tests de la JVM no ven** estos cambios:
  - *release* tomando `nucleoJniLibsPruebaCampo`;
  - `cargoAndroid` con la *feature*;
  - `cargoAndroidPruebaCampo` escribiendo en `nucleoJniLibs`;
  - `default = ["prueba-campo"]`;
  - `src/pruebaCampo/java` añadido a *release*;
  - `comprobar-so.sh` sin su `fallo=1`;
  - `mod campo` sin su `cfg`.
- **Lo que para la mayoría en la CI**, leído y no ejecutado allí:
  - la `.so` del APK pasa por `comprobar-so.sh` (`build-apk.yml:163-172`), también antes de publicar, y la del AAB en la línea 995;
  - `cargo tree` rechaza la *feature* por defecto: lo comprobé, da error;
  - el paso de `nucleo` caza un `comprobar-so.sh` que ya no falle.
- **Sin guarda:** quitar esa llamada de `build` tampoco lo ve ningún test, y nada mira si el dex lleva código de la variante.
- **Arreglo:** un test que fije el paso de la línea 163 y la correspondencia variante → directorio. Desde la 0b.5, cuando la variante tenga pantalla y teclado, que la CI compruebe que el dex de *release* no contiene `Lapp/seguridad/pruebacampo/`.

### H-5. `close()` con la tabla envenenada
Si `soltar` diera `INTERNO`, el campo ya estaría marcado como cerrado y no se reintentaría. Solo pasa con el cerrojo de la tabla envenenado, y entonces reintentar tampoco serviría. No hay nada que cambiar en el prototipo. La tabla fija de la parte 4 tiene que tenerlo en cuenta.

## Lo que está bien

**La frontera**
- No hay búferes directos ni punteros que salgan de Rust. Todo cruza con `Get/SetCharArrayRegion`, y Kotlin solo tiene un número.
- **Firmas:** las diez de `RegisterNatives` coinciden con Kotlin. Las comparé a mano, y `NucleoFuenteTest` también las compara.
- **Prueba de carga:** 8 hilos durante 20 s, unos 7 millones de llamadas. Mezclé números caducados e inventados, arrays de 4 097 y soltar mientras otro hilo lee. Solo salieron «bien» y `ARGUMENTO_INVALIDO`, ningún texto mezclado ni escritura fuera de lo leído. Repetida con `-Xcheck:jni`, sin avisos.
- **Array nulo:** `confirmar` con un array nulo da `INTERNO`, sin cierre.
- **Uso tardío:** el `Arc` mantiene vivo el campo mientras otro hilo lo usa, y se borra al acabar.
- **`con` dentro de `con`:** da `INTERNO` al momento. Sin la marca, el test falla.
- **Excepciones:** `lanzar` cambia la pendiente por la nuestra. Si no puede crearla, la de la JVM se queda y Kotlin la ve.

**Restos del texto**
- La copia de entrada es un `Secreto`, los bytes del resumen son `Zeroizing`, y `leer` no hace copia intermedia.
- `BuferNativo` pone a cero el array también si falla.
- Un campo sin cerrar conserva su texto y ocupa uno de los 32 sitios. Está documentado, y la 0b.5 debe cerrarlo en todos los caminos.

**Nada en lo publicado**
- Compilé las tres `.so` de *release* en `70973be5` y en el padre de `6756a1f8`, antes de que existiera el campo. Son **iguales byte a byte**, y también a las del árbol.
- `comprobar-so.sh` acepta las tres de *release* y rechaza las tres de prueba por su marcador.
- `check-manifest.sh --release` acepta el APK de *release* y rechaza el de prueba.
- El dex de *release* solo lleva las diez declaraciones `probarCampo*`, como decía el plan.
- **Gradle, en simulación:** `assembleRelease`, `bundleRelease` y `packageReleaseUniversalApk` solo piden `cargoAndroid`. Cada `.so` tiene su directorio de salida y de compilación.
- El flujo no usa ninguna caché de Actions.

**La CI**
- El trabajo es solo a mano, con `contents: read`, sin entorno ni secretos y con las *actions* fijadas por SHA.
- `cargo test --features prueba-campo` saldría verde con cero tests, pero Miri sobre `campo` exige al menos uno, así que el hueco está cubierto.

**`borrar` y B1**
- `borrar` no cambia ni una línea desde `6756a1f8`.
- La tabla de B1 cambió solo en `a7af7e22` (R16-15 y R16-16), no en estos dos commits.

**Arreglos de la 0b.2**
- **H-3:** es un límite con nombre, apuntado para la parte 4.
- **H-4:** repetí el defecto (borrar antes de reservar) y `sin_memoria_no_cambia_nada` falla, como debe.
- **H-5 y H-6:** hechos.

**Cifras repetidas por mí, iguales a las del informe**
- `cargo test`: 87, 88, 90, 112 y 116, sin fallos.
- Miri: 20 y 10, sin errores.
- `fmt` y `clippy::pedantic`, limpios.
- `:app:testPruebaCampoUnitTest`: 8, sin fallos.

## No comprobado

- La CI: ni el trabajo `prueba-campo` entero ni los pasos nuevos de `nucleo` en su máquina.
- La carga de la `.so` de la variante en Android. El puente se ha probado con la de linux.
- `testDebugUnitTest`, `jvm-check` y lint enteros. Solo ejecuté los 55 tests de guardas, con las clases ya compiladas del árbol.
- No recompilé el APK de *release*: miré el que ya estaba en el árbol (22-12, 15:17).
- No puse defectos en el Kotlin de `BuferNativo`; me apoyo en los del informe y en la lectura.
- Miri no puede ejecutar `prueba_campo.rs`, porque necesita una JVM.

## Revisión experto-seguridad-cripto

- **Modelo de amenaza:** alguien que lee la memoria del proceso, órdenes tardías del teclado, y una pieza de prueba que llegue a lo publicado.
- **Decisión (a):** el tope se mira antes de reservar, en un solo sitio (`prueba_campo.rs:31-36`).
- **Decisión (b):** un número no se repite, y uno viejo no llega al campo siguiente (`campo.rs`, `crear`).
- **I-1:** marcador, `cargo tree` y APK, comprobados con archivos reales.
- **El resumen sin sal** (`probarCampoResumen`) permite probar contraseñas por fuerza bruta. Vale solo aquí y no debe pasar a la parte 4.
- **Pendiente:** H-2, porque el borrado al soltar es la propiedad que justifica el campo.
- No hay primitivas, dependencias, permisos ni red nuevos.

## Revisión Ingeniero Móvil Senior

- **La variante:** paquete propio, no depurable, clave pública de depuración y sin `MainActivity`. El único componente exportado es el `ProfileInstallReceiver` de AndroidX. Lo vi en el APK con `aapt2`.
- **Ciclo de vida:** `BuferNativo` es para un solo hilo y `close()` se puede repetir (`BuferDelCampo.kt:74`). La 0b.5 tiene que cerrarlo al destruir la pantalla y soltar la referencia tras `INTERNO`.
- **Hilo principal:** ninguna llamada toma `KdfLock`, y todo está acotado a 4 096 unidades.
- **MASVS:** la clave es pública, así que cualquiera puede firmar otra app igual. No debe llevar datos reales.

## Revisión Doctor Rust PhD

- **`unsafe`:** solo los diez `NativeMethod::from_raw_parts` (`prueba_campo.rs:179` en adelante), cada uno con su `SAFETY` correcto. No hay desreferencias propias ni `transmute`.
- **`jboolean`** es `bool` en `jni-sys` 0.4. Es válido mientras la JVM pase 0 o 1, que es lo que hace Kotlin, y ya era así en `aead`.
- **Pánicos:** todas las entradas pasan por `entrada`. `tramo` no puede salirse, y las conversiones usan `try_from`.
- **Orden al soltar en `con`:** primero el cerrojo, después el `Arc` y al final la marca del hilo. Es el correcto.
- **Cerrojos:** `leer` llama a la JVM con el cerrojo del campo tomado, pero no vuelve a entrar en Kotlin, así que no puede bloquearse.
- **Pendiente:** H-1. `tramo` es una función pura y admite un test directo en Rust, que Miri también ejecutaría.

## Textos para el Abogado Digital (revisión final)

- «Prueba del campo de Clavero» (`app/src/pruebaCampo/res/values/strings.xml`).
- README: la línea de **prueba-campo**, la frase de **nucleo** y la tabla de firmas.
- Resumen de la ejecución: «solo para las pruebas en el emulador (…). **No se publica.**»
- La política, la ficha y la interfaz de Clavero no cambian. No hay licencias nuevas.
