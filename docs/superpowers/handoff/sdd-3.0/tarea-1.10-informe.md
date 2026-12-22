# Tarea 1.10, primer paso del cierre de la parte 1: los pendientes

22-12-2026, desde `9c08d9dd` (rama `ccr-ad702c64-hbv0n0`). Encargo: `director-1.6-cierre.md` §6.2, punto 1, más las correcciones de R14-10 y R14-11. Faltan los pasos 2 a 6 del cierre: las revisiones, OSV y `cargo audit`, el Abogado, el repaso de documentos, la CI y la línea de cierre.

**Resumen:** hechos los cinco puntos, salvo N-3, que se queda como está y necesita una decisión. No cambia ningún formato ni ningún byte cifrado. Cambian el selector de cifrado (una sola parada de TalkBack) y los iconos de las barras en la pantalla sin núcleo.

## 1. Estado de cada pendiente

| Pendiente | Estado | Dónde |
|---|---|---|
| RB-1, los valores función que derivan | Hecho | `CryptoInventarioTest.kt:370`, `:492`, `:544` y su KDoc |
| RB-2, el KDoc de `Aead` | Hecho | `crypto/Crypto.kt:25-28` |
| RB-3, el selector para TalkBack | Hecho | `SecurityToolsScreen.kt:137-149`, `PlatformSourcesTest` |
| RB-4, las barras de la pantalla sin núcleo | Hecho; sin mirar en un emulador | `MainActivity.kt:58-60`, `NucleoFuenteTest` |
| Info-1, que `abort` no compila | Hecho: paso nuevo en `nucleo` y test renombrado a `laGuardaDeAbortEstaEnLaRaiz` | `build-apk.yml:466`, `WorkflowHardeningTest.kt:302` |
| Info-4, «sin borrar» en `lib.rs:10-11` | Ya estaba, desde la propia 1.7 ter (`08e1c063`). Sin cambio | `nucleo/src/lib.rs:11` |
| N-3, `NUCLEO_INTERNO` sin usar | **Abierto** (§3) | `NucleoTexts.kt:17-21` |
| AD-06, Miri de `prim::kdf` | Hecho | `build-apk.yml:527` |
| AD-08, `subtle` sin usar | Hecho | §2 |
| Avisos `unused_dependencies` | 0, en linux y en las tres ABI de Android | |
| R-16, CSI-12, R-22, R-23, R-24 | Hecho | diseño, §13 |
| R14-10, los seis sitios del parche | Hecho, como nota en la parada 3 | `director-1.9-cascada.md` |
| R14-11, «dos intermedios» | Corregido en el plan. En el diseño no estaba escrito: se han puesto las cifras en R-11 | plan de la parte 1, 1.9, paso 1 bis |
| Un solo PR | Hecho | `CLAUDE.md`, plan general, plan de la parte 1 (1.10) y diseño (D-4, §9, R-3, §14) |

**RB-1.** El inventario busca ahora `kekDerive` y `vaultKekDerive` en toda la app, también pasados como valor, y `unlock(` y `read(` (o `.invoke`) solo en `BackupCheck.kt` y en `ImportScreen.kt`. Los tres sitios que pasan `kekDerive` quedan listados. Un valor función con otro nombre sigue sin verse, y el KDoc lo dice.

**RB-3.** La fila entera es el control, con su nombre y su estado, y mide al menos 48 dp. El botón ya no lleva su margen propio, así que el texto queda a 8 dp de él, como en Ajustes.

**R-16.** El texto literal dice «Medido en un emulador». Debajo se aclara que, por ahora, es el emulador local, que la puerta FA0-10 sigue abierta y que el resultado de la CI va a `fa0-10-abort.md` §5 y a `progress.md`. Si la CI falla, R6-3: se quita la guarda y vuelve el texto anterior, que está copiado ahí.

## 2. AD-08: `subtle` fuera

- Nada del núcleo lo usaba y ningún otro crate depende de él (`cargo tree -i subtle`). Las etiquetas de los AEAD las comparan sus propios crates.
- Sale de `Cargo.toml`, `Cargo.lock`, `NOTICE`, `notice.txt` (iguales byte a byte), Licencias, su texto `bsd-3-clause-subtle.txt`, `avisos-revisados.txt` y el README.
- La `.so` pasa de 53 a 52 crates. Era el único con BSD-3-Clause. La regla de licencias de `deny.toml` no cambia, porque las partes siguientes traen crates con esa licencia. `cargo deny` avisa de que hoy no encuentra ninguno; no es un error.
- `CrateLicensesTest` exigía `subtle` y ahora exige que no esté. Es el único valor esperado que cambia, y lo pide el encargo.

## 3. Desvíos y lo abierto

1. **N-3, para el director.** Conectar `NUCLEO_INTERNO` cambia lo que ven las pantallas, y quitarla borra un texto que aprobó el Abogado (O-7) y que fija un test. El encargo manda parar en esos casos. Propuesta: que se quede y lo decida la parte 3, cuyas pantallas llamarán al núcleo. Solo ha cambiado su KDoc, que ya lo dice así.
2. **El mismo patrón de RB-3** en otras pantallas: cerrado en los remates (§5).
3. **`README.md:554-564`**, con «puerta del PR de la parte 1»: cerrado en los remates (§5).
4. **RB-4 está comprobado por el código, no en pantalla.** Ver la pantalla sin núcleo con tema claro cabe en FA0-08 o en la parte P.
5. **FA0-10** sigue abierta hasta la CI.
6. **`cargo audit` no está instalado en este contenedor.** Los avisos los ha mirado `cargo deny`; `cargo audit` corre en la CI y en el paso 3 del cierre.

## 4. Comprobaciones

**Rojo primero.** Con los tests nuevos y el código sin tocar, cinco fallos, cada uno por lo suyo:

- `losValoresFuncionQueDerivanSeVen`: ninguna de las ocho sondas se veía;
- `lasBarrasDeLaPantallaSinNucleoSiguenElTemaDelSistema`;
- el selector, en `PlatformSourcesTest`;
- los dos pasos de la CI, en `WorkflowHardeningTest`;
- `laListaUneLasTresAbiYLasLicenciasElegidas`, por `subtle`.

**En verde, con todo aplicado:**

| Comprobación | Resultado |
|---|---|
| App, la orden completa de `CLAUDE.md` | 3 061 tests, 0 fallos |
| `jvm-check`, después | 2 927 tests, 0 fallos |
| Núcleo: `fmt` y `clippy` pedante | Sin avisos |
| Núcleo: `cargo test --locked` | 87, 0 fallos |
| Núcleo con `prueba-abort` | 90, 0 fallos |
| `cargo deny --locked check` | OK (avisos, bans, licencias y fuentes) |
| Miri, `prim::kdf` | 8 bien y 8 omitidos: siete por lentos y uno porque Miri no devuelve un nulo sin memoria |
| `CARGO_PROFILE_DEV_PANIC=abort cargo check` | Falla, con el mensaje de la guarda |
| `comprobar-twofish.sh --tests`, `check-cabeceras.sh`, `barrido-cabeceras.sh` | OK |

No se han repetido el núcleo en *release*, los *backends* por software ni qemu: `nucleo/src` no cambia. Los da la CI. Los pasos nuevos de la CI se han ejecutado a mano, no en GitHub.

## 5. Remates (22-12-2026, desde `62814cdd`)

- **RB-3, en toda la app.** Cinco filas tenían el mismo defecto (la fila se pulsa y el control de dentro también): elegir contacto (`PkActionsScreen.kt`), borrar carpeta (`VaultOrganize.kt`) y tres casillas que ha encontrado la búsqueda: «Entiendo que si olvido…» al crear la bóveda (`VaultScreen.kt`) y al añadir otra (`VaultPickerScreen.kt`), y la de subcarpetas de la lista (`VaultList.kt`). Ahora la fila es el único control, con su papel y su estado, y mide al menos 48 dp. Ningún texto cambia; el texto queda a 8 dp del control.
- **El test** (`PlatformSourcesTest`, «a row that chooses or marks is one control for TalkBack») recorre `ui/`. En rojo dio esas cinco y ninguna más.
- **Un valor esperado que cambia:** `VaultOrganizeSourceTest.deleteFolderClearsTheRefusalAndWaits` contaba dos sitios que eligen y borran el error, la fila y su botón. Ahora hay uno, la fila, y el test exige además que nada más elija. Lo que protege (Audit D-4) sigue igual.
- **Otro defecto distinto, sin tocar:** ocho interruptores y casillas llevan su texto al lado y no lo dicen a TalkBack, porque su fila no se pulsa: cuatro en `EntryFields.kt` (`:307`, `:353`, `:388`, `:417`), «Favorito» en `VaultEntryScreen.kt:861`, `CodesScreen.kt:376`, «Firmar con mi identidad» en `PkActionsScreen.kt` y `Option` en `SecurityToolsScreen.kt:1012`, que se usa en varios sitios. Arreglarlo hace pulsable la fila entera.
- **README, «Pruebas de la 3.0, parte 1»** (R6-9 a R6-12): Gboard y copiar y cortar son puerta del PR de la 3.0, sobre los campos nuevos de la parte 4; abrir la bóveda de siempre con el APK firmado es puerta de la etiqueta y va después de ese PR. La introducción dice que ninguna bloquea la parte 1.
- **Comprobado:** 840 tests de `ui`, `tools`, `PlatformSourcesTest`, `NucleoFuenteTest` y `PublishedFilesNameNoModelTest`, 0 fallos, y `lintDebug`. La suite entera la da la CI. Sin mirar en pantalla ni con TalkBack.

## Revisión experto-seguridad-cripto

- Ninguna primitiva, clave ni formato cambia. `Aead` conserva sus seis identificadores (`Crypto.kt:29-36`); solo cambia su KDoc.
- El inventario de derivaciones cubre ahora el hueco de RB-1: un `kekDerive` fuera de `derive { }` pone el test en rojo (`CryptoInventarioTest.kt:492`).
- Quitar `subtle` no quita ninguna comparación en tiempo constante: no había ninguna escrita con él.
- Los riesgos nuevos del diseño no afirman nada medido en la CI ni en un móvil. R-24 dice que su segunda frase no vale hasta la 0 bis y la 4.

## Revisión Ingeniero Móvil Senior

- **Selector:** `selectableGroup` en la columna, `selectable` con `Role.RadioButton` en la fila y `onClick = null` en el botón (`SecurityToolsScreen.kt:137-149`), el patrón de `SettingsScreen.kt`.
- **Barras:** `enableEdgeToEdge` con `SystemBarStyle.auto` antes de `setContent` (`MainActivity.kt:58-61`). El manifiesto no declara `uiMode` en `configChanges`, así que un cambio de tema rehace la actividad y el estilo se vuelve a calcular. La pantalla ya usaba `safeDrawingPadding`.
- El contenedor sigue sin crearse sin el núcleo.

## Revisión Doctor Rust PhD

- `nucleo/src` no cambia. `Cargo.lock` solo pierde `subtle`, sin mover ninguna versión.
- **La guarda de `abort`** se prueba compilando, y por su motivo: el paso falla si compila y también si falla por otra cosa (`build-apk.yml:466`).
- **Miri** cubre `sondear`, el `unsafe` de `prim/kdf.rs`. El test que pide más memoria de la que hay se omite. Los `unsafe` de los tests de `prim/aead.rs` (`:722`, `:727`), los de `cierre.rs` y los del puente siguen fuera: los dos últimos son de libc y de JNI. Lo de `aead.rs` queda para la revisión de `unsafe-ffi` del paso 2.

## Textos para el Abogado Digital (revisión final)

- `NOTICE` y `notice.txt` sin `subtle`: «… twofish-tablas (see below), and blake3, with what they use; …», y la frase de los avisos MIT, que ya no nombra ningún aviso BSD-3-Clause.
- Licencias: desaparece la entrada «subtle (comparaciones en tiempo constante, crate de Rust del núcleo)» con su texto.
- README, licencias del núcleo: sin las dos menciones a `subtle`.
- `NUCLEO_INTERNO` sigue sin enseñarse (N-3).
- R-16, CSI-12, R-22 y R-24 son internos. Si alguno pasa al README o a las notas, no puede decir «probado» más allá del emulador.
