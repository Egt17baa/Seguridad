## R66. Los enganches del canario (24-12-2026)

**Decisión:** sí a los enganches, con dos cambios de sitio. Entran ya si la `.so` publicada sale idéntica. La clave de los datos sale de un gancho, no de `dataKeyCopy()`.

### 1. Dónde van

**El módulo, en la raíz: `nucleo/src/canario.rs`,** con el apunte, el barrido y sus entradas JNI. Es lo que ya hacen `prueba_abort.rs` y `prueba_campo.rs`.

- `prim` y `formato` no llaman a `jni`.
- En `jni/` no entra ningún archivo, y `NucleoFuenteTest.kt:177` («a file for each lane, and nothing else») no cambia.
- El plan decía `jni/canario.rs`; queda enmendado.
- Si hace falta una ayuda privada de `jni/mod.rs`, pasa a `pub(crate)`.

**`jni/mod.rs`:** un solo enganche, donde se propone. El `mod` ya no va ahí. La clase propia `app.seguridad.canario.NucleoCanario`, aprobada.

```rust
    #[cfg(feature = "canario")]
    crate::canario::registrar(env)?;
    registrar_carriles(env)
```

**La KEK, en `formato/sobre.rs` y no en `kdf.rs`.** `abrir_clave` y `envolver_clave` son los dos sitios donde la bóveda y sus copias derivan la KEK, y ahí está también la clave de los datos. Así no hay que armar el apunte ni descartar lo de otros formatos.

```rust
// abrir_clave, justo antes de Ok(envuelta)
    #[cfg(feature = "canario")]
    crate::canario::apuntar_claves(&kek, &envuelta);

// envolver_clave, justo después de sellar(…)?
    #[cfg(feature = "canario")]
    crate::canario::apuntar_claves(&kek, dek);
```

- `apuntar_claves(kek: &[u8; 32], dek: &[u8])` enmascara byte a byte desde la referencia, sin copia intermedia.
- Guarda una lista con tope, porque hay más de una KEK: crear, abrir y la copia. Si se llena, el recorrido falla; nunca sobrescribe.

**Si con `sobre.rs` la `.so` no sale idéntica,** se vuelve al gancho de `kdf.rs`, armado por el recorrido y llamando a `crate::canario`. La clave de los datos se queda entonces con las reglas del punto 3, y se apunta.

### 2. ¿Entran antes de los tres verdes?

**Sí, si la `.so` es idéntica byte a byte.** R65-2 protege el puente publicado, y con esa condición no cambia. Vale también para `sobre.rs`, aunque sea un archivo de formatos.

- **Se compara con el código final,** entre `4f075843` y el *commit* de la tarea, con el mismo guion, la misma ruta y todos los cambios de Rust dentro:
  - las tres ABI de *release*;
  - la `.so` x86_64 de `pruebaAbort`, que es la que usa FA0-10. Si cambiara, la cuenta de verdes empezaría de cero.
- Los SHA-256 van al informe.
- Si una de *release* difiere, ese *commit* espera a los tres verdes. La variante, los guiones y el workflow pueden ir antes.
- **La siguiente CI lo confirma:** las tres `.so` de `Clavero-sin-firmar` tienen que ser las de la #213. `nucleo/`, `gradle/` y `app/build.gradle.kts` no han cambiado de `c8c3f501` a `4f075843` (mirado). Solo sirve si nadie más toca antes el núcleo.

**La comparación no se queda fija:** el núcleo cambiará en cada tarea. Lo fijo es esto:

- Sin la *feature*, `crate::canario` no existe, así que un enganche sin su `cfg` no compila.
- `comprobar-so.sh` ya busca el marcador y mira las *features* activas.
- **Nuevo, una línea en `NucleoFuenteTest`:** en `nucleo/src` no hay ningún `not(feature = "canario")`. Es la forma de que un enganche cambie lo publicado sin que lo vea lo anterior.

Quien añada otro enganche antes de los tres verdes repite la comparación.

### 3. Las agujas que ya da Kotlin

| Aguja | De dónde |
|---|---|
| KEK y clave de los datos | Del gancho de `sobre.rs`. **`dataKeyCopy()`, no:** crea en la JVM una copia que en ese recorrido la app no haría, y habría que pasarla otra vez a Rust |
| Clave del adjunto y semilla | De Kotlin, hasta la 3.19 y la 3.20. Hoy ya viven ahí (`AttachmentRef.key` es un texto en Base64) |

**Reglas para las de Kotlin:**

1. Se leen del objeto que la app ya tiene abierto, a un array propio del recorrido, que se borra en su `finally`. Una vez cada una.
2. El Base64 lo decodifica Rust. `Base64.decode(String)` puede dejar una copia intermedia sin borrar (lo digo de memoria, sin comprobarlo en Android).
3. **Control de contaminación:** con la bóveda abierta, se barre, se piden esas agujas ocho veces más y se vuelve a barrer. La cuenta tiene que ser la misma en las zonas nativas, las pilas y `dalvik-*`. Si sube, esa aguja pasa a un gancho en Rust, con la misma comparación de la `.so`.

En la 3.19 y la 3.20, cuando esas claves nazcan en Rust, cada tarea trae su gancho. El «por un gancho» del plan vale desde ahí.

**Límite con nombre (R-13):** el gancho toma la dirección de la KEK, así que la pila de la variante puede no ser igual que la publicada. El canario mide la variante.

### 4. Coste si me equivoco

- **Si la comparación se hiciera mal:** entraría un cambio en el puente con un solo verde. Lo vería la siguiente CI.
- **Si una aguja contaminara:** un rojo falso, que el control del punto 3 distingue.

**Límites:** no he compilado nada. Que hoy salgan idénticas es del autor, con el `mod` en otro sitio y el gancho en `kdf.rs`; hay que repetirlo.

**Quién:** el implementador de la 3.4. Nada de esto vuelve al director, salvo que el control de contaminación suba también con el gancho.

**Revisión experto-seguridad-cripto:** la clave de los datos no sale a la JVM por la prueba. Las agujas se guardan enmascaradas y ningún valor va a la CI.

**Revisión Ingeniero Móvil Senior:** si falta la clase de la variante, `JNI_OnLoad` falla y la app no arranca; es lo que toca. `app/src/main` no cambia.

**Revisión Doctor Rust PhD:** módulo de prueba en la raíz, como los dos que hay. `sobre.rs:149` y `:167` son las únicas llamadas de la bóveda a `derivar_contrasena` fuera de los tests.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R66 (24-12-2026):** los enganches del canario (3.4). El módulo va en la raíz, `nucleo/src/canario.rs`, como `prueba_abort.rs`; en `jni/mod.rs` queda solo `crate::canario::registrar(env)?`, con su `cfg`. La KEK y la clave de los datos se apuntan en `formato/sobre.rs` (`abrir_clave` y `envolver_clave`), no en `kdf.rs` ni con `dataKeyCopy()`. Entran antes de los tres verdes de R65-2 solo si salen idénticas byte a byte, con el código final, las tres `.so` de *release* y la de `pruebaAbort`; la siguiente CI lo confirma con las de la #213. No se queda como comprobación fija: `NucleoFuenteTest` prohíbe `not(feature = "canario")`, y `comprobar-so.sh` ya mira el marcador. La clave del adjunto y la semilla se leen de Kotlin hasta la 3.19 y la 3.20, con un control: pedirlas ocho veces más no puede subir la cuenta.
