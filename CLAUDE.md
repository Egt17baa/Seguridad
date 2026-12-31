# Clavero (antes «Seguridad»): instrucciones para Claude

Clavero es una app Android (Kotlin y Compose, con el núcleo en Rust desde la 3.0) de seguridad y criptografía: bóveda, 2FA, cifrado de texto y archivos, y herramientas.

**Para empezar o retomar, la sesión principal lee `docs/agents/CURRENT.md`** (un subagente, solo si su encargo lo cita): dice la rama, la fase, la tarea en curso, los riesgos y dónde está cada documento. El registro (`docs/superpowers/handoff/sdd-3.0/progress.md`) y los planes no se leen enteros: se busca en ellos la decisión o la tarea que haga falta.

## Quién hace qué

El modelo y el esfuerzo de cada uno están en la cabecera de su archivo, en `.claude/agents/`.

| Papel | Agente | Qué hace | Escribe |
|---|---|---|---|
| Orquestador | la sesión principal | Entiende la petición, reparte, une, lleva el registro y habla con el dueño | sí |
| Director | `director` | Decide la arquitectura, resuelve conflictos y dudas, y aprueba los encargos y Rulings que tocan seguridad, formatos, FFI, dependencias o arquitectura, el cierre de cada fase, las revisiones finales y la puerta del APK | no |
| Implementador | `implementer` | Una tarea concreta, con sus tests | sí |
| Revisor | `security-ffi-reviewer` | Lee el diff y el código: seguridad, criptografía, FFI y memoria | no |
| Verificador | `verificador` | Revisa ejecutando: diferenciales, mutantes y tests propios, en su copia | solo en su copia |
| Segunda opinión | el revisor adversarial | Solo si ni el director lo ve claro, y en las puertas que él fije. No lo sustituye | no |
| Abogado Digital | `abogado` | Visto bueno al principio y al final | no |

- **Un agente nuevo por tarea,** no el mismo durante varias: arrastra todo lo anterior en cada paso. Se sigue con el mismo solo para su ronda de arreglos o si se quedó a medias.
- **Como mucho dos a la vez** en el trabajo normal, y nunca dos en los mismos archivos. Ningún agente lanza a otros. Lo que se resuelve con unas pocas órdenes no se delega.
- **El encargo** lleva el objetivo, las rutas con sus líneas, las decisiones que tocan (por su número) y cuándo está hecho. Rutas, no copias. A los que solo leen, el diff en un archivo.
- **No se repite** una revisión si el código no ha cambiado. Lo nuevo se revisa siempre, sobre el diff y no sobre el informe de su autor. **Ninguna revisión pasa a un modelo más débil** ni a menos esfuerzo que el de los revisores, tampoco las que lanza la sesión.
- **`general-purpose` no se usa** para lo que tiene agente propio: puede escribir en todo y arranca mucho más cargado. Para lo demás, solo con el motivo escrito en el encargo.
- Los trabajos pesados (Gradle, emuladores, medidas) no van a la vez si se estorban.

## Qué se carga según lo que se toca

Superpowers marca el proceso (diseño, plan, TDD, revisión, verificación). Las reglas de `.claude/rules/` entran solas al abrir un archivo de su zona, con las decisiones vigentes y las skills que tocan. Si vas a decidir algo de una zona sin abrir sus archivos, lee su regla antes. Si tocas varias, valen todas.

| Zona | Regla | Especialista |
|---|---|---|
| `nucleo/`, el puente JNI | `nucleo-rust.md` | Doctor Rust PhD y `experto-seguridad-cripto` |
| Bóveda, claves, formatos, copias, huella | `boveda-y-cripto.md` | `experto-seguridad-cripto` |
| Importar de otra app | `importar.md` | `experto-seguridad-cripto` |
| Kotlin, Compose, Android, herramientas | `android-e-interfaz.md` | Ingeniero Móvil Senior y `experto-seguridad-cripto` |
| CI, Gradle, firma, publicación | `ci-y-publicacion.md` | `experto-seguridad-cripto` |
| Textos visibles, privacidad, licencias | `textos-y-legal.md` | Abogado Digital, en su momento |
| Documentos internos sin efecto legal ni técnico | ninguna | ninguno |

Una skill de un plugin que no puedas invocar se lee en su `SKILL.md` (`find ~/.claude/plugins -path '*<skill>/SKILL.md'`).

**Si dudas de si algo afecta a la seguridad, afecta:** se aplica la revisión más exigente.

## Mínimo de seguridad, en toda tarea

- **(a) Entradas enormes (dueño, 3-11-2026):** en toda entrada de datos, topes antes de leer o reservar, lectura por partes con búferes acotados, nada de leer un archivo entero sin tope ni de analizar sin límite de profundidad o de número, y el trabajo largo fuera del hilo principal y cancelable.
- **(b) Carreras entre comprobar y usar (dueño):** se usa lo que se comprobó (una sola lectura), un bloqueo o un borrado a mitad no deja un resultado tardío, y los secretos se comparan en tiempo constante.
- **(c) Lo importado es dato hostil (dueño, 4-11-2026):** solo se muestra como texto plano y se guarda tal cual; nunca se ejecuta, se interpreta, se abre ni se convierte en enlace o en `Intent`; sin deserializar tipos del archivo.
- Sin secretos, datos personales ni contenido de la bóveda en registros, errores, nombres de archivo, commits o informes.
- Un riesgo de seguridad, un fallo de memoria o una ambigüedad del diseño se para y se dice; no se improvisa.
- **Detalles menores:** se arreglan todos, no se aplazan.

## Informes

Todo agente cierra con: **resultado, archivos, cambios, pruebas con su salida exacta, riesgos, decisiones pendientes y evidencias `archivo:línea`**. Sin copiar código, sin contar lo ya sabido y sin repetir el encargo. Un hallazgo de seguridad lleva toda la evidencia que haga falta para comprobarlo: eso no se recorta. Si la tarea tocó su zona, una sección breve con evidencias por especialista: «Revisión experto-seguridad-cripto» (siempre que haya código), «Revisión Ingeniero Móvil Senior» y «Revisión Doctor Rust PhD»; y, si hay textos, «Textos para el Abogado Digital (revisión final)».

## Antes de fusionar en `main`

Con todo terminado y sobre la rama entera, sin recortar ninguna:

1. La revisión de la rama entera y su ronda de arreglos.
2. El ataque a toda la app sobre ese código (decisiones (d) y (f), R32): archivos y copias importados, `SG1:` y `.sgenc`, QR, *intents* y componentes exportados, portapapeles, otras apps y carpetas compartidas, la copia del sistema, la red y TLS, el bloqueo y la huella, la memoria y la muerte del proceso. Lo hace un `verificador` nuevo, que entrega sus pruebas de concepto como un parche de tests que fallan; `implementer` los une y arregla, y el mismo atacante comprueba cada arreglo.
3. `code-review` y `security-review`.
4. La auditoría completa con `experto-seguridad-cripto`, `auditoria-seguridad-movil` y `auditoria-seguridad` y, si toca Rust, `revisar-codigo-rust` y `unsafe-ffi`.
5. La revisión final del Abogado Digital, con sus cambios aplicados.
6. La aprobación del director.

Si un arreglo posterior cambia el código, se revisa ese diff y, si toca una entrada atacada, se vuelve a atacar.

El PR, la fusión, la etiqueta, la firma y toda publicación son del dueño: nadie los hace sin que él lo pida.

## Nombre, identificador y Android

**Nombre:** la app se llama **Clavero** desde la 1.3.0 (antes «Seguridad»). Cambian el nombre visible, los textos, la política, la ficha, el README y los nombres de los APK publicados (`Clavero-<etiqueta>.apk`). **No cambian**, y `AppNameTest` lo comprueba:
- el paquete `app.seguridad` y el alias de la clave del Keystore;
- la etiqueta propia del portapapeles «Seguridad»;
- los nombres de los formatos (`seguridad-vault`, `seguridad-backup`, `SG1:`…) y los prefijos de las copias (`seguridad-auto-`, `seguridad-boveda-`, desde la 1.4.0, `seguridad-antes-de-importar-` y, desde la 2.0, `seguridad-antes-de-2-0-`);
- el nombre del repositorio, que el dueño puede cambiar si quiere.

**Identificador (dueño, 23-12-2026):** el `applicationId` es `io.github.egt17baa.clavero` desde la 3.0, y con él la autoridad del `FileProvider`; hasta la 2.1.x, `io.github.egt17baa.seguridad`. Con la clave de firma nueva, la 3.0 se instala al lado de la 2.x, como una app aparte, y lo guardado pasa con una copia de cada bóveda (`sdd-3.0/director-al-lado.md`, R28).

**Android (dueño, 23 y 24-12-2026):** la 3.0 pide Android 13 (`minSdk` 33) como mínimo; hasta la 2.1.x, Android 8. La 2.x se queda sin soporte al publicar la 3.0, y en los textos públicos no se dice nada de ello.

## Reglas del proyecto

- En los archivos y en los commits, fuera de `.claude/`, se escribe «el director», «el revisor» o «el atacante», nunca el nombre de un modelo (`PublishedFilesNameNoModelTest`). Los commits no llevan `Co-Authored-By` (dueño, 30-11-2026).
- **Privacidad del dueño (10-11-2026):** en el repositorio, en los commits y en los PR solo aparece su seudónimo, **Egt17baa**. Nunca su nombre, su correo, su usuario del ordenador, el modelo de su móvil o de su ordenador, las apps que usa, sus claves ni nada de su bóveda. Lo que manda para depurar (capturas, estructuras de pantalla de Maestro, registros) se lee en la sesión y se borra; no se sube. Los flujos y los tests usan solo datos de prueba públicos o inventados.
- **No romper datos existentes:** los formatos `SG1:`, `.sgenc`, `seguridad-vault` y `seguridad-backup` se leen para siempre. Desde la 1.3.1, por decisión del dueño (1-11-2026), los de CriptoPanel (`CP1:`, `.cpenc` y `criptopanel-vault`) no se leen y reciben el error genérico. Cualquier cambio de formato lleva tests con datos reales anteriores.
- **Lo que la app escribe se lee de vuelta en Android de verdad** (dueño, 27-12-2026; R82): todo archivo, texto o ajuste que Clavero escribe para volver a leerlo tiene que tener una prueba de ida y vuelta en ART, con el código de la app y contenido de verdad, en cada Android de la CI. La JVM no basta. Ningún formato nuevo, ni un cambio en quien lo escribe, se une sin ella, y `targetSdk` no sube sin ella en verde.
- **Solo primitivas estándar** (O-3 del Abogado, 3.0; hasta la 2.1.x, `javax.crypto` y Bouncy Castle). En el núcleo de Rust, las primitivas criptográficas (cifrados y AEAD, KDF, hashes, MAC, firmas, intercambio de claves, KEM y HPKE) son las de los crates de la lista aprobada (RustCrypto, dalek y `hpke`; `Cargo.lock` y `deny.toml`). `javax.crypto` solo para el Keystore. Bouncy Castle solo en los tests, como oráculo, y en el APK solo hasta la parte 7 de la 3.0 (salvo, si DC-4 lo decide, su módulo de ASN.1 para el bloqueo de eMudhra, con su atribución). Las construcciones estándar (HPKE, RFC 9180; X-Wing, del borrador que se sigue) se pueden componer sobre esas primitivas siguiendo su especificación (DC-3). Los esquemas estándar que no tienen un crate de esa lista (TOTP, RFC 6238; BIP-39; SLIP-0039) se escriben desde su especificación, sobre esas primitivas, y se prueban con sus vectores oficiales. Nada de criptografía propia: ningún algoritmo, modo ni construcción inventados. **Única excepción, solo para Twofish** (dueño, 22-12-2026; director, R14-2; dictamen `sdd-3.0/abogado-1.9bis-twofish.md`): el núcleo usa `nucleo/terceros/twofish-tablas/`, una copia del crate `twofish` 0.8.0 de RustCrypto con un solo cambio, en `src/lib.rs`, que calcula una vez por clave lo que el original repite en cada bloque. No cambia el algoritmo ni un byte del resultado, y las tablas las calculan las funciones del propio crate. La CI comprueba que la copia es el crate publicado más ese parche (`scripts/nucleo/comprobar-twofish.sh`), y los tests la comparan con el crate publicado. No sirve de precedente: otro algoritmo, otro cambio en la copia u otra versión del crate piden de nuevo la decisión del dueño y el dictamen del Abogado. La copia se retira, y se vuelve al crate de crates.io, cuando RustCrypto publique una versión que cumpla los objetivos O1 y O2 de `director-1.9-cascada.md`. Si RustCrypto publica un arreglo de seguridad de `twofish`, la copia se actualiza o se retira antes de la siguiente versión de Clavero.
- **Licencia de la app y de sus dependencias** (dictamen `sdd-3.0/abogado-3.0-gplv3.md` y su adenda, 19-12-2026, que sustituyen a O-2 del inicio de la 3.0 en lo que dice de la licencia de la app). Clavero se publica con licencia **GPL-3.0-only** desde el *commit* del cambio, con los términos adicionales de la sección 7 que están en `NOTICE`, los mismos que EgtKorin salvo el nombre; lo publicado antes, hasta la etiqueta `apache-2.0-final` (las versiones hasta la 2.1.3 incluidas), está disponible con Apache-2.0. Las dependencias tienen que ser gratuitas y compatibles con la GPL-3.0-only y, **por defecto, permisivas**: Apache-2.0 (también WITH LLVM-exception), MIT, BSD-2-Clause, BSD-3-Clause e ISC; para datos, CC BY y Unicode-3.0. Una dependencia *copyleft* compatible (LGPL-2.1, LGPL-3.0, GPL-2.0-or-later, GPL-3.0, MPL-2.0 sin «Incompatible With Secondary Licenses») entra solo con dictamen del Abogado Digital y decisión del dueño. Nunca entran: lo propietario o de pago, GPL-2.0-only, AGPL, SSPL, CDDL, EPL o EUPL sin licencia secundaria compatible, ODbL, OFL o CC BY-SA en código, cláusulas NC o ND, ni licencias con condiciones añadidas. En la `.so`, solo crates de crates.io, ningún crate de red y las licencias de `nucleo/deny.toml` (RA-1), donde la GPL-3.0-only solo se permite, por nombre, al crate propio; cada crate que entra se atribuye en el mismo PR (`NOTICE`, `app/src/main/assets/licenses/` y Licencias; O-4 del inicio), con la biblioteca estándar de Rust y las piezas del NDK. La única excepción a «solo crates de crates.io» es `nucleo/terceros/twofish-tablas/` (regla anterior). Ese directorio y su parche, `nucleo/terceros/twofish-tablas.patch`, también en lo que ha escrito Egt17baa, llevan la licencia del original, MIT OR Apache-2.0, sin los términos adicionales de la sección 7; Clavero los usa con la Apache-2.0. Conservan sus dos licencias y dicen qué se ha cambiado. El cambio no se ofrece a RustCrypto (dueño, 22-12-2026); ninguna licencia obliga a hacerlo. Cada archivo propio de código o de configuración que admite comentarios (`.kt`, `.kts`, `.rs`, `.java`, `.aidl`, `.gradle`, `.c`, `.h`, `.cpp`, `.js`, `.py`, `.sh`, `.bash`, `.yml`, `.yaml`, `.toml`, `.properties`, `.pro` y `.xml`, y los que empiezan por `#!`) empieza con `SPDX-License-Identifier: GPL-3.0-only` y `Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.`, idénticas a las de EgtKorin, y la CI lo comprueba (`scripts/check-cabeceras.sh`). Los demás archivos propios (los documentos, el JSON, las listas de datos, los *assets*, los recursos de los tests, `.gitignore`, `Cargo.lock`…) no la llevan y quedan cubiertos por `LICENSE` y `NOTICE`, pero ninguno puede declarar otra licencia SPDX, y la CI falla con un tipo de archivo que no conoce, hasta que se clasifica. Las excepciones tienen nombre en ese script: los archivos de Gradle, lo de terceros, el registro de `docs/` y el oráculo de los tests, que es la copia del código de la `v2.1.2` que hace `scripts/nucleo/copiar-oraculo.sh` y se publica con la GPL-3.0-only como el resto (ese código, tal como está en la etiqueta `v2.1.2`, sigue disponible con Apache-2.0). La etiqueta `apache-2.0-final` no se borra ni se mueve (`scripts/check-etiqueta-licencia.sh`). **Nunca se copia código**, tests ni archivos de prueba de otras apps ni de otros importadores, aunque su licencia lo permita.
- **Traer archivos de EgtKorin** (dueño, 19-12-2026; las dos apps son GPL-3.0-only y del mismo titular). Un archivo propio de EgtKorin puede entrar en Clavero con su cabecera tal cual, que es la misma. Condiciones: el commit dice de qué commit de EgtKorin sale; lo que el archivo traiga de terceros se atribuye en el mismo PR (`NOTICE`, `assets/licenses/` y Licencias); no entran sus archivos de datos propios (Apache-2.0) ni sus listas de terceros sin dictamen del Abogado; no entra nada que rompa la regla de primitivas ni las del puente (códigos y no frases, `RegisterNatives`), y pasa por las revisiones de siempre. EgtKorin no se toca desde este repositorio: lo que haya que cambiar allí se le pregunta al dueño.
- Red: solo `api.pwnedpasswords.com`, con el cliente que bloquea los certificados de eMudhra. Sin logs con datos. `FLAG_SECURE` en toda la app.
- Interfaz en español.
- **Nombres de otras apps** (1.4.0): en el texto visible de la app, solo en la pantalla de importar (`imports/ImportTexts.kt`); en lo publicado, solo en el README, en las notas de la versión de GitHub (R31) y en el capítulo de importar del manual en PDF de la web (decisión del dueño y visto bueno del Abogado, 1-12-2026; solo en ese capítulo, los mismos nombres que `imports/ImportTexts.kt`, con la línea de marcas, sin logotipos ni comparaciones), para decir qué formato se lee, sin logotipos y con la línea de marcas; nunca en la ficha de Google Play ni en sus «Novedades». **Nunca se copia código**, tests ni archivos de prueba de otras apps ni de otros importadores: los lectores se escriben desde la documentación pública.

## Compilar y probar

```bash
export ANDROID_HOME=/opt/android-sdk     # en las sesiones en la nube, donde esté instalado el SDK (a veces /home/user/android-sdk)
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:checkLicense :app:checkFragmentVersion :app:checkAssets :app:checkCrateLicenses --no-daemon --max-workers=1
./gradlew -p jvm-check test --no-daemon --max-workers=1   # el wrapper (Gradle 9.9), nunca un gradle instalado (R29): un Gradle 8 falla la verificación de dependencias
(cd nucleo && cargo fmt --check && cargo clippy --all-targets --all-features -- -D warnings && cargo test --locked)   # 3.0: el núcleo de Rust; los tests de la JVM usan su .so de linux (tarea cargoHost). Es el mínimo: antes de unir, la lista de nucleo-rust.md
```
