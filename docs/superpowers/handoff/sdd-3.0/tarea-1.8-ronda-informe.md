# 3.0, parte 1: informe de la ronda de arreglos de la tarea 1.8

22-12-2026, rama `ccr-ad702c64-hbv0n0`, desde `cd423a4a`. Fuentes: `director-1.8.md` (R8-1 a R8-18 y la fila 1 de R8-21), `tarea-1.8-revision.md` y los Rulings de `progress.md` sobre I-1 y M-4. No se ha hecho nada de la 1.8 bis. No se ha subido nada.

## 1. Los commits

| Hash | Asunto |
|---|---|
| `8a0823a5` | P-1 (R8-1, M-3): la clave de la huella se comprueba en `compute` |
| `af3fe109` | P-2 (R8-2, R8-3, N-1): el SHA-1 de «¿Filtrada?», entero en `Dispatchers.IO` |
| `a0a17215` | El estado y el texto de la autoprueba fallida, y M-6 (R8-5, M-4) |
| `afc6fec6` | `cascadeKey` a los tests y la guarda de `dialect` (R8-10, R8-11, N-2) |
| `e6519751` | Los vectores largos y los dos de BLAKE3 (R8-14, I-1) |
| `efc56080` | El estado de Poly1305 se borra al soltarlo (M-2; no todas sus copias, R-23), y la corrección de `tarea-1.8-informe.md:69` |
| `3270c8a5` | La bóveda v4 fija y su copia (R8-18) |
| `db305f34` | El inventario y el paso de R-C (M-1, M-5) |
| `e6373b35` | Las notas de R8-9, R8-15 y R8-16 |

## 2. Estado de cada Ruling

| Ruling | Estado | Dónde |
|---|---|---|
| R8-1 | Hecho, con los seis cuidados y los cuatro tests | `VaultStore.kt:919-930`; `ActiveGateTest.kt:112`, `:133`, `:164`; `CryptoInventarioTest.laClaveDeLaHuellaSeCompruebaFueraDelHiloPrincipal` |
| R8-2 | Hecho | `PwnedPasswords.kt:33` |
| R8-3 | Hecho: los dos tests de fuente, en `CryptoInventarioTest`; sin guarda en ejecución | |
| R8-4 | Sin cambios: el banco es de la 1.9, y ART, del emulador (FA0-08) | |
| R8-5 | Hecho: `EstadoDelNucleo`, `Nucleo.estado()`, `NUCLEO_AUTOPRUEBA` y la cautela en `NUCLEO_NO_CARGA` | `Nucleo.kt:14-24`, `:57`, `:77`; `NucleoTexts.kt:20`, `:32`; `NucleoAbi.kt:34` |
| R8-6 a R8-8, R8-12, R8-13 | Aprobados sin condición: nada que hacer | |
| R8-9 | Hecho | `kdf.rs:279-282` |
| R8-10 | Hecho: `CascadeKeyForTests.kt`, con el test que la ata al núcleo | `SeedCryptoTest.kt:92` |
| R8-11 | Hecho: sin `@Suppress`, con `check` | `Crypto.kt:267`; `SeedCryptoTest.kt:111` |
| R8-14 | Hecho (§4) | `autoprueba.rs:66-95`, `:343`, `:348`; `aead.rs:474`; `resumen.rs:283-311`; `VectoresLargosTest.kt` |
| R8-15 | Hecho | `fa0-10-abort.md` §1, fila 3 |
| R8-16 | Hecho | `nucleo/Cargo.toml`, comentario de los perfiles |
| R8-17 | Cumplido; el inventario, más estricto con M-1 | |
| R8-18 | Hecho; el riesgo R-22 sigue abierto hasta la etiqueta | `DatosAnterioresPorRustTest.kt:117`; `app/src/test/resources/seguridad/` |

## 3. Estado de cada hallazgo del repaso

| Hallazgo | Estado |
|---|---|
| I-1 | Arreglado (R8-14), con las mutaciones que lo demuestran (§4) |
| M-1 | Arreglado. Los dos inventarios listan líneas enteras y cuántas veces sale cada una, en todas las carpetas. Encuentran las llamadas cualificadas, por referencia y a través de `Nucleo`, y rechazan los alias. `lasSieteFormasDeEsquivarloSeVen` prueba las siete formas del repaso, tres más y una línea que pierde su cerrojo |
| M-2 | A medias: `poly1305` con `zeroize`, sin crates nuevos (§5), borra el estado que se suelta; las copias que `chacha20poly1305` deja en la pila, no (R-23, RR-1 del repaso) |
| M-3 | Es P-1 (R8-1) |
| M-4 | Cerrado con el texto de R8-5, cierto también con falta de memoria. `Nucleo.kt` ya no dice que la autoprueba dé `SIN_MEMORIA` |
| M-5 | Arreglado: el paso de R-C se compara línea a línea con una lista fija; tampoco pueden ocultar un fallo el trabajo (`continue-on-error`, `if`, `defaults`) ni el flujo (`defaults`). Doce alteraciones. `build-apk.yml` no cambia |
| M-6 | Arreglado en la JVM: `siFallaNoSeCreaNiCambiaNingunArchivo` rompe un caso en otro proceso, corre la limpieza de restos de verdad, intenta abrir, importar y crear, y compara cada archivo, byte a byte. En ART queda para FA0-08 |
| N-1 | Es P-2 (R8-2) |
| N-2 | Corregido: `Alg::de` |
| N-3 | Mirado: ninguna pantalla enseña `NUCLEO_INTERNO`; su KDoc lo dice. Se decide en la 1.10 |
| N-4 | Límite apuntado: el camino portable de Argon2 solo corre bajo qemu |
| N-5 | Abierto: no se ha contrastado el vector de AES con el archivo del NIST que cita |

## 4. Los vectores largos

- **Entrada:** 4 099 bytes, `(31·i + 7) mod 251`, con la clave, el *nonce* y la AAD de los cortos. Lo que se fija es el SHA-256 de lo sellado seguido de su última etiqueta.
- **De dónde salen:** los seis, del oráculo (`VectoresLargosTest`), y ese test exige los mismos valores en los fuentes de Rust. Comprobados aparte con libgcrypt 1.10.3 (los seis) y con `cryptography` 50.0.1, que usa OpenSSL (AES y ChaCha20). Los de BLAKE3, de 2 049 y 8 193 bytes, son los del `test_vectors.json` oficial y los da igual el paquete `blake3` de Python.
- **Nadie los acorta:** una aserción de compilación (`autoprueba.rs:69`) y `los_vectores_largos_son_largos`. `entrada_larga` es la única entrada, así que acortarla cambia todos los valores.
- **Las mutaciones:** en una copia fuera del repositorio, un bit cambiado en el sexto bloque de `batch_encrypt` de `aes` 0.9.4 (ARMv8) y de `gen_par_ks_blocks` de `chacha20` 0.10.2 (NEON). `cargo test --release --lib` para aarch64 bajo `qemu-aarch64 -cpu max`:

| Mutación | Tests de antes (`cd423a4a`) | Tests de ahora |
|---|---|---|
| Ninguna | 67 pasan | 69 pasan |
| `aes` | **67 pasan: no se ve** | 3 fallan: `vectores_largos`, `pasa_con_las_primitivas_de_verdad`, `cada_caso_cuenta` |
| `chacha20` | **67 pasan: no se ve** | Los mismos 3 fallan |

Que falle `pasa_con_las_primitivas_de_verdad` significa que la autoprueba de cada arranque también lo vería.

## 5. Poly1305

- `poly1305` 0.9.1 ya estaba en `Cargo.lock` y en las atribuciones. En `Cargo.lock` solo cambian dos líneas de dependencias: `poly1305` en `clavero_nucleo` y `zeroize` en `poly1305`.
- `Poly1305` no declara `ZeroizeOnDrop`, así que el test mira su memoria después de soltarlo: sin la *feature*, 475 bytes distintos de cero; con ella, 0. El test usa `unsafe`, solo en los tests, y pasa con Miri.
- **Corregido en la ronda 2 (RR-1, 22-12-2026):** ese test solo mira el objeto que se suelta. `chacha20poly1305` pasa el estado por valor y deja copias en la pila que ningún `Drop` borra (la medida, en `tarea-1.8-revision.md`, RR-1): la clave de un solo uso no se borra del todo. Queda como límite con nombre, R-23. El test se llama ahora `poly1305_borra_el_estado_que_suelta`.
- El repaso midió 142 de 576 bytes. No se ha buscado la causa de la diferencia (aquí se mide tras 100 bytes de datos); con la *feature*, las dos medidas dan 0.

## 6. Resultados

Sobre `e6373b35`, en este orden y sin nada más del proyecto a la vez:

| Orden | Resultado |
|---|---|
| La orden completa de la app de `CLAUDE.md` | Bien; **3 043 tests, 0 fallos** (3 031 en la 1.8) |
| `./gradlew -p jvm-check test`, después | Bien; **2 909 tests, 0 fallos** (2 897 en la 1.8) |
| `cargo fmt --check` y `cargo clippy --all-targets --all-features -- -D warnings -W clippy::pedantic` | Bien |
| `cargo test --locked` | 70 + 7 (67 + 7 en la 1.8) |
| Con `--features canario` y con `--features prueba-abort` | 70 + 7 + 1 y 72 + 7 |
| `--release` y `--release` con los *backends* por software | 70 + 7 en cada uno |
| `--release` en aarch64 y en armv7, bajo qemu | 70 + 7 en cada uno |
| Miri, solo sobre `poly1305_borra_su_clave_al_soltarse` | Bien |
| `cargo deny --locked check` | `advisories ok, bans ok, licenses ok, sources ok` |
| `scripts/check-cabeceras.sh` | Bien (554 archivos con cabecera) |

No se han vuelto a correr aquí `cargo audit` ni los dos pasos de Miri de la CI (`asignador` y `secreto`), cuyo código no cambia.

**Un fallo visto durante la ronda, ajeno a ella:** `RedTeam20Recheck2Test.resistsALongTagOrTitleCostsTheListLinearly`, que mide tiempos, falló una vez (×4,26) mientras se compilaban las mutaciones en paralelo. Repetido solo, pasó dos veces.

## 7. Desvíos

1. **`borrarRestos` sale de `SeguridadApp` a `Arranque.kt`**, con `DECRYPT_TMP_PREFIX`. No estaba en el encargo: es lo que permite que el test de M-6 corra la limpieza de verdad, porque `Application` no se puede crear en la JVM. El código es el mismo, y el test de fuente fija que sin el núcleo solo corren esas líneas y el `return`.
2. **`cascadeKey` sale de `main`** (R8-10): desvío del plan ya apuntado en el registro.
3. **El test de la guarda de `dialect` usa `sun.misc.Unsafe`**, solo en los tests, para hacer un dialecto que no existe: `Dialect` tiene un solo valor. Así se ve la guarda actuar y no solo su texto.
4. **El test de un bloqueo durante `authenticated` ya pasaba antes del arreglo:** describe algo que no debía cambiar. Los otros tres se vieron en rojo.
5. **M-1 va más allá de lo propuesto:** también se listan las líneas de `crypto/`, de `vault/Vault.kt` y de «Repartir un secreto», y qué archivos usan un motor de Bouncy Castle.
6. **Orden de P-1:** sus tests se vieron en rojo, pero el verde se confirmó después del commit, no antes (faltaba una variable de entorno en la orden).

## 8. Lo que queda abierto

- **FA0-08**, en el emulador: la carga, la autoprueba y la pantalla de fallo en ART con R8. Aquí no se ha probado nada en un móvil ni en un emulador.
- **N-3** (1.10), **N-5** y **R-22** (puerta de la etiqueta).
- **R8-4:** el banco de la autoprueba, ahora con 21 casos, en la 1.9.
- **Para la 1.8 bis:** el inventario lista líneas enteras. Si cambian las de `encryptText` o `encryptStream` en `SecurityToolsScreen.kt`, hay que cambiarlas también ahí.
- **Los dos textos nuevos**, provisionales hasta el Abogado.
- La CI no ha corrido sobre estos commits.

## Revisión experto-seguridad-cripto

- **Formatos:** no cambia ninguno. La v4 escrita por el código de la 2.1.2 se abre por Rust, y el oráculo lee lo que Rust vuelve a sellar (`DatosAnterioresPorRustTest.kt:117`).
- **CRY-A03:** el estado de Poly1305, con la clave (r, s) de cada mensaje, se borra al soltarlo (`nucleo/Cargo.toml`, `aead.rs`); las copias que la biblioteca deja en la pila, no (R-23; corregido en la ronda 2). La clave de la huella se borra en cada salida nueva (`VaultStore.kt:919-930`).
- **CRY-A02:** la falta de memoria o un cambio de bóveda durante la comprobación nunca desactivan la huella (`ActiveGateTest.kt:112`, `:164`).
- **Fallo cerrado:** un dialecto desconocido no llega al núcleo (`Crypto.kt:267`), y con la autoprueba fallida no se crea ni cambia ningún archivo (`AutopruebaTest.kt:88`).
- **AD-07 y AD-16:** los inventarios se han probado contra las formas de esquivarlos (`CryptoInventarioTest.kt:288`). Siguen leyendo texto: una llamada por reflexión no se vería.
- **Datos:** los recursos nuevos son inventados; la contraseña está en su README.

## Revisión Ingeniero Móvil Senior

- **Hilos:** las dos llamadas nativas del hilo principal ya no lo están (`VaultStore.kt:919`, `PwnedPasswords.kt:33`). Queda la espera del arranque, aprobada en R8-4.
- **Concurrencia:** el salto va dentro del mutex y de `NonCancellable`, como los de al lado; `active()` se mira otra vez al volver.
- **Arranque:** `Nucleo.estado()` guarda un solo intento por proceso, y la pantalla lee ese resultado sin cargar nada (`Nucleo.kt:57`, `NucleoAbi.kt:34`).
- **Manifiesto, permisos y dependencias de la app:** sin cambios.

## Revisión Doctor Rust PhD

- **`unsafe`:** ninguno nuevo en producción. Dos bloques en un test (`aead.rs:722`, `:727`), con su `SAFETY`, y Miri pasa.
- **Reservas:** `entrada_larga` usa `reservar`; nada de lo nuevo hace *panic*, y `LARGO` se comprueba al compilar (`autoprueba.rs:69`).
- **Dependencias:** ningún crate nuevo; `cargo deny` pasa.
- **Aviso conocido:** `cargo` avisa de que `subtle` no se usa; ya lo hacía antes de la ronda y no se ha tocado.

## Textos para el Abogado Digital (revisión final)

1. **`NUCLEO_AUTOPRUEBA`**, nuevo y provisional: «Clavero comprueba su cifrado cada vez que arranca, y en este móvil la comprobación ha fallado. Por eso no se abre: no ha tocado tu bóveda, tus copias ni tus ajustes. No desinstales Clavero: al desinstalarlo se borra la bóveda de este móvil. Cierra la app del todo y ábrela otra vez; si sigue igual, instala encima una versión más nueva cuando la haya.» Hecho que lo apoya: solo se borran los temporales de `cacheDir` de un proceso anterior, que no son la bóveda, las copias ni los ajustes.
2. **`NUCLEO_NO_CARGA`**, cambiado: «Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla encima, sin desinstalarla antes: al desinstalarla se borra la bóveda de este móvil.»
3. **`README.txt` de los recursos de prueba:** la bóveda v4 dice «escrita por el código de la v2.1.2 en la JVM», nunca «de un móvil». No se publica en la app.
4. **Atribuciones:** sin cambios; `poly1305` ya figuraba en `NOTICE` y en Licencias.
