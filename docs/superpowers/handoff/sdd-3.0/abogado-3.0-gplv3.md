# Clavero 3.0: cambio de licencia de Apache-2.0 a GPL-3.0-only (dictamen del Abogado Digital)

- **Fecha de referencia:** 19-12-2026. Rama revisada: `ccr-ad702c64-hbv0n0`; `main` en `0df4ac9` (PR #31, parte 0 de la 3.0).
- **Emisor:** el Abogado Digital del proyecto (skills `despacho-digital` y `propiedad-intelectual-ia`; `regulacion-digital-ue` solo para la responsabilidad, §6). Es un borrador profesional y no sustituye la firma de un abogado colegiado.
- **Encargo:** la decisión de Egt17baa (19-12-2026): «Ahora este proyecto va a ser GPLv3 only en vez de Apache 2 desde la V3». También su decisión del mismo día: «EgtKorin ahora va a ser GPLv3 only». Y su objetivo de que Clavero sea, en todo lo posible, 100 % compatible con EgtKorin.
- **Modelo:** la solución que EgtKorin ya aplicó en su rama de trabajo `claude/android-antimalware-app-mzchz4` (`b26a714`), leída en solo lectura (`/home/user/egt17baa/egtkorin-rama`). Su `main` sigue con Apache-2.0. Su dictamen es `docs/legal/dictamenes/2026-12-11-cambio-a-gpl-3.0-only.md` (de aquí en adelante, «el dictamen de EgtKorin»).
- **Solo lectura:** este archivo es lo único que se ha escrito. No se ha tocado nada de EgtKorin.

## 1. Veredicto

**Se puede, con cambios (O-1 a O-14).**

- **Puede cambiarla él solo.** Egt17baa es el único titular que consta, y todo lo que lleva hoy el APK y la `.so` es compatible con GPL-3.0-only.
- **Lo ya publicado no cambia.** Todo lo publicado con Apache-2.0 sigue con esa licencia para siempre: las versiones 1.0 a 2.1.3 y también los *commits* de la 3.0 que ya están en GitHub (partes 0 y 1).
- **No basta con cambiar `LICENSE`.** El cambio lleva un `NOTICE` nuevo y los términos de la §7. Lleva también cabeceras, los avisos legales en la app, el código fuente de cada versión y la regla de dependencias nueva. Además hay que ajustar la puerta de `cargo-deny`, que hoy rechazaría el crate propio con la licencia nueva.
- **Se copia lo de EgtKorin donde se pueda.** Los textos, los términos y la forma se alinean con EgtKorin (§5). Así, las dos apps del mismo titular quedan coherentes y el código puede pasar de una a otra en los dos sentidos (§4.3).

| Cuestión | Respuesta |
|---|---|
| ¿Puede el dueño cambiar la licencia él solo? | **Sí** (§2.1). |
| ¿Qué pasa con lo publicado con Apache-2.0? | **Sigue con Apache-2.0 para siempre**, sin poder revocarlo (Apache-2.0 §2). Afecta a las versiones 1.0 a 2.1.3 y a todo *commit* público anterior al cambio, incluidas las partes 0 y 1 de la 3.0 (§2.2). |
| Dependencias del APK y de la `.so` | **Todas compatibles** (§3). |
| Google Play | **Se puede publicar.** No hace falta dar la clave de firma: un APK que se descarga aparte no es un «User Product» (§4.1). |
| La regla O-2 | **Se mantiene la preferencia por las licencias permisivas.** El *copyleft* compatible solo entra con dictamen y con decisión del dueño (§4.2, texto en O-8). |
| EgtKorin | **Las dos apps serán GPL-3.0-only:** el código puede ir de una a otra en los dos sentidos si se cumple la GPL (§4.3). |

## 2. Titularidad y efecto sobre lo publicado

### 2.1 ¿Puede el dueño cambiar la licencia él solo?

**Sí.** Para licenciar con otra licencia hay que ser titular de los derechos de explotación de lo que se licencia (arts. 17 y 43 TRLPI) o tener permiso de quien lo sea. Lo he comprobado en el historial: `git log --format='%an' | sort | uniq -c` da 519 *commits* con dos autores, Egt17baa (222) y la identidad del asistente de IA con el que trabaja (297, con la dirección de su proveedor). Además hay 26 *commits* de fusión, hechos con el botón de la web, cuyo *committer* es GitHub. No hay ningún tercero: ni *pull requests* de otras personas ni *forks* integrados. Las líneas `Co-Authored-By` también nombran solo al asistente, no a personas. No copio aquí ni nombres ni direcciones.

El material es de tres clases, como en el dictamen de EgtKorin (§4.1), y la conclusión es la misma:

1. **Lo que hizo el dueño:** las decisiones, los diseños que aprobó, las revisiones y las fusiones. Es suyo (arts. 5.1, 96 y 97.1 TRLPI), y firma con seudónimo (art. 6.2 TRLPI).
2. **Lo que generó el asistente por encargo del dueño.** Hay dos lecturas posibles, y las dos dejan cambiar la licencia:
   - **(a)** La dirección humana es suficiente: los diseños, los planes, las decisiones con nombre, la selección y la revisión de cada PR, todo documentado en `docs/superpowers/`. Entonces hay creación intelectual propia del dueño (art. 96.2 TRLPI; TJUE C-5/08 *Infopaq* y C-145/10 *Painer*).
   - **(b)** No es suficiente. Entonces esa parte no es obra protegida y nadie puede oponerse.

   La herramienta no es autora, porque el autor tiene que ser una persona natural (art. 5.1 TRLPI). Su proveedor cede al usuario lo que pudiera tener sobre los resultados, según sus condiciones de uso. La identidad del asistente en los *commits* dice qué herramienta los escribió; no indica un coautor.
3. **Material de terceros:** las dependencias, las listas de palabras, los textos de licencias y `gradlew` / `gradlew.bat` (de Gradle, que llevan `SPDX-License-Identifier: Apache-2.0`). Conservan su licencia y el cambio no los toca.

**El matiz de la lectura (b)** es el mismo que en EgtKorin. Si una parte no fuera obra, la GPL no se podría hacer valer frente a quien la copiara para un producto cerrado. Eso solo debilita el *copyleft*; no expone al dueño a nada. La documentación del proceso que ya guarda el repositorio refuerza la lectura (a).

**Forma (O-1):** la PR del cambio la fusiona Egt17baa con la declaración del titular.

### 2.2 Lo ya publicado con Apache-2.0

- **No se puede revocar.** Apache-2.0 §2 da una licencia «perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable». Quien tenga u obtenga una versión anterior al *commit* del cambio la puede usar con Apache-2.0, también en un producto cerrado.
- **Alcance en Clavero.** Es mayor que en EgtKorin, que no había publicado ninguna APK:
  - las *releases* `v1.0.x` a `v2.1.2`, con sus APK, y la etiqueta `v2.1.3`, cuya *release* está sin archivos;
  - todo el historial público de `main` hasta `0df4ac9`, que incluye la **parte 0 de la 3.0**;
  - lo que ya está subido a `origin/ccr-ad702c64-hbv0n0`, que incluye la **parte 1**.

  «Desde la V3» quiere decir, en la práctica, **desde el *commit* que cambia `LICENSE`**, no desde la primera línea de la 3.0. No se gana nada reescribiendo el historial, y además se borraría la prueba de la autoría.
- **Los arreglos urgentes desde `v2.1.3`** (base de cualquier arreglo mientras dure la 3.0) se hacen sobre un árbol con Apache-2.0. Si alguna vez sale una 2.1.4, el dueño decide si sigue con Apache-2.0 o pasa a GPL. Con lo que dice O-3, lo natural es que siga con Apache-2.0 y que lo diga su NOTICE (R-6). Un arreglo escrito para la 3.0 y llevado a la 2.1.x queda también con Apache-2.0. Lo puede hacer, porque es el titular; es una doble licencia de ese trozo.
- **La etiqueta `apache-2.0-final`, igual que en EgtKorin (O-3).** Marca el último *commit* con Apache-2.0, que es el padre del *commit* del cambio, y se cita en `NOTICE` y en el README. **Tiene que existir en `origin` antes de fusionar.** En EgtKorin, su dictamen lo detectó (adenda, «Precondición que no se cumple todavía»), y hoy `git ls-remote --tags origin` solo devuelve `lists-current`: la etiqueta sigue sin estar. Clavero no debe repetir ese error, porque se afirmaría un hecho falso.

## 3. Compatibilidad de las dependencias con GPL-3.0-only

Criterio: la FSF considera compatibles con la GPLv3 las licencias Apache-2.0, MIT/Expat, BSD-2/3-Clause, ISC, NCSA y Unicode, en una sola dirección (*GPL-compatible free software licenses*, gnu.org/licenses/license-list). La Apache-2.0 es compatible con la GPLv3, aunque no con la GPLv2. Los archivos de datos que se leen en ejecución desde `assets/` son un agregado (GPLv3 §5, último párrafo).

| Componente | Licencia (la elegida) | ¿Compatible? | Nota |
|---|---|---|---|
| Kotlin, kotlinx.*, AndroidX, Compose, Material 3, Guava ListenableFuture, JetBrains Annotations, JSpecify, OkHttp, Okio, ZXing y ZXing Android Embedded | Apache-2.0 | Sí | Los §4(a), (b) y (d) de Apache siguen obligando. El NOTICE de ZXing (Barcode4J) se conserva. |
| Bouncy Castle (en el APK hasta la parte 7) | MIT | Sí | |
| La biblioteca estándar de Rust 1.100.1 y sus crates (addr2line … std_detect) | Apache-2.0 (y MIT) | Sí | |
| `compiler_builtins` y libm | MIT AND Apache-2.0 WITH LLVM-exception | Sí | La excepción solo da más permisos. |
| `memchr` | MIT | Sí | |
| Tablas de Unicode de la biblioteca estándar | Unicode-3.0 | Sí | La FSF la tiene por libre y compatible. |
| libunwind y los *builtins* de LLVM del NDK | Apache-2.0 WITH LLVM-exception; NCSA y MIT en las partes antiguas | Sí | NCSA es compatible (FSF). |
| Los crates de RustCrypto de la parte 1, `jni`, `jni-sys`, `zeroize`, `log`, `thiserror` y los demás | Apache-2.0 (MIT en `bytes` y `combine`) | Sí | |
| `blake3` y `constant_time_eq` | Apache-2.0 (elegida entre CC0 y otras) | Sí | |
| `subtle` | BSD-3-Clause | Sí | |
| Código de `polyval` adaptado de BearSSL y de HPCrypt | MIT; Apache-2.0 y MIT | Sí | |
| Listas BIP-39 (inglés y español) y SLIP-0039 | MIT | Sí | Son datos; se conservan los avisos. |
| Lista larga de la EFF | CC BY 3.0 US | Sí, como agregado | Archivo separado en `assets/` que se lee en ejecución, no se compila en el código. La FSF declara compatible la CC BY 4.0; la 3.0 US no está en su lista, pero aquí no hace falta, porque no se combina con el código (GPLv3 §5, último párrafo). Se siguen dando la atribución y la nota del cambio (la columna de dados), sin medidas técnicas que restrinjan (CC BY 3.0 §4(a)). |
| Contornos de Liberation Serif Bold en el icono | SIL OFL 1.1 | Sí | Solo es el dibujo de unos glifos en un logo; la fuente no va en la app. Según la FAQ de la OFL, un logo hecho con una fuente OFL no queda bajo la OFL. Los archivos del icono pasan a GPL-3.0-only, con la reserva de marca de O-4 (e). |
| La plataforma Android (`android.jar`, bionic) | — | Sí | Excepción de *System Libraries* (GPLv3 §1). |
| Herramientas que no van en el APK: R8 (GPL con *Classpath Exception* y LGPL), JUnit (EPL), `cargo-ndk`, las macros procedurales, `cc`, `static_assertions` y `proptest` | Varias | No influyen | No se distribuyen, y el §1 excluye de la «Corresponding Source» las herramientas generales que se usan sin modificar. |

**Sin casos dudosos que impidan el cambio.** Solo hay dos puntos que conviene vigilar:

1. **La EFF.** Su lista tiene que seguir siendo un archivo aparte. Si alguna vez se metiera dentro del código (en una constante de Kotlin o de Rust), habría que repasarla.
2. **Una Apache-2.0 con NOTICE.** Todo componente Apache-2.0 que traiga un NOTICE lo tiene que seguir llevando dentro de la obra GPL. Eso no cambia, y el término (b) de O-4 lo refuerza.

## 4. Google Play, la regla de licencias y EgtKorin

### 4.1 Google Play, la firma y la marca

- **El titular no está obligado por su propia licencia** (GPL FAQ, `#DeveloperViolate`). Hoy todo el código de terceros es permisivo, así que, en sentido estricto, ninguna obligación de la GPL ata al dueño cuando publica en Play. Aun así, conviene cumplir la GPL como si le obligara, como en EgtKorin (§4.6 de su dictamen):
  - el día que entre código GPL de otro autor, o de una contribución, la GPL sí le obligará para esa parte;
  - la exención del control de exportaciones descansa en que el código sea público (`docs/PUBLICAR.md`, §3);
  - quien redistribuya necesita que la cadena esté completa.
- **El código fuente correspondiente (§6).** El APK de GitHub y el AAB de Play se acompañan de la etiqueta `vX.Y.Z` y de un archivo de fuentes adjunto a la *release*, como en EgtKorin. La ficha y la app llevan el enlace al código. Todo eso se mantiene mientras se ofrezca ese binario (§6(d) y FAQ `#SourceAndBinaryOnDifferentSites`). Los crates y los artefactos Maven que fijan `Cargo.lock` y `verification-metadata.xml` son programas libres disponibles en general, así que no hace falta meterlos en el archivo. Con Play App Signing, Google vuelve a firmar y parte el AAB, pero la fuente correspondiente es la misma.
- **«Installation Information» (§6, párrafos finales).** Solo se exige cuando la obra se transmite «in, or with, or specifically for use in, a User Product» como parte de la transmisión de la posesión del aparato. Un móvil es un *User Product*, pero un APK que el usuario descarga aparte, de GitHub o de Play, no se transmite con el aparato. **No hay que publicar la clave de subida ni la de firma de Play.** Además, el usuario puede instalar una versión modificada con su propia clave, con otro `applicationId` o desinstalando antes.
- **Las condiciones de Play para el usuario.** No chocan con la GPL mientras el dueño sea el único titular del código GPL. Si entra código GPL de otros, Play sigue siendo viable en la práctica, pero el §10 («no further restrictions») pide repasarlo. Por eso las contribuciones van en O-12.
- **La marca.** La GPLv3 no da derechos de marca y el §7(e) permite decirlo. Los términos (c), (d) y (e) de O-4 sustituyen al párrafo «Nombre» del README. La búsqueda de anterioridades de CLAVERO (pendiente 7 del dueño) sigue igual.
- **La ficha.** «Código abierto (GPL-3.0)» es exacto. No hay que añadir nada más, y la ficha no nombra otras apps (O-10).

### 4.2 La regla O-2: ¿permisivas o *copyleft* compatible?

Con la app en GPL-3.0-only, las licencias LGPL-2.1/3.0, GPL-3.0, GPL-2.0-or-later y MPL-2.0 sin «Incompatible With Secondary Licenses» ya no son jurídicamente incompatibles. **Aun así, recomiendo seguir prefiriendo las permisivas y abrir solo una puerta controlada.** Las razones son estas:

1. **Mantener la libertad de licenciar.** Mientras todo el código sea del dueño o tenga licencia permisiva, él puede ofrecer cualquier parte con otra licencia: para una 2.1.x con Apache-2.0, para un tercero o para una versión futura de la GPL (con «only» no hay actualización automática). Con un componente GPL de otro autor, esa parte queda atada a la GPL para siempre.
2. **Menos obligaciones propias.** Con *copyleft* de terceros, las obligaciones de la GPL obligan de verdad al dueño (fuente, avisos, §10), también en Play.
3. **Coherencia con EgtKorin.** `check_direct_licenses.py` (`USABLE = {"MIT", "Apache-2.0"}`) sigue exigiendo licencias permisivas para las dependencias de código. Su ampliación al *copyleft* (decisión 6 de su titular) es solo para **datos**, con condiciones y con la fuente de cada lista compilada.

**Siguen prohibidas siempre**, porque la FSF las tiene por incompatibles o porque no son libres:

- GPL-2.0-only;
- AGPL (solo se combina por módulos y no se puede pasar a GPL);
- SSPL;
- CDDL, y EPL o EUPL sin una licencia secundaria compatible;
- ODbL;
- OFL o CC BY-SA en código;
- cualquier cláusula NC o ND;
- las licencias propias con obligaciones añadidas;
- lo propietario o de pago.

**Se mantiene «no copiar código de otras apps».** Las razones son la independencia de los lectores, las marcas y el punto 1. Ahora sería legal copiar de Bitwarden, Aegis o 2FAS, que son GPL, pero sigue sin hacerse sin una decisión del dueño, y el README debe dejar de decir que esas licencias son incompatibles (O-10). La regla de primitivas (O-3 del inicio) y la de los crates de red no cambian. El texto nuevo está en O-8.

### 4.3 EgtKorin: las dos con GPL-3.0-only

**Corrijo lo que habría valido con EgtKorin en Apache-2.0, que ya no aplica.** Las dos apps serán GPL-3.0-only y tienen el mismo titular, así que el código puede ir **en los dos sentidos**:

- **De EgtKorin a Clavero, y de Clavero a EgtKorin:** se puede, si se cumple la GPL-3.0-only:
  - se conservan los avisos de *copyright* y la cabecera SPDX de cada archivo;
  - se ajusta la línea que remite al `NOTICE` del proyecto de destino;
  - y lo que el archivo traiga de terceros lleva su atribución al `NOTICE` y a la pantalla de licencias del otro.
- **Mismo titular:** Egt17baa puede pasar su propio código entre las dos sin ninguna condición, porque el titular no está obligado por su licencia. La cadena solo importa para lo que sea de terceros.
- **Lo que no puede pasar sin revisarlo:**
  - lo que en una de las dos siga con otra licencia: los datos propios de EgtKorin (`data/…`, Apache-2.0, que pueden entrar en Clavero conservando su licencia y su aviso) y las listas de terceros de EgtKorin, cada una con su licencia (CERT Polska, con sus condiciones propias, y las CC BY 4.0, MIT y BSD-2-Clause, con su atribución);
  - una contribución de un tercero, cuando se admitan: solo se puede ofrecer con GPL-3.0-only. Las dos tienen hoy «no se aceptan contribuciones externas».
  - el código de la 3.0 llevado a una 2.1.x con Apache-2.0, o a `main` de EgtKorin mientras siga con Apache-2.0: solo lo puede hacer el titular, como doble licencia de su propio código.
- **Los formatos son compatibles con cualquier licencia.** La interoperabilidad de formatos (`SG1:`, `seguridad-vault`, los de EgtKorin…) no depende de la licencia. Las ideas, los formatos de archivo y las funcionalidades no se protegen (art. 96.4 TRLPI; TJUE C-406/10 *SAS Institute*). La compatibilidad del 100 % de los formatos se puede conseguir aunque las apps tuvieran licencias distintas.

## 5. Qué copiar de EgtKorin y qué no

| Pieza de EgtKorin | ¿Se copia en Clavero? | Por qué |
|---|---|---|
| `LICENSE` con el texto literal de la GPL-3.0 de gnu.org | **Tal cual** (O-2) | Para que GitHub y las herramientas lo reconozcan. Sin traducirla ni cambiarla. |
| Cabecera de `NOTICE`: «Copyright (C) 2026 Egt17baa», la declaración GPL-3.0-only, «WITHOUT ANY WARRANTY … sections 15 to 17», dónde está la licencia y la fuente correspondiente de cada `vX.Y.Z` | **Tal cual, cambiando el nombre** (O-3) | Coherencia y avisos apropiados. |
| La frase de las versiones anteriores con `apache-2.0-final` | **Tal cual, con el *commit* y la fecha de Clavero y la mención de 1.0 a 2.1.3** (O-3) | Mismo nombre de etiqueta en los dos repositorios. |
| Términos de la §7, (b) a (e), sin (a) ni (f) | **Tal cual, cambiando los nombres a «Clavero» y sus iconos** (O-4) | Las mismas razones que su §4.7: el riesgo de que alguien publique un «Clavero» con *malware* es el mismo. |
| Cabeceras `SPDX-License-Identifier: GPL-3.0-only` y «Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.», con una comprobación que falle si faltan | **Tal cual** (O-5) | El §7 pide el aviso en los archivos. Además, así un archivo que pasa de una app a otra lleva su licencia encima. La comprobación se escribe en Kotlin o como script, sin copiar `check_spdx_headers.py` a ciegas: Clavero tiene otras extensiones y otras excepciones. |
| `LICENSES/Apache-2.0.txt` en la raíz | **Sí** (O-2) | `LICENSE` deja de tener el texto de Apache. El texto sigue en `app/src/main/assets/licenses/apache-2.0.txt`, pero en el repositorio también hace falta, para las versiones anteriores y las dependencias. |
| El archivo de fuentes de cada *release* (`git archive` de la etiqueta, con su `.sha256`, `LICENSE.txt` y `NOTICE.txt`) | **Sí, adaptado** (O-7) | En Clavero tiene que adjuntarse **antes** de publicar la *release*, por la inmutabilidad de las *releases* (lo que pasó con la `v2.1.3`; `docs/PUBLICAR.md` §2 y §3.7). |
| La pantalla de licencias: el texto de introducción, la GPL completa, el NOTICE, «Código fuente de esta versión: …» y la versión | **Sí, con los textos alineados** (O-6) | Avisos legales apropiados (§0 y §5(d)). |
| La sección «Licencia» del README | **Sí, adaptada** (O-10) | |
| La frase sobre la IA en el README | **Adaptada, sin nombrar el modelo ni la marca** (R-3) | Regla del proyecto (`PublishedFilesNameNoModelTest`). Basta con «con ayuda de un asistente de IA». |
| «Los datos propios siguen con Apache-2.0» (opción A) | **No hace falta** | Clavero no tiene archivos de datos propios. Lo que hay en `assets/` es de terceros (EFF, BIP-39, SLIP-0039), y la lista de contraseñas comunes es una constante del código (`health/Health.kt:20`), que pasa a GPL. Si un día se publican especificaciones o vectores de formato para que otros los usen, se valora darles Apache-2.0 (R-4). |
| `cargo-about`, `third_party_licenses.py` y `LICENSES/third-party-*.txt` | **No** | Clavero ya tiene su propio sistema, revisado en las puertas de las partes 0 y 1: `checkCrateLicenses`, `CrateLicensesTest`, `assets/licenses/` y el barrido de cabeceras. Cambiarlo ahora añade una herramienta y no aporta nada. |
| `check_direct_licenses.py` | **No** | `deny.toml`, `checkLicense` y `checkCrateLicenses` ya cubren lo mismo y más. |
| Ampliación al *copyleft* de los datos (su §6) | **No por ahora** | Clavero no tiene ninguna fuente de datos que lo necesite. O-8 deja la puerta con dictamen. |
| El DCO | **Solo si se admiten contribuciones** (O-12) | Las dos tienen hoy «no se aceptan contribuciones externas». |

## 6. Riesgos y obligaciones nuevas para el dueño

- **Lo anterior queda con Apache-2.0.** Cualquiera puede cerrar una copia hecha desde `v2.1.3` o desde `0df4ac9`, y es irreversible. Se acepta como riesgo con nombre.
- **El *copyleft* es más débil en lo que no es obra** (§2.1(b)). Bajo, y se mitiga documentando la dirección humana, como ya se hace.
- **«only» no se actualiza sola.** Una GPLv4 no aplicará sin una decisión nueva del titular, y no se puede usar código GPL-2.0-only. Es su decisión, y se acepta.
- **Las obligaciones al publicar** (O-7): la etiqueta y el archivo de fuentes en cada *release*; no borrar ni mover nunca una etiqueta `v*` publicada; el enlace al código en la ficha y en la app, mientras se ofrezca el binario.
- **Las contribuciones de terceros:** sin un acuerdo, entran con GPL-3.0-only y quitan al dueño la libertad del §4.2.1 sobre esa parte (O-12).
- **La responsabilidad.** No cambia con la licencia:
  - el proyecto queda fuera de la Directiva (UE) 2024/2853 (art. 2.2), como software libre fuera de una actividad comercial;
  - la CRA tampoco aplica sin actividad comercial;
  - las exenciones de los §15 y §16 se aplican «to the extent permitted by applicable law» (§17), y en España no cubren el dolo (art. 1102 CC);
  - hay que revisarlo si un día hay ingresos.
- **El control de exportaciones** no cambia, mientras el código siga siendo público (`docs/PUBLICAR.md` §3).

## 7. Obligaciones (O-n)

**O-1. El acto del titular.** El cambio entra en un PR propio (o en el de la parte que esté en curso), fusionado por Egt17baa, con esta declaración en la descripción:

> «Como único titular de los derechos de Clavero, cambio la licencia del proyecto de Apache-2.0 a GPL-3.0-only desde este *commit*. Lo publicado antes sigue con Apache-2.0.»

Es mejor que el *commit* del cambio lleve `Signed-off-by: Egt17baa`. Desde ese *commit*, todo lo que se fusione entra con GPL-3.0-only; lo que llegue tarde con una cabecera de Apache lo para O-5.

**O-2. Los textos de las licencias.**
- `LICENSE` pasa a ser el texto **literal e íntegro** de la GPL-3.0 (gnu.org/licenses/gpl-3.0.txt, en inglés, con su «How to Apply»), byte a byte igual que el de EgtKorin.
- El texto de Apache-2.0 pasa a `LICENSES/Apache-2.0.txt` (igual que en EgtKorin) y se queda en `app/src/main/assets/licenses/apache-2.0.txt`.
- Se añade `app/src/main/assets/licenses/gpl-3.0.txt`, idéntico a `LICENSE`, con un test que lo compare.

**O-3. La cabecera de `NOTICE`.** Sustituye a las tres primeras líneas del archivo actual, alineada con EgtKorin (el texto de abajo, en inglés, como el `NOTICE` actual). Todo lo que sigue («It includes third-party components…», el bloque de Rust y «--- crates ---») se queda igual.

```
Clavero (formerly Seguridad)
Copyright (C) 2026 Egt17baa

Clavero is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, version 3 of the License only (SPDX: GPL-3.0-only).

Clavero is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
A PARTICULAR PURPOSE. See sections 15 to 17 of the GNU General Public License.

You should have received a copy of the GNU General Public License along with
Clavero (the file LICENSE, also shown in the app under Ajustes > Acerca de >
Licencias). If not, see <https://www.gnu.org/licenses/gpl-3.0.html>.

Source code: https://github.com/Egt17baa/Seguridad. The Corresponding Source of
each app release vX.Y.Z is its tag and the source archive attached to it.

Versions published before [fecha de la fusión] (up to commit [hash], tag
apache-2.0-final), including the releases Clavero 1.0 to 2.1.3, were released
under the Apache License, Version 2.0, and remain available under it. The text
of the Apache License 2.0, which also applies to the Apache-licensed components
listed below, is in LICENSES/Apache-2.0.txt.
```

La etiqueta anotada `apache-2.0-final` se pone en el padre del *commit* del cambio y **se sube a `origin` antes de fusionar**. Los corchetes se rellenan ese día.

**O-4. Los términos adicionales de la §7.** Van en una sección nueva de `NOTICE`, justo después de la cabecera, igual que en EgtKorin, con (b) a (e) y sin (a) ni (f):

```
Additional terms (GNU GPL version 3, section 7)
-----------------------------------------------
These terms supplement the GNU GPL version 3 for the material written for
Clavero by its copyright holder, as allowed by section 7 of that License:

(b) Every copy and every modified version must preserve, in this NOTICE file
    and in the app's Appropriate Legal Notices, the copyright notice, these
    additional terms, and the third-party notices and attributions that apply
    to the material it contains. Notices may be added.
(c) The origin of the material must not be misrepresented: a modified version
    must be marked in a reasonable way as different from the original and must
    not be presented as Clavero as released by Egt17baa.
(d) The names "Egt17baa" and "Clavero" may not be used for publicity purposes
    to promote or endorse a modified version without prior written permission.
(e) No rights are granted under trademark law to use the name "Clavero" or
    its icons, current or former.
```

Un nombre de paquete o un `applicationId` distinto para las versiones modificadas no se puede imponer como término: sería una «further restriction» que se puede quitar (§7, penúltimo párrafo). Se queda como recomendación del README (O-10).

**O-5. Las cabeceras y su comprobación.** Cada archivo de código y de configuración propio empieza con las mismas dos líneas que en EgtKorin, en el estilo de comentario de cada lenguaje:

```
// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
```

Se aplica a Kotlin, Rust, Kotlin Script, los scripts de shell y de Python, los XML y los YAML propios. Las excepciones con nombre:
- `gradlew` y `gradlew.bat` (de Gradle; se quedan con Apache-2.0);
- los archivos de terceros de `assets/` y `assets/licenses/`;
- los vectores y los archivos de prueba que no son del proyecto.

Una comprobación en la CI falla si un archivo propio no tiene esa cabecera o si declara otra licencia.

**O-6. Los avisos legales apropiados en la app (§0 y §5(d)).** El texto se alinea con `licenses_intro` de EgtKorin:

- En `LicensesScreen.kt`, el texto de arriba («Clavero solo usa componentes de código abierto con licencia libre y gratuita.») se sustituye por:
  > «Clavero es software libre con la Licencia Pública General de GNU, versión 3 (GPL-3.0-only), y se ofrece sin ninguna garantía, en la medida en que lo permita la ley aplicable (secciones 15 y 16 de la licencia). Aquí están su aviso legal (NOTICE), el texto completo de la licencia y las licencias y avisos del código y de los datos de terceros que usa.»
- La primera entrada de la lista es Clavero:
  - nombre: «Clavero»;
  - licencia: «GPL-3.0-only»;
  - URL: el repositorio;
  - asset: `gpl-3.0.txt`;
  - nota: «© 2026 Egt17baa. Términos adicionales de la sección 7 en NOTICE. Las versiones hasta la 2.1.3 se publicaron con la licencia Apache-2.0.»
- La pantalla muestra también el `NOTICE`, copiado como *asset* y comprobado en la CI, y la línea «Código fuente de esta versión: https://github.com/Egt17baa/Seguridad/tree/v<versionName>».
- En `SettingsScreen.kt:829`, el texto pasa a ser:
  > «La app es gratuita, sin anuncios ni compras, y es software libre: © 2026 Egt17baa, licencia GNU GPL v3 (GPL-3.0-only), sin ninguna garantía. Usa componentes de código abierto con sus propias licencias.»

**O-7. El código fuente correspondiente de cada versión** (nuevo apartado de `docs/PUBLICAR.md` y del flujo de publicación). En cada *release* `vX.Y.Z`:
- (a) las notas enlazan la etiqueta;
- (b) se adjunta `Clavero-X.Y.Z-source.tar.gz` (`git archive` de la etiqueta) con su `.sha256`;
- (c) se adjuntan `LICENSE.txt` y `NOTICE.txt`;
- (d) nada de eso se puede adjuntar tarde: va en el **borrador**, antes de publicar, por la inmutabilidad;
- (e) nunca se borra ni se mueve una etiqueta `v*` publicada.

En Play, la ficha lleva el enlace al código, como ya hace. Mientras un binario esté a la venta o para descargar, su fuente sigue disponible.

**O-8. El texto nuevo de la regla de licencias.** Sustituye a la viñeta de `CLAUDE.md` «Solo dependencias gratuitas y de licencia permisiva (O-2 del Abogado, 3.0)…»:

> **Licencia de la app y de sus dependencias** (dictamen `sdd-3.0/abogado-3.0-gplv3.md`, 19-12-2026, que sustituye a O-2 del inicio de la 3.0 en lo que dice de la licencia de la app). Clavero se publica con licencia **GPL-3.0-only** desde el *commit* del cambio; lo publicado antes, hasta la etiqueta `apache-2.0-final` (las versiones 1.0 a 2.1.3 incluidas), sigue con Apache-2.0. Las dependencias tienen que ser gratuitas y compatibles con la GPL-3.0-only y, **por defecto, permisivas**: Apache-2.0 (también WITH LLVM-exception), MIT, BSD-2-Clause, BSD-3-Clause e ISC; para datos, CC BY y Unicode-3.0. Una dependencia *copyleft* compatible (LGPL-2.1, LGPL-3.0, GPL-2.0-or-later, GPL-3.0, MPL-2.0 sin «Incompatible With Secondary Licenses») entra solo con dictamen del Abogado Digital y decisión del dueño. Nunca entran: lo propietario o de pago, GPL-2.0-only, AGPL, SSPL, CDDL, EPL o EUPL sin licencia secundaria compatible, ODbL, OFL o CC BY-SA en código, cláusulas NC o ND, ni licencias con condiciones añadidas. En la `.so`, solo crates de crates.io, ningún crate de red y las licencias de `nucleo/deny.toml` (RA-1); cada crate que entra se atribuye en el mismo PR (`NOTICE`, `app/src/main/assets/licenses/` y Licencias; O-4 del inicio). **Nunca se copia código**, tests ni archivos de prueba de otras apps ni de otros importadores, aunque su licencia lo permita. El código puede pasar entre Clavero y EgtKorin (las dos con GPL-3.0-only y del mismo titular) conservando sus cabeceras y la atribución de lo que sea de terceros.

**O-9. Lo técnico de la licencia.**
- En `nucleo/Cargo.toml`: `license = "GPL-3.0-only"`.
- En `nucleo/deny.toml`: **no** se añade la GPL a `allow`, que es la lista de las dependencias. Se añade una excepción solo para el crate propio:
  ```toml
  exceptions = [{ crate = "clavero_nucleo", allow = ["GPL-3.0-only"] }]
  ```
  o, como alternativa equivalente, `[licenses.private] ignore = true`, porque tiene `publish = false`. El comentario de cabecera pasa a decir «permissive by default (dictamen GPLv3, O-8)».
- `config/allowed-licenses.json` no cambia; se ajusta el comentario de `app/build.gradle.kts:145-146`.
- `CrateLicensesTest` y `FinalLegalReviewTest` se ajustan a los textos nuevos, y un test fija la cabecera de `NOTICE` y los términos de la §7.
- `cargo deny --locked check` y `:app:checkCrateLicenses` tienen que seguir pasando.

**O-10. Los textos publicados.**
- **`README.md:7`** pasa a decir:
  > «**Licencia: [GPL-3.0-only](LICENSE)** (Licencia Pública General de GNU, versión 3 únicamente). Se permite usar, estudiar, modificar y redistribuir el código según esa licencia, sin ninguna garantía (secciones 15 a 17). Los términos adicionales de su sección 7 y los avisos de terceros están en [NOTICE](NOTICE). El código fuente de cada versión publicada es el de su etiqueta `vX.Y.Z` y el archivo de fuentes adjunto a su *release*. Las versiones hasta la 2.1.3 (hasta la etiqueta `apache-2.0-final`) se publicaron con la licencia Apache-2.0 y siguen disponibles con ella. Las dependencias conservan sus propias licencias. Copyright (C) 2026 Egt17baa.»
- **`README.md:9`** pasa a decir:
  > «**Nombre.** La GPL no da derechos sobre el nombre «Clavero» ni sobre sus iconos, el actual y los anteriores (§6; término (e) de `NOTICE`). Los archivos del icono se publican con la GPL-3.0-only, pero su dibujo identifica a Clavero. Las letras «C» y «L» del icono son contornos de Liberation Serif Bold (SIL Open Font License 1.1); la app no incluye la fuente. Si publicas una versión modificada, márcala como distinta y usa otro nombre y otro icono, y mejor también otro identificador de paquete, para que nadie la confunda con esta.»
- **`README.md:190-196`** («Licencias»): la lista y las reglas de O-8, en lugar de «No se permiten GPL, AGPL, LGPL…».
- **`README.md:204`:** se quita «que no son compatibles con la Apache-2.0 de Clavero» y queda la regla propia:
  > «Clavero no copia ni adapta código, tests ni archivos de prueba de esas apps ni de otros importadores, aunque sus licencias lo permitan: los lectores se escriben desde la documentación pública de cada formato.»
- **`README.md:211`:** «Una licencia nueva no se añade sin la revisión del Abogado Digital» sigue igual, y se cita O-8.
- **`.github/pull_request_template.md:10`** pasa a decir:
  > «Las dependencias nuevas son gratuitas, compatibles con la GPL-3.0-only y permisivas (Apache-2.0, MIT, BSD, ISC; CC BY o Unicode-3.0 para datos), o tienen el dictamen del Abogado Digital (O-8 de la GPLv3). Los archivos nuevos llevan la cabecera SPDX.»
- **`docs/ficha-google-play.md:23` y `:71`:** «Código abierto (Apache-2.0)» pasa a «Código abierto (GPL-3.0)». Se cambia **cuando se publique la 3.0**, porque la ficha describe la versión publicada (O-9 del inicio de la 3.0).
- **`docs/privacidad.html:25`:** «su código es abierto (Apache-2.0)» pasa a «su código es abierto (GPL-3.0-only; las versiones hasta la 2.1.3, Apache-2.0)». Va **con la 3.0**, con la fecha de «Última actualización» puesta el día de la fusión y con la copia a `gh-pages` el mismo día.
- **`docs/PUBLICAR.md`:** el apartado nuevo de O-7. En §3, el análisis de exportación sigue igual, con una línea que diga que la GPL mantiene el código público.
- **`CLAUDE.md`:** la viñeta de O-8, y en «Estado actual», una línea con la decisión del dueño y la etiqueta `apache-2.0-final`.
- **La web y el manual en PDF** (`gh-pages`, que no he podido leer aquí): se repasan con la 3.0 y cambian toda mención de Apache-2.0 a la de la licencia nueva (`PUBLICAR.md` §5).

**O-11. Lo ya publicado no se cambia.** No se editan las notas ni los archivos de las *releases* anteriores, ni se reescribe el historial. Ningún texto dice que la app «siempre ha sido» GPL ni que las versiones anteriores «pasan» a GPL.

**O-12. Las contribuciones.** Hasta que el dueño decida otra cosa, el README dice, como EgtKorin: «Por ahora no se aceptan contribuciones externas (*pull requests* de terceros).». Si un día se admiten, se usa el DCO 1.1, se aceptan seudónimos y se avisa de que la firma se conserva. Además, se valora pedir una licencia adicional al titular (por ejemplo, también con Apache-2.0) para no perder la libertad del §4.2.1.

**O-13. EgtKorin: solo lectura.** Este dictamen no pide ningún cambio en EgtKorin. Solo una **observación para su titular**: la etiqueta `apache-2.0-final`, que su `NOTICE` y su README dan por existente, todavía no está en `origin`. Hay que crearla y subirla antes de fusionar su rama en su `main`, como ya decía su propio dictamen.

**O-14. Fecha y orden.** El cambio de licencia y la etiqueta `apache-2.0-final` van juntos el mismo día:
- O-1 a O-6, O-8, O-9 y la parte de O-10 del README, `CLAUDE.md` y la plantilla de PR, **ahora**, en el PR del cambio;
- la ficha, la política y la web, **con la 3.0**;
- O-7, en la primera *release* `v3.0.0`.

## 8. Recomendaciones (R-n)

- **R-1.** Un test de Kotlin o de la CI que compare `LICENSE` con `assets/licenses/gpl-3.0.txt` y con la suma SHA-256 conocida del texto de la GNU. Así nadie lo cambia sin querer.
- **R-2.** El mismo nombre de etiqueta (`apache-2.0-final`) y el mismo formato de cabecera y de `NOTICE` en los dos repositorios. Cuando uno cambie su texto, se revisa el del otro.
- **R-3.** Una línea en el README, sin nombrar el modelo ni la marca:
  > «La mayor parte del código de Clavero se escribe con ayuda de un asistente de IA, por encargo y bajo la dirección del titular, Egt17baa, que decide qué se publica.»

  Es transparencia y apoya la lectura (a) del §2.1.
- **R-4.** Si se publican especificaciones o vectores de los formatos para que los usen otras apps, valorar darles Apache-2.0 o CC0, como los datos propios de EgtKorin.
- **R-5.** Que la comprobación de O-5 mire también las ramas abiertas antes de fusionar. Un archivo que llegue tarde con Apache-2.0 quedaría con la licencia equivocada.
- **R-6.** Si sale una 2.1.4 desde `v2.1.3`: con Apache-2.0, y sus notas lo dicen.
- **R-7.** En la pantalla de licencias, un botón «Ver el código fuente de esta versión» que abra la etiqueta de la versión instalada, no solo el repositorio.

## 9. Textos para la revisión final del Abogado Digital

- La cabecera de `NOTICE` y los términos de la §7, con los corchetes ya rellenados (O-3, O-4).
- La pantalla de licencias y Ajustes → Acerca de (O-6).
- El README, la ficha, la política, `PUBLICAR.md`, `CLAUDE.md` y la plantilla de PR (O-8, O-10).
- Las notas de la *release* `v3.0.0`, que dicen: «Desde esta versión, Clavero se publica con la licencia GPL-3.0-only. Las versiones anteriores siguen con la licencia Apache-2.0.»
