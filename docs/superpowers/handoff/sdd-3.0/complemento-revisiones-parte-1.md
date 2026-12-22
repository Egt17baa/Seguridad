# Complemento de las revisiones de la parte 1

**Ningún hallazgo Crítico ni Importante según mi valoración, y ninguna vulnerabilidad.** Hay ocho hallazgos (CS-1 a CS-8). La skill marcó como «important» CS-1, CS-2 y CS-3. Los bajo a Menor por el motivo que da cada fila; la última palabra es del director.

**Urgente, por CS-2.** El árbol principal tiene ahora mismo, sin confirmar, el arreglo de AU2-1 («recoger solo si se guardó»). **Ese arreglo no basta.** Lo he probado en el clon: si se bloquea y se abre otra vez sin reiniciar la app, «Exportar una copia antes» termina con éxito y la copia no se puede restaurar. Falta un segundo cambio (tabla).

Las líneas son las de C (`07970ba2`). Rutas bajo `/home/user/Seguridad/`; `…/` es `app/src/main/java/app/seguridad/`.

## Cómo corrió cada pasada

| Pasada | ¿Como skill? | Rango | Candidatos |
|---|---|---|---|
| 1. `security-review` | **No.** Se ejecutó en el árbol principal y falló. La hice a mano sobre el clon | `0df4ac9..07970ba2` (662 archivos, +32 873/−2 492) | 0 |
| 2a. `code-review high`: `nucleo/src` y `nucleo/terceros` | Sí | Rutas absolutas del clon, con el rango indicado en el texto | 4 |
| 2b. `code-review high`: `…/nucleo` y `…/crypto` | Sí | Igual | 7 |
| 2c. `code-review high`: `…/vault` | Sí | Igual | 5 |

- **Error exacto de `security-review`:** ``Shell command failed for pattern "!`git diff origin/HEAD...`": [stderr] fatal: ambiguous argument 'origin/HEAD...': unknown revision or path not in the working tree. Use '--' to separate paths from revisions, like this: 'git <command> [<revision>...] -- [<file>...]'``. El `cd` al clon no se conserva entre llamadas, así que la skill ve siempre el árbol principal.
- **Leído en la pasada 1:**
  - casi todo `nucleo/src`, el parche de Twofish, el puente y `crypto/`;
  - los tramos cambiados de `vault/`, `net/`, `imports/` y `settings/`;
  - el diff de `ui/`, el arranque, el manifiesto, el portapapeles, la huella y `app/build.gradle.kts`;
  - `avisos.yml` entero.
- **`code-review`** usó `--include-nits`. Fue una revisión por rutas: por eso salen también cosas anteriores a la rama. Algunos de los 16 candidatos van juntos en una fila.

## Hallazgos confirmados

| ID | Gravedad | Dónde | Origen |
|---|---|---|---|
| CS-1 | Menor | `nucleo/src/jni.rs:42-46` | Nuevo |
| CS-2 | Menor | `…/vault/VaultStore.kt:1840-1876` y `:1788-1808` | Nuevo; amplía AU2-1 |
| CS-3 | Menor | `…/vault/VaultStore.kt:1077-1093` y `:1886-1908` | Nuevo |
| CS-4 | Info | `…/crypto/FileCrypto.kt:87-101` y `:143-146` | Anterior |
| CS-5 | Info | `…/crypto/Crypto.kt:451` (`encryptText`) | Anterior |
| CS-6 | Info | `…/vault/VaultStore.kt:2309` y `…/ui/screens/VaultUpgrade.kt:202-206` | Nuevo en el diálogo de la 3.0 |
| CS-7 | Info | `…/crypto/pk/FileMessage.kt:220`, `…/nucleo/NucleoNativo.kt:120`, `nucleo/src/jni.rs:13` | Nuevo |
| CS-8 | Info, sin medir | `…/vault/VaultStore.kt:1788-1808` | Nuevo |

### CS-1 · La falta de memoria al devolver un resultado llega como `INTERNO`
- **Escenario:** la JVM no tiene sitio para el `byte[]` de salida. `jni` 0.22.4 limpia la excepción y devuelve `JniCall(NoMemory)`. El `From` de `jni.rs` convierte cualquier error en `Interno`, y `lanzar` ya no encuentra ninguna excepción pendiente que corregir.
- **Evidencia (reproducido):** programa Java mínimo con la `.so` de *release*, `-Xmx64m` y 40 MiB de datos. `new byte[]` da `OutOfMemoryError`; `aead` da `NucleoException`, código 1. Con `-Xmx256m` funciona.
- **Por qué Menor:** sale un texto genérico («No se pudo abrir la bóveda») en lugar del de memoria. No se pierden datos y la huella no se desactiva. Eso sí, contradice `progress.md:94`: `probarError(5)` no lo ve porque deja la excepción pendiente a mano.
- **Arreglo (probado, da el código 2):** `match e { jni::errors::Error::JniCall(jni::errors::JniError::NoMemory) => Codigo::SinMemoria, _ => Codigo::Interno }`. Falta un test con un `NewByteArray` real que falle.

### CS-2 · Tras un disco lleno, la copia de antes de la 3.0 se da por hecha y no se restaura
- **Escenario:**
  1. Bóveda de la 2.1.x con un adjunto en una entrada caducada de la papelera.
  2. Fallan la marca y `saveBookkeeping(held)`. Aun así se hace `vault = held`, que es solo memoria.
  3. **Sin reiniciar la app**, se bloquea y se abre. `onDisk` sale de `held`, ya purgada, pero `exportBeforeCore` lee el archivo viejo del disco. La copia nombra un adjunto que no lleva.
- **Evidencia:** tests temporales en `CopiaAntesDe30Test`; quien importa es el oráculo (la 2.1.2).

| Código | Sin reiniciar | Tras reiniciar |
|---|---|---|
| C | Exporta con éxito y el oráculo la rechaza («falta o no coincide el adjunto») | La exportación falla (es AU2-1) |
| Con el arreglo de AU2-1 en `completeCoreLocked` | **Sigue exportando con éxito una copia que el oráculo rechaza** | Copia buena |
| Con el arreglo completo | Copia buena | Copia buena |

- **Por qué Menor:** hacen falta dos fallos de escritura y un adjunto caducado. La bóveda no se daña, y antes hubo una copia o una renuncia. Aun así, es una copia mala anunciada como buena.
- **Arreglo completo (probado):** además de recoger solo si se guardó, si falla el guardado se recuerda el `VaultFile` que sigue en disco. `lock()` lo vuelve a poner en `vault`, y un guardado con éxito lo olvida. Con esto y el arreglo de CS-3, `CopiaAntesDe30Test` da 50 de 50 (47 suyos y 3 sondas). No he pasado la suite entera con él.

### CS-3 · Una exportación que coincide con el bloqueo puede mezclar dos listas de adjuntos
- **Escenario:** `lock()` suelta `coreCopies` (`:1084`) antes de poner el estado `Locked` (`:1088`). `export` no toma el monitor `opening`. En ese hueco toma los adjuntos del estado, ya sin los caducados, y el archivo sin purgar.
- **Evidencia:** test que exporta desde un observador de `coreCopyBlocking` dentro de `lock()`. La exportación da éxito y el oráculo rechaza la copia. Prueba el estado intermedio, no la carrera real entre hilos.
- **Por qué Menor:** la ventana es de unas pocas instrucciones.
- **Arreglo (probado):** en `lock()`, soltar `coreCopies` después de poner `Locked`; la exportación da entonces `false`. También valdría leer las tres cosas dentro de `synchronized(opening)` (sin probar).

### CS-4 a CS-8 (por lectura)
- **CS-4.** Si falla la lectura o la escritura, los búferes con texto en claro (hasta unos 128 KiB) no se borran. Arreglo: `finally`.
- **CS-5.** `plain.toByteArray` está fuera del `try`: si falta memoria, la clave derivada queda sin borrar. La base tiene el mismo código. Los otros dos sitios del candidato, `changeMaster` y `modifyData`, son AU2-2 y ya se están arreglando; **este no figura allí**. Arreglo: meterlo en el `try`.
- **CS-6.** El diálogo de la copia puede decir «quítalo de su entrada para poder hacer la copia», pero en ese momento no se puede cerrar ni se guarda nada. AU2 dice que el texto puede quedarse si se arregla AU2-1. No lo comparto: también sale con un adjunto dañado o perdido por otra causa. Arreglo: un texto propio que remita a «Seguir sin copia».
- **CS-7.** Tres comentarios inexactos:
  - `FileMessage.kt:220` dice que solo lanza `CryptoFailure`, y también sale `NucleoException` (RBB-3);
  - `NucleoNativo.kt:120` no nombra bien quién llama a la autoprueba, que es `Nucleo.estado`;
  - `jni.rs:13` dice que Kotlin borra con `Nucleo.conSecreto`, que solo usan los tests.
- **CS-8.** `exportBeforeCore` pasa de bytes a texto y otra vez a bytes: unas tres copias en memoria. Una bóveda cerca del tope podría fallar ahí y caber en una copia normal. Arreglo: que `writeBackup` acepte los bytes.

## Candidatos descartados

| Candidato | Motivo |
|---|---|
| scrypt y PBKDF2 sin tope de trabajo en Rust | Decidido: R-15, RA-6 y R14-22. No tienen llamante en la app |
| Reservar antes de comprobar en `argon2id`, scrypt y PBKDF2 | Kotlin comprueba antes (`checkSane` y los largos), y scrypt y PBKDF2 no tienen llamante |
| BLAKE3 sin vector largo en la autoprueba | Decidido: `director-1.8.md:185` |
| `decidirCarga` no captura `OutOfMemoryError` | Refutado en `final-audit-parte-1-1.md:129`: nunca queda `LISTO` |
| 64 MiB seguidos en armv7 | Hipótesis sin medir; si falla, hay texto (`KDF_NO_MEMORY_NOW`). Pasa a «Lo no comprobado» |

## Lo no comprobado

- `security-review` sigue sin haber corrido como skill. Para lograrlo, la sesión tendría que empezar dentro de un clon con `origin/HEAD`.
- Nada en un móvil ni en un emulador. CS-1 está medido en HotSpot, no en ART.
- No he ejecutado las suites enteras, solo `CopiaAntesDe30Test`.
- En CS-2 y CS-3 el rechazo es del importador de la 2.1.2; no he importado esas copias con el de C.
- En la pasada 1 no leí en detalle los scripts, el resto de `build-apk.yml`, `verification-metadata.xml` ni el binario del wrapper de Gradle.
- La reserva de 64 MiB seguidos en armv7 y la memoria de CS-8.
- No he revisado los commits posteriores a C. En su diff de código no vi nada que cierre CS-1 ni CS-3 a CS-8.

**Limpieza:** borrados el clon y mis archivos. Sin commits, sin push y sin tocar el árbol principal; los cambios sin confirmar que hay ahora son de otro agente. Mis Gradle corrieron solos, cuando no había ninguno ajeno.

## Revisión experto-seguridad-cripto

- Primitivas, formatos y topes, sin cambios que objetar.
- Una etiqueta que no autentica y un fallo interno siguen siendo casos distintos (`…/crypto/pk/FileMessage.kt:345-350`).
- Pendiente: borrado ante fallos (CS-4 y CS-5) y copias que no se restauran (CS-2 y CS-3).
- **Conforme, con esos arreglos.**

## Revisión Ingeniero Móvil Senior

- El SHA-1 de «¿Filtrada?» ya corre fuera del hilo principal (`…/net/PwnedPasswords.kt`, `times`).
- Pendiente: el estado en memoria y el del disco se separan tras un guardado fallido (`VaultStore.kt:1868`), y el orden de `lock()` (`:1084-1088`).
- **Conforme, con CS-2 y CS-3 arreglados.**

## Revisión Doctor Rust PhD

- `cargo build --release --locked` del núcleo, bien. No he repetido `clippy`, los tests ni Miri.
- Pendiente: CS-1 (`nucleo/src/jni.rs:42-46`), una conversión de error que pierde el caso de memoria, y el comentario de `jni.rs:13`.
- **Conforme, con CS-1 arreglado y con su test.**

## Textos para el Abogado Digital (revisión final)

- **CS-6:** texto nuevo para el diálogo de la copia de antes de la 3.0 cuando un adjunto falta o está dañado. Propuesta: «El adjunto «X» falta o está dañado y la copia no se puede hacer. Puedes seguir sin copia.» El diálogo del paso a v4 hereda el mismo texto y conviene mirarlo a la vez.
- Ningún otro texto nuevo.
