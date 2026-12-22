# Dependencias de la parte 1 de la 3.0: inventario (tarea 1.1 bis, paso 1)

Fecha: 8-12-2026. Rama `ccr-ad702c64-hbv0n0`. Es solo el **inventario**: no se ha cambiado ninguna versión. Falta el paso 2 (la aprobación del director) y después se aplica.

Petición del dueño (8-12-2026): todo a la última versión estable o a la más adecuada para el proyecto, y sin vulnerabilidades conocidas por no estar actualizado.

## 1. Cómo se ha hecho

- **Versiones resueltas:** `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` (lo que lleva el APK), `debugUnitTestRuntimeClasspath` (tests de `app`) y `-p jvm-check dependencies --configuration testRuntimeClasspath`; en total 137 artefactos distintos. La línea de herramientas de compilación, con `./gradlew buildEnvironment` (118 artefactos, el *classpath* de AGP y de los plugins).
- **Vulnerabilidades:** API de OSV, `https://api.osv.dev/v1/querybatch`, ecosistema `Maven` (`grupo:artefacto` con la versión **resuelta**, tránsitos incluidos), `crates.io` (75 crates de crates.io del `Cargo.lock` (74 nombres; `syn` está dos veces)) y `GitHub Actions` (las cinco acciones, sin versión); además `cargo audit` (RustSec, 1 629 avisos, 76 dependencias) y `cargo deny --locked check` (avisos, prohibiciones, licencias y fuentes: ok).
- **Últimas versiones:** `maven-metadata.xml` de Google Maven y de Maven Central y del portal de plugins de Gradle; la API de crates.io; `git ls-remote` de cada acción (la API de GitHub de `gh` no está disponible en esta sesión); `services.gradle.org/versions/current`; `channel-rust-stable.toml`; `repository2-3.xml` de Google para el NDK. Se ignoran alfa, beta, rc, dev, M, SNAPSHOT y eap.
- Los datos en bruto están en `.superpowers/sdd/2026-12-08-clavero-3.0-parte-1/deps/` (fuera del repositorio).

## 2. Resultado en una línea

- **Vulnerabilidades conocidas de la versión actual que afecten a esta app: ninguna.** OSV no devuelve nada para ninguno de los 137 artefactos del APK y de los tests, ni para los 75 crates; `cargo audit` y `cargo deny` dan limpio.
- Hay avisos solo en el *classpath* de **compilación** de AGP 9.5.0 (no va en el APK): Bouncy Castle 1.80.2, Guava 33.4.0-jre, commons-lang3 3.16.0, jose4j 0.9.5 y JDOM 2.0.6 (sección 8). Se valoran como Ruling R-6.
- Casi todo lo demás está desactualizado: hay propuestas de subida para el catálogo, las herramientas y las acciones (sección 10).


## 3. `gradle/libs.versions.toml`: librerías y plugins

«Vulnerabilidades» es lo que da OSV para la versión actual (columna V.act.) y para la nueva (V.nueva). «0» es ninguna.

| # | Entrada | Actual | Última estable | Dónde | V.act. | V.nueva | Licencia nueva | Nota |
|---|---|---|---|---|---|---|---|---|
| C1 | agp (plugin `com.android.application`) | 9.5.0 | 9.5.3 | Google Maven | 0 | 0 | Apache-2.0 | Build. R28 de la 1.4.0 la dejó en 9.5.0 porque 9.5.1 no arreglaba nada público; 9.5.2 arregla «fat AAR con varios jar anidados» y un fallo con proyectos aislados. Mínimo Gradle 9.6.0, JDK 17, Build Tools 36.0.0 (los mismos). Su R8 va con AGP. |
| C2 | kotlin (plugins `kotlin-compose`, `-serialization`, `-jvm` y el compilador) | 2.4.21 | 2.5.0 | Maven Central | 0 | 0 | Apache-2.0 | Build. Los cuatro plugins y `kotlin-stdlib` van juntos; el plugin de Compose debe ser el mismo. |
| C3 | coreKtx `androidx.core:core-ktx` | 1.16.0 | 1.19.1 | Google Maven | 0 | 0 | Apache-2.0 | `core` 1.19.0 en adelante exige `compileSdk` 37; 1.18.0 es la última con 36. |
| C4 | activityCompose `androidx.activity:activity-compose` | 1.10.1 | 1.13.0 | Google Maven | 0 | 0 | Apache-2.0 | `compileSdk` 36 basta. |
| C5 | lifecycle (`viewmodel-compose`, `runtime-compose`) | 2.9.2 (resuelve 2.10.0) | 2.11.1 | Google Maven | 0 | 0 | Apache-2.0 | `compileSdk` 34. |
| C6 | navigationCompose | 2.9.3 | 2.10.2 | Google Maven | 0 | 0 | Apache-2.0 | `compileSdk` 34. |
| C7 | composeBom (`ui`, `ui-tooling`, `ui-tooling-preview`, `material3`, `material-icons-core`) | 2025.08.00 (ui 1.9.0, material3 1.3.2) | 2026.12.00 (ui 1.13.1, material3 1.5.0) | Google Maven | 0 | 0 | Apache-2.0 | Comentario de Gboard (`NoLearningInput` intercepta la entrada de texto; la API era experimental hasta Compose UI 1.11 y es estable desde la 1.12): subirlo exige repetir la prueba en el móvil y va al README, «Pruebas de la 3.0, parte 1». **`ui` 1.12 en adelante y `material3` 1.5.0 exigen `compileSdk` 37** (la BOM 2026.06.00 es la última con ui 1.11.3 y material3 1.4.0, `compileSdk` 35). Ver R-1. **Corrección (tarea 1.1 bis, 8-12-2026):** Compose 1.13 (`ui`, `foundation`, `foundation-layout` y `animation` 1.13.0 y 1.13.1, BOM 2026.11.01 y 2026.12.00) pide además `minCompileMinorSdk=1`, es decir, `compileSdk` **37.1** (`checkReleaseAarMetadata` falla con 37.0); `material3` 1.5.0 pide 37.0. La BOM más nueva que cabe en 37.0 es la **2026.09.00** (ui y foundation 1.12.1, material3 1.4.0), que es la que entra. Ruling del director (9-12-2026): 37.1 y la 2026.12.00 con salidas; se dio la de los avisos de Kotlin (los campos de contraseña de material3 1.5.0), así que la 2026.09.00 se queda como excepción con nombre (`progress.md`, «Parte 1»). |
| C8 | okhttp (y `mockwebserver`) | 5.3.2 | 5.5.1 | Maven Central | 0 | 0 | Apache-2.0 | Solo `api.pwnedpasswords.com`; hay que repetir las pruebas del cliente con el bloqueo de eMudhra (CRY-B01). |
| C9 | serialization `kotlinx-serialization-json` | 1.11.0 | 1.13.0 | Maven Central | 0 | 0 | su POM no declara licencia (igual que 1.11.0); es Apache-2.0 | `checkLicense` lo comprobará. |
| C10 | coroutines (`-android`, `-core`, `-test`) | 1.10.2 | 1.11.0 | Maven Central | 0 | 0 | Apache-2.0 |  |
| C11 | junit | 4.13.2 | 4.13.2 | Maven Central | 0 | - | EPL-1.0 (solo tests) | Ya es la última. |
| C12 | bouncycastle `bcprov-jdk18on` | 1.86 | 1.87 | Maven Central | 0 | 0 | Bouncy Castle Licence (tipo MIT) | En el APK hasta la parte 7 y en los tests como oráculo. Parche; actualizar la versión en `NOTICE`/`bouncycastle.txt` si la citan. |
| C13 | biometric `androidx.biometric:biometric` | 1.1.0 | 1.4.0 | Google Maven | 0 | 0 | Apache-2.0 | `compileSdk` 36.1 (su `aar-metadata.properties`; corregido por el dictamen del director, que la aplaza a una tarea propia, la 1.1 ter). Toca `BiometricVault` (huella): repetir en el móvil «Activar huella» y el desbloqueo; va al README. |
| C14 | fragment `androidx.fragment:fragment-ktx` | 1.9.1 | 1.9.1 | Google Maven | 0 | - | Apache-2.0 | **Ya es la última estable**: la excepción de `fragment` no hace falta. `checkFragmentVersion` (>= 1.3.0) se queda como guarda. |
| C15 | zxingEmbedded `com.journeyapps:zxing-android-embedded` | 4.3.0 | 4.3.0 | Maven Central | 0 | - | Apache-2.0 | Ya es la última. Trae `zxing:core` 3.4.1 y `appcompat` 1.2.0 (sección 6). |
| C16 | licenseReport (plugin `com.github.jk1.dependency-license-report`) | 3.1.4 | 3.1.6 | Portal de plugins | 0 | 0 | Apache-2.0 | Solo build. |

Los plugins `kotlin-*` y `android-application` salen de las filas de `kotlin` y `agp`; no son entradas aparte.

## 4. Gradle, JDK, NDK, Rust y herramientas de la CI

| # | Qué | Actual | Última estable | V.act. | V.nueva | Nota |
|---|---|---|---|---|---|---|
| T1 | Gradle (wrapper, `gradle-wrapper.properties`) | 9.6.0 | 9.9.3 | 0 | 0 | Cambian `distributionUrl`, `distributionSha256Sum` (`4f2135b7…1e4b`, del `.sha256` oficial) y, si cambia, el `gradle-wrapper.jar` y su suma en la CI (`build-apk.yml:85`). Regenerar `verification-metadata.xml`. AGP 9.5 pide 9.6.0 como mínimo. |
| T2 | JDK de la CI: `actions/setup-java`, Temurin 17 (APK) y 21 y 17 (jvm-check) | 17 y 21 | 25 es la LTS más reciente; 17 y 21 también son LTS | 0 | - | `setup-java` ya instala el último parche de cada línea. AGP 9.5 exige 17; `jvmToolchain(21)` en `jvm-check`; `JavaVersion.VERSION_17` en `app`. Ver R-3. |
| T3 | NDK (`sdkmanager "ndk;29.0.14206865"`) | 29.0.14206865 | 30.0.16248370 (estable; 31.0 es beta) | 0 | 0 | Está en `NOTICE` y en `comprobar-so.sh`/CI. Subirlo exige repetir la comprobación de la `.so` (16 KB, símbolos) y cambiar `NOTICE`. |
| T4 | `cargo-ndk` | 4.1.2 | 4.1.2 | 0 | - | Ya es la última. |
| T5 | Rust (`nucleo/rust-toolchain.toml`) | 1.97.0 | 1.100.1 | 0 | 0 | Cambian `NOTICE` (la lista de crates de `std` de la 1.97.0: addr2line, gimli, hashbrown, libc, miniz_oxide, object, memchr, compiler_builtins…) y `mit-rust.txt` si cambia. Hay que releer la lista del `std` de 1.100.1. Edición 2024, sin cambios. |
| T6 | Rust nightly de Miri (`nightly-2026-11-15`, `build-apk.yml:320`) | nightly-2026-11-15 | no hay «última estable» (es una *nightly* fijada) | 0 | - | Solo CI. Ver R-4. |
| T7 | `cargo-deny` (`cargo install --version 0.22.3`) | 0.22.3 | 0.22.3 | 0 | - | Ya es la última. |
| T8 | `cargo-audit` (`cargo install --version 0.23.0`) | 0.23.0 | 0.23.0 | 0 | - | Ya es la última. |
| T9 | Runner `ubuntu-latest` | rodante | rodante | - | - | Lo fija GitHub. |

## 5. Acciones de GitHub (`.github/workflows/build-apk.yml`)

Las cinco están fijadas por SHA de *commit* con el comentario de la etiqueta. OSV solo da un aviso: GHSA-cxww-7g56-2vh6 (`actions/download-artifact`, escritura arbitraria de archivos al extraer; afecta a 4.0.0 hasta 4.1.2 y se arregló en 4.1.3), que **no afecta**: se usa la 4.3.0. Las notas de las versiones mayores se han leído solo en los README de cada acción (no se ha podido leer la API de releases): todas pasan a Node 24 y no se ven cambios de las entradas que usa el flujo; hay que comprobarlo en la ejecución de la CI.

| # | Acción | Usos | Actual (SHA) | Última estable (SHA que se fijaría) | V.act. | V.nueva |
|---|---|---|---|---|---|---|
| A1 | `actions/checkout` | 5 | v5.1.0 (`fbc6f399…c09`) | v7.0.1 (`3d3c42e5aac5ba805825da76410c181273ba90b1`) | 0 | 0 |
| A2 | `actions/setup-java` | 3 | v5.7.0 (`b6effb05…961`) | v6.3.0 (`d1374f8ac74474200d16ef8ecee22c7ae7a51880`) | 0 | 0 |
| A3 | `actions/upload-artifact` | 2 | v4.6.2 (`ea165f8d…2fa02`) | v7.0.2 (`cf430e030ddbb5b0abf93d22962f4752f3646cd9`) | 0 | 0 |
| A4 | `actions/download-artifact` | 1 | v4.3.0 (`d3f86a10…8093`) | v8.0.2 (`9000827ccba6bdab643e8b6fd33ac0654aef8333`) | GHSA-cxww-7g56-2vh6, **no afecta** (arreglada en 4.1.3) | 0 |
| A5 | `softprops/action-gh-release` | 1 | v2.6.2 (`3bb12739…65`) | v3.0.5 (`88b783939ccdbabad21b9a37510aed7fad5f2e60`, el *commit* de la etiqueta anotada) | 0 | 0 |

## 6. Artefactos del APK (`releaseRuntimeClasspath`), con los tránsitos

124 artefactos; ninguno con vulnerabilidades en OSV. Las filas de las entradas directas están en la sección 3; aquí solo los tránsitos con versión más nueva disponible, que **se mueven con sus padres** al subir el catálogo (se revisa tras aplicar con `dependencies`), salvo los que se piden como excepción:

| Familia | Artefactos con versión más nueva | Ejemplo actual → última | Se mueve con |
|---|---|---|---|
| `androidx.activity` | 3 | `activity` 1.10.1 → 1.13.0 | activityCompose |
| `androidx.annotation` | 3 | `annotation` 1.10.0 → 1.11.0 | core |
| `androidx.appcompat` | 2 | `appcompat` 1.2.0 → 1.8.0 | zxing-embedded (R-2) |
| `androidx.autofill` | 1 | `autofill` 1.0.0 → 1.3.0 | zxing-embedded/appcompat (R-2) |
| `androidx.biometric` | 1 | `biometric` 1.1.0 → 1.4.0 | biometric |
| `androidx.collection` | 3 | `collection` 1.6.0 → 1.7.0 | compose y core |
| `androidx.compose` | 33 | `compose-bom` 2025.08.00 → 2026.12.00 | composeBom |
| `androidx.concurrent` | 1 | `concurrent-futures` 1.1.0 → 1.3.0 | core |
| `androidx.core` | 2 | `core` 1.16.0 → 1.19.1 | coreKtx |
| `androidx.customview` | 2 | `customview` 1.0.0 → 1.2.0 | zxing-embedded (R-2) |
| `androidx.drawerlayout` | 1 | `drawerlayout` 1.0.0 → 1.2.0 | zxing-embedded/appcompat (R-2) |
| `androidx.emoji2` | 1 | `emoji2` 1.4.0 → 1.7.0 | compose/core |
| `androidx.graphics` | 1 | `graphics-path` 1.0.1 → 1.1.0 | compose |
| `androidx.lifecycle` | 20 | `lifecycle-common` 2.10.0 → 2.11.1 | lifecycle |
| `androidx.loader` | 1 | `loader` 1.0.0 → 1.2.0 | zxing-embedded/appcompat (R-2) |
| `androidx.navigation` | 6 | `navigation-common` 2.9.3 → 2.10.2 | navigationCompose |
| `androidx.profileinstaller` | 1 | `profileinstaller` 1.4.0 → 1.4.1 | compose |
| `androidx.savedstate` | 5 | `savedstate` 1.4.0 → 1.5.0 | lifecycle y navigation |
| `androidx.tracing` | 2 | `tracing` 2.0.0 → 2.0.5 | compose |
| `androidx.vectordrawable` | 2 | `vectordrawable` 1.1.0 → 1.2.0 | zxing-embedded/appcompat (R-2) |
| `androidx.versionedparcelable` | 1 | `versionedparcelable` 1.1.1 → 1.2.1 | core |
| `androidx.viewpager` | 1 | `viewpager` 1.0.0 → 1.1.0 | zxing-embedded/appcompat (R-2) |
| `com.google.guava` | 1 | `listenablefuture` 1.0 → 9999.0-empty-to-avoid-conflict-with-guava | (vacío por diseño, R-2) |
| `com.google.zxing` | 1 | `core` 3.4.1 → 3.5.4 | zxing-embedded (R-2) |
| `com.squareup.okhttp3` | 1 | `okhttp` 5.3.2 → 5.5.1 | okhttp |
| `com.squareup.okio` | 2 | `okio` 3.16.4 → 3.18.2 | okhttp |
| `org.bouncycastle` | 1 | `bcprov-jdk18on` 1.86 → 1.87 | ? |
| `org.jetbrains` | 1 | `annotations` 23.0.0 → 26.1.0 | kotlin (anotaciones, R-2) |
| `org.jetbrains.kotlin` | 2 | `kotlin-stdlib` 2.4.21 → 2.5.0 | kotlin |
| `org.jetbrains.kotlinx` | 8 | `kotlinx-coroutines-android` 1.10.2 → 1.11.0 | serialization y coroutines |
| `org.jspecify` | 1 | `jspecify` 1.0.0 → 1.0.1 | androidx.collection |

## 7. Solo tests y herramientas (`debugUnitTestRuntimeClasspath` y `jvm-check`)

13 artefactos solo de tests o de `jvm-check` (junit, hamcrest, mockwebserver, coroutines-test, utilidades de AndroidX para tests…). OSV: ninguno con avisos. Versiones más nuevas, por el mismo catálogo: `mockwebserver` 5.3.2 → 5.5.1 (con okhttp), `coroutines-test` (con coroutines), `hamcrest-core` 1.3 (lo trae junit 4.13.2, que ya es el último; sin versión nueva). `jvm-check` usa el mismo catálogo que `app`.

## 8. El *classpath* de compilación (`buildEnvironment`: AGP 9.5.0 y los plugins)

No va en el APK; son herramientas que corren en la máquina de compilación o en la CI. OSV da avisos para seis artefactos que AGP 9.5.0 trae consigo:

| Artefacto (versión) | Aviso | Arreglada en | Afecta a esta app |
|---|---|---|---|
| `org.bouncycastle:bcprov-jdk18on` 1.80.2 | GHSA-9pwp-9qqc-pr26 (crítica: evasión de *name constraints* con punto final en rfc822Name y URI) y GHSA-qp49-qgx5-5m26 (ASN.1 perezoso reinicia el límite de anidamiento) | 1.85 | No: el APK lleva `bcprov` 1.86 (distinto *classpath*). En AGP solo firma y empaqueta; no valida cadenas de certificados de terceros. |
| `org.bouncycastle:bcpkix-jdk18on` 1.80.2 | GHSA-wg6q-6289-32hp (algoritmo roto o arriesgado, bcpkix) | 1.84 | No: solo compilación (firma del APK con la clave propia). |
| `com.google.guava:guava` 33.4.0-jre | GHSA-xxph-c9ww-hj94 (deserialización de `CompactHashMap`/`Set`) | 33.7.2 | No: AGP no deserializa datos externos. |
| `org.apache.commons:commons-lang3` 3.16.0 | GHSA-j288-q9x7-2f5v (recursión sin control con entradas largas) | 3.18.0 | No. |
| `org.bitbucket.b_c:jose4j` 0.9.5 | GHSA-3677-xxcr-wjqv (DoS con JWE comprimido) | 0.9.6 | No: no se usa JWE. |
| `org.jdom:jdom2` 2.0.6 | GHSA-2363-cqg2-863c (XXE en JDOM) | 2.0.6.1 | No: lee los XML del propio proyecto y del SDK, no datos externos. |

AGP 9.5.3 trae los mismos `bundletool` 1.18.3 y no se puede saber sin resolverlo si sube estos seis: se vuelve a lanzar `buildEnvironment` + OSV tras aplicar (paso 3) y el resultado se apunta aquí.

**Medida tras AGP 9.5.3 (8-12-2026, R-6 del dictamen del director).** `./gradlew buildEnvironment` con AGP 9.5.3, Kotlin 2.4.21 y Gradle 9.9.3 resuelve 118 artefactos, y OSV (`querybatch`, ecosistema `Maven`) da **los mismos seis con los mismos siete avisos** que con la 9.5.0: `bcprov-jdk18on` 1.80.2 (GHSA-9pwp-9qqc-pr26 y GHSA-qp49-qgx5-5m26), `bcpkix-jdk18on` 1.80.2 (GHSA-wg6q-6289-32hp), `guava` 33.4.0-jre (GHSA-xxph-c9ww-hj94), `commons-lang3` 3.16.0 (GHSA-j288-q9x7-2f5v), `jose4j` 0.9.5 (GHSA-3677-xxcr-wjqv) y `jdom2` 2.0.6 (GHSA-2363-cqg2-863c). AGP 9.5.3 no los sube. Por R-6 no se fuerzan con `constraints`: quedan como riesgo con nombre en `progress.md` («Parte 1»), con su motivo. Se vuelve a medir con cada subida de AGP o de Kotlin (los plugins están en el mismo *classpath*): tras Kotlin 2.5.0, el resultado está más abajo, en esta misma sección.

**Medida tras Kotlin 2.5.0 (8-12-2026).** Con AGP 9.5.3 y los plugins de Kotlin 2.5.0, `buildEnvironment` sigue en 118 artefactos y OSV da los mismos seis con los mismos siete avisos: los plugins de Kotlin no los traen ni los cambian.

**`httpclient` 4.5.6, junto a R-6 (22-12-2026, auditoría de la parte 1, zona 3).** `org.apache.httpcomponents:httpclient` 4.5.6 tiene el aviso GHSA-7r82-7xv7-xcpj. No sale en la tabla porque no está en `buildEnvironment`: lo trae Android Lint, en la configuración `androidLintTool` de `:app`, y es la única configuración del proyecto que lo tiene. No va en el APK: `releaseRuntimeClasspath`, resuelto ese día, tiene 134 componentes y ninguno de `org.apache.httpcomponents` (de HTTP, solo `okhttp` 5.5.1), y el `verification-metadata.xml` lo lista porque guarda la suma de todo lo que se descarga. Mismo criterio que R-6: solo de compilación, no se fuerza y se vuelve a mirar con cada subida de AGP.

## 9. Crates de `nucleo/Cargo.lock`

`cargo audit`: 0 vulnerabilidades y 0 avisos (76 paquetes del *lock*, 75 de crates.io y el propio `clavero_nucleo`). OSV (`crates.io`): 0 avisos para los 75. `cargo deny`: advisories, bans, licencias y sources ok (solo avisa de que la licencia ISC de la lista permitida no se usa). Ninguno retirado (*yanked*). **Los 75 crates están en su última estable dentro de su línea.** Solo hay tres con una versión mayor más nueva, y los tres son tránsitos de `jni` que no se pueden subir sin cambiar `jni`; `syn` está dos veces (2.0.119, la última 2.x, por `jni-macros`; 3.0.10, la última, por `thiserror-impl`) y no se puede unir:

- `walkdir` 2.5.1 → 3.0.0 (solo `[build-dependencies]` de `jni`, no va en la `.so`);
- `windows-sys` 0.61.2 → 0.101.0 y `windows-link` 0.2.1 → 0.101.0 (solo Windows; `jni` y `winapi-util`; no van en la `.so` de Android).

| Crate | Versión | Última estable | Licencia (la que usa Clavero, como en `NOTICE`) | OSV | RustSec |
|---|---|---|---|---|---|
| aead | 0.6.1 | 0.6.1 | MIT OR Apache-2.0 | 0 | 0 |
| aes | 0.9.4 | 0.9.4 | MIT OR Apache-2.0 | 0 | 0 |
| aes-gcm | 0.11.1 | 0.11.1 | Apache-2.0 OR MIT | 0 | 0 |
| argon2 | 0.6.0 | 0.6.0 | MIT OR Apache-2.0 | 0 | 0 |
| arrayvec | 0.7.9 | 0.7.9 | MIT OR Apache-2.0 | 0 | 0 |
| base64ct | 1.8.3 | 1.8.3 | Apache-2.0 OR MIT | 0 | 0 |
| blake2 | 0.11.0 | 0.11.0 | MIT OR Apache-2.0 | 0 | 0 |
| blake3 | 1.8.9 | 1.8.9 | CC0-1.0 OR Apache-2.0 OR Apache-2.0 WITH LLVM-exception | 0 | 0 |
| block-buffer | 0.12.2 | 0.12.2 | MIT OR Apache-2.0 | 0 | 0 |
| bytes | 1.12.2 | 1.12.2 | MIT | 0 | 0 |
| camellia | 0.2.1 | 0.2.1 | MIT OR Apache-2.0 | 0 | 0 |
| cc | 1.13.0 | 1.13.0 | MIT OR Apache-2.0 | 0 | 0 |
| cfg-if | 1.0.5 | 1.0.5 | MIT OR Apache-2.0 | 0 | 0 |
| chacha20 | 0.10.2 | 0.10.2 | MIT OR Apache-2.0 | 0 | 0 |
| chacha20poly1305 | 0.11.0 | 0.11.0 | Apache-2.0 OR MIT | 0 | 0 |
| cipher | 0.5.2 | 0.5.2 | MIT OR Apache-2.0 | 0 | 0 |
| cmov | 0.5.4 | 0.5.4 | Apache-2.0 OR MIT | 0 | 0 |
| combine | 4.6.10 | 4.6.10 | MIT | 0 | 0 |
| constant_time_eq | 0.6.2 | 0.6.2 | CC0-1.0 OR MIT-0 OR Apache-2.0 | 0 | 0 |
| cpubits | 0.1.1 | 0.1.1 | MIT OR Apache-2.0 | 0 | 0 |
| cpufeatures | 0.3.1 | 0.3.1 | MIT OR Apache-2.0 | 0 | 0 |
| crypto-common | 0.2.2 | 0.2.2 | MIT OR Apache-2.0 | 0 | 0 |
| ctr | 0.10.1 | 0.10.1 | MIT OR Apache-2.0 | 0 | 0 |
| ctutils | 0.4.9 | 0.4.9 | Apache-2.0 OR MIT | 0 | 0 |
| digest | 0.11.3 | 0.11.3 | MIT OR Apache-2.0 | 0 | 0 |
| find-msvc-tools | 0.1.17 | 0.1.17 | MIT OR Apache-2.0 | 0 | 0 |
| ghash | 0.6.0 | 0.6.0 | Apache-2.0 OR MIT | 0 | 0 |
| hkdf | 0.13.0 | 0.13.0 | MIT OR Apache-2.0 | 0 | 0 |
| hmac | 0.13.0 | 0.13.0 | MIT OR Apache-2.0 | 0 | 0 |
| hybrid-array | 0.4.15 | 0.4.15 | MIT OR Apache-2.0 | 0 | 0 |
| inout | 0.2.6 | 0.2.6 | MIT OR Apache-2.0 | 0 | 0 |
| jni | 0.22.4 | 0.22.4 | MIT OR Apache-2.0 | 0 | 0 |
| jni-macros | 0.22.4 | 0.22.4 | MIT OR Apache-2.0 | 0 | 0 |
| jni-sys | 0.4.1 | 0.4.1 | MIT OR Apache-2.0 | 0 | 0 |
| jni-sys-macros | 0.4.1 | 0.4.1 | MIT OR Apache-2.0 | 0 | 0 |
| keccak | 0.2.2 | 0.2.2 | Apache-2.0 OR MIT | 0 | 0 |
| libc | 0.2.191 | 0.2.191 | MIT OR Apache-2.0 | 0 | 0 |
| log | 0.4.35 | 0.4.35 | MIT OR Apache-2.0 | 0 | 0 |
| memchr | 2.8.4 | 2.8.4 | Unlicense OR MIT | 0 | 0 |
| password-hash | 0.6.1 | 0.6.1 | MIT OR Apache-2.0 | 0 | 0 |
| pbkdf2 | 0.13.0 | 0.13.0 | MIT OR Apache-2.0 | 0 | 0 |
| phc | 0.6.1 | 0.6.1 | Apache-2.0 OR MIT | 0 | 0 |
| poly1305 | 0.9.1 | 0.9.1 | Apache-2.0 OR MIT | 0 | 0 |
| polyval | 0.7.3 | 0.7.3 | Apache-2.0 OR MIT | 0 | 0 |
| proc-macro2 | 1.0.107 | 1.0.107 | MIT OR Apache-2.0 | 0 | 0 |
| quote | 1.0.47 | 1.0.47 | MIT OR Apache-2.0 | 0 | 0 |
| rustc_version | 0.4.1 | 0.4.1 | MIT OR Apache-2.0 | 0 | 0 |
| rustversion | 1.0.23 | 1.0.23 | MIT OR Apache-2.0 | 0 | 0 |
| salsa20 | 0.11.0 | 0.11.0 | MIT OR Apache-2.0 | 0 | 0 |
| same-file | 1.0.6 | 1.0.6 | Unlicense/MIT | 0 | 0 |
| scrypt | 0.12.0 | 0.12.0 | MIT OR Apache-2.0 | 0 | 0 |
| semver | 1.0.28 | 1.0.28 | MIT OR Apache-2.0 | 0 | 0 |
| serpent | 0.6.0 | 0.6.0 | MIT OR Apache-2.0 | 0 | 0 |
| sha1 | 0.11.0 | 0.11.0 | MIT OR Apache-2.0 | 0 | 0 |
| sha2 | 0.11.3 | 0.11.3 | MIT OR Apache-2.0 | 0 | 0 |
| sha3 | 0.12.0 | 0.12.0 | MIT OR Apache-2.0 | 0 | 0 |
| shlex | 2.0.1 | 2.0.1 | MIT OR Apache-2.0 | 0 | 0 |
| simd_cesu8 | 1.2.1 | 1.2.1 | Apache-2.0 OR MIT | 0 | 0 |
| simdutf8 | 0.1.5 | 0.1.5 | MIT OR Apache-2.0 | 0 | 0 |
| sponge-cursor | 0.1.0 | 0.1.0 | MIT OR Apache-2.0 | 0 | 0 |
| static_assertions | 1.1.0 | 1.1.0 | MIT OR Apache-2.0 | 0 | 0 |
| subtle | 2.6.1 | 2.6.1 | BSD-3-Clause | 0 | 0 |
| syn | 2.0.119 | 2.0.119 (última 2.x) | MIT OR Apache-2.0 | 0 | 0 |
| syn | 3.0.10 | 3.0.10 | MIT OR Apache-2.0 | 0 | 0 |
| thiserror | 2.0.21 | 2.0.21 | MIT OR Apache-2.0 | 0 | 0 |
| thiserror-impl | 2.0.21 | 2.0.21 | MIT OR Apache-2.0 | 0 | 0 |
| twofish | 0.8.0 | 0.8.0 | MIT OR Apache-2.0 | 0 | 0 |
| twofish-tablas (desde la 1.9 bis) | 0.8.0 | — (no está en crates.io) | MIT OR Apache-2.0 | — | — |
| typenum | 1.20.1 | 1.20.1 | MIT OR Apache-2.0 | 0 | 0 |
| unicode-ident | 1.0.27 | 1.0.27 | (MIT OR Apache-2.0) AND Unicode-3.0 | 0 | 0 |
| universal-hash | 0.6.1 | 0.6.1 | MIT OR Apache-2.0 | 0 | 0 |
| walkdir | 2.5.1 | 3.0.0 | Unlicense/MIT | 0 | 0 |
| winapi-util | 0.1.11 | 0.1.11 | Unlicense OR MIT | 0 | 0 |
| windows-link | 0.2.1 | 0.101.0 | MIT OR Apache-2.0 | 0 | 0 |
| windows-sys | 0.61.2 | 0.101.0 | MIT OR Apache-2.0 | 0 | 0 |
| zeroize | 1.9.2 | 1.9.2 | Apache-2.0 OR MIT | 0 | 0 |

El paquete sin `source` es el propio `clavero_nucleo`. Desde la tarea 1.9 bis (22-12-2026) son dos, con `twofish-tablas`; `CrateLicensesTest` y `comprobar-twofish.sh` exigen que sean exactamente esos.

## 10. Propuesta

Una fila por cada fila de las secciones 3 a 9. «Subir» significa a la última estable, sin alfa, beta ni rc. Nada de esto está aplicado.

### 10.1 Catálogo de Gradle (sección 3)

| # | Propuesta |
|---|---|
| C1 agp | **Subir a 9.5.3.** Solo compilación; sin avisos; R28 se revalúa (ver R-5): ya no hay motivo para quedarse en 9.5.0, 9.5.2 y 9.5.3 son parches. |
| C2 kotlin | **Subir a 2.5.0** (los plugins y el compilador juntos). Si la suite o `lint` dan avisos nuevos, se arreglan en esta tarea. |
| C3 coreKtx | **Subir a 1.19.1**, con `compileSdk` 37 (R-1). |
| C4 activityCompose | **Subir a 1.13.0.** |
| C5 lifecycle | **Subir a 2.11.1.** Hoy resuelve 2.10.0 por los tránsitos. |
| C6 navigationCompose | **Subir a 2.10.2.** |
| C7 composeBom | **Subir a 2026.12.00** con `compileSdk` 37 (R-1); repetir `NoLearningInput` con Gboard en el móvil y apuntarlo en el README. Aplicado (tarea 1.1 bis): 2026.09.00, excepción con nombre (Ruling del director, 9-12-2026; fila C7 y §13): la 2026.12.00 pide `compileSdk` 37.1 y material3 1.5.0 da avisos de Kotlin que no se arreglan en código. |
| C8 okhttp | **Subir a 5.5.1** (con `mockwebserver`). |
| C9 serialization | **Subir a 1.13.0.** |
| C10 coroutines | **Subir a 1.11.0.** |
| C11 junit | **Se queda** (4.13.2 es la última). |
| C12 bouncycastle | **Subir a 1.87.** |
| C13 biometric | **Subir a 1.4.0**; repetir en el móvil la huella (activar, desbloquear, desactivar). Aplazada a la tarea 1.1 ter (dictamen; §13); sigue en 1.1.0. |
| C14 fragment | **Se queda en 1.9.1** (ya es la última estable); `checkFragmentVersion` se mantiene. |
| C15 zxingEmbedded | **Se queda** (4.3.0 es la última). |
| (licenseReport) | **Subir a 3.1.6.** |

### 10.2 Herramientas (sección 4)

| # | Propuesta |
|---|---|
| T1 Gradle | **Subir a 9.9.3**, con su suma `4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b`; actualizar la comprobación del `gradle-wrapper.jar` de la CI si cambia. |
| T2 JDK | **Se queda** en Temurin 17 y 21 (R-3). |
| T3 NDK | **Subir a 30.0.16248370**, con la comprobación de la `.so` de la CI y `NOTICE` (R-4 no hace falta). |
| T4 cargo-ndk | **Se queda** (4.1.2, la última). |
| T5 Rust | **Subir a 1.100.1**; releer la lista del `std` de `NOTICE`. |
| T6 nightly de Miri | **Se queda** en `nightly-2026-11-15` (R-4). |
| T7 cargo-deny, T8 cargo-audit | **Se quedan** (ya son las últimas). |
| T9 `ubuntu-latest` | Nada. |
| (Build Tools 36.0.0 y plataforma 36) | Con R-1: **plataforma Android 37.0**; Build Tools 36.0.0 se queda (el mínimo y la versión por defecto de AGP 9.5; la 37.0.0 existe, estable). |

### 10.3 Acciones (sección 5)

| # | Propuesta |
|---|---|
| A1 checkout | **Subir a v7.0.1** (`3d3c42e5aac5ba805825da76410c181273ba90b1`). |
| A2 setup-java | **Subir a v6.3.0** (`d1374f8ac74474200d16ef8ecee22c7ae7a51880`). |
| A3 upload-artifact | **Subir a v7.0.2** (`cf430e030ddbb5b0abf93d22962f4752f3646cd9`). |
| A4 download-artifact | **Subir a v8.0.2** (`9000827ccba6bdab643e8b6fd33ac0654aef8333`). El aviso GHSA-cxww-7g56-2vh6 no afecta a la 4.3.0 actual. |
| A5 action-gh-release | **Subir a v3.0.5** (`88b783939ccdbabad21b9a37510aed7fad5f2e60`, el *commit* de la etiqueta anotada). Esta es la acción que adjunta el APK: tras subirla, probar un flujo con una *release* en borrador (`docs/PUBLICAR.md`, §3.7). |

Las cinco siguen fijadas por SHA, con el comentario de la versión.

### 10.4 Tránsitos del APK (sección 6)

- **Se mueven con sus padres, sin ninguna acción propia:** las familias `androidx.compose`, `lifecycle`, `navigation`, `activity`, `core`, `savedstate`, `collection`, `annotation`, `emoji2`, `profileinstaller`, `tracing`, `concurrent`, `versionedparcelable`, `graphics`, `okio`, `okhttp3`, `kotlin` y `kotlinx` y `jspecify`. Tras aplicar, `dependencies` comprueba que no queda ninguna con versión nueva por culpa de un padre; si quedara, se apunta.
- **Se quedan** (R-2): `com.google.zxing:core` 3.4.1; `androidx.appcompat` 1.2.0, `appcompat-resources`, `autofill`, `customview`, `drawerlayout`, `loader`, `vectordrawable` y `viewpager` (los trae `zxing-android-embedded`); `org.jetbrains:annotations` 23.0.0 y `com.google.guava:listenablefuture` 1.0.

### 10.5 Crates (sección 9)

Los 75 **se quedan**: están en su última estable (`syn` 2.0.119 es la última 2.x; la 3.0.10 de `thiserror-impl` ya es la última). `walkdir` 3.0.0 y `windows-*` 0.101.0 no se pueden usar sin cambiar `jni`, y no van en la `.so` (R-7, informativa). No hay `Cargo.lock` que regenerar salvo que cambie algo con Rust 1.100.1 (`cargo update` no es necesario).

### 10.6 Resumen de la propuesta

- **Subidas:** 21 (AGP, Kotlin, core-ktx, activity-compose, lifecycle, navigation-compose, BOM de Compose, okhttp, serialization, coroutines, Bouncy Castle, biometric, licenseReport, Gradle, NDK, Rust y las cinco acciones).
- **Se quedan con motivo de «ya es la última»:** junit, fragment, zxing-embedded, cargo-ndk, cargo-deny, cargo-audit y los 75 crates.
- **Excepciones a la regla (Rulings):** R-1 a R-4 y R-6; R-5 y R-7 son informativas.

## 11. Excepciones (Rulings para el director)

- **R-1, `compileSdk` 37 y la BOM de Compose (decisión del director, la más grande).** `core` 1.19.0 en adelante, `ui` 1.12 en adelante y `material3` 1.5.0 exigen `compileSdk` 37, y `ui` 1.13, 37.1 (`minCompileMinorSdk=1`; corregido en la tarea 1.1 bis, fila C7) (comprobado en el `aar-metadata.properties` de cada AAR; `activity` 1.13.0 pide 36 y `biometric` 1.4.0, 36.1). Hoy el proyecto compila con 36 y el SDK local tiene solo `android-36`.
  - **Opción (a), la que propongo:** subir el `compileSdk` a 37 (la plataforma 37.0 es estable y AGP 9.5 admite hasta la API 37) y mantener `targetSdk` 36, así que el comportamiento en ejecución no cambia; hay que instalar `platforms;android-37.0` en la CI (`sdkmanager`), en los comentarios de `docs/PUBLICAR.md` si se cita, y revisar los avisos nuevos de `lint`. Con esto, todo el catálogo queda en la última.
  - **Opción (b), excepción:** quedarse con `compileSdk` 36 y limitar a BOM 2026.06.00 (ui 1.11.3, material3 1.4.0, compileSdk 35) y `core-ktx` 1.18.0 (compileSdk 36). Sin vulnerabilidades en ninguna; se queda atrás una versión mayor de `material3` y de Compose. Solo tendría sentido si el director no quiere tocar `compileSdk`.
  - En cualquiera de las dos, el comentario de Gboard manda: repetir en el móvil «campo normal y campo en un diálogo» con `NoLearningInput` y anotarlo en el README, «Pruebas de la 3.0, parte 1».
- **R-2, tránsitos que no se mueven con ningún padre.** `zxing:core` 3.4.1 (3.5.4 existe), `appcompat` 1.2.0 y sus compañeros de AndroidX, `org.jetbrains:annotations` 23.0.0 y `listenablefuture` 1.0 los fijan `zxing-android-embedded` 4.3.0 (ya la última), Kotlin y Guava (ese `1.0` es un artefacto vacío; `9999.0-empty-to-avoid-conflict-with-guava` es solo su sustituto). Subirlos exigiría una restricción propia (`constraints`) por cada uno, sin ningún aviso de seguridad que lo justifique, y el escáner QR (`zxing-android-embedded` usa `appcompat` 1.2.0 en su actividad) tendría que repetirse en el móvil. Propongo **quedarse**; si el director quiere subirlos, se hace en una tarea aparte con prueba del escáner.
- **R-3, JDK.** «La última estable» sería la 25 (LTS); propongo **quedarse en 17 (APK) y 21 (`jvm-check`)**: son LTS con parches de seguridad, `AGP 9.5` pide 17 como mínimo, `app` compila a `VERSION_17` y subir el JDK no cambia nada del APK. La CI (`setup-java` v6) instala el último parche de cada una.
- **R-4, nightly de Miri.** `nightly-2026-11-15` es una fecha fijada a propósito para que Miri sea reproducible; no hay «última estable». Se queda salvo que Rust 1.100.1 exija otra (se comprueba al aplicar; si hace falta una más nueva, se fija otra fecha y se anota).
- **R-5, AGP y R8 (informativa, antes R28).** R28 los dejó en 9.5.0 porque 9.5.1 no arreglaba nada público. 9.5.2 y 9.5.3 ya sí (o son parches sin impacto) y no hay ningún motivo para quedarse: propongo **9.5.3**. Es solo de compilación.
- **R-6, el *classpath* de compilación de AGP 9.5.0** (sección 8). Seis artefactos con avisos (Bouncy Castle 1.80.2 con un aviso crítico, Guava, commons-lang3, jose4j y JDOM). No van en el APK ni afectan a la app (son herramientas de compilación que leen los archivos del propio proyecto). La app y el APK usan `bcprov` 1.86 (1.87 propuesto). Propongo **no forzarlos con `buildscript { constraints }`** salvo que AGP 9.5.3 siga trayéndolos y el director lo pida: forzar una versión distinta de la que AGP probó puede romper la firma o R8. Se vuelve a medir tras aplicar.
- **R-7, informativa:** `walkdir` 3.0.0 y `windows-*` 0.101.0 no pueden usarse sin cambiar `jni`, y no van en la `.so`; sin efecto.

## 12. Cosas que el director debería saber antes de decidir

- Ninguna dependencia nueva se añade; ninguna licencia cambia (todo sigue en Apache-2.0, MIT, BSD o la Bouncy Castle Licence; el EPL-1.0 de junit es solo de tests). `checkLicense` y `NOTICE` se repasan al aplicar.
- Si se aplican las subidas de AndroidX y de Compose, cambia el contenido del APK y de `verification-metadata.xml`; el diff se revisa para que solo cambien las entradas de lo actualizado.
- Subir Rust cambia la lista del `std` de `NOTICE` y puede cambiar el tamaño de la `.so`; la comprobación de la `.so` de la CI (16 KB, símbolos) hay que repetirla.
- El APK que sale de esta tarea cambia bastante (Compose, Material 3, Biometric, okhttp): las pruebas en el móvil de la 3.0, parte 1 (README) crecen con Gboard, huella, escáner QR, pantalla de red y el cliente de «Comprobar filtraciones». Quedan para el dueño.
- `gh` no tiene acceso a las acciones en esta sesión: las versiones de las acciones salen de `git ls-remote` y de sus README, no de las *releases*. Las notas de las versiones mayores de las acciones no se han leído completas.

## 13. Aplicado (tarea 1.1 bis, 8 y 9-12-2026)

Un commit por grupo, en el orden del dictamen del director, cada uno con su trozo de `verification-metadata.xml` (cada suma nueva, comprobada contra el archivo publicado en Google Maven, Maven Central o el portal de plugins de Gradle) y la suite en verde. El informe, con los hashes y los resultados, está en `.superpowers/sdd/2026-12-08-clavero-3.0-parte-1/task-1.1bis-report.md`.

| Grupo | Estado |
|---|---|
| T1 Gradle 9.9.3 | Aplicado. |
| C1 y C16 AGP 9.5.3 y licenseReport 3.1.6 | Aplicados; R-6 vuelto a medir (§8). |
| C2, C9 y C10 Kotlin 2.5.0, serialization 1.13.0 y coroutines 1.11.0 | Aplicados, sin la salida a 2.4.21. |
| C12 Bouncy Castle 1.87 | Aplicado. |
| R-1 `compileSdk` 37 (`targetSdk` 36) | Aplicado. |
| C3 a C6 y C8 core 1.19.1, activity 1.13.0, lifecycle 2.11.1, navigation 2.10.2 y okhttp 5.5.1 | Aplicados. Arrastran Compose UI 1.11.2 antes de su commit, y con él `androidx.window` 1.5.0, que añade dos `uses-library` opcionales al manifiesto. Ruling (director, 9-12-2026): (b), se quitan con `tools:node="remove"` y `check-manifest.sh` rechaza cualquier `uses-library` (`progress.md`). |
| C7 BOM de Compose | **2026.09.00, excepción con nombre**: el director aprobó `compileSdk` 37.1 y la 2026.12.00 con salidas (9-12-2026), y se dio una: material3 1.5.0 deja obsoletos los campos de contraseña con `VisualTransformation`, que no se arreglan sin cambiar su comportamiento (`progress.md`). |
| T5 Rust 1.100.1 | Aplicado. `comprobar-blake3.sh` lee también la carpeta de compilación nueva de cargo 1.100 (`build/blake3/<hash>/run/stdout`). |
| T3 NDK 30.0.16248370 | Aplicado. |
| A1 checkout v7.0.1 y A2 setup-java v6.3.0 | Aplicados, fijados por SHA (comprobados con `git ls-remote`). |
| A3 upload-artifact v7.0.2 | **Aplazada** con A4 y A5: no se ha encontrado nada que confirme que download-artifact v4 lee lo que sube la v7 (condición del dictamen). |
| C13 biometric 1.4.0 | Aplazada a la tarea 1.1 ter (dictamen). |

Corrección a la §12 («Ninguna dependencia nueva se añade»): no se añade ninguna dependencia directa, pero sí entran tránsitos nuevos. En el APK: `androidx.window` 1.5.0 y `window-core`, `navigationevent` 1.1.2 (y su `-compose`) y `compose.runtime:runtime-retain`. En la compilación: `org.jetbrains.kotlin:typescript-export-standalone-embeddable` 2.5.0. Todos tienen la licencia Apache-2.0 y `checkLicense` pasa. Con la BOM 2026.09.00 salen otra vez `documentfile`, `dynamicanimation`, `legacy-support-core-utils`, `localbroadcastmanager`, `print` y `transition`, que había traído el commit de AndroidX.

## Tarea 1.9 bis (22-12-2026): la copia de `twofish`

- La `.so` lleva `twofish-tablas`, una copia modificada del crate `twofish` 0.8.0, en `nucleo/terceros/twofish-tablas/` (dictamen `abogado-1.9bis-twofish.md`; director, R14-2). `twofish` 0.8.0, el publicado, queda como dependencia de desarrollo: es el oráculo de los tests y no va en la `.so`.
- **Al mirar versiones nuevas:** ninguna base de avisos conoce el nombre `twofish-tablas`. Lo que hay que mirar es `twofish`. Qué lo ve en la CI (comprobado con avisos inventados en una copia de la base):
  - `cargo audit` falla solo con una vulnerabilidad; con un aviso *unsound* o *unmaintained* avisa y sale con 0.
  - `cargo deny --locked check` no lo ve: `exclude-dev = true` saca las dependencias de desarrollo.
  - El paso «Advisories, with the development dependencies too» (R14-13, ronda de la 1.9 bis) corre `cargo deny … check advisories` con una copia de `deny.toml` con `exclude-dev = false`: falla también con *unsound*, *unmaintained* y una versión retirada. Mira **todas** las dependencias de desarrollo; un `ignore` pide un Ruling del director.
- **Se retira** cuando RustCrypto publique una versión que cumpla O1 y O2 (`CLAUDE.md`, «Solo primitivas estándar»).
