# El director: la tarea 1.7, el paso a GPL-3.0-only, EgtKorin, F-Droid, el estilo y el orden de lo que queda

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, leída en `eec74d9` (`b57b6a0` más la línea del registro con la decisión del dueño sobre el aviso de «copia hecha»). Trabajo en solo lectura: este archivo es el único que se crea. EgtKorin se ha leído en `/home/user/egt17baa/egtkorin-rama` (`b26a714`) y no se toca.

Formato de las decisiones: «Ruling: qué — por qué — coste si es un error». Los Rulings de este documento se llaman RP-1 a RP-27 para no chocar con R-A a R-F de la auditoría ni con R-1.7-a a R-1.7-f del implementador.

## 0. Resumen

| Punto | Decisión | Dónde |
|---|---|---|
| I-1 (Importante) | Se arregla en la raíz: `export()` usa las referencias de la puerta mientras espera (`coreCopies.refs ?: las del estado`). No se rechaza. Con su test por el oráculo y otro del camino de importar | Ronda de la 1.7, antes de la 1.8 |
| R-1.7-a, b, d, e, f | Aprobados (b con el test de m-2; f con m-4) | — |
| R-1.7-c | Sustituido por decisión del dueño: hay aviso de «copia hecha» (RP-9), con el patrón de la 2.0 | Ronda de la 1.7 |
| Inquietudes 1 a 5 | 1 aprobada; 2: la política en la parte 7 y el README en el repaso de la 1.10; 3: como R-1.7-c; 4: sin cambios; 5: diferencia aceptada con nombre | — |
| m-1 a m-5 | Todos se arreglan en la ronda; los dos textos de m-5, con la redacción de la revisión. Un menor nuevo, m-6 | Ronda de la 1.7 |
| GPL-3.0-only | Tarea nueva **1.7 bis**, en dos commits (el cambio y las cabeceras), después de la ronda de la 1.7 y antes de la 1.8. La etiqueta `apache-2.0-final`, en el padre del primero, subida antes que él | Parte 1 |
| EgtKorin | Se alinea lo que no rompe una regla de Clavero: ahora lo del núcleo (tarea **1.7 ter**), en el cierre de la 1.6 el emulador y `zipalign`, y lo de la publicación en una parte nueva, **P**. El BOM, `compileSdk` 37.2 y `targetSdk` 37 esperan a la parte 4 | Partes 1, 4 bis y P |
| F-Droid | Parte nueva **P (publicación: GitHub y F-Droid)**, con su plan y el Abogado al principio. Se fusiona antes de la parte 7 | Después de la parte 1 |
| Estilo | El diseño empieza ya, en paralelo y sin tocar código; se construye en una parte nueva, **E**, después de la parte 4 y de la subida de Compose | Entre la 4 bis y la 5 |
| Bloqueantes | Ningún Crítico. I-1 bloquea la 1.8. La etiqueta en `origin` bloquea el *push* del cambio de licencia | — |

## 1. Lo que he leído y lo que he comprobado

**Leído:** `tarea-1.7-informe.md`, `tarea-1.7-revision.md`, `abogado-3.0-gplv3.md` (entero), `compatibilidad-egtkorin.md` (entero), mi `auditoria-director-3.0-hasta-1.5.md` (§7 y §9), el final de `progress.md` (líneas 142 a 158), el plan de la parte 1 (tareas 1.6 y 1.8 a 1.10) y el índice de partes del plan de la 3.0. Del código: `vault/VaultStore.kt`, `vault/PendingCoreCopy.kt`, `vault/PendingUpgrade.kt`, `vault/AutoBackup.kt`, `settings/Opening.kt`, `ui/AppNavHost.kt`, `ui/screens/VaultUpgrade.kt`, `ui/screens/ImportScreen.kt`, `ui/screens/LicensesScreen.kt`, `ui/screens/SettingsScreen.kt`, `NOTICE`, `nucleo/Cargo.toml`, `nucleo/deny.toml`, `scripts/nucleo/licencias-crates.sh`, `app/build.gradle.kts` y `.github/workflows/build-apk.yml`. De EgtKorin: `LICENSE`, `LICENSES/`, `core/deny.toml`, `scripts/check_spdx_headers.py` y `core/crates/korin-jni/src/lib.rs:85-100`.

**Comprobado en este contenedor, sin tocar el repositorio** (todo sobre copias en la carpeta temporal de la sesión, ya borradas; `git status` limpio al acabar):

| Comprobación | Resultado |
|---|---|
| `cargo deny --locked check` del árbol tal cual (cargo-deny 0.22.3, la versión de la CI, `build-apk.yml:332`) | `advisories ok, bans ok, licenses ok, sources ok` |
| Lo mismo con `unmaintained = "all"` y `unsound = "all"` añadidos en una copia de `deny.toml` | `advisories ok`, con los *targets* Android y también con todo el grafo y las dependencias de desarrollo |
| Copia de `nucleo/` con `license = "GPL-3.0-only"` y **sin** excepción | `licenses FAILED` («license is not explicitly allowed»): sin la excepción, la CI se pone en rojo |
| La misma copia con `exceptions = [{ crate = "clavero_nucleo", allow = ["GPL-3.0-only"] }]` | `advisories ok, bans ok, licenses ok, sources ok`: la sintaxis de O-9 vale con la versión fijada |
| La misma copia con `rust-version = "1.100"` | `cargo check --locked` pasa; `Cargo.lock` no cambia |
| La misma copia con `#[cfg(panic = "abort")] compile_error!(…)` en `src/lib.rs` | Compila normal; con `CARGO_PROFILE_DEV_PANIC=abort` da el error del `compile_error!` |
| `LICENSE` de EgtKorin frente a `/usr/share/common-licenses/GPL-3` del sistema | Idénticos byte a byte: 35 149 bytes, SHA-256 `3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986` |
| `LICENSES/Apache-2.0.txt` de EgtKorin frente a `/usr/share/common-licenses/Apache-2.0` | Idénticos: SHA-256 `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`. El `LICENSE` de hoy de Clavero y su *asset* `apache-2.0.txt` son el mismo texto con otra sangría y otro final de línea |

**No comprobado aquí:** la suite de la app, `jvm-check` y la CI sobre `60576e6` (los da el informe del implementador: 2 960 y 2 831 tests sin fallos; no los he repetido). Lo que digo de F-Droid sale de lo que sé de su proceso, sin consultar su documentación en esta sesión: cada punto dudoso lleva «por comprobar» y se cierra al escribir el plan de la parte P.

---

## A. La tarea 1.7

### A.1 I-1: la exportación durante la espera

**El fallo, confirmado leyendo el código.** Mientras la puerta espera, `vault` es el archivo de antes de purgar la papelera y el estado ya está purgado. `export()` toma el archivo de `vault` (`VaultStore.kt:1784-1805`, `json = VaultCrypto.encodeFile(v)`) y las referencias de los adjuntos del estado (`_state.value … entries.flatMap { it.attachments }`). El archivo nombra adjuntos de la papelera que la lista de referencias ya no trae, y la copia sale sin ellos: no se puede restaurar. Entra por tres sitios: «Exportar una copia» de Ajustes (`ui/screens/VaultBackup.kt:98`), la copia de antes de importar con el selector (`ui/screens/ImportScreen.kt:384`) y la de antes de importar en la carpeta de la copia automática (`vault/AutoBackup.kt:805`). `importSnapshot()` no pasa por la puerta (`VaultStore.kt:1207`), así que el plan de importar se puede hacer durante la espera; lo que se rechaza después es el guardado (`VaultStore.kt:1079-1081`).

**RP-1.** Ruling: se arregla en la raíz. En `export()`, bajo el mutex, `refs = coreCopies.refs ?: (las del estado) ?: return false`. No se rechaza la exportación — bajo el mutex, `coreCopies.refs` no es nulo exactamente mientras `vault` es el archivo de disco de antes de purgar (`completeCoreLocked` suelta las referencias y pone `vault = held` bajo ese mismo mutex, `VaultStore.kt:1757-1781`), y los archivos de esos adjuntos siguen en disco hasta `collectGarbage()`, que va después. Así el par «archivo y referencias» es coherente por construcción en los tres caminos, y también en cualquiera que se añada. Rechazar con `CORE_COPY_COPYING` taparía los tres de hoy y dejaría el par incoherente esperando al siguiente. Además, la copia que sale es la bóveda de la 2.1.x tal como estaba: `export()` no cifra nada, solo empaqueta lo que ya está cifrado en disco, así que no sale ninguna copia cifrada con el código nuevo antes de la copia de la 3.0 — coste si es un error: durante la espera (como mucho 120 s, o hasta contestar el diálogo) el usuario puede sacar a mano una copia más del estado anterior, a un sitio que él elige. Es una copia de más, nunca una de menos.

Condiciones de RP-1:
- El KDoc de `export()` dice la invariante con esas palabras: mientras la copia de antes de la 3.0 espera, el archivo es el de disco y las referencias son las de la puerta.
- **Test obligatorio** `laExportacionDeAjustesDuranteLaCopiaSeRestaura` (el de la revisión): bóveda v4 con un adjunto en la papelera, copia automática retenida, `exportBackup` durante la espera, y la copia se abre **con el oráculo de la 2.1.2** y trae el adjunto. Se ve fallar antes del arreglo.
- **Test obligatorio** del camino de importar: la copia de antes de importar hecha durante la espera se abre con el oráculo, y la importación no guarda nada.
- El mismo test con una v3 (`vault-1.4.3.json`), porque ahí conviven la puerta de la 3.0 y la subida a v4.

**m-6 (Menor, nuevo).** Con RP-1, una importación confirmada durante la espera hace su copia (válida) y después se rechaza: queda una copia de antes de importar sin importación, y si el usuario repite, otra. Es el comportamiento ya aceptado para un bloqueo antes de guardar («la copia, si se hizo, se queda», R17 y R37 de la 1.4.0), pero aquí se puede evitar barato.

**RP-2.** Ruling: antes de empezar la copia de antes de importar, la confirmación pregunta a la bóveda si la copia de la 3.0 espera; si espera, dice el texto de la puerta (`CORE_COPY_PENDING` o `CORE_COPY_COPYING`) sin hacer la copia. La puerta del guardado sigue donde está: esta comprobación es solo de cortesía — evita una copia huérfana y un «inténtalo otra vez» después de haber escrito un archivo — coste si es un error: ninguno de seguridad; si la comprobación se equivoca por una carrera, se cae en el comportamiento de RP-1, que es correcto.

### A.2 Los Rulings del implementador

| Ruling | Decisión | Nota |
|---|---|---|
| R-1.7-a (la copia va después de derivar y antes de cualquier escritura) | **Aprobado** | Es lo que pide I-6 del diseño. |
| R-1.7-b (la puerta aguanta la cancelación del llamante, `NonCancellable`, `VaultStore.kt:1750`, `:1757-1758`; `PendingCoreCopy.kt:87`) | **Aprobado**, con el test de m-2 | Sin test, una regresión aquí no se ve. |
| R-1.7-c (sin aviso de «copia hecha») | **Sustituido** por decisión del dueño (`progress.md:158`) | Ver A.5. |
| R-1.7-d (`CORE_COPY_PENDING` con las palabras de `UPGRADE_PENDING`; `CORE_COPY_COPYING` nuevo) | **Aprobado** | Textos provisionales, al Abogado. |
| R-1.7-e (`destroy` fuera de la puerta) | **Aprobado** | Borrar una bóveda no guarda nada cifrado con el código nuevo, pide su maestra y su nombre (CR-7 de la 2.0), y sus copias siguen en su carpeta. Con RP-1, una exportación a la vez que un borrado devuelve `false` en `vault ?: return false`. |
| R-1.7-f (`exportBeforeCore` es una función nueva y `export()` no se toca) | **Aprobado con un cambio**: `export()` sí se toca, en una línea (RP-1), y `exportBeforeCore` usa `backupMaxEntryBytes(version)` (m-4) | La razón de R-1.7-f (no cambiar la exportación de siempre) se respeta: fuera de la espera, `export()` hace lo mismo que antes. |

### A.3 Las inquietudes 1 a 5

**RP-3 (inquietud 1, los textos de A6 más allá de `SettingsScreen.kt:406`).** Ruling: aprobado — la copia de la 3.0 se apunta con las de antes de importar y A6 la borra; todo texto que enumera lo que A6 borra tiene que nombrarla, por la regla de veracidad (R15 de la 1.4.0) — coste si es un error: unas líneas más en la revisión final del Abogado.

**RP-4 (inquietud 2, la política y el README).** Ruling: la política (`docs/privacidad.html`) no se toca ahora: describe la versión publicada y cambia en la parte 7, con su fecha el día de la fusión y la copia a `gh-pages`. El README nombra el prefijo `seguridad-antes-de-3-0-` en el repaso de documentos de la tarea 1.10, junto a «Pruebas de la 3.0, parte 1». `CLAUDE.md` lo añade a su lista de «No cambian» en ese mismo repaso — el README de la rama describe la rama; la política, lo publicado — coste si es un error: que la parte 7 olvide la política. Para que no pase, entra en la lista de la parte 7 (§E.3).

**Inquietud 3:** como R-1.7-c; la resuelve el aviso (A.5).

**RP-5 (inquietud 4, `contactsGate` dice el texto de `UPGRADE_COPYING`).** Ruling: sin cambios — `needsMasterForContacts` solo es verdad con una bóveda v2, que también espera la subida a v4, así que el texto es cierto en ese momento, y el guardado lo rechaza la puerta con su propio texto — coste si es un error: un texto impreciso en un caso que solo ve quien salta de una versión anterior a la 2.0 directamente a la 3.0.

**RP-6 (inquietud 5, las copias automáticas esperan también mientras se pregunta).** Ruling: diferencia **aceptada y con nombre** frente a la 2.0, donde solo esperaban mientras corría la copia. En la 3.0 esperan mientras la puerta está pendiente: copiando o preguntando (`PendingCoreCopy.kt:40-44`; la guarda de `AutoBackup.kt:953`) — es lo que pide el plan («ninguna copia automática cifrada con el código nuevo sale, ni se rota una de la 2.1.x, antes de la copia o de «Seguir sin copia»»). No se pierde ninguna copia: mientras la puerta espera no se guarda ningún cambio, así que no hay nada nuevo que copiar. No hay espera sin fin: el diálogo no se puede cerrar, un bloqueo suelta la puerta y la siguiente apertura la vuelve a poner — coste si es un error: una copia con calendario que se retrasa hasta que el usuario contesta. Va al registro como «diferencia aceptada D-3.0-1» y a las notas de la versión solo si el Abogado lo pide.

### A.4 Los menores

**RP-7.** Ruling: m-1 a m-6 se arreglan todos en la ronda de la 1.7, antes de la 1.8 — regla del proyecto: los menores no se aplazan — coste si es un error: una ronda algo más larga.

| Menor | Decisión |
|---|---|
| m-1 | Tests de «Comprobar una copia» (`checkBackup`) sobre la copia de la 3.0 de una v4 con un adjunto en la papelera, y del oráculo con la v3. Además, el aviso de A.5 remite a «Comprobar una copia»: sin este test, esa remisión no tiene respaldo. |
| m-2 | Tests del llamante cancelado (R-1.7-b), del tope de 120 s (D-1, `PendingCoreCopy.kt:92-104`) y de la guarda de `attempt` (`AutoBackup.kt:953`). |
| m-3 | Ver RP-8. |
| m-4 | `exportBeforeCore` usa `backupMaxEntryBytes(version)` (`Backup.kt:58`) en lugar de repetir el tope (`VaultStore.kt:1719-1720`). |
| m-5, texto 1 | `CORE_COPY_BODY`: «Esta versión cambia por dentro el código que cifra la bóveda, sin cambiar el cifrado ni su formato. Antes de guardar nada, exporta una copia de la bóveda tal como está.» **Aprobado** como provisional: dice lo que pasa (cambia el código; no cambian los algoritmos ni los formatos) y el texto de hoy, «cómo se cifra» (`VaultUpgrade.kt:175-177`), se puede leer como un cambio de cifrado. |
| m-5, texto 2 | `PASSWORD_CHANGE_REPLACE_COPIES` (`ToolTexts.kt:510`): «Hacer una copia nueva y borrar las anteriores (automáticas, de antes de importar y de antes de la 2.0 y de la 3.0)». **Aprobado**: A6 borra las dos clases, no una u otra. |
| m-6 | RP-2. |

**RP-8 (m-3, la marca entre las dos comprobaciones de la época).** Ruling: `onCoreCopyDone()` se mueve después del bloque `synchronized` que comprueba la época por segunda vez y suelta la puerta (`VaultStore.kt:1759-1768`): primero se comprueba y se suelta, después se pone la marca, después se guarda lo retenido. Fuera del monitor `opening`, porque escribe en disco — hoy un bloqueo entre las dos comprobaciones deja la marca puesta y devuelve `false`, y el KDoc dice lo contrario («nothing saved, and the choice of that new opening stays», `:1744-1749`). Con el orden nuevo vale la regla R-2 de la 2.1.2: una elección hecha antes de un bloqueo nunca se guarda después. Si el proceso muere entre soltar y marcar, la siguiente apertura hace otra copia: una de más, nunca una de menos — coste si es un error: en una ventana de microsegundos, una copia repetida o la pregunta otra vez. El test de m-2 cubre «un bloqueo entre la elección y el guardado no deja la marca».

### A.5 El aviso de «copia hecha» (decisión del dueño)

El dueño quiere el aviso (`progress.md:158`). El patrón de la 2.0 existe y se reutiliza: `PendingUpgrade.done` (`vault/PendingUpgrade.kt:57-60`, `:82-84`, `:114-116`), `VaultStore.upgradeDone` y `upgradeDoneShown()` (`VaultStore.kt:362-365`), `OpeningItem.UPGRADE_DONE` (`settings/Opening.kt:23`, `:70`) y `VaultUpgradeDoneNotice` (`ui/screens/VaultUpgrade.kt:293-306`), dibujado en `ui/AppNavHost.kt:311`.

**RP-9.** Ruling: el aviso es un `AlertDialog` informativo, una vez por copia, con el patrón de la 2.0, y sale en los dos casos en que la copia se hizo: la automática y la exportada a mano desde el diálogo. No sale con «Seguir sin copia» ni con una copia automática que acaba tarde — el dueño pide saber que la copia está hecha; quien la exportó a mano hoy solo ve desaparecer el diálogo, que es justo la duda que el aviso quita. Una copia tardía no se anuncia, como en la 2.0 (D-1): para entonces el usuario ya eligió otra cosa en el diálogo — coste si es un error: un toque más en la primera apertura de cada bóveda con la 3.0.

**Cómo se construye** (para el implementador; los nombres son propuestas, salvo donde digo que no pueden chocar):

1. **Estado.** `PendingCoreCopy` gana un `StateFlow` con el aviso pendiente: nulo, «automática» con el nombre del archivo (`CopyResult.Saved.where`, un nombre, nunca una ruta ni un URI) o «a mano». Se pone en `afterUnlock` donde hoy está `if (copy is CopyResult.Saved && complete()) return true` (`PendingCoreCopy.kt:97`), y en el camino del diálogo cuando `exportBeforeCore` dio `true` y `completeCoreCopy` también (`VaultUpgrade.kt:235-236`). Se quita al mostrarlo o cuando la bóveda desaparece, como `doneShown()`. En `VaultStore` **no** puede llamarse `coreCopyDone`: ese nombre ya es el lector de la marca (`VaultStore.kt:264`, `:437-438`). Propongo `coreCopyNotice` y `coreCopyNoticeShown()`.
2. **En memoria.** Nada de `rememberSaveable` ni de preferencias: si Android cierra la app antes de mostrarlo, se pierde, y se acepta. La copia está en su carpeta y apuntada.
3. **Orden.** `OpeningItem` pasa a `NOTICE, CORE_COPY, CORE_COPY_DONE, UPGRADE, UPGRADE_DONE, …`, solo con la bóveda abierta (ver RP-10).
4. **Dibujo.** En `AppNavHost`, junto a los otros dos (`:309-311`), con `FilterObscuredTouches()` y el nombre pasado por `plainReportText`, como `VaultUpgradeDoneNotice`. Cerrarlo de cualquier manera cuenta como mostrado.
5. **La línea de Aspecto.** `appearanceReady` (`AppNavHost.kt:263`) espera también a que este aviso esté cerrado, igual que espera a `upgradeDone == null`, para que `showIfDue()` no gaste su única vez con otro diálogo delante.
6. **Varias bóvedas.** El aviso es de la bóveda abierta; cambiar de bóveda lo quita, como hace la 2.0 con el suyo.

**RP-10 (el orden).** Ruling: `CORE_COPY_DONE` va **antes** de `UPGRADE` — `openingItem` se recalcula y no «recuerda» lo que está en pantalla (`Opening.kt:63-78`). Si la elección de la subida a v4 fuera antes, podría aparecer de golpe en el sitio del aviso mientras el usuario va a tocar «Entendido», y ese toque caería en un botón de una elección («Seguir sin copia»). Con el aviso delante no hay cambio de diálogo bajo el dedo, y el orden es el de los hechos: primero se hizo la copia, después se pregunta por el formato. La regla «nada retrasa la copia de antes de la v4» se respeta en lo que importa: mientras esa elección espera, no se guarda nada, con aviso delante o sin él — coste si es un error: un toque antes de la elección de la v4, solo para quien llega a la 3.0 con una bóveda anterior a la 2.0.

**Textos propuestos (provisionales, para el Abogado):**

| Constante (propuesta) | Texto |
|---|---|
| Título | «Copia hecha» |
| Cuerpo, copia automática | «Antes de guardar nada con esta versión, Clavero ha hecho una copia de la bóveda tal como estaba. Está en la carpeta de la copia automática: «NOMBRE».» |
| Cuerpo, copia a mano | «La copia de la bóveda tal como estaba se ha escrito en el sitio que elegiste.» |
| «Más información», automática | «La copia está cifrada con tu contraseña maestra de ahora. Si cambias la contraseña maestra y eliges borrar las copias anteriores, esta también se borra. Puedes revisarla con «Comprobar una copia».» |
| «Más información», a mano | «La copia está cifrada con tu contraseña maestra de ahora. Clavero no la apunta, así que no la borra si cambias la contraseña maestra. Puedes revisarla con «Comprobar una copia».» |
| Botón | «Entendido» (`UPGRADE_DONE_OK`, el de la 2.0) |

Por qué así: «se ha escrito» y no una palabra más fuerte, porque la app sabe que escribió y cerró el archivo, no lo que haga después un proveedor de documentos; ninguna palabra de la lista prohibida; lo de A6 es cierto para la automática (está apuntada, RP-3) y lo contrario para la de mano (R15 de la 1.4.0: la guardada con el diálogo no está en la lista). «Comprobar una copia» es el nombre de la herramienta (`vault/BackupCheckTexts.kt:9`).

**Tests que pido:**
- el aviso sale una vez tras la copia automática, con su nombre;
- sale una vez tras «Exportar una copia antes» con éxito;
- no sale con «Seguir sin copia», ni con una exportación fallida, ni con una copia automática tardía;
- un bloqueo antes de mostrarlo: lo que haga la 2.0 con el suyo, igual aquí, fijado por un test;
- `OpeningTest`: el orden de RP-10 y que el aviso nunca sale sobre la puerta;
- los textos, fijados en el test de textos de la tarea; y el nombre con controles o marcas de dirección sale como texto plano.

### A.6 Cierre de la ronda

**RP-11.** Ruling: la ronda de la 1.7 (RP-1, RP-2, RP-8, m-1 a m-6 y el aviso) se da por aprobada si la relectura de la revisión no encuentra ningún Importante y la CI lanzada a mano sobre su último commit está en verde y apuntada en el registro (R-B). Si la relectura encuentra un Importante, vuelve al director — no hace falta otra vuelta por el director para una ronda que sigue Rulings ya escritos — coste si es un error: un Importante que la revisión no vio llega a la 1.8; lo cazan después la revisión de la rama y la auditoría de la 1.10.

---

## B. El paso a GPL-3.0-only

Base: el dictamen `abogado-3.0-gplv3.md` («se puede, con cambios», O-1 a O-14, R-1 a R-7), mi §7 de la auditoría y las decisiones del dueño (`progress.md:145`, `:150-151`, `:155`): ningún término de la §7, y la etiqueta `apache-2.0-final` la crea el controlador en el padre del cambio.

### B.1 En qué tarea y en qué orden

**RP-12.** Ruling: tarea nueva **1.7 bis, «el paso a GPL-3.0-only»**, en la rama de la parte 1, después de cerrar la ronda de la 1.7 y antes de la 1.7 ter y de la 1.8. Dos commits: **L-1**, el cambio (pequeño y legible), y **L-2**, las cabeceras SPDX con su comprobación (mecánico y grande). Entra a `main` con el PR de la parte 1, que lleva la declaración de O-1 — antes de la 1.8 porque la 1.8 es donde la app empieza a cifrar con el núcleo nuevo, que es el corazón de la 3.0, y cada día que pasa hay más código publicado en la rama con Apache-2.0, que no se puede retirar (dictamen, §2.2). Después de la ronda de la 1.7 porque esa ronda arregla un Importante y ya está en marcha. En dos commits para que el director y el Abogado lean L-1 línea a línea sin 700 archivos de ruido — coste si es un error: si la 1.7 bis se alarga, retrasa la 1.8. No comparten archivos, así que se puede invertir el orden sin rehacer nada.

**El orden por dentro, que no se puede cambiar:**

1. El implementador escribe L-1 **en local**, justo encima del último commit de la ronda de la 1.7. Ese commit es el padre: su hash y la fecha del día van en `NOTICE` (O-3).
2. El director lee el diff de L-1. Si pide cambios, se enmienda L-1, nunca el padre.
3. El controlador crea la etiqueta anotada `apache-2.0-final` en el padre y **la sube a `origin`**. Se comprueba con `git ls-remote --tags origin`.
4. Solo entonces se sube L-1. El mismo día (O-14).
5. L-2 y la CI a mano (R-B): tiene que pasar `nucleo` (con `cargo deny`) y `jvm-check`.

**RP-13.** Ruling: desde que la etiqueta está en `origin`, la rama no se reescribe (ni *rebase* ni *force push*), y el PR de la parte 1 se fusiona con un commit de fusión, como siempre — `NOTICE` dirá «up to commit [hash]»; ese commit tiene que seguir siendo antepasado de `main` después de fusionar, o el archivo afirmaría algo falso — coste si es un error: ninguno técnico; solo se pierde la opción de limpiar la historia de la rama, que ya no se usaba.

**RP-14 (la fecha de los corchetes de O-3).** Ruling: la fecha de «Versions published before [fecha]» es **el día de L-1 y de la etiqueta**, no el día de la fusión en `main`. Va al Abogado para que la confirme — la rama es pública: desde que L-1 se sube, lo que se publique en ella es GPL. Si `NOTICE` dijera la fecha de la fusión, que será semanas después, los commits de en medio quedarían descritos como Apache-2.0, y no lo son. Lo que manda es el commit y la etiqueta; la fecha solo acompaña — coste si es un error: un commit de una línea el día de la fusión, como se hace con la fecha de la política.

**RP-15 (el `Signed-off-by` de O-1).** Ruling: L-1 **no** lleva `Signed-off-by: Egt17baa` escrito por un agente. El acto del titular es que Egt17baa fusione el PR con la declaración de O-1 en su descripción; el controlador la pega solo con el visto bueno expreso del dueño — una línea de firma dice que el titular firmó; si la escribe un agente, dice algo que no ha pasado. La decisión del dueño ya está apuntada en el registro (`progress.md:145`) — coste si es un error: ninguno. Si el dueño quiere la línea, lo dice y se añade antes de subir L-1.

**Riesgo con nombre nuevo, R-17:** entre la etiqueta y la fusión del PR de la parte 1, `main` sigue con el `LICENSE` de Apache-2.0 y la rama pública ya es GPL. Mientras tanto no entra en `main` ningún otro PR sin decir su licencia; un arreglo urgente desde `v2.1.3` sigue R-6 del dictamen (Apache-2.0, dicho en sus notas).

### B.2 Qué se aplica ahora y qué en la parte 7

| Del dictamen | Cuándo | Nota |
|---|---|---|
| O-1, declaración del titular | Con el PR de la parte 1 | RP-15. |
| O-2, `LICENSE` (GPL), `LICENSES/Apache-2.0.txt`, *asset* `gpl-3.0.txt` | **L-1** | `LICENSE` idéntico al de EgtKorin (SHA-256 `3972dc97…6986`). `LICENSES/Apache-2.0.txt`, el texto canónico, idéntico al de EgtKorin (`cfc7749b…3d30`), no una copia del `LICENSE` de hoy, que tiene otra sangría. El *asset* `apache-2.0.txt` no se toca. |
| O-3, cabecera de `NOTICE` | **L-1** | Con RP-14. La frase «also shown in the app under Ajustes > Acerca de > Licencias» obliga a que O-6 vaya en el mismo commit. |
| O-4, términos de la §7 | **No se aplica** (dueño) | Ver B.3, punto 1. |
| O-5, cabeceras SPDX y su comprobación | **L-2** | Ver B.3, puntos 2 y 3. |
| O-6, avisos en la app | **L-1**, salvo el enlace por versión | `SettingsScreen.kt:829` dice hoy «licencia Apache-2.0»: tiene que cambiar en el mismo commit que `LICENSE`, por veracidad. El enlace «Código fuente de esta versión», en la parte 7 (B.3, punto 4). |
| O-7, código fuente de cada versión | **Parte P** (el flujo) y **parte 7** (la primera vez, `v3.0.0`) | Puerta: `v3.0.0` no se etiqueta sin el archivo de fuentes en el flujo. |
| O-8, regla de `CLAUDE.md` | **L-1** | Texto en B.4. |
| O-9, lo técnico | **L-1** | Comprobado aquí (§1): sin la excepción, `cargo deny` falla; con ella, pasa. |
| O-10: README, plantilla de PR, `CLAUDE.md` | **L-1** | Sin las menciones a la §7 (B.3, punto 1). |
| O-10: ficha de Play | **Parte 7**, y solo si se publica en Play | Play es opcional desde la 3.0 (`progress.md:154`). |
| O-10: política (`docs/privacidad.html:25`), web y manual | **Parte 7** | Con su fecha el día de la fusión y la copia a `gh-pages` el mismo día. |
| O-10: `docs/PUBLICAR.md` | **Parte P** | Se reescribe entero: GitHub primero, F-Droid, Play opcional. |
| O-11, lo publicado no se cambia | Siempre | — |
| O-12, contribuciones | **L-1** (la línea del README) | — |
| O-13, EgtKorin | Nada | La observación sobre su etiqueta es para el dueño (§F). |
| O-14, fecha y orden | B.1 | — |
| R-1, test de `LICENSE` | **L-1** | Con la suma de §1 y la igualdad con el *asset*. |
| R-2, mismo formato que EgtKorin | En parte | La segunda línea de la cabecera no puede ser igual (B.3, punto 1). |
| R-3, la línea sobre el asistente de IA | **L-1** | Sin modelo ni marca; `PublishedFilesNameNoModelTest` lo vigila. |
| R-4 | Cuando haya especificaciones publicadas | — |
| R-5, la comprobación mira las ramas abiertas | **L-2** | Va en la CI, que corre en cada PR. |
| R-6, una 2.1.4 | Si llega | — |
| R-7, botón al código de la versión | **Parte 7** | Con el enlace por versión. |

### B.3 Dónde el dictamen choca con algo técnico

1. **La §7 ya no existe en Clavero, y el dictamen la nombra en seis sitios.** Con la decisión del dueño, todo esto tiene que caer, porque afirmaría algo falso:
   - la segunda línea de la cabecera de O-5, «Additional terms (GNU GPL v3, section 7): see NOTICE.»;
   - la nota de la primera entrada de Licencias, «Términos adicionales de la sección 7 en NOTICE» (O-6);
   - en `README.md:7`, «Los términos adicionales de su sección 7 y los avisos de terceros están en NOTICE» (O-10);
   - en `README.md:9`, «(§6; término (e) de `NOTICE`)» (O-10);
   - el test de O-9 que «fija los términos de la §7»;
   - en la tabla del §3 del dictamen, «con la reserva de marca de O-4 (e)».

   **RP-16.** Ruling: la segunda línea de la cabecera pasa a «Copyright (C) 2026 Egt17baa. See LICENSE and NOTICE.» (provisional, para el Abogado). Las frases del README y de Licencias se quedan sin la mención a la §7, y el párrafo «Nombre» del README sigue como recomendación, sin presentarse como condición de la licencia. El test de O-9 se invierte: fija la cabecera de `NOTICE` y **que `NOTICE` no contiene «Additional terms»** — un archivo no puede remitir a unos términos que no existen. La primera línea, `SPDX-License-Identifier: GPL-3.0-only`, sí es idéntica a la de EgtKorin — coste si es un error: es la única diferencia de formato con EgtKorin que nace de una decisión del dueño (riesgo con nombre R-19). Un archivo que pase de una app a otra tiene que cambiar esa línea; el dictamen ya lo preveía («se ajusta la línea que remite al `NOTICE` del proyecto de destino»).

2. **Las cabeceras rompen el oráculo.** `OraculoTest.elOraculoNoCambia` compara la suma SHA-256 de cada archivo de `app/src/test/java/app/seguridad/oraculo/**` con `app/src/test/resources/oraculo.sha256` (plan de la 3.0, líneas 274 a 283). Son el Kotlin de la `v2.1.2` copiado tal cual, salvo el nombre del paquete. Una cabecera en esos archivos cambia todas las sumas.

   **RP-17.** Ruling: el oráculo es una **excepción con nombre** de O-5: sus archivos no llevan cabecera y no se tocan. La comprobación los lista como excepción, y `NOTICE` o el README dicen en una línea que son el código de la `v2.1.2` tal como se publicó. Qué licencia se declara para ellos lo dice el Abogado; mi propuesta es que sigan como se publicaron (Apache-2.0), igual que EgtKorin hace con sus datos propios — el valor del oráculo es ser exactamente el código de la `v2.1.2`; regenerar sus sumas para meter una cabecera debilita la prueba que da. Solo va en los tests, nunca en el APK — coste si es un error: 149 archivos de test sin cabecera, con su motivo escrito.

3. **Otras excepciones y cuidados de L-2.** Además de las del dictamen (`gradlew`, `gradlew.bat`, los *assets* de terceros, los vectores y archivos de prueba):
   - `gradle/wrapper/gradle-wrapper.properties`, los de `jvm-check/` equivalentes y `gradle/verification-metadata.xml` (generado), como en EgtKorin (`scripts/check_spdx_headers.py`, `EXCEPTIONS`);
   - todo `app/src/test/resources/**` y `scripts/import-fixtures/` en lo que sean datos (el generador en Python sí es código propio y lleva cabecera);
   - en XML, la cabecera va **después** de la declaración `<?xml …?>`; en los scripts, después del `#!`; por eso la comprobación mira las tres primeras líneas, como la de EgtKorin;
   - `Cargo.lock` no lleva cabecera (lo genera cargo);
   - los flujos de `.maestro/*.yaml` son propios y la llevan.

   Las extensiones, las de EgtKorin: `.kt`, `.kts`, `.rs`, `.py`, `.sh`, `.yml`, `.yaml`, `.toml`, `.java`, `.aidl`, `.properties`, `.pro` y `.xml`. La comprobación se escribe para Clavero (un script en `scripts/` o un test de `jvm-check`), sin copiar a ciegas la de EgtKorin. Después de L-2 se pasa la suite entera, `jvm-check` y el núcleo: hay tests que leen el código fuente (`SourceTextsTest`, `NucleoFuenteTest`, `AppNameTest`) y `check-manifest.sh`.

4. **«Código fuente de esta versión: …/tree/v<versionName>» sería falso hoy.** `versionName` es `2.1.3` (`app/build.gradle.kts:38`): el enlace llevaría a un árbol con Apache-2.0 y sin este código, y `v3.0.0` no existe hasta la parte 7.

   **RP-18.** Ruling: en L-1 la pantalla de Licencias enlaza el repositorio («Código fuente: https://github.com/Egt17baa/Seguridad»). El enlace a la etiqueta de la versión y el botón de R-7 entran en la parte 7, con `versionName` 3.0.0 y un test que une el enlace a `versionName` — la pantalla no puede prometer una etiqueta que no existe o que lleva a otro código — coste si es un error: que la parte 7 lo olvide; entra en su lista (§E.3).

5. **«with the licence Clavero uses for it» (`NOTICE:39`) y la preferencia de `licencias-crates.sh`.** La frase sigue siendo cierta y no cambia. Lo que deja de ser cierto es el comentario del script, «Apache-2.0 if it is one of them (the app's own)» (`scripts/nucleo/licencias-crates.sh:12`): Apache-2.0 ya no es la licencia de la app.

   **RP-19.** Ruling: la preferencia «Apache-2.0 y, si no, MIT» (`licencias-crates.sh:30`) **se queda**; solo se corrige el comentario — las dos son compatibles con la GPL-3.0-only (dictamen, §3). Cambiar la elección a MIT obligaría a rehacer la atribución de 49 crates (la MIT pide el aviso de copyright de cada uno) y a repetir la puerta de licencias de la parte 1, sin ganar nada. La elección la aprobó esa puerta — coste si es un error: ninguno jurídico según el dictamen; si un día un crate solo ofreciera Apache-2.0 con un NOTICE propio, ya lo caza `barrido-cabeceras.sh`.

6. **La regla de `blake3`.** `NucleoFuenteTest.blake3SinHexadecimalDeBlake3` impide usar las funciones de hexadecimal de `blake3`, que vienen de código con «GPL-2.0 OR MIT» (`abogado-parte-1-licencias.md:135`, `:210`, `:245`).

   **RP-20.** Ruling: la regla y su test **se quedan**; solo cambia la razón escrita en su comentario — antes la razón era «nada *copyleft*». Ahora es otra, e igual de firme: GPL-2.0 sin «or later» no es compatible con GPL-3.0-only (O-8 la deja en «nunca»), así que de esa pareja habría que elegir la MIT y añadir su aviso. No usarlas ahorra la atribución. Lo mismo vale para el caso de `libc` y la interfaz de `ioctl` (`abogado-parte-1-licencias.md:286-291`): la conclusión no cambia — coste si es un error: ninguno; es mantener una prohibición.

7. **`cargo deny` y el crate propio.** Comprobado en §1: con `license = "GPL-3.0-only"` y sin excepción, `licenses FAILED`. La excepción va **por nombre** y la GPL no entra en `allow`, como en EgtKorin (`core/deny.toml:10-14`). Prefiero la excepción a `[licenses.private] ignore = true`, porque dice a la vista qué se permite y a quién.

8. **`CrateLicensesTest` y `FinalLegalReviewTest`** fijan textos de `NOTICE` y de Licencias (`CrateLicensesTest.kt:38`, `:115`): cambian en L-1, en el mismo commit que los textos.

9. **El `NOTICE` y la GPL como *assets*.** Se copian a `app/src/main/assets/licenses/` y un test de `jvm-check` los compara byte a byte con los de la raíz (más simple que una tarea de Gradle que los copie); `checkAssets` los exige en el APK. La pantalla lee el `NOTICE` como texto plano, con tope de tamaño y decodificación estricta.

10. **Dos promesas de la cabecera de `NOTICE` que hoy no se cumplen solas:** «The Corresponding Source of each app release vX.Y.Z is its tag and the source archive attached to it» obliga al flujo de la parte P; y «the releases Clavero 1.0 to 2.1.3» nombra una 2.1.3 cuya *release* no tiene archivos. Las dos frases van al Abogado en la revisión final.

### B.4 La regla O-8 en `CLAUDE.md`

Sustituye a la viñeta «Solo dependencias gratuitas y de licencia permisiva (O-2 del Abogado, 3.0)…». Es el texto del dictamen con tres ajustes: nombra la excepción de `deny.toml`, dice lo de la cabecera al pasar código entre las dos apps (RP-16) y nombra la excepción del oráculo (RP-17).

> **Licencia de la app y de sus dependencias** (dictamen `sdd-3.0/abogado-3.0-gplv3.md`, 19-12-2026, que sustituye a O-2 del inicio de la 3.0 en lo que dice de la licencia de la app). Clavero se publica con licencia **GPL-3.0-only** desde el *commit* del cambio, sin términos adicionales de la sección 7 (dueño, 19-12-2026); lo publicado antes, hasta la etiqueta `apache-2.0-final` (las versiones 1.0 a 2.1.3 incluidas), sigue con Apache-2.0. Las dependencias tienen que ser gratuitas y compatibles con la GPL-3.0-only y, **por defecto, permisivas**: Apache-2.0 (también WITH LLVM-exception), MIT, BSD-2-Clause, BSD-3-Clause e ISC; para datos, CC BY y Unicode-3.0. Una dependencia *copyleft* compatible (LGPL-2.1, LGPL-3.0, GPL-2.0-or-later, GPL-3.0, MPL-2.0 sin «Incompatible With Secondary Licenses») entra solo con dictamen del Abogado Digital y decisión del dueño. Nunca entran: lo propietario o de pago, GPL-2.0-only, AGPL, SSPL, CDDL, EPL o EUPL sin licencia secundaria compatible, ODbL, OFL o CC BY-SA en código, cláusulas NC o ND, ni licencias con condiciones añadidas. En la `.so`, solo crates de crates.io, ningún crate de red y las licencias de `nucleo/deny.toml` (RA-1), donde la GPL-3.0-only solo se permite, por nombre, al crate propio; cada crate que entra se atribuye en el mismo PR (`NOTICE`, `app/src/main/assets/licenses/` y Licencias; O-4 del inicio). Cada archivo propio de código o de configuración empieza con `SPDX-License-Identifier: GPL-3.0-only` y la línea de copyright, y la CI lo comprueba; las excepciones tienen nombre (los archivos de Gradle, lo de terceros, los datos de prueba y el oráculo, que es el código de la `v2.1.2` tal como se publicó). **Nunca se copia código**, tests ni archivos de prueba de otras apps ni de otros importadores, aunque su licencia lo permita. El código puede pasar entre Clavero y EgtKorin (las dos con GPL-3.0-only y del mismo titular) con la atribución de lo que sea de terceros y ajustando la segunda línea de su cabecera a la del proyecto de destino.

Además, en «Estado actual» de `CLAUDE.md`, una línea con la decisión del dueño, la etiqueta y su commit; y en el punto 5 de «Skills: siempre juntas», la frase sobre la ficha de Google Play pasa a decir que Play es opcional desde la 3.0. Eso último lo escribe el controlador en el repaso de documentos.

---

## C. EgtKorin: qué se alinea, dónde y en qué orden

Regla que aplico: se alinea todo lo que no rompa una regla de Clavero ni baje su nivel. Donde Clavero es más estricto, no baja. EgtKorin no se toca.

**RP-21.** Ruling: la alineación va en cuatro sitios, por lo que toca cada cosa: (1) lo del núcleo, ya, en la tarea **1.7 ter**, antes de la 1.8; (2) lo de la CI que prueba la `.so`, en el cierre de la 1.6 y en la 1.10; (3) lo de la plataforma Android, en una tarea **4 bis**, después de la parte 4; (4) lo de firmar, publicar y reproducir, en la parte **P** — cada grupo viaja con el trabajo que ya toca esos archivos y con las pruebas que ya hay que repetir, y la parte 1 no se convierte en una reforma de la CI — coste si es un error: alguna alineación llega más tarde de lo que podría. Ninguna de las aplazadas afecta a datos ni a secretos.

| # | Tema | Decisión | Dónde | ¿Choca con algo de Clavero? |
|---|---|---|---|---|
| 1 | `compile_error!` si `panic = "abort"` | **Se adopta.** En `nucleo/src/lib.rs`, con el porqué (§7.2 del diseño: `catch_unwind` no caza nada con `abort`, y un cierre deja secretos sin borrar) | **1.7 ter** | No. Comprobado en §1. Va antes de la 1.8 porque es la red de la primera tarea que pasa secretos reales |
| 2 | `rust-version = "1.100"` | **Se adopta** | **1.7 ter** | No. `Cargo.lock` no cambia (§1) |
| 3 | `deny.toml`: `unmaintained = "all"` y `unsound = "all"` | **Se adopta** (cierra AD-09 de la auditoría en su parte de configuración). Pasa hoy (§1) | **1.7 ter** | No. Los *bans*, el grafo y los orígenes de Clavero, más estrictos, **no se aflojan**. Zlib y 0BSD no se añaden |
| 3 | Revisión semanal de avisos de cargo | **Se adopta**: un `schedule` que corre `cargo deny check advisories` y `cargo audit` | **1.10**, paso 2 | Un `schedule` solo corre en `main`: empieza a servir al fusionar la parte 1. Un rojo sin cambios en el repositorio es a propósito: lo mira el director en la sesión siguiente |
| 4 | `zipalign -c -P 16 -v 4` del APK | **Se adopta**, en el trabajo `build`, junto a `comprobar-so.sh` | **Cierre de la 1.6** | No |
| 5 | Emulador con páginas de 16 KB en la CI | **Se adopta**: es el mismo trabajo que R-D de la auditoría pide para FA0-10 y FA0-08, ahora que el dueño no puede instalar un APK en su móvil | **Cierre de la 1.6** | No. Un emulador x86_64 no mide arm64: R-14 sigue abierto (§E.2) |
| 6 | Compose BOM 2026.12.00 | **Se alinea, pero no ahora** | **4 bis** | **Sí:** excepción con nombre de Clavero. El BOM se queda en 2026.09.00 (`gradle/libs.versions.toml:9`) porque material3 1.5.0 da por obsoletos los campos de contraseña con `VisualTransformation`. La excepción muere cuando la parte 4 pone el campo propio. Subir Compose obliga a repetir la prueba de Gboard (`NoLearningInput`) |
| 6 | `compileSdk` 37.2 | Con el BOM | **4 bis** | Hace falta para Compose 1.13; sin el BOM no aporta nada |
| 6 | `targetSdk` 37 | **Se alinea, con sus pruebas** | **4 bis** | **Sí:** regla de `CLAUDE.md` (N-04): en cada subida de `targetSdk` se repiten «¿Filtrada?» y «Comprobar filtraciones» con red, además de repasar los cambios de conducta de la API 37. Sin el móvil del dueño, en el emulador de la CI |
| 6 | `minSdk` 34 | **No se alinea** | — | Dejaría fuera a quien tiene su bóveda en Android 8 a 13 |
| 7 | `buildToolsVersion = "37.0.0"` y la ruta fija de `apksigner` | **Se adopta** | **P** | No. Hace falta para que dos compilaciones den lo mismo |
| 8 | JDK 21 para compilar, con *bytecode* 17 | **Se adopta, con una condición** | **P** | El JDK tiene que ser el que ofrezca el servidor de F-Droid, o la compilación reproducible no cuadra (por comprobar). Si ofrece el 21, se alinea con EgtKorin. Hay que medir el `maxHeapSize = "1g"` de los tests |
| 9 | SDK, NDK y build-tools como zips con SHA-256 fijado | **Se adopta** (cierra AD-11) | **P** | No. `gradle/nucleo.gradle.kts:32` lee la versión del NDK del mismo sitio. Cuidado con la caché de la CI |
| 10 | Revisión OSV semanal de Maven y de las *Actions* | **Se adopta.** Se puede reutilizar `gradle-advisories.py` de EgtKorin: es del mismo titular y las dos son GPL-3.0-only (B.4) | **P**; la comprobación a mano de la 1.10 (paso 2) sigue | No. La regla «nunca se copia código de otras apps» no alcanza a EgtKorin. Lo que sale por la red son coordenadas públicas de dependencias, desde la CI, no desde la app |
| 11 | Firmar en un trabajo aparte, con la puerta de esquemas y de huella y el ensayo con una clave desechable | **Se adopta**, y **sustituye a R-E** de la auditoría (RP-22) | **P** | C-3 no cambia: los secretos siguen donde están y el dueño no aprueba ninguna firma que no haya lanzado él. El AAB de Play, si se mantiene, se firma con `jarsigner` en ese mismo trabajo |
| 12 | Compilación reproducible comprobada en la CI | **Se adopta** | **P** | **Sí, con el `versionCode`:** hoy es el número de ejecución de la CI (`build-apk.yml:656`, `app/build.gradle.kts:37`), que no se repite. Ver RP-24 |
| 13 | Publicación con `gh release create --verify-tag` al final, con el APK, su `.sha256`, el archivo de fuentes, `LICENSE.txt` y `NOTICE.txt` | **Se adopta** (cierra AD-13 y cumple O-7) | **P** | No. Quita la acción de terceros `softprops/action-gh-release` (`build-apk.yml:586`). Con las *releases* inmutables no se puede ensayar con una etiqueta `v*` de prueba en este repositorio: el ensayo se diseña en el plan de P (por comprobar) |
| 14 | Textos completos de terceros en el APK con `cargo-about` | **No se adopta la herramienta; la función ya está** | — | Clavero ya lleva el aviso de copyright de cada crate MIT y BSD (`app/src/main/assets/licenses/mit-rust.txt:3-9`, `bsd-3-clause-subtle.txt:3-4`) y las piezas del NDK (`llvm-ndk.txt`), comprobados por `checkCrateLicenses`, `CrateLicensesTest` y `barrido-cabeceras.sh`. El dictamen dice lo mismo (§5). Lo que faltaba, `NOTICE` y la GPL dentro del APK, entra en L-1 |
| 15 | Cabeceras SPDX | **Se adopta** | **L-2** | Sí, en dos puntos: la segunda línea (RP-16) y el oráculo (RP-17) |
| 16 | `versionCode` salido de la versión (`mayor×10000 + menor×100 + parche`) | **Se adopta** (RP-24) | **P** | Sí: es un cambio sin vuelta atrás |
| 17 | `dependenciesInfo { includeInApk = false; includeInBundle = false }` | **Se adopta** | **P** | Solo si Play deja de ser el canal principal, que es lo decidido |
| 18 | Sección «Claves de firma» en `SECURITY.md` | **Se adopta** | **P** | Texto para el Abogado |
| 19 | `verification-metadata.xml` regenerado y comparado en la CI | **Se adopta** | **P** | No |
| 20 | detekt y ktlint | **No ahora** | — | Cambio de estilo en unos 620 archivos sin efecto en la seguridad. Se revisa después de la 3.0 |
| 21 | `Java_*` exportados, mensajes en texto, que la memoria agotada aborte, quitar `lib/x86/`, las claves de firma, las carpetas, los objetos de git SHA-256, el idioma de los commits | **No se alinean** | — | Cada uno rompe una regla o un Ruling de Clavero (diseño §3 y §7.2, la tarea 0.6, `AppNameTest`), o cuesta mucho y no aporta nada |

**RP-22 (sustituye a R-E).** Ruling: R-E de la auditoría pedía sacar la compilación de la `.so` del *runner* que firma en la 1.10. Queda sustituido por el trabajo de firma aparte de la parte P, que deja **toda** la compilación sin secretos. Hasta que P esté fusionada, el dueño no aprueba ninguna ejecución del entorno `firma` — con 53 crates y sus *build scripts*, lo que protege la clave es que nada se compile donde está; el trabajo aparte lo consigue del todo y R-E solo a medias. Hasta la 3.0 no hace falta ningún APK firmado: no se publica nada y el dueño no puede instalarlo — coste si es un error: si el dueño necesita un APK firmado antes de P, primero se hace el R-E mínimo (la `.so` compilada en el trabajo `nucleo` y pasada como artefacto con su suma). Cambia el paso 4 de la tarea 1.10, que hablaba del APK firmado desde `main`.

**Lo que es de EgtKorin y decide el dueño** (no lo toco; va en §F): `api.pwnedpasswords.com` en su `never-block.txt`, que reconozca el certificado de Clavero, y la prueba de una `.sgbak` grande con su inspector de ZIP.

---

## D. F-Droid y el estilo

### D.1 Qué implica F-Droid para el plan

**RP-23.** Ruling: parte nueva **P, «Publicación: GitHub y F-Droid»**, con su diseño, su plan y el Abogado al principio y al final. Puede empezar en cuanto se fusione la parte 1 y tiene que estar fusionada y ensayada antes de la parte 7. Play queda como opcional: sus trabajos de la CI no se borran, pasan a lanzarse solo a mano — F-Droid compila desde el código, y eso obliga a cambiar cómo se numera la versión, cómo se firma y cómo se comprueba que dos compilaciones dan lo mismo. No es un paso del cierre: es trabajo de CI con sus propias pruebas, y casi todo coincide con lo que se alinea con EgtKorin (C) — coste si es un error: una parte más en el calendario. Si el dueño cambiara de idea sobre F-Droid, casi todo P sirve igual para GitHub.

Lo que F-Droid implica, punto por punto:

1. **Compila desde el código, en su servidor.** Una receta (`metadata/io.github.egt17baa.seguridad.yml`, en su repositorio de datos) dice la etiqueta, el `versionName`, el `versionCode` y cómo se compila. Para Clavero la receta tiene que instalar Rust con la versión de `nucleo/rust-toolchain.toml` y `cargo-ndk` 4.1.2, y usar el NDK 30.0.16248370 (por comprobar que su servidor lo conoce). Consecuencia: **todo lo necesario para compilar tiene que salir de Gradle y del repositorio**, no de pasos de la CI. Las `RUSTFLAGS` ya salen de Gradle (`gradle/nucleo.gradle.kts:57-64`); hay que repasar que nada más viva solo en `build-apk.yml`.
2. **Sin binarios ni nada que no sea libre.** En el repositorio solo hay un binario, `gradle/wrapper/gradle-wrapper.jar`; F-Droid usa su propio Gradle (por comprobar si su escáner lo marca; si lo hace, la receta lo aparta). Las dependencias son todas de `google()` y `mavenCentral()` y de crates.io; no hay servicios de Google Play en la app. El bloque `dependenciesInfo`, que va cifrado para Google, se quita (C, fila 17).
3. **La firma, que es lo más importante de todo.** Por defecto, F-Droid firma con **su** clave: el APK de F-Droid y el de GitHub tendrían firmas distintas y Android no deja actualizar de uno a otro. Para una bóveda eso significa exportar una copia, desinstalar, instalar e importar. La alternativa es la **compilación reproducible**: F-Droid compila, comprueba que su APK es idéntico al firmado por el dueño y publica ese, con la firma de siempre (`746398ea…9df9e`).

   **RP-25.** Ruling: el objetivo es la compilación reproducible con la firma del dueño, y **no se pide la inclusión en F-Droid hasta que la CI demuestre que dos compilaciones en rutas distintas dan el mismo APK**. Si no se consigue a tiempo, publicar con la clave de F-Droid es una decisión del dueño, con el aviso de arriba escrito en el README y en la ficha — elegir la clave es casi irreversible: cambiar después obliga a cada usuario a reinstalar, y en una bóveda eso es un riesgo de pérdida de datos — coste si es un error: la app llega más tarde a F-Droid. Riesgo con nombre R-18: dos firmas, si se acaba con la clave de F-Droid.
4. **El `versionCode` tiene que estar en el código.**

   **RP-24.** Ruling: `versionCode` pasa a ser un número escrito en `app/build.gradle.kts`, con la fórmula de EgtKorin (`mayor×10000 + menor×100 + parche`: 30000 para la 3.0.0), y un test que lo une a `versionName`. Se cambia en la parte P y **nunca se vuelve** al número de ejecución — F-Droid lee la versión del código de la etiqueta; la compilación reproducible no admite un número que cambia en cada ejecución; y 30000 queda por encima de cualquier número de ejecución usado hasta hoy (la última ejecución apuntada es la 154), así que Android y Play lo aceptan como subida — coste si es un error: ninguno hacia atrás, porque no hay vuelta. Antes de cambiarlo, la parte P comprueba el `versionCode` más alto que se haya publicado en cualquier canal. Se quita la advertencia de `build-apk.yml:28` sobre no renombrar el flujo, que deja de hacer falta.
5. **Metadatos.** Carpeta `fastlane/metadata/android/es-ES/` en el repositorio: título, descripción corta y larga, novedades por `versionCode`, icono y capturas. Son textos publicados: pasan por el Abogado y por las reglas de la ficha (ninguna otra app nombrada, nada de palabras prohibidas y nada de lo que O-1 de la 2.1.2 prohíbe decir de las revisiones del propio proyecto). La versión larga de la ficha que no cabía en Play puede servir aquí. Las capturas no se pueden sacar del APK normal por `FLAG_SECURE`; se hacen como las de la ficha. Una descripción en inglés sería un texto nuevo: lo decide el dueño.
6. **Anti-features.** La app consulta `api.pwnedpasswords.com`, un servicio que no es libre, solo cuando el usuario lo pide. Los revisores de F-Droid pueden pedir la marca «NonFreeNet» o aceptar la app sin ella, por ser opcional. No se discute: se declara en la descripción lo que hace y cuándo. No hay rastreo, anuncios ni dependencias que no sean libres. El campo de donaciones de la receta no se usa nunca (regla del proyecto).
7. **Quién lo pide.** La inclusión se pide con una solicitud en el repositorio de datos de F-Droid, desde una cuenta. Es un acto del dueño, con su seudónimo, y va después de publicar `v3.0.0` en GitHub.
8. **Tiempos.** F-Droid publica cuando su ciclo compila: un arreglo urgente llega antes a GitHub que a F-Droid. La app no avisa de versiones nuevas (su única red es la de filtraciones), así que se apunta como límite conocido.
9. **Sin control por países.** En Play, Clavero no se publica en Francia (con ultramar), Rusia ni Bielorrusia. Ni GitHub ni F-Droid permiten excluir países. GitHub ya era así, pero ahora pasa a ser el canal principal. **Es una pregunta para el Abogado al principio de la parte P**, antes de pedir la inclusión.
10. **La GPL y F-Droid encajan:** la etiqueta, el archivo de fuentes (O-7) y la compilación reproducible son la misma cadena. En la receta, `License: GPL-3.0-only`.

Alternativas que no recomiendo ahora y que solo apunto: un repositorio propio de F-Droid servido desde la web (misma firma que GitHub, sin reproducibilidad, pero con otra clave que custodiar y menos alcance) y los repositorios de terceros que toman el APK de las *releases* de GitHub (no son F-Droid).

### D.2 El estilo «más ameno, más juvenil y con colores más bonitos»

**RP-26.** Ruling: el **diseño** empieza ya, en paralelo con la parte 1, porque solo necesita al dueño: *brainstorming* con propuestas visuales, su documento de diseño y el Abogado al principio. La **construcción** va en una parte nueva, **E**, después de la parte 4 (campos propios) y de la tarea 4 bis (Compose 2026.12), y antes de la parte 5. Nada del estilo entra en la parte 1 — la parte 1 se revisa contra el oráculo y su diff tiene que ser solo criptografía; mezclarle un cambio de aspecto lo haría ilegible. El estilo nuevo tiene que vestir el campo propio de la parte 4, que cambia todos los sitios donde se escribe un secreto, y aprovechar Material 3 de la versión nueva de Compose, que llega en la 4 bis. Hacerlo antes sería hacerlo dos veces — coste si es un error: el aire nuevo se ve más tarde en la rama; para la 3.0 publicada llega igual.

**Lo que el estilo no puede romper** (va tal cual al diseño de la parte E):

1. **Formatos y ajustes guardados.** Ningún formato cambia. La elección de Aspecto de cada usuario (los estilos actuales, las seis paletas y «Personalizado») se conserva o se migra sin perderla, con un test que parte de ajustes reales de la 2.1.x. Un aspecto nuevo por defecto vale para instalaciones nuevas; a quien actualiza se le **ofrece**, no se le impone. `OpeningItem.APPEARANCE` ya existe para eso.
2. **`FLAG_SECURE` en toda la app** y `FilterObscuredTouches` en los diálogos sensibles. «Transparente» sigue solo desde Android 14 y sin toques al fondo de pantalla (F-1 de la 2.1); el fondo no se difumina.
3. **La barra de abajo** flotante sigue con la opción B: el contenido no pasa bajo ella.
4. **Lo que avisa sigue a la vista:** los avisos, los errores, las confirmaciones y lo que no protege cada herramienta (M-3 de la 1.4.2). Ninguna información depende solo del color. Contraste AA en cada paleta, clara y oscura, y TalkBack en cada pantalla tocada.
5. **Secretos y estado:** nada secreto en `rememberSaveable` ni en un `Bundle`; ninguna animación mantiene un secreto en pantalla después de un bloqueo ni retrasa el bloqueo.
6. **Sin dependencias ni red nuevas.** Una tipografía nueva es una licencia nueva (OFL): entra solo con dictamen y atribución (B.4). Nada de fuentes descargadas ni de bibliotecas de animación sin pasar por la regla de licencias.
7. **El icono y el nombre:** el logo no se parece a ninguna marca (sin escudo, candado ni cerradura); cambiarlo exige buscar anterioridades (O-C1 de la 2.0). El icono cambiable sigue fuera.
8. **Los textos:** en español, sin palabras prohibidas (`SourceTextsTest`), con el Abogado. Los flujos de Maestro usan textos como selectores: se actualizan en el mismo PR.
9. **Rendimiento** en un móvil con Android 8 (`minSdk` 26): se mide.

---

## E. El orden completo

### E.1 Lo que queda de la parte 1

Cada paso cierra con la CI lanzada a mano en verde y apuntada en el registro (R-B).

| # | Tarea | Qué entra | Puerta |
|---|---|---|---|
| 1 | **Ronda de la 1.7** | RP-1 (I-1) con sus tests; RP-2 (m-6); RP-8 (m-3); m-1, m-2, m-4, m-5; el aviso de «copia hecha» (RP-9, RP-10) | Relectura de la revisión sin Importantes (RP-11). **Bloquea la 1.8** |
| 2 | **1.7 bis, L-1: el paso a GPL-3.0-only** | O-2, O-3, O-6 (sin el enlace por versión), O-8, O-9, la parte de O-10 del README, `CLAUDE.md` y la plantilla de PR, O-12, R-1 y R-3; todo sin la §7 (RP-16) | El director lee el diff en local. **La etiqueta `apache-2.0-final` en `origin` antes de subir L-1** (B.1) |
| 3 | **1.7 bis, L-2: las cabeceras** | O-5 con RP-16 y RP-17, la comprobación en la CI (R-5) | La suite entera, `jvm-check` y el núcleo, con `OraculoTest` sin cambios |
| 4 | **1.7 ter: alineación del núcleo con EgtKorin** | `compile_error!`, `rust-version`, `unmaintained` y `unsound` (C, filas 1 a 3) | `cargo deny` y la suite del núcleo |
| 5 | **1.8: `crypto/` llama a Rust** | El plan, más lo de la auditoría: R-C (la prueba de respuesta conocida del núcleo antes de que la app escriba nada cifrado por Rust; tests en `--release` y con los *backends* por software), AD-07 (rehacer el inventario de `KdfLock`), AD-16 (el inventario de los *nonce* de 12 bytes) y AD-20 (datos reales anteriores pasados por Rust) | La 1.7 cerrada. El código puede empezar; **ningún APK con la 1.8 sale hasta R-C y el cierre de la 1.6** (R-F) |
| 6 | **1.8 bis: los cifrados que se ofrecen** | El Ruling del 9-12-2026 (`progress.md:137`): AES-256, ChaCha20-Poly1305, Camellia-256 y Cascada para datos nuevos; los seis se siguen leyendo | Su propio commit, sin tocar `crypto/` ni `nucleo/` |
| 7 | **Cierre de la 1.6** | El emulador en la CI (R-D), con páginas de 16 KB (C, fila 5): FA0-10 con el control positivo, FA0-08; `zipalign -c -P 16` (C, fila 4); Gboard y copiar y cortar en el emulador, o riesgo con nombre | **Bloqueante** para el PR. El mecanismo de FA0-10 lo aprueba el director con un Ruling |
| 8 | **1.9: medidas** | El plan, más AD-15 (el pico de memoria nativa). La medida de arm64: ver E.2 | — |
| 9 | **1.10: revisión final y PR** | Revisión de la rama, `code-review`, `security-review`, auditoría completa (con `revisar-codigo-rust`, `unsafe-ffi` y `seguridad-cripto-rust`); AD-06 (Miri de `prim::kdf` en la CI), AD-08 (`subtle` sin usar), AD-10; la revisión semanal de avisos de cargo (C, fila 3); OSV y `cargo audit` a mano; el repaso de documentos (RP-4); el Abogado final, que ahora incluye los textos de la GPL con los corchetes rellenos y los del aviso de «copia hecha» | El PR, con la declaración de O-1 (RP-15), fusionado por el dueño con commit de fusión (RP-13). Sin APK firmado desde `main` hasta la parte P (RP-22) |

### E.2 Puertas que siguen abiertas en la parte 1

- **FA0-10 y FA0-08:** en el emulador de la CI (paso 7). Sin mecanismo comprobado, no hay PR.
- **R-14 (Twofish lento y de tiempo variable; la medida en arm64):** un emulador x86_64 no la da. Propuesta: correr las medidas del núcleo en un *runner* de Linux arm64 de la CI, que ejecuta el mismo código de arm64 con sus instrucciones de AES (por comprobar que el repositorio dispone de esos *runners*). No es un móvil: lo que quede sin medir se apunta como riesgo con nombre, y la 1.8 bis ya saca Twofish y Serpent solos de lo que se ofrece para datos nuevos.
- **Gboard y copiar y cortar en campos con secretos:** en el emulador, o riesgo con nombre hasta la parte 4, que cambia esos campos.
- **R-16** (lo que quede de FA0-10 sin cubrir), **R-15** (scrypt sin llamante hasta la parte 5) y **C-3**: sin cambios.
- **Nuevos:** R-17 (dos licencias a la vista entre la etiqueta y la fusión, B.1), R-18 (dos firmas si F-Droid firma con su clave, D.1) y R-19 (la cabecera distinta de la de EgtKorin, B.3). Ninguno bloquea.

### E.3 Después de la parte 1

**RP-27.** Ruling: el orden de las partes queda así: **1 → P (en paralelo desde aquí) → 0 bis → 2 → 3 → 4 → 4 bis (plataforma) → E (estilo) → 5 → 6 → 7** — P no depende de las partes de Rust y conviene tenerla ensayada mucho antes del cierre; la 4 bis y la E van juntas detrás de la 4 por lo dicho en C y en D.2; las demás no se mueven — coste si es un error: reordenar partes que todavía no tienen plan detallado no cuesta nada.

| Parte | Qué añade este documento |
|---|---|
| **P. Publicación** | Firma en un trabajo aparte con sus puertas y su ensayo; `gh release create` al final con el archivo de fuentes (O-7); compilación reproducible; `versionCode` fijo (RP-24); SDK, NDK y build-tools con sumas; JDK; OSV semanal; `dependenciesInfo`; metadatos de F-Droid y borrador de la receta; `docs/PUBLICAR.md` reescrito; `SECURITY.md`. El Abogado, al principio: los países (D.1, punto 9), los metadatos y las obligaciones de la GPL al publicar |
| **0 bis. Prototipo del campo propio** | Su puerta era la prueba del dueño con su teclado y TalkBack. El dueño no puede instalar un APK: hay que decidir, al escribir su plan, cómo se prueba (emulador con Maestro y TalkBack) y qué queda como riesgo con nombre |
| **4 bis. Plataforma** | BOM 2026.12.00, `compileSdk` 37.2, `targetSdk` 37, con N-04 y Gboard repetidos |
| **E. Estilo** | D.2 |
| **7. Cierre** | Además de lo suyo: el enlace y el botón al código de la versión (RP-18, R-7); la política con la licencia y con el prefijo de la copia de la 3.0 (RP-4), su fecha y la copia a `gh-pages`; la web y el manual; la ficha solo si se publica en Play; las notas de `v3.0.0` con la frase de la licencia; la primera *release* con su archivo de fuentes; la solicitud a F-Droid, del dueño, después |

---

## F. Para el dueño (nada de esto lo hace un agente)

1. **Confirmar la declaración de O-1** para la descripción del PR de la parte 1, y decir si quiere la línea `Signed-off-by` (RP-15).
2. **EgtKorin** (no se toca; lo decide él): su etiqueta `apache-2.0-final` sigue sin estar en su `origin` (O-13 del dictamen); añadir `api.pwnedpasswords.com` a su `never-block.txt`; y probar una copia `.sgbak` grande con su inspector de ZIP.
3. **F-Droid:** la firma (RP-25) y, llegado el momento, la solicitud de inclusión con su cuenta.
4. **El estilo:** la sesión de *brainstorming*, cuando quiera; puede empezar ya.
5. **No aprobar ninguna ejecución del entorno `firma`** hasta que la parte P esté fusionada (RP-22).

---

## Revisión experto-seguridad-cripto

- **I-1 es un fallo de integridad de las copias, no de confidencialidad:** la copia sale cifrada, pero incompleta y sin poder restaurarse (`VaultStore.kt:1784-1805`). El arreglo de RP-1 no añade ningún camino que cifre: `export()` empaqueta lo que ya está en disco. La propiedad que protege la puerta, «nada cifrado con el código nuevo sale antes de la copia de la 3.0», se mantiene.
- **La puerta sigue cerrando lo que importa** en `modifyData` (`VaultStore.kt:1079-1081`), en el cambio de maestra (`:1641`) y en «Importar copia» (`:1825`). RP-2 es cortesía delante de la puerta, no la sustituye.
- **RP-8** aplica al orden de la marca la regla R-2 de la 2.1.2: una elección anterior a un bloqueo no se guarda después. Falla hacia «una copia de más».
- **El aviso de «copia hecha»** no enseña ningún secreto: un nombre de archivo, pasado por `plainReportText`, con `FilterObscuredTouches`. RP-10 evita que un diálogo de elección aparezca bajo el dedo, que es un riesgo de toque equivocado sobre «Seguir sin copia».
- **La licencia no toca ninguna primitiva.** La regla O-3 (primitivas solo de la lista aprobada) no cambia, y `ed25519-compact` de EgtKorin no entra. La prohibición de las funciones de hexadecimal de `blake3` se queda (RP-20).
- **Cadena de suministro:** `unmaintained` y `unsound` pasan hoy con cargo-deny 0.22.3 (§1). La GPL del crate propio entra por excepción con nombre: un crate GPL de terceros sigue fallando. Firmar en un trabajo aparte (RP-22) saca la clave del sitio donde corren Gradle y los *build scripts* de 53 crates.
- **Compilación reproducible y firma** (RP-25): con la firma del dueño verificada por F-Droid, el usuario tiene una sola huella que comprobar en todos los canales. Con dos firmas, cambiar de canal obliga a exportar e importar la bóveda.
- **Sin comprobar aquí:** la suite sobre `60576e6`, la CI de la ronda, y todo lo de F-Droid marcado «por comprobar».

## Revisión Ingeniero Móvil Senior

- **El aviso sigue el patrón que ya hay** (`PendingUpgrade.kt:57-60`, `Opening.kt:63-78`, `AppNavHost.kt:309-311`): estado en un `StateFlow` del almacén, un elemento de `OpeningItem`, un solo diálogo a la vez. Nada en `rememberSaveable`. `appearanceReady` (`AppNavHost.kt:263`) tiene que esperar también a este aviso.
- **`OpeningItem` no recuerda lo que hay en pantalla**: por eso el orden de RP-10. Es un detalle de Compose que conviene fijar con `OpeningTest`.
- **`versionCode`** (`app/build.gradle.kts:37`): pasar del número de ejecución a un número escrito es un cambio sin vuelta; 30000 queda por encima de lo usado. Antes hay que mirar el más alto publicado en cualquier canal (RP-24).
- **`targetSdk` 37 y el BOM** esperan a la 4 bis por la excepción de los campos de contraseña (`gradle/libs.versions.toml:8-9`) y por N-04. Subirlos en la parte 1 obligaría a repetir pruebas en un dispositivo dos veces.
- **`SettingsScreen.kt:829`** dice hoy «licencia Apache-2.0»: cambia en L-1, con `LICENSE`.
- **El enlace por versión** (RP-18) no puede entrar con `versionName` 2.1.3 (`app/build.gradle.kts:38`).
- **Las cabeceras en XML** van después de `<?xml …?>`; `check-manifest.sh` y los tests que leen recursos se pasan después de L-2.
- **F-Droid** necesita que la compilación entera salga de Gradle: hay que repasar qué pasos viven solo en `build-apk.yml`. Las capturas no salen del APK normal por `FLAG_SECURE`.
- **Sin el móvil del dueño**, las puertas de dispositivo pasan al emulador de la CI; lo que un emulador no da (arm64 real, el teclado del fabricante) se apunta como riesgo con nombre, no se da por probado.

## Revisión Doctor Rust PhD

- **`compile_error!` contra `panic = "abort"`:** comprobado en una copia (§1): compila con `unwind` y falla con `CARGO_PROFILE_DEV_PANIC=abort`. Cubre el perfil, las variables `CARGO_PROFILE_*` y `-C panic=abort`. Va en `nucleo/src/lib.rs`, antes de la 1.8. No toca la *feature* `prueba-abort`, que usa `std::process::abort`, no la estrategia de *panic*.
- **`rust-version = "1.100"`:** `cargo check --locked` pasa y `Cargo.lock` no cambia. Con la edición 2024, `cargo update` preferirá versiones compatibles con esa versión de Rust: es un efecto buscado.
- **`deny.toml`:** con `license = "GPL-3.0-only"` y sin excepción, `licenses FAILED`; con `exceptions = [{ crate = "clavero_nucleo", allow = ["GPL-3.0-only"] }]`, todo pasa. `unmaintained = "all"` y `unsound = "all"` pasan hoy. `exclude-dev`, los *targets* Android, los *bans* y los orígenes no se tocan (`nucleo/deny.toml:5-9`).
- **Las cabeceras en Rust:** dos líneas `//` antes de los `//!` del módulo son válidas. `Cargo.lock` no lleva cabecera. Después de L-2: `cargo fmt --check`, `clippy` y los tests.
- **`licencias-crates.sh`:** la elección no cambia (RP-19); solo el comentario de la línea 12. La salida tiene que seguir siendo igual al bloque `--- crates ---` de `NOTICE`.
- **Reproducibilidad de la `.so`:** el perfil ya ayuda (`lto = "fat"`, `codegen-units = 1`, `--remap-path-prefix`). Falta comprobar en la parte P que la ruta de `CARGO_HOME` no entra en el binario cuando la compilación corre en otra carpeta.
- **Sigue abierto de la auditoría:** AD-06 (Miri de `prim::kdf` en la CI) y AD-08 (`subtle` declarado y sin usar, `nucleo/Cargo.toml:38`), los dos en la 1.10.
- **No hay `unsafe` nuevo** en nada de lo decidido aquí.

## Textos para el Abogado Digital (revisión final)

1. **El aviso de «copia hecha»** (A.5): el título, los dos cuerpos, los dos «Más información» y el botón.
2. **Los dos textos de m-5:** `CORE_COPY_BODY` y `PASSWORD_CHANGE_REPLACE_COPIES`, con la redacción de la revisión.
3. **Los textos de A6** que ahora nombran la copia de la 3.0 (RP-3) y los demás del diálogo de la tarea 1.7, que ya estaban en la lista del plan.
4. **La segunda línea de la cabecera de los archivos**, sin la §7: «Copyright (C) 2026 Egt17baa. See LICENSE and NOTICE.» (RP-16).
5. **La cabecera de `NOTICE`** con los corchetes rellenos, con la fecha del día del cambio y no la de la fusión (RP-14), y sus dos frases delicadas: la del archivo de fuentes de cada versión y «the releases Clavero 1.0 to 2.1.3» (B.3, punto 10).
6. **Qué licencia se declara para el oráculo** y la línea que lo dice (RP-17).
7. **Los textos de O-6 y O-10 sin las menciones a la §7:** Licencias, Ajustes → Acerca de, `README.md:7` y `:9`, y el párrafo «Nombre» como recomendación.
8. **La línea del README sobre el asistente de IA** (R-3), sin modelo ni marca, y la de contribuciones (O-12).
9. **La regla O-8 de `CLAUDE.md`** con los tres ajustes de B.4.
10. **La declaración de O-1** y la cuestión del `Signed-off-by` (RP-15).
11. **Para el inicio de la parte P:** los países (ni GitHub ni F-Droid permiten excluirlos; D.1, punto 9); los metadatos de F-Droid; cómo se declara la consulta a `api.pwnedpasswords.com`; el aviso de las dos firmas si se llega a ese caso; `docs/PUBLICAR.md` nuevo; la sección «Claves de firma» de `SECURITY.md`.
12. **Para el inicio de la parte E:** los nombres de las paletas y de los estilos, el icono si cambia (anterioridades) y cualquier tipografía nueva (licencia).
13. **Para la parte 7:** la política (la licencia y el prefijo de la copia de la 3.0), la web, el manual, las notas de `v3.0.0` y el enlace al código de la versión.
