# 3.0, parte 1: informe de la tarea 1.8 bis (los cifrados que se ofrecen para lo nuevo)

22-12-2026, rama `ccr-ad702c64-hbv0n0`. Encargo: `director-1.8.md` §5 (R8-19 y R8-20). No se ha subido nada.

## 1. El commit de código

`da4e0f7c`, «3.0, parte 1: los cifrados que se ofrecen para lo nuevo». Cuatro archivos, 148 líneas añadidas y 8 quitadas.

| Archivo | Qué cambia |
|---|---|
| `tools/cipher/CipherSessions.kt:44-65` | `OFFERED_CIPHERS` (AES-256, ChaCha20, Camellia-256 y Cascada, en ese orden), `offeredOrAes`, los dos textos del aviso y `cipherNote`, que dice bajo qué cifrado sale cada uno |
| `ui/screens/SecurityToolsScreen.kt:128-152` | `AlgorithmPicker` recorre `OFFERED_CIPHERS`, marca `offeredOrAes(alg)`, recibe `forFiles` y pone el aviso. Su KDoc ya no dice «Every algorithm» |
| `ui/screens/SecurityToolsScreen.kt:288`, `:656` | `algNow` sale de `offeredOrAes` |
| `ui/screens/SecurityToolsScreen.kt:453`, `:892` | Cada herramienta dice cuál es: `forFiles = false` en «Cifrar texto» y `true` en «Cifrar archivo» |
| `tools/cipher/OfferedCiphersTest.kt` (nuevo) y `PlatformSourcesTest.kt:393` | Los tests |

Las dos líneas que fija `CryptoInventarioTest` (`:298` y `:662`) no cambian, y el inventario tampoco. No se ha tocado nada más de lo que el encargo excluye: ni `crypto/`, ni `nucleo/`, ni el oráculo, ni los recursos, ni el texto de la detección (`:440`), ni documentos publicados.

## 2. Los tests

| Encargo | Test |
|---|---|
| 1. La lista y su orden | `the ciphers offered for new things, in their order` |
| 2. La función con los seis | `a cipher that is not offered becomes AES-256, an offered one stays` |
| 3. De fuente | `PlatformSourcesTest`, `the cipher picker offers the list for new things and both tools encrypt with one of it`: un solo `Aead.entries`, el de la detección; el selector recorre la lista; las dos `algNow`, exactas; cada herramienta, con su `forFiles` |
| 4. El aviso | `only the Cascada says that it is slower, and only for files that it can take long`: los dos textos literales, y ninguno con los otros cinco |
| 5. Lo retirado | `lo retirado se sigue leyendo`: `SG1:` y `.sgenc` de Twofish y de Serpent, con contraseña y con clave en bruto, escritos por el oráculo (el código de la `v2.1.2`) y abiertos por el de hoy, con el archivo de 70 000 bytes (más de un registro) y su nombre |
| 6. Los de lectura con los seis | Sin tocar |

- **Rojo:** con las declaraciones puestas a un valor que no hace nada (los seis, la identidad, un aviso equivocado) y la pantalla sin tocar, fallan por su aserción los cuatro primeros (64 tests, 4 fallos).
- **El quinto** es una guarda de algo que ya funcionaba: pasa desde el principio. Para ver que detecta el fallo, se hizo que `Aead.of` rechazara Twofish, de forma temporal; falló solo él entre los 85 que se ejecutaron. `Crypto.kt` se devolvió a su estado y no tiene diferencias.
- **Lo que no se prueba aquí:** la pantalla dibujada. No hay móvil ni emulador, así que el aviso y el selector están comprobados por su fuente y por compilar.

## 3. Resultados

| Orden | Resultado |
|---|---|
| La orden completa de la app de `CLAUDE.md` | `BUILD SUCCESSFUL` (11 min 46 s); 3 048 tests, 0 fallos, 0 saltados (antes 3 043) |
| Después, `./gradlew -p jvm-check test` | `BUILD SUCCESSFUL` (4 min 57 s); 2 914 tests, 0 fallos, 0 saltados (antes 2 909) |
| `scripts/check-cabeceras.sh` | Pasa: 555 archivos con la cabecera |

Las dos se ejecutaron con el código de `da4e0f7c`, antes de confirmarlo. Los tests de `nucleo/` con `cargo` no se han repetido: la tarea no toca Rust.

## 4. Desvíos y lo abierto

- **Desvíos:** ninguno en el comportamiento. El aviso va en una función (`cipherNote`), fuera de la pantalla, para probar en la JVM que sale solo bajo la Cascada. El KDoc nuevo está en inglés, como el resto de esos dos archivos.
- **Abierto, en otras tareas:**
  - O-5 y R-4 del Abogado (las descripciones de AES-256 y de la Cascada) tocan `crypto/` y van en el commit siguiente.
  - La medida de la 1.9 tiene que confirmar que la Cascada es más lenta que ChaCha20 y que Camellia-256.
  - Si Camellia-256 deja de ofrecerse (regla del dueño del 9-12-2026), basta con quitarla de `OFFERED_CIPHERS` y cambiar sus dos tests y las notas.
- **Para el móvil:** ver el aviso bajo la Cascada en las dos herramientas, también con letra grande y con TalkBack.

## Revisión experto-seguridad-cripto

- **Lo guardado se sigue abriendo:** `decryptText`, `decryptStream` e `inspectText` leen el cifrado de la cabecera y no pasan por la lista. `offeredOrAes` solo se usa en el selector y en los dos `algNow` (`SecurityToolsScreen.kt:134`, `:288`, `:656`), nunca al leer.
- **Lo que se marca es lo que se usa:** el selector y el cifrado aplican la misma función, así que no puede verse un cifrado y usarse otro.
- **El valor de reserva** es AES-256-GCM, el mismo que `encryptText` y `encryptStream` toman por defecto. No hay ningún camino a algo sin autenticar.
- **Formatos, claves, nonces y AAD:** sin cambios. Twofish y Serpent siguen en el núcleo, para leer y para la Cascada.
- **Secretos:** los de los tests son inventados. El aviso no lleva datos y no hay registros nuevos.
- **Textos:** no dicen que los retirados sean inseguros, porque no lo son.

## Revisión Ingeniero Móvil Senior

- **Estado:** el algoritmo sigue en memoria, en la sesión y en el ViewModel; no hay nada nuevo en estado guardado ni en preferencias, así que no hay migración.
- **Concurrencia:** `algNow` se sigue tomando antes de lanzar el trabajo (`:288`, `:656`).
- **Compose:** la lista es una constante; el aviso usa el estilo y el color de la descripción, sin tamaños fijos, y está dentro de la fila que se toca, junto al nombre del cifrado. No depende del color para entenderse.
- **Alcance:** sin permisos, dependencias, componentes ni cadenas de recursos nuevos. `lintDebug` pasa.

## Revisión Doctor Rust PhD

No se ha tocado `nucleo/` ni el puente. Los `id` del enum `Aead`, que son los que recibe el núcleo, no cambian. `lo retirado se sigue leyendo` pasa por la `.so` de Linux y da el mismo texto que escribió el oráculo.

## Textos para el Abogado Digital (revisión final)

El dictamen `abogado-1.8-textos.md` ya ha visto los tres primeros.

1. **«Cifrar texto», bajo la Cascada:** «Más lenta que las demás opciones.» Aprobado sin cambios, a la espera de la medida de la 1.9.
2. **«Cifrar archivo», bajo la Cascada:** «Más lenta que las demás opciones. Con archivos grandes puede tardar bastante.» Aprobado sin cambios.
3. **La detección** (`SecurityToolsScreen.kt:440`): «No hace falta elegir el algoritmo: se detecta solo (…)», con los seis. Sin tocar, y sigue siendo cierto.
4. **Las notas y «Novedades»:** los textos de O-4 del dictamen, que sustituyen a la frase del Ruling del 9-12. La lista del código es la que esos textos nombran.
5. **Para la parte 7 y el paso 7.W:** `README.md:52` (R-5 del dictamen) y el capítulo del manual; `docs/PUBLICAR.md:100` puede quedarse como está, según el dictamen. No se han tocado.
