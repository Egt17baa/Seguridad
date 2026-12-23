# El Abogado Digital: Robolectric 4.18.1, solo para tests

**Veredicto: puede entrar, con un cambio obligatorio (O-1).** La ley y las licencias no lo impiden. Lo impide la letra de nuestra regla, que nombra la CDDL y la GPL-2.0-only entre las que «nunca entran». Hay dos salidas:
- **A (recomendada):** cambiar `javax.annotation-api` por una pieza equivalente con Apache-2.0. No hace falta preguntar al dueño ni tocar la regla.
- **B:** si con A no arranca, se queda la pieza actual, con decisión del dueño y una frase nueva en la regla.

Revisado en `/home/user/clavero-campo-0b`, `4f3283ad`. No he compilado ni ejecutado nada.

## 1. ¿Puede entrar como dependencia de test?

**Legalmente, sí.**

**Es GPL-2.0-only, a elección con la CDDL:**
- El POM declara «CDDL + GPLv2 with classpath exception».
- La cabecera de `Priority.java`, en la etiqueta 1.3.2 de su repositorio, dice «General Public License Version 2 **only** ("GPL") or the […] ("CDDL")». Aplica la excepción de *classpath* a ese archivo y deja elegir al que lo recibe.
- `META-INF/LICENSE.txt` del `.jar` trae la CDDL **1.0**, la GPLv2 y la excepción. La cabecera enlaza a «CDDL+GPL-1.1». Esa diferencia es del autor y aquí no cambia nada.

**Aquí no importa que sea «only»:**
- La GPLv2 §0 dice «The act of running the Program is not restricted». Sus obligaciones nacen al copiar, modificar o distribuir, y el proyecto no la modifica ni la distribuye.
- Está solo en `testPruebaCampoImplementation` (`app/build.gradle.kts:153`), así que no se combina con nada que se entregue.
- Es el criterio ya dado para R8 y JUnit (`abogado-3.0-gplv3.md`, fila «Herramientas que no van en el APK»). La GPLv3 §1 excluye de la fuente correspondiente esas herramientas generales (de memoria).
- Si algún día se distribuyera, la incompatibilidad con la GPL-3.0-only sí habría que estudiarla.

**La regla del proyecto es más estricta que la ley.** `CLAUDE.md` no hace excepción para los tests. El matiz «sin licencia secundaria compatible» acompaña a EPL y EUPL, no a la CDDL.

**O-1.** Antes de fusionar, salida A o salida B completa. Obliga la regla del proyecto, no la licencia.

## 2. ¿Hace falta el dueño?

- **Con A, no:** todo lo que queda es permisivo.
- **Con B, sí,** porque se añade una excepción a su regla. La pregunta:

> Para probar el campo de contraseña sin un móvil hace falta una pieza pequeña cuya licencia no está entre las que admites (CDDL o GPL 2); solo se usa al hacer las pruebas y nunca va dentro de Clavero. ¿La aceptas solo para las pruebas?

## 3. Qué se escribe y dónde

| Sitio | Qué |
|---|---|
| `NOTICE`, Licencias y `assets/licenses/` | **Nada.** Recogen lo que se distribuye. |
| `config/allowed-licenses.json` | **Nada.** `checkLicense` solo mira `releaseRuntimeClasspath`. No se añade la CDDL ni la GPL. |
| README, tras «Herramientas de compilación» (línea 279) | R-1 |
| `app/build.gradle.kts:151-152` | Con A, obligatorio: el comentario actual dejaría de ser cierto. Con B, vale como está. |
| `CLAUDE.md` | Solo con B, obligatorio |

**R-1, README (A):**
> **Tests del campo de contraseña (3.0).** Los tests de la variante `pruebaCampo` usan Robolectric (MIT) y dos imágenes de Android publicadas por ese proyecto, que declaran Apache-2.0. Solo se usan para probar: no van en el APK ni se publican con él.

**Con B, se añade al final:**
> Robolectric necesita `javax.annotation-api`, que se ofrece con CDDL o con GPL-2.0 y excepción de *classpath*; también se queda en los tests.

**Comentario de Gradle (A), en lugar de la segunda línea:**
> `// Its javax.annotation-api (CDDL, or GPL 2 only with the classpath exception) is replaced by Tomcat's annotations (Apache-2.0).`

**`CLAUDE.md` (B), tras «ni licencias con condiciones añadidas»:**
> Única excepción, solo para los tests (dueño, [fecha]): `javax.annotation:javax.annotation-api` 1.3.2 (CDDL o GPL-2.0-only con excepción de *classpath*), que necesita Robolectric. Nunca va en un APK ni en otro archivo publicado, y no sirve de precedente.

**No se debe poner:**
- que Clavero «lleva», «incluye» o «usa» Robolectric, sin decir que es en los tests;
- que todas las dependencias son permisivas, si se elige B;
- que las imágenes son «100 % Apache-2.0»: se escribe «declaran».

## 4. Las imágenes de Android en la CI

**Se pueden guardar en la caché. Recomiendo seguir descargándolas cada vez (R-2).**

- No son las del SDK de Google. La prohibición de copiar de O-6 (`abogado-partes-P-0bis-inicio.md`) no las alcanza.
- Su POM declara Apache-2.0 y explica que se compilan desde el código fuente, lo que «allows compiling binaries from source and then distributing those versions». La Apache-2.0 §2 permite reproducir (de memoria).
- Hoy no hay caché: no he visto ningún paso de caché en los flujos, y `setup-java` se usa sin ella en `prueba-campo`.
- En un repositorio público, un PR desde un *fork* puede leer la caché de la rama base (de memoria). Por eso prefiero no guardarlas.

**O-2. No se redistribuyen.** Ni al repositorio, ni como artefacto de la CI, ni en una *release*.
- No he encontrado ningún archivo de licencia ni de avisos dentro de los dos `.jar`.
- Llevan clases de terceros (`org/apache`, `com/google`, y en la de Android 16 también `org/brotli` y `org/tukaani`) y algunas de `java/lang`. No he mirado sus licencias una a una.
- Repartirlas exigiría entregar esas licencias y avisos (Apache-2.0 §4, de memoria).
- Hoy se cumple: `prueba-campo` solo sube su APK.

## 5. Alternativa sin CDDL

En las clases de Robolectric 4.18.1 que he mirado, lo único que usan de esa pieza es la anotación `javax.annotation.Priority` (en `robolectric`, `sandbox`, `utils` y `nativeruntime`).

| Pieza | Licencia | Valoración |
|---|---|---|
| **`org.apache.tomcat:tomcat-annotations-api` 9.0.x** | Apache-2.0 (POM de la 9.0.98 y cabecera de `Priority.java` en la rama 9.0.x) | **La recomendada** |
| `jakarta.annotation:jakarta.annotation-api` 1.3.5 | EPL-2.0 o GPL-2.0 con excepción de *classpath* (cabecera del archivo) | Segunda opción. Sin CDDL, pero pide aplicar el criterio de JUnit y decirlo en el README. |

- Tiene que ser Tomcat **9**: desde la 10 el paquete es `jakarta.annotation` (de memoria).
- Se excluye `javax.annotation-api` de Robolectric, se añade la otra en `testPruebaCampoImplementation` con su SHA-256, y se quita la antigua de `verification-metadata.xml` si nadie más la usa.
- **Falta probarlo:** que el `.jar` elegido trae `javax/annotation/Priority.class` y que los tests pasan. No pude descargarlo.

No recomiendo escribir una copia propia de la anotación: no hace falta y roza la regla de no copiar código.

## Licencias contrastadas

- **En los POM:** los 12 módulos de Robolectric 4.18.1 (MIT); las dos imágenes, `nativeruntime-dist-compat`, `sqlite4java`, `conscrypt`, `snakeyaml`, `jspecify`, `j2objc-annotations`, `error_prone_annotations`, `test-parameter-injector`, `monitor` y `espresso-idling-resource` (Apache-2.0); `asm` (BSD-3-Clause); ICU4J (Unicode-3.0).
- **En el POM padre:** Guava y `auto-value-annotations` (Apache-2.0).
- **Sin contrastar:** `failureaccess`, cuyo POM no declara licencia, y `asm-tree` y `asm-commons`, que no abrí. El inventario los da por Apache-2.0 y BSD-3-Clause.
- **Fuera de los POM:** no he revisado el código nativo de `nativeruntime-dist-compat`, `sqlite4java` ni `conscrypt`. Como no se distribuye, no bloquea.

## Para `progress.md`

> **Abogado, Robolectric 4.18.1 (solo tests): puede entrar, con O-1.** `javax.annotation-api` 1.3.2 es CDDL o GPL-2.0-**only** con excepción de *classpath* (cabecera de `Priority.java`, comprobada). No hay problema legal, porque no se distribuye ni se combina con la app, pero la regla del proyecto la excluye. **O-1:** salida A, cambiarla por `org.apache.tomcat:tomcat-annotations-api` 9.0.x (Apache-2.0; falta probar que arranca), sin decisión del dueño; si no arranca, salida B, pregunta al dueño y excepción con nombre en `CLAUDE.md`. **O-2:** las imágenes de Android de Robolectric no van al repositorio, a los artefactos ni a una *release*. **R-1:** párrafo del README. **R-2:** la caché de la CI se permite, pero se recomienda descargarlas cada vez, como ahora. Nada en `NOTICE`, Licencias ni `allowed-licenses.json`. El comentario de `app/build.gradle.kts:151-152` cambia con A.
