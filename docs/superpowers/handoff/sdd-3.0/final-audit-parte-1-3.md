# Auditoría de la parte 1, zona 3: la CI, la cadena de suministro y lo que se afirma

22-12-2026. Rango: `0df4ac9..b078e0b9` (194 commits; HEAD al empezar `b078e0b9a94d6297eb0387eff63a831b8f33c2d1`). Al terminar, HEAD era `39873644`. Lo que hay entre los dos solo toca `vault/VaultStore.kt` e `InternoTest.kt`, que no son de esta zona y no he revisado.

## Resumen

- **0 Críticos, 0 Altos, 0 Medios, 1 Bajo y 5 Info.** Ninguno afecta a la clave de firma, al APK ni a los datos.
- **Firma:** los permisos por trabajo, el paso que recibe los secretos y las esperas antes de firmar son los que dicen los documentos.
- **Controles:** los tres scripts que he probado alterando lo que miran fallan cerrados.
- **Dependencias:** ningún crate tiene avisos. En Maven hay avisos en 7 componentes, todos ya valorados por el proyecto en R-6 como solo de la compilación.
- **Lo medido:** las cifras de FA0-10, de Twofish y de la Cascada coinciden con sus registros de la CI.
- **Lo afirmado:** nada de lo añadido en la parte 1 dice «auditada», «independiente» (salvo para negarlo) ni que el núcleo sea de «tiempo constante».
- **Para el cierre:** falta la CI en verde sobre el último commit. La #172, sobre `7899bf18`, seguía en marcha en mi última consulta.

## Hallazgos

| Id | Gravedad | Dónde | Qué pasa | Arreglo |
|---|---|---|---|---|
| AU3-1 | Bajo | `README.md:148-165`, `docs/PUBLICAR.md:89` | La descripción de la CI no está al día | Actualizar la lista, la tabla y esa frase |
| AU3-2 | Info | Ruleset de etiquetas en GitHub | `apache-2.0-final` se puede borrar o mover; ningún ruleset la cubre | El dueño la añade a un ruleset |
| AU3-3 | Info | `fa0-10-abort.md:238` | Dice que falta el «después» en verde, y ya está | Cambiar la frase |
| AU3-4 | Info | `build-apk.yml:798`, `:845`, `docs/PUBLICAR.md` §3 | El emulador nunca corre desde `main`, y la lista de publicación no lo pide | Añadir una casilla |
| AU3-5 | Info | `README.md:219` | La lista de crates que no van en la `.so` está incompleta | Completarla o remitir a `cargo tree` |
| AU3-6 | Info | Ajustes del repositorio | *Secret scanning*, *push protection* y Dependabot, desactivados | Decisión del dueño |

### AU3-1 (Bajo). El README y PUBLICAR.md no describen la CI de hoy

- **Evidencia (por lectura, frente al flujo):**
  - La lista de `README.md:150-155` no tiene entrada para `nucleo`, `medidas-arm64`, `prueba-abort`, `emulador` ni `emulador-16k`, y la sección no habla de `avisos.yml`.
  - `README.md:157` dice que van siempre `dependency-metadata` y `jvm-check`. También va siempre `nucleo`.
  - `README.md:162` dice que una ejecución a mano desde `main` lanza `build-firma` y `play-bundle`. También lanza `prueba-abort` (`build-apk.yml:715`), que no usa secretos y no se publica.
  - `README.md:155` y `PUBLICAR.md:89` dicen que `play-bundle` espera a `build-firma` y `jvm-check`. También espera a `nucleo` (`build-apk.yml:901-906`).
- **Escenario:** el dueño lanza la firma desde `main` y encuentra un artefacto `Clavero-prueba-abort` que el README no explica, o busca un AAB que no sale porque falló `nucleo`.
- **Intento de refutarlo:** O-9 del diseño (`:448`) deja el README describiendo la versión publicada, pero dice que la documentación de la compilación sí cambia. `README.md:151` y `:165` sí nombran `nucleo`: el texto está a medias, no pospuesto.
- **La realidad es más estricta que el texto**, así que no hay riesgo de firma.

### AU3-2 (Info). La etiqueta `apache-2.0-final` no está protegida en GitHub

- **Evidencia:** los rulesets, leídos con `gh api`, cubren `main`, `gh-pages` y `refs/tags/v*`. Ninguno cubre esta etiqueta. `CLAUDE.md:227` dice que «no se borra ni se mueve».
- **Mitigación:** `check-etiqueta-licencia.sh` lo detecta, pero solo en la siguiente ejecución. El commit `542cb62c` es ancestro de la rama, así que la etiqueta se puede rehacer.
- **Arreglo:** incluir `apache-2.0-final` y, cuando exista, `web-apache-2.0-final`.

### AU3-3 (Info). `fa0-10-abort.md` se contradice

- **Evidencia:** la línea 238 (§6) dice «Falta el «después» en verde en la CI». El §5 del mismo archivo lo da por hecho con la CI #170, y el registro lo confirma.
- **Arreglo:** «Aprobado por el director (R6-1); el «después», en verde en la CI #170 (§5).»

### AU3-4 (Info). Nada pide repetir el emulador sobre lo que se va a etiquetar

- **Evidencia:** `emulador` y `emulador-16k` llevan `github.ref != 'refs/heads/main'`, y solo se lanzan a mano. `grep emulador docs/PUBLICAR.md` no devuelve nada.
- **Por qué es así:** la condición es correcta. En `main` no hay `build`, y así ese trabajo nunca recibe un APK firmado con la clave de subida (`build-apk.yml:788-796`).
- **Escenario:** un cambio en el núcleo o en Android entre la última ejecución en la rama y la etiqueta deja sin medir la guarda de R-16. R-16 prevé quitar la guarda si una ejecución posterior falla, pero ningún paso obliga a que haya una.
- **Arreglo:** en `PUBLICAR.md` §3, una casilla antes de fusionar el PR final: ejecución a mano de la rama, sobre su último commit y ya con `main` dentro, con los dos trabajos en verde. Cabe en la parte P.

### AU3-5 (Info). Faltan crates en la lista del README

- **Evidencia (por lectura):** `README.md:219` da como dependencias de los tests solo `static_assertions`. `nucleo/Cargo.toml:59-65` tiene además `proptest` y `twofish` 0.8.0. Tampoco están las que estos traen (`rand`, `getrandom`, `num-traits`, `regex-syntax`…) ni otras de compilación (`autocfg`, `jni-sys-macros`…).
- **Impacto:** ninguno en la atribución. Los 52 crates de `NOTICE` coinciden con los de la `.so`.

### AU3-6 (Info). Avisos automáticos de GitHub apagados

- **Evidencia:** `security_and_analysis` da `disabled` para `secret_scanning`, su *push protection* y Dependabot. El repositorio es público.
- **Arreglo:** activar al menos *secret scanning* y *push protection*. Hoy ningún control del flujo pararía la subida de un secreto por error.

### Ya decidido: solo compruebo que su texto es cierto

- **R-6, los avisos de Maven en la compilación:** mis 7 componentes son los de `dependencias-parte-1.md` §8, más `httpclient` (ver OSV).
- **AD-11, el NDK y la plataforma sin suma propia:** asignado a la parte P (`director-1.7-y-plan.md:272`). Hasta entonces, `diseño:247` («con la versión fijada y su suma») describe el objetivo, no lo que hay.
- **OSV semanal de Maven:** parte P (`director-1.7-y-plan.md:273`).
- **C-3**, los `SEGURIDAD_*` como secretos del repositorio: sigue como riesgo con nombre.
- **`release-apk` sin borrador, con releases inmutables:** `PUBLICAR.md` §2 y §3.7 lo cuentan bien. La `v2.1.3` está inmutable y sin archivos.
- **`avisos.yml`:** no corre hasta estar en `main`. Su primera ejecución es puerta del PR final.

## Lo comprobado y cómo

Las pruebas se hicieron en un clon propio, ya borrado. En el árbol principal no he escrito nada. Queda un efecto fuera: `cargo audit` actualizó la base pública de avisos en `~/.cargo/advisory-db`.

### La firma y los permisos (`build-apk.yml`, por lectura)

- **Permisos:** `contents: read` para todo. Solo `release-apk` tiene `contents: write`, y no lee secretos.
- **Esperas:** `build-firma` espera a `nucleo` y `jvm-check`. `play-bundle` y `release-apk` esperan a `build-firma`, `jvm-check` y `nucleo`.
- **Secretos:** solo en los pasos que empaquetan (`:122-149`, `:954-969`). En los registros de `build`, las cuatro variables llegan vacías.
- **Testigo de GitHub:** en los registros de la #170 y la #171, solo lectura de *Contents* y *Metadata*.
- **Otros:** no hay `pull_request_target`, y todos los *checkouts* llevan `persist-credentials: false`.
- **Acciones:** fijadas por SHA. Con `git ls-remote`, cada SHA es el de su etiqueta (checkout v7.0.1, setup-java v6.3.0, upload-artifact v4.6.2, download-artifact v4.3.0, action-gh-release v2.6.2).

### Controles negativos ejecutados

| Control | Caso | Resultado |
|---|---|---|
| `check-cabeceras.sh` | Sin tocar | 0 (570 con cabecera, 605 fuera por nombre) |
| | Un `.sh` sin cabecera | 1 |
| | Un tipo de archivo desconocido | 1 |
| `check-etiqueta-licencia.sh`, con un `origin` falso | Bien puesta | 0 |
| | Movida, borrada o ligera | 1 en los tres |
| `check-tag-order.sh` | `v2.1.4` sobre HEAD | 0 |
| | `v2.0.9`, `V3.0.0`, `v3.0.0-rc1`, `v2.1.1x` | 1 en los cuatro |
| | `v3.0.0` sobre el commit de la 2.1.2 | 1 |
| | Sin variables | 1 |

En la CI #171 salieron en verde los controles negativos de `comprobar-twofish`, `comprobar-blake3`, `comprobar-so` y la guarda de `panic=abort`.

### Crates

| Orden | Resultado |
|---|---|
| `cargo deny --locked check` | advisories, bans, licenses y sources ok |
| Lo mismo con `exclude-dev = false` | ok |
| `cargo audit` 0.23.0 (la versión de la CI) | 1 683 avisos cargados, 88 crates, 0 vulnerabilidades |
| `cargo audit -D warnings` | Código 0 |
| `licencias-crates.sh` frente a `NOTICE` | Idénticos, 52 crates |
| `NOTICE` frente a `assets/licenses/notice.txt` | Idénticos |
| `comprobar-twofish.sh --tests` | OK |

`security-review` habla de 86 crates y el *lock* tiene 88. Cuadra: son los 86 de crates.io, el propio y la copia de Twofish.

### OSV (`api.osv.dev/v1/querybatch`, solo nombres y versiones públicos)

Consultados 411 componentes de Maven y 100 crates (los del *lock* y los de la biblioteca estándar). Los crates, sin avisos. En Maven:

| Componente | Aviso |
|---|---|
| `bcprov-jdk18on` 1.80.2 | GHSA-9pwp-9qqc-pr26 (crítica), GHSA-qp49-qgx5-5m26 |
| `bcpkix-jdk18on` 1.80.2 | GHSA-wg6q-6289-32hp |
| `guava` 33.4.0-jre | GHSA-xxph-c9ww-hj94 |
| `commons-lang3` 3.16.0 | GHSA-j288-q9x7-2f5v |
| `jose4j` 0.9.5 | GHSA-3677-xxcr-wjqv |
| `jdom2` 2.0.6 | GHSA-2363-cqg2-863c |
| `httpclient` 4.5.6 | GHSA-7r82-7xv7-xcpj |

- **La gravedad de la lista no es la de Clavero.** Según `dependencias-parte-1.md` §8, los seis primeros son del *classpath* de compilación de AGP y no van en el APK, que usa `bcprov` 1.87, sin avisos.
- **`httpclient` no está en esa tabla.** Sale porque yo consulté todo `verification-metadata.xml`, no solo `buildEnvironment`. Que tampoco va en el APK lo deduzco, no lo he medido. Conviene apuntarlo junto a R-6.

### Gradle

- **Sumas:** los `.jar` y `.aar` nuevos desde `0df4ac9` coinciden con los repositorios oficiales: 133 de 133 en la app y 40 de 40 en `jvm-check`. Ningún artefacto que ya estaba cambia de suma y ninguno está sin ella.
- **Wrapper:** `gradle-wrapper.jar` y `distributionSha256Sum` coinciden con los publicados para la 9.9.3.
- **Firmas:** `verify-signatures` está a `false`, como está documentado.

### Licencia

`apache-2.0-final` está en `origin`, anotada y sobre `542cb62c`. El `LICENSE` de ese commit es Apache-2.0.

## Las afirmaciones contrastadas con su registro

| Afirmación | Registro | ¿Coincide? |
|---|---|---|
| Sin la guarda, el informe guarda memoria del núcleo, 3 de 3: 21 veces (pila 5, montón 15, registro 1) | #170, `emulador` | Sí |
| Con la guarda, ningún informe en 9 de 9; estados 134, 139 y 132 | #170 | Sí |
| ART sigue bien, con la app compilada antes (`speed`) | #170 | Sí |
| El informe vuelve con `debug.ignoreappsignalhandler` | #170 | Sí |
| Igual con páginas de 16 KB en el APK de *release* | #170, `emulador-16k` | Sí |
| El control de la #164: 23 veces (7, 15, 1) | #164 | Sí |
| Android 16, x86_64, emulador 37.3.10 | #170 | Sí |
| La Cascada en arm64: de unos 38,3 s a 1,5 s, 0,53 veces la `v2.1.2` | #165 y #166 | Sí |
| #170 y #171, todo en verde (la firma, omitida) | API de GitHub | Sí |
| `build`, `jvm-check` y `nucleo` obligatorias en `main`, sin nadie que las omita | Ruleset | Sí |

- **R-14 y R-16** dicen lo que está medido y nombran lo que no: arm64, armv7 y Android 8 a 15. La medida en arm64 es de un servidor, y el texto lo dice.
- **Tiempo constante:** R-5 y R-14 lo niegan para Twofish. Las menciones en el código son de comparaciones concretas, anteriores a la parte 1.
- **Auditoría independiente:** `SECURITY.md`, `README.md:271`, la pantalla del aviso y Ajustes dicen que no la hay.

## Lo que solo puede mirar el dueño en GitHub

1. El entorno `firma`: solo `main` y `v*`, con *Required reviewers* y sin omisión para administradores.
2. Que los cuatro `SEGURIDAD_*` estén solo en `firma` (C-3), y la prueba con `claude/prueba-secretos`, que debe dar `VACIO`.
3. *Settings → Actions*: permisos de solo lectura y sin poder aprobar PR.
4. El ruleset de etiquetas: añadir `apache-2.0-final` (AU3-2) y decidir si el rol de administrador debe seguir pudiendo saltárselo.
5. *Secret scanning*, *push protection* y Dependabot (AU3-6), y el aviso privado de vulnerabilidades.
6. Antes de `v3.0.0`: el flujo con borrador o la inmutabilidad de las releases, para no repetir lo de la `v2.1.3`.
7. El día de la fusión: lanzar `avisos.yml` a mano y comprobar que le llega el correo si falla.
8. Una copia propia de la clave de subida y de sus contraseñas.

## Lo no comprobado

- **Los ajustes de los puntos 1 a 3:** la API responde 403 desde aquí.
- **La CI sobre el último commit.** En la #172, `nucleo`, `jvm-check`, `dependency-metadata` y `medidas-arm64` estaban en verde; `build` y `prueba-abort` seguían en marcha, y los dos del emulador esperaban.
- **`releaseRuntimeClasspath` de la app:** no lo he resuelto porque había un Gradle de otro agente en marcha.
- **La firma real y `avisos.yml`:** no se pueden ejecutar desde la rama.
- **Las firmas PGP de Maven y la suma del NDK.**
- **Los tests de `WorkflowHardeningTest`:** no los he ejecutado, y de ese archivo solo he visto la lista de funciones. Me baso en `jvm-check` y `build` en verde en la #171.
- **La tabla de descartes de `security-review`:** solo un muestreo (el wrapper, los SHA de las acciones y los crates), que coincide.

## Revisión experto-seguridad-cripto

- La clave de subida solo llega al paso que empaqueta (`build-apk.yml:122-149`, `:954-969`), y la huella se comprueba al final (`:192-218`, `:994-1012`).
- El límite que queda está dicho con honradez en `README.md:169`: Gradle y sus plugins corren en ese mismo paso. Es donde pesan los avisos de R-6 y C-3.
- Las afirmaciones sobre canales laterales y restos de memoria (R-14, R-16, R-23) no prometen más de lo medido.

## Revisión Ingeniero Móvil Senior

- El APK de *release* pasado por R8 arranca, carga el núcleo y pasa su autoprueba en el emulador, con páginas de 4 y de 16 KB (#170). El control sin la `.so` enseña la pantalla de fallo.
- La app de prueba tiene su propio `applicationId`, no es *debuggable* y va firmada con la clave pública de prueba. `comun.sh` lo comprueba antes de instalar (`comprobar_apk`).
- Falta atar esa prueba a la publicación (AU3-4) y medirla en un móvil arm64, que ya es puerta de la etiqueta.

## Revisión Doctor Rust PhD

- El *lock* se usa con `--locked`, y los avisos salen limpios con y sin dependencias de los tests.
- La copia de Twofish es el crate publicado más su parche, comprobado con la suma del *lock*. El crate publicado sigue en `Cargo.toml:65`, así que un aviso sobre él se vería.
- En la CI #171, los tests pasan también en *release*, con los *backends* por software y con qemu para aarch64 y armv7. Miri ejecuta tests de verdad, no cero.
- **Opcional:** `cargo audit -D warnings` pasa hoy y cubriría crates de otras plataformas que `cargo deny` no mira.

## Textos para el Abogado Digital (revisión final)

- `README.md:148-165` y `PUBLICAR.md:89`, si se aplica AU3-1: son descriptivos, sin efecto legal.
- `README.md:219`, si se aplica AU3-5: nombra crates y dice que no van en la `.so`.
- La protección de `apache-2.0-final` (AU3-2) afecta a lo que afirma `NOTICE:22`. El texto es cierto hoy.
- GitHub enseña Apache-2.0 como licencia del repositorio porque `main` aún no tiene el cambio. Conviene comprobar que pasa a GPL-3.0 tras el PR final.
