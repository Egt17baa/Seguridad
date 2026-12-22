# Clavero 3.0, parte 1: revisión de la 1.8 bis y de la ronda corta de la 1.8

- **Fecha:** 22-12-2026. **Alcance:** `dffaf8f8..6b006a2a` (`da4e0f7c`, la 1.8 bis; `743f7701` a `b5ce6b77`, la ronda).
- Los dos informes se han tratado como afirmaciones por comprobar. Las pruebas se hicieron en un *worktree* aparte, ya borrado. No se ha tocado código.

## Veredicto

**Aprobadas las dos.** 0 Críticos, 0 Importantes, 1 Menor, 3 Info. Ningún hallazgo bloquea el cierre de la 1.6. No hace falta volver al director (R8-22), si la CI #163 sale en verde: al cerrar esta revisión seguía en curso.

## Hallazgos

| Id | Severidad | Resumen |
|---|---|---|
| RB-1 | Menor | El inventario no ve una derivación lanzada a través de un valor función que la app ya tiene, y su KDoc no lo dice |
| RB-2 | Info | `Aead` sigue diciendo «ciphers offered», y ahora es falso |
| RB-3 | Info | En el selector, el botón de opción es un control aparte sin nombre para TalkBack (anterior a esta tarea) |
| RB-4 | Info | En la pantalla sin núcleo, con tema claro, los iconos de la barra de estado pueden no verse (anterior a esta tarea) |

### RB-1 (Menor). Los valores función que derivan no están en el inventario

- **Dónde:** `app/src/test/java/app/seguridad/nucleo/CryptoInventarioTest.kt`, `inicioDeDerivacion`, `DERIVAN` y el KDoc de la clase.
- **Demostración:** cada línea, añadida a una copia de los fuentes, da **cero** problemas:
  - `kekDerive(m, s, p)` en `vault/VaultStore.kt` (el valor de `:255`);
  - `vaultKekDerive(m, s, p)` en `AppContainer.kt` (el de `:158`);
  - `unlock(v, m)` en `vault/BackupCheck.kt` (el parámetro que por defecto es `VaultCrypto.unlock`);
  - `read()` en `ui/screens/ImportScreen.kt`.
- **Escenario:** alguien llama a `kekDerive` fuera de `derive { }` en `VaultStore`: un Argon2id sin `KdfLock`, dos a la vez, y ningún test en rojo. Hoy no ocurre: `kekDerive` solo se pasa a `afterMasterUnlockWithData`, dentro de `derive` (`VaultStore.kt:773`, `:1969`).
- **Arreglo:** añadir `kekDerive` y `vaultKekDerive` a los nombres que se buscan, y `unlock(` y `read(` solo en sus dos archivos. Como mínimo, decir en el KDoc que un valor función no se ve; hoy solo nombra la reflexión y la derivación escrita a mano. Cabe en la 1.10.
- Otras seis sondas sí se ven: `with(Nucleo) { argon2id(…) }`, `VaultCrypto?.unlock`, `(VaultCrypto).unlock`, `import …VaultCrypto.*`, una llamada dentro de una plantilla de cadena y `N.scrypt(…)` a través de un alias de `Nucleo`.

### RB-2 a RB-4 (Info)

- **RB-2:** `crypto/Crypto.kt:25`. El director ya lo mandó a la 1.10 (R8-19). Se apunta para que no se pierda: la ronda tocó las líneas de al lado.
- **RB-3:** `SecurityToolsScreen.kt:137-141`. La fila tiene `clickable` y dentro el `RadioButton` tiene su propio `onClick`. TalkBack se para dos veces, y en el botón dice si está elegido pero no de qué cifrado. El aviso de la Cascada sí se lee, con la fila. Arreglo: `Modifier.selectable(selected, role = Role.RadioButton)` en la fila y `onClick = null` en el botón.
- **RB-4:** `MainActivity.kt:57-60` vuelve antes de `enableEdgeToEdge`, y el tema de la ventana es oscuro (`Theme.Material.NoActionBar`), con iconos claros. Desde Android 15 la app se dibuja bajo las barras, así que sobre el fondo claro de esa pantalla los iconos claros casi no se ven. Deducido del código. El texto del aviso no se ve afectado. Mirarlo con FA0-08.

## Lo comprobado

### 1.8 bis (R8-19, R8-20)

- **La lista es la pedida**, en su orden (`CipherSessions.kt:49`): AES-256, ChaCha20, Camellia-256 y Cascada. El selector recorre solo esa lista (`SecurityToolsScreen.kt:136`).
- **Ningún estado en memoria cifra con uno retirado.** Las dos únicas llamadas de la app que cifran texto o archivos reciben `algNow`, y las dos definiciones pasan por `offeredOrAes` (`:288`, `:656`). El selector marca lo mismo que se usa (`:134`). El valor inicial es AES en las dos (`CipherSessions.kt:73`, `SecurityToolsScreen.kt:615`) y nada más que el selector lo cambia: ni una preferencia, ni el estado guardado, ni la detección.
- **Twofish y Serpent se siguen leyendo.** `decryptText`, `decryptStream` e `inspectText` toman el cifrado de la cabecera por `Aead.of` (`Crypto.kt:36`, `:372`), que conserva los seis. `OfferedCiphersTest` abre lo que escribió el oráculo en los ocho casos: dos cifrados, texto y archivo, contraseña y clave; el archivo, de más de un registro.
- **El aviso** sale solo bajo la Cascada; la frase de los archivos, solo en «Cifrar archivo».
- **Lo excluido no se tocó** en `da4e0f7c`. El cambio de `Crypto.kt` es de la ronda, y solo de dos descripciones.

### RR-1 a RR-5

| Id | Estado |
|---|---|
| RR-1 | **Resuelto.** Ningún sitio de los señalados afirma ya que la clave se borre del todo; R-23, en `Cargo.toml`, el KDoc, los dos informes y el registro |
| RR-2 | **Resuelto** en las formas del repaso; queda RB-1 |
| RR-3 | **Resuelto.** `cargo deny check bans` pasa con `deny-multiple-versions`; el test lee el `Cargo.lock` que se compila y tiene su control |
| RR-4 | **Resuelto** (detalle abajo) |
| RR-5 | **Resuelto** |

**RR-4, el cambio de comportamiento** (`VaultStore.kt:897-975`):

- **La huella nunca se apaga por error.** `StaleBiometricKey` sigue siendo la única excepción que la desactiva, y solo sale si la clave no autentica y la bóveda sigue activa (`:928-932`). Un fallo interno del núcleo llega como `NucleoException`, no como `CryptoFailure` (`Nucleo.kt:174`), así que `authenticated` no lo confunde con una clave caducada.
- **La clave se borra en todas las salidas**, antes de mirar `active()`. Lo que no capturan estos bloques lo borra `unlockWithKey` (`:883-888`).
- **Ningún error que debiera verse queda callado.** El silencio exige que `activeId` ya sea otra bóveda (`AppContainer.kt:477`), y entonces no hay nada escrito ni abierto. Si la bóveda se vuelve a mostrar, el fallo sale en el siguiente intento. Sin cambio de bóveda, los tres textos son los de antes.
- **Los tests detectan el fallo.** El informe decía que solo se vio en rojo el primer caso. Quitando la comprobación de la lectura sin memoria, y después la de las entradas que no se decodifican, `aSwitchTogetherWithAFailureSaysNothing` falla en cada una con su mensaje.

### Los textos

- `NUCLEO_ABI`, `NUCLEO_NO_CARGA`, `NUCLEO_AUTOPRUEBA` y las dos descripciones, comparados con un *script* contra `abogado-1.8-textos.md`: **literales**.
- **Son ciertos en el código:** `allowBackup="false"`; hasta diez bóvedas en el almacenamiento privado; sin núcleo no se crea el contenedor y solo se borran restos de `cacheDir` (`SeguridadApp.kt:58-64`); cada clave de la Cascada sale de la del usuario.
- El selector quita lo que va antes de «: » (`SecurityToolsScreen.kt:144`), así que las dos descripciones nuevas se leen enteras y bien.
- «Más lenta que las demás opciones.» sigue a la espera de la medida de la 1.9 frente a ChaCha20 y Camellia-256.

### El desplazamiento de la pantalla sin núcleo

- Correcto por su código (`NucleoAbi.kt:38-41`): el margen de las barras va fuera, el desplazamiento dentro y los 24 dp dentro de él. El texto queda centrado si cabe y se desplaza si no, sin nada que lo corte.
- **Giro:** `configChanges` no rehace la actividad y `rememberScrollState` guarda la posición. **Letra grande:** el estilo usa `sp` y no hay alturas fijas. **TalkBack:** un solo texto, que se lee entero, con la acción de desplazar.

## Qué se ha ejecutado

- `CryptoInventarioTest` (con las diez sondas), `ActiveGateTest`, `OfferedCiphersTest`, `PlatformSourcesTest`, `NucleoFuenteTest` y `CryptoTest`: 177 tests, con el único fallo provocado por la primera mutación de RR-4.
- `ActiveGateTest` con la segunda mutación: 6 tests, 1 fallo, el buscado.
- `cargo deny --locked check bans`: `bans ok`.

**No comprobado:** la CI #163 (en curso); las suites enteras y los tests de `cargo` de esta punta, que doy por el informe; `aSwitchTogetherWithAFailureSaysNothing` entero sin mutar (aquí se vieron en verde sus dos primeros casos); que `deny.toml` rechace de verdad un `poly1305` duplicado; ningún dibujo de pantalla, móvil, emulador ni TalkBack; la velocidad de la Cascada; Miri, arm64 y armv7.

## Revisión experto-seguridad-cripto

- Formatos, `id`, etiquetas, nonces y AAD: sin cambios. El valor de reserva es AES-256-GCM, autenticado (`CipherSessions.kt:52`).
- CRY-A02 se conserva (`VaultStore.kt:928-932`) y CRY-A03, para la clave de la huella, también (`:922`, `:955`, `:959`). Para Poly1305, el límite R-23, bien descrito (`aead.rs:731-738`).
- AD-07: ninguna derivación nueva; la guarda del test, con RB-1.
- Ningún secreto, registro ni dato personal nuevo; los de los tests son inventados.

## Revisión Ingeniero Móvil Senior

- El algoritmo se toma antes de lanzar la corrutina (`SecurityToolsScreen.kt:288`, `:656`): cambiar el selector a mitad no afecta a lo que ya corre.
- La ronda no añade saltos de hilo ni cambia el cerrojo en `unlockWithKeyLocked`.
- Sin cambios de manifiesto, permisos, componentes ni dependencias. Accesibilidad: RB-3 y RB-4.

## Revisión Doctor Rust PhD

- En `nucleo/` solo cambian comentarios, tests y `deny.toml`. Sin `unsafe` nuevo ni cambios en `Cargo.lock`; la `.so` no cambia por estos commits.
- `include_str!("../../Cargo.lock")` (`aead.rs:760`) solo se compila en los tests y falla al compilar si el archivo falta.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Los de esta ronda son los suyos, literales. Siguen abiertos O-4, R-1, R-2 y R-5 de su dictamen; R-3 (la excepción de R-14) ya está en el registro (`progress.md:201`).
