# Auditoría de la parte 2, zona 2: la clave pública y el puente

**Alcance.** Commit `1d5b925d`: `git diff dc15843d 1d5b925d`, más los commits de código anteriores a la fusión (tareas 2.0 y 2.1, `fd7fb2bb`, unidos en `d53b3001`). He trabajado en una copia hecha con `git archive`, ya borrada. No he escrito en el árbol, ni confirmado ni subido nada.

## Veredicto

**Se puede cerrar la zona 2 con un arreglo (Z2-1, Bajo).** Ningún hallazgo Crítico, Alto ni Medio.

- **Firmas y mensajes:** no he encontrado ninguno que acepte la 3.0 y rechace la 2.1.2. Tampoco una firma mala dada como «sin firmar», ni texto o firmante entregados antes de comprobar la firma.
- **Archivo para un contacto:** los trozos ya autenticados se escriben antes de comprobar la firma del final, como en la 2.1.2. Quien llama borra la salida si algo falla.
- **Z2-1:** con el montón de Java lleno, el puente entra en una recursión sin fin dentro del crate `jni` y el proceso se cae. Está reproducido en la JVM de escritorio y sin probar en ART.

| Id | Severidad | Qué |
|---|---|---|
| Z2-1 | Bajo | Recursión sin fin en `jni` 0.22.4 si falla `NewByteArray` con el montón lleno: `SIGSEGV` en vez de `SIN_MEMORIA` |
| Z2-2 | Info | Ningún test de los que he pasado nota que falte `exception_clear()` en `lanzar` |
| Z2-3 | Info | `signText` y `verifySignedText` no borran su `CharArray` con el texto |
| Z2-4 | Info | Comentarios desfasados: el rango de la autoprueba y `NOMBRE_NO_VALIDO` |
| Z2-5 | Info | El *fuzzing* no mira quién firma en el modo «a mano» ni entra en la capa de Kotlin |

## Hallazgos

### Z2-1 (Bajo). El montón de Java lleno tumba el proceso

**Escenario.**
- Una entrada nativa devuelve un array y a la JVM no le queda sitio. Lo reproduje con `textoFirmar` y un resultado de 1 MB.
- `jni` quiere saber si la excepción es un `OutOfMemoryError` y busca esa clase por primera vez en el proceso.
- Esa búsqueda también se queda sin memoria, `jni` vuelve a hacer la misma pregunta y así hasta agotar la pila.
- `catch_unwind` no lo para, porque es un desbordamiento de pila y no un *panic*.
- Afecta a cualquier entrada que devuelva un array, también a las de la zona 1.
- El efecto es una caída. No he visto que salga ningún secreto.

**Evidencia ejecutada** (HotSpot 21, la `.so` de los tests sin alterar, `-Xmx64m`). El proceso acaba con código 139 (`SIGSEGV`).

| KiB libres al llamar | G1, sin alterar | Serial, sin alterar | Con el arreglo, los dos |
|---|---|---|---|
| 0 | cae | cae | no cae |
| 1, 4, 16, 64 y 128 | cae | no cae | no cae |
| 512 | no cae | no cae | no cae |

- `gdb` enseña unos 15 000 marcos. El ciclo es `byte_array_from_slice` (`nucleo/src/jni/pk.rs:132`) → `new_array` → `JOutOfMemoryError::matches` (`jni-0.22.4/src/exceptions.rs:21-32`) → `LoaderContext::load_class` → `JThread::current_thread` (`refs/loader_context.rs:108`) → `find_class` → otra vez `matches`.
- **Por qué no lo ve el test de CS-1.** `NucleoPuenteTest.sinSitioParaElResultadoLlegaComoSinMemoria` usa `-XX:+UseSerialGC` (`:117`) y suelta un bloque de 1 MiB antes de llamar (`:244`), así que la clase sí se puede cargar.

**Sin comprobar:** ART. Allí las clases de arranque se resuelven de otra manera y puede ser más difícil de provocar. CS-1 ya consta como «sin medir en ART».

**Arreglo propuesto, probado en mi copia.** Buscar la clase una vez en `JNI_OnLoad`, antes de `registrar` (`nucleo/src/jni/mod.rs:907`). `jni` se la guarda:

```rust
vm.attach_current_thread(|env| -> Result<(), Codigo> {
    <jni::exceptions::JOutOfMemoryError as Reference>::lookup_class(env, &Default::default())?;
    registrar(env)
})
```

- Con esto no cae en ninguno de los siete tamaños, con ninguno de los dos recolectores. En el caso que seguí con el registro de excepciones (64 KiB libres), `textoFirmar` lanza un `OutOfMemoryError` de Java.
- Ese es el error de la JVM y no `NucleoException(SIN_MEMORIA)`, porque tampoco cabe la nuestra. `Nucleo.llamar` ya convierte `SIN_MEMORIA` en `OutOfMemoryError` fuera de una derivación. Conviene mirar que las derivaciones traten igual los dos.
- **Test:** una variante del de CS-1 sin el bloque libre, que llene el montón hasta bloques de 16 bytes y con el recolector por defecto. Las clases de Kotlin que use el proceso hijo tienen que estar cargadas antes de llenarlo.
- Conviene avisar al proyecto `jni`; es decisión del dueño.

### Z2-2 (Info). Ningún test nota que falte `exception_clear()`

- **Alteración:** quitar `env.exception_clear()` de `lanzar` (`nucleo/src/jni/mod.rs:95-96`).
- **Resultado:** siguen en verde `NucleoPuenteTest` (también con `-Xcheck:jni`), `NucleoCargaTest`, `IdentidadRustTest`, `InternoTest`, `AutopruebaTest` y `NucleoFuenteTest`.
- **Causa:** HotSpot tolera crear un objeto con una excepción pendiente. La especificación de JNI no lo permite y ART con CheckJNI aborta. El código de hoy está bien.
- **Arreglo:** una comprobación por texto en `NucleoFuenteTest` (la limpieza va antes de `new_object`), o los casos 5 y 6 de `probarError` en el emulador de la CI.

### Z2-3 (Info). Copias del texto sin borrar en la JVM

- `Signatures.kt:99` y `:138` pasan `toCharArray()` directamente y no lo borran. `encryptMessage` sí guarda y borra el suyo (`Message.kt:143`).
- La revisión 2.9/2.10 ya lo vio. El efecto es pequeño, porque el texto ya es un `String`.
- **Arreglo:** `val chars = …; try { … } finally { chars.fill('\u0000') }`, por coherencia.

### Z2-4 (Info). Comentarios desfasados

- `NucleoNativo.kt:164` dice «0 to 20», y la autoprueba tiene 24 casos (`nucleo/src/prim/autoprueba.rs:42`), así que es de 0 a 23.
- `error.rs:66` y `Codigo.kt:76` dicen que `NOMBRE_NO_VALIDO` es «vacío o demasiado largo». Se da cuando no es UTF-8 o no está en NFC (`nucleo/src/pk/tarjeta.rs:88`, `:160-162`).

### Z2-5 (Info). Límites del *fuzzing*

- En el modo «a mano», `mensaje` y `archivo_contacto` solo miran si se abre. No exigen que con la marca 1 el firmante sea el de dentro, ni que sin firma sea nulo.
- La capa de Kotlin (buscar el trozo en Base64url, `decryptFileFor`) no entra en el *fuzzing*. La cubren los diferenciales.
- **Arreglo:** añadir esa comparación a los dos objetivos (`nucleo/fuzz/src/objetivos.rs`).

## Lo que se buscaba y no aparece

| Riesgo | Resultado |
|---|---|
| La 3.0 acepta algo que la 2.1.2 rechaza | Ningún caso en 4 000 interiores de mensaje y 3 000 `.sgsig` hechos a mano (orden mixto o pequeño, R alterada, S + L, claves cruzadas, otro contexto). Las diferencias son la DD-1 (aceptada): 87 mensajes y 491 archivos que aceptaba la 2.1.2 y la 3.0 rechaza. En otros 18 mensajes fallan las dos con distinto texto, porque la 3.0 mira antes la firma |
| Clave de orden pequeño o no canónica | `verify_strict`, forma canónica e `!is_weak()`. Quitar cualquiera de las tres lo caza un test |
| HPKE y X-Wing | El contexto, `info`, la exportación, la suite y la semilla están fijados por vectores. `la_semilla_se_da_una_vez` impide usarla dos veces |
| Firmante o claves antes de tiempo | Salen solo después de abrir o comprobar. Adelantarlos lo caza un test en mensaje, tarjeta y texto |
| Firma mala como «sin firmar» | No ocurre: las alteraciones de la marca y de la firma mala se cazan |
| Manejadores | Con 6 hilos sobre el mismo flujo y soltándolo a mitad, 150 vueltas: ningún contador repetido y ningún bloqueo. Topes: 64 por tabla, y los sitios se recuperan |
| Longitudes y argumentos | 60 000 llamadas al azar a los nativos de la zona, con nulos, tamaños e identificadores raros: siempre un código, ninguna caída |
| 32 bits | `pk::` y `manejador` en armv7 con qemu: 47 de 47 |
| NFC con texto hostil | Como mucho 234 ms con 520 000 unidades, compilado sin optimizar |

## Ejecutado

- **Rust:**
  - `cargo test --lib --features test-rng`: 162 pasan.
  - armv7 con qemu: 47 pasan.
  - Semillas del *fuzzing*: 36, sin fallos.
  - `clippy --all-targets --all-features -D warnings -W clippy::pedantic`: limpio.
- **Dependencias:**
  - `cargo deny check`: avisos, prohibiciones, licencias y orígenes, bien.
  - `cargo tree` para `aarch64-linux-android`: sin `getrandom`, y `zeroize` activo en los crates con secretos.
- **Kotlin, con JUnit directo:** los seis diferenciales de clave pública y de texto, 57 pasan. `InternoTest`, `AutopruebaTest`, `NucleoPuenteTest` y `NucleoFuenteTest`, 75 pasan. Seis tests propios, que pasan tras corregir tres comprobaciones mías mal escritas.
- **Alteraciones, 34 distintas:**
  - En Rust, 27: los tests de Rust cazan 26. La otra, cambiar el contexto del `.sgsig`, la caza `FirmasDiferencialTest`.
  - En el puente, 7: se cazan 5. Quedan `exception_clear` (Z2-2) y el tope de `textoVerificar` en el puente, que no cambia el resultado porque el núcleo lo repite (`texto_firmado.rs:139`) y Kotlin lo mira antes.
- ***Fuzz*, 60 s cada uno, sin fallos:** tarjeta 43 344, mensaje 6 755, texto firmado 27 105 y archivo de contacto 5 208 ejecuciones.

## No comprobado

- Nada en ART, en un emulador ni en un móvil. Z2-1 en Android, sin medir.
- La `.so` de publicación y el APK pasado por R8. Las reglas solo están leídas.
- Las alteraciones de la capa de Kotlin y las suites enteras (las pasa la CI).
- El tiempo constante de los crates, y las copias en la pila (R-23, para la parte 3).
- Miri no lo he pasado. Que no cubre `pk::archivo` ya estaba apuntado.

## Revisión experto-seguridad-cripto

- **Firmas:** clave canónica y no débil, y comprobación estricta (`pk/firma.rs`). Cada uso tiene su propia etiqueta o contexto.
- **Mensaje:** lo firmado incluye la cabecera y las dos claves del destinatario (`pk/mensaje.rs`), lo que impide reenviar la firma a otro. Quitar la clave X-Wing lo caza un test.
- **Archivo:** se firma el resumen con las claves del destinatario, y el cierre exige la firma si el registro 0 la anuncia (`pk/archivo.rs`, `cerrar`).
- **X-Wing** es un borrador, sin auditoría independiente de sus crates: riesgo ya aceptado (R-4).

## Revisión Ingeniero Móvil Senior

- El trabajo de clave pública de `ContactAddScreen.kt:166-181` y `ContactDetailScreen.kt:86-96` va fuera del hilo principal.
- Las identidades y los manejadores se cierran siempre (`use`, `conManejador`), y lo exige `NucleoFuenteTest`.
- Z2-1 importa sobre todo en móviles con poco montón y con resultados grandes. Conviene medirlo en el emulador de la CI.

## Revisión Doctor Rust PhD

- Todas las entradas pasan por `entrada` (`jni/mod.rs:63-80`), y un *panic* no cruza la frontera. Un desbordamiento de pila sí tumba el proceso: es Z2-1.
- Tabla de manejadores: quitar la comprobación de `soltado`, la de anidado o la salida del elemento tras un *panic* lo cazan los tests.
- Cada tabla numera por su cuenta, así que el mismo número puede valer en dos. En Kotlin no se cruzan, porque cada `conManejador` lleva su propio `soltar`.

## Textos para el Abogado Digital (revisión final)

Ninguno: esta auditoría no cambia textos visibles.

## Para `progress.md`

- Auditoría de la parte 2, zona 2 (`1d5b925d`): sin Críticos, Altos ni Medios. Un Bajo (Z2-1) y cuatro Info (Z2-2 a Z2-5).
- Z2-1: con el montón lleno, `jni` 0.22.4 entra en recursión sin fin y el proceso se cae. Arreglo probado: buscar `JOutOfMemoryError` en `JNI_OnLoad`, con un test sin sitio libre. Afecta a todo el puente, también a la zona 1. Sin medir en ART.
- 34 alteraciones: 32 cazadas. Quedan una sin efecto (el tope repetido) y Z2-2.
- Ninguna firma ni mensaje aceptado por la 3.0 y rechazado por la 2.1.2 en 7 000 casos hechos a mano.

En la versión publicada (2.1.2) no he visto nada explotable, así que no hay apartado confidencial.
