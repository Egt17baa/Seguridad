# Revisión de la tarea P.5

**Veredicto: aprobada, con cambios.** No he encontrado ningún Crítico ni Alto nuevo. Hay 2 Medios, 6 Bajos y 3 Informativos.

- **La separación funciona.** Ni una dependencia que corra al compilar ni un artefacto llegan a la clave por el flujo de P.5.
- **Antes de cerrar la tarea:** M-1, M-2, B-1 y B-2. Son arreglos cortos. B-3 puede ir en P.8.
- **C-3 sigue abierto y es el riesgo mayor. Gravedad Alta, anterior a P.5 y ya aceptado con nombre.** Quien pueda subir una rama a este repositorio puede leer la clave con un flujo cambiado, sin pasar por el entorno `firma`. P.5 no lo cambia, y el informe del autor lo dice.

He revisado `aa04d661`, `3964a2f6` y `3bb5d543` en un clon propio, ya borrado. El árbol del autor no lo he tocado.

## Hallazgos

### M-1 (Medio): el test que sustituye a GitHub mientras dure C-3 se esquiva cambiando las mayúsculas
- **Dónde:** `WorkflowHardeningTest.kt:208`. Busca `\bsecrets\b` y `SEGURIDAD_` distinguiendo mayúsculas y sobre el texto sin interpretar.
- **Escenario:** entra en `main` un paso de `build` con `${{ SECRETS.seguridad_key_password }}`. El plan dice de C-3 que «lo impide el test, no GitHub», y el test no lo ve. La clave volvería a estar junto a Gradle.
- **Evidencia:** la clase `WorkflowHardeningTest` queda en verde con ese paso y también con `"${{ \u0073ecrets.\u0053EGURIDAD_KEY_PASSWORD }}"`. Que GitHub no distingue mayúsculas en los contextos y en los nombres de los secretos lo sé por su documentación y su *runner*. No lo he probado en la CI.
- **Arreglo:**
  - comparar sin distinguir mayúsculas;
  - rechazar `\u`, `\x` y `\U` en los flujos;
  - añadir las dos copias alteradas.

### M-2 (Medio): el `env:` global del flujo no está fijado, y con él se ejecuta código en el paso `Sign`
- **Dónde:** `build-apk.yml:32`. `signingJobProblems` y `secrets` solo miran las líneas de cada trabajo.
- **Escenario:** alguien añade una línea al `env:` de arriba: `BASH_ENV: $(curl …)`. Bash expande ese valor en cada `bash` no interactivo, también en el que tiene los cuatro secretos. `JAVA_TOOL_OPTIONS: -javaagent:…` hace lo mismo con `apksigner`. Las líneas de `firma` siguen idénticas.
- **Evidencia:** los dos cambios dejan la clase en verde. En local, `BASH_ENV='$(echo EJECUTADO >&2)' bash -c true` ejecuta la orden.
- **Arreglo:** exigir que las líneas fuera de `jobs:` sean exactamente las de hoy (`name`, `on`, `permissions` y `env` con solo `UPLOAD_CERT_SHA256`), con esas dos copias alteradas.

### B-1 (Bajo): `comprobar-firma.py` acepta datos sin firmar dentro del bloque v2
- **Dónde:** `comprobar-firma.py:85`. Mira el identificador del bloque, no su contenido.
- **Escenario:** alguien añade bytes al final del bloque `0x7109871a` de un APK ya firmado. No permite ejecutar código, pero el APK ya no es «el sin firmar más la firma, y nada más», y su SHA-256 cambia.
- **Evidencia:** firmé con una clave mía y añadí 240 bytes tras el firmante. En otra copia añadí 80 dentro del firmante. `apksigner` 37.0.0 da 0 en los dos, y el guion dice «es el APK sin firmar más una firma v2».
- **Arreglo:** recorrer el bloque y exigir un firmante, sus tres campos, un resumen y una firma, sin bytes de sobra. Añadir los dos casos al ensayo.

### B-2 (Bajo): ni `FirmarTest` ni el ensayo ven una fuga de la clave cuando la firma sale bien
- **Dónde:** `FirmarTest.kt:30` y su primer test; `ensayo-firma.sh:52` y `:114`.
- **Evidencia:** estos cambios en `firmar.sh` dejan los dos en verde:

| Cambio | Por qué importa |
|---|---|
| `echo "$CLAVE_ALMACEN"` tras firmar | Contraseña en el registro. GitHub enmascara el valor exacto |
| `base64 "$carpeta/almacen"` tras firmar | GitHub probablemente no lo enmascara, porque las líneas se cortan a 76 y ya no son el valor exacto del secreto |
| Copiar el almacén a `$TMPDIR` | El ensayo solo mira `RUNNER_TEMP` |
| Enseñar el registro de `apksigner` al fallar | El `apksigner` de mentira no escribe nada |

- **Arreglo:**
  - exigir que la salida buena sea exactamente `firmar: <ruta>, solo con v2`;
  - darle al test un `TMPDIR` propio y exigir que quede vacío;
  - que el `apksigner` de mentira escriba el alias y las contraseñas antes de fallar.

### B-3 (Bajo): `release-apk` no comprueba que publica el APK que se comprobó
- **Dónde:** `build-apk.yml:986-1010`. Descarga `Clavero-apk` otra vez, sin compararlo, y `comprobar-firma` no da su SHA-256 como salida del trabajo.
- **Escenario:** otro trabajo comprometido de la misma ejecución sustituye `Clavero-apk` después de `comprobar-firma`. Hoy es poco probable: con una etiqueta, casi todos los demás trabajos ya han acabado.
- **Evidencia:** añadir a `release-apk` un `curl -o Clavero.apk …` deja los tests en verde. La regla de P.8 pide comparar con la salida de `build`, que es la suma del APK **sin firmar**.
- **Arreglo, en P.8:** que `comprobar-firma` dé `sha256` en `outputs`, que `publicar` lo compare antes de nada y que la regla del plan nombre esa suma. Hasta entonces nadie empuja etiquetas.

### B-4 (Bajo): el ensayo no ejercita varias comprobaciones de `comprobar-firma.py`
- **Evidencia:** el ensayo sigue en «10 casos, bien» si se quita cualquiera de estas:
  - la comparación de bytes fuera de la zona de firma;
  - los nombres y el orden de las entradas;
  - la alineación a 16 KB;
  - el relleno entre las entradas y la zona;
  - un bloque v2 repetido;
  - la zona con dos tamaños distintos;
  - que el APK sin firmar ya venga firmado.
- El guion real sí rechaza las que probé con APK alterados: un byte cambiado, relleno con datos o demasiado largo, v2 repetido, comentario y bytes al final.
- Quitar la búsqueda de la v1, el número de firmantes o el código de `apksigner` tampoco se nota. Las otras comprobaciones las cubren, al menos en parte.
- **Arreglo:** tres casos más (un byte cambiado con las mismas entradas, una entrada de más y un APK desalineado), y los de la zona con APK inventados en un test de la JVM. Así corren en cada CI: hoy el ensayo solo corre con una etiqueta o a mano.

### B-5 (Bajo): las sumas de Gradle se pueden apagar por dos sitios que nadie mira
- **Dónde:** `WorkflowHardeningTest`. `aa04d661` fija bien los dos XML, pero no esto.
- **Evidencia:** `:app:cargoAndroid --no-daemon -F lenient` deja la clase en verde. `org.gradle.dependency.verification=off` en `gradle.properties` tampoco lo busca ningún test ni guion (lo he mirado con grep).
- **Arreglo:** rechazar `-F`, `--dependency-verification` y `org.gradle.dependency.verification` en los flujos, los guiones y los `gradle.properties`.

### B-6 (Bajo): otros cambios malos del flujo que el test no ve
- `|| true` en el paso de tests, lint y licencias de `build`, en los tests de `jvm-check` y en `cargo fmt` de `nucleo`. Son los trabajos que `firma` espera.
- `continue-on-error: true` en `release-apk`.
- En `comprobar-firma`, una línea que acabe en `\ # ; exit 0`. El test borra desde ` # ` (`WorkflowHardeningTest.kt:34`) y la da por buena, pero bash lee `\ #` como un argumento y ejecuta lo que sigue. Lo comprobé con bash.
- `if:` en `jvm-check` tampoco se ve, pero ahí `firma` se saltaría: falla cerrado.
- **Arreglo:** no recortar comentarios dentro de los trabajos fijados, y rechazar `|| true`, `|| :` y `set +e` en los trabajos previos.

### Informativos
- **I-1, `SUMA` admite varias líneas** (`build-apk.yml:198`, `:256` y `:306`). Si vale `<suma de vacío>  /dev/null`, un salto de línea y `#`, `sha256sum --check --strict` da 0 con cualquier APK. Lo comprobé. Solo lo puede escribir quien ya controla `build`. Arreglo: exigir antes `[[ "$SUMA" =~ ^[0-9a-f]{64}$ ]]`. Con `SUMA` vacía falla, como debe.
- **I-2, un complemento hostil sigue pudiendo cambiar el APK antes de firmarlo.** Las comprobaciones de `build` corren en la misma máquina que Gradle. P.5 protege la clave, no el contenido. P.6 tampoco lo ve si las dos compilaciones usan el mismo complemento. Conviene dejarlo escrito como límite.
- **I-3, el dueño aprueba antes de que se miren el commit en `main` y el orden de la etiqueta.** Está declarado, y P.8 lo pasa delante.

## Respuestas a lo que se preguntaba

| Pregunta | Resultado |
|---|---|
| Artefacto que sustituye un guion | Cerrado: se descarga en `$RUNNER_TEMP`, después de instalar `apksigner`. `download-artifact` está fijado a la v4.3.0 (comprobado con `ls-remote`) |
| Cachés, `GITHUB_ENV` y `GITHUB_PATH` | `firma` no usa caché, y lo que escriba `build` en su entorno no pasa a otro trabajo |
| Permisos y condiciones | `contents: read`. Ni un PR ni un push a una rama ejecutan `firma` |
| Volver a ejecutar | `firma` compara con la suma que dio `build`. No lo he probado en GitHub |
| Clave en disco | Carpeta temporal de `mktemp -d`, almacén 0600 y borrado al fallar. El mismo patrón de `trap`, con SIGTERM, también borra. Un paso `always()` repite el borrado |
| `ps` | Solo se ve el alias; las contraseñas no |
| v1, v2, v3 y huella | Bien. Solo v2, un firmante y la huella exacta |
| AAB | **Ya no hay:** DP-7 quitó `play-bundle`. No queda nada que firmar ni comprobar |
| Reintento de complementos | Correcto. Solo ejecuta `help`; un fallo de las sumas corta a la primera. Quitar ese corte o apagar las sumas ahí pone en rojo `ComplementosTest` |
| `aa04d661` | Cierra B-1, B-2 y los menores de P.4. Solo queda B-5 |

## Lo que tiene que hacer el dueño, en orden

El informe dice «nada que hacer ahora» y el README manda borrar los secretos en su paso 5. CLAUDE.md dice que no se borran hasta recuperar la contraseña. Además, el paso 4 del README, hecho hoy, firmaría desde `main` con el flujo viejo, que compila junto a la clave. Propongo este orden, y escribirlo en un solo sitio:

1. **Ahora:** no aprobar ninguna ejecución de `firma` ni borrar ningún secreto.
2. **Recuperar el `.jks` y sus contraseñas de una copia propia.** Nunca imprimiéndolos desde la CI. Si no aparecen, los secretos del repositorio son la única copia: no se borran.
3. **Probarlos en su ordenador** con `firmar.sh` y `comprobar-firma.py` (README, «Firma»). Tiene que salir la huella `746398ea…9df9e`.
4. **Entorno `firma`:** comprobar que existe, con `main`, `v*` y él como revisor. Poner ahí los cuatro secretos.
5. **Borrar los cuatro del repositorio** y hacer la prueba que da `VACIO`. Esto cierra C-3 y no necesita aprobar ninguna firma, así que no espera a P. Si alguien más pudo subir una rama mientras estaban allí, cambiar la clave (`PUBLICAR.md` §4).
6. **Con P cerrada y la 3.0 en `main`:** ejecución a mano desde `main`, **una** aprobación, y mirar la huella en el resumen de `comprobar-firma`.
7. **Probar el APK en el móvil** y, después, la etiqueta.

El README habla todavía de la 1.3.0, y `PUBLICAR.md:175` de «dos aprobaciones». P.10 debe corregirlos.

## Lo comprobado
- `ensayo-firma.sh` con herramientas reales: 10 de 10 en 17 s. Usé un APK de una compilación anterior, sin su zona de firma, no uno de estos commits.
- `WorkflowHardeningTest`, `FirmarTest` y `ComplementosTest`, compilados y ejecutados sin Gradle. Una función ajena (`newMasterProblem`) iba sustituida. La clase del flujo, sin cambios, queda en verde.
- 46 cambios a propósito en el flujo y los guiones, y 9 APK alterados contra el guion real.

## Lo no comprobado
- La CI, el entorno `firma`, los secretos y los ajustes de GitHub.
- La firma con la clave de verdad.
- La suite entera (los 3 174 y 3 037 tests son del informe) y una compilación con Gradle.
- Si Android instala un APK con datos de sobra en el bloque v2.
- El trabajo de P.6 que hay sin confirmar en el árbol.

## Revisión experto-seguridad-cripto
- **Clave:** solo entra en `firma`, en un paso que ejecuta `firmar.sh`. Las contraseñas van con `env:` y `CLAVE_BASE64` se quita antes de llamar a `apksigner`.
- **Primitivas:** ninguna nueva.
- **Falla cerrado:** sin una variable, con otra contraseña, con suma vacía o con zona ilegible, no hay APK.
- **Pendiente:** M-1, M-2, B-1 y B-2; C-3 aparte.

## Revisión Ingeniero Móvil Senior
- **Actualización encima:** v2 basta con `minSdk` 26 y es lo que lleva todo lo publicado.
- **16 KB:** `comprobar-firma.py:110` lo mira en el APK firmado; falta su caso en el ensayo (B-4).
- **Gradle:** `release` sale sin firmar, y `FirmarTest.gradleKnowsNothingOfTheKey` lo fija.
- **MASVS-CODE:** la cadena mejora de verdad frente a la 2.1.3, donde firmaba el mismo Gradle que compilaba.

## Revisión Doctor Rust PhD
Estos commits no tocan `nucleo/` ni el puente. Los *build scripts* de los crates corren en trabajos sin secretos, y `firma` no usa `cargo` ni `rustup` (`build-apk.yml:207-275`). No he ejecutado `cargo`, `clippy` ni Miri, porque no hay Rust que revisar.

## Textos para el Abogado Digital (revisión final)
- `README.md`: «Integración continua», «Firma» y «Entorno de firma», con el orden de arriba.
- `docs/PUBLICAR.md`: líneas 15, 17, 19, 59, 89 y 175, que aún citan `build-firma`, `play-bundle` o `Clavero-apk`, y el §5.
- Los resúmenes «APK sin firmar» y «APK firmado», y el aviso de la clave de prueba.
- La frase «es el APK sin firmar más una firma v2» de `comprobar-firma.py`: no es exacta hasta arreglar B-1.
