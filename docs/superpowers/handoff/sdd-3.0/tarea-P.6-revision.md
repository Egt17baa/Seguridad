# Revisión de la tarea P.6 y repaso de P.5

Trabajé en un clon propio de `2f467dc7`, ya borrado. No toqué el árbol del autor ni usé Gradle, y solo usé claves de usar y tirar. No lancé la CI: solo consulté su estado.

## Veredictos

- **Repaso de la ronda de P.5: aprobada con cambios.** M-1, M-2, B-1, B-2, B-4, B-5, B-6 e I-1 están arreglados: mis alteraciones originales que repetí ya se detectan todas. Queda **un Medio nuevo, en el README y no en el código (RP5-1)**. Tiene que estar arreglado antes de que el dueño borre ningún secreto. Las variantes nuevas dejan tres Bajos y dos Info.
- **P.6: aprobada con cambios.** El archivo de fuentes es exactamente el commit y sale idéntico dos veces. `comparar-apk.py` nunca da por iguales dos APK distintos. Sin Críticos, Altos ni Medios; cuatro Bajos y cuatro Info.
- **Condición de cierre de P.6:** el trabajo `reproducible` en verde. En mi última consulta de la CI #187 (sobre `2f467dc7`) seguía en marcha. Es la primera prueba entre dos máquinas.

## Repaso de P.5

### Alteraciones

| | Las de la primera revisión | Variante nueva |
|---|---|---|
| M-1 | `SECRETS.…` y `\u0073ecrets`: **rojo** | `"${{ sec\` + salto + `rets.SEGURI\` + salto + `DAD_… }}"`: **verde** (RP5-2) |
| M-2 | `BASH_ENV` y `JAVA_TOOL_OPTIONS` globales: **rojo** | `BASH_ENV` en el `env:` de `build`: rojo |
| B-1 | datos tras el firmante y dentro de él: rechazados | 9 variantes: ninguna aceptada (abajo) |
| B-2 | `echo` de la contraseña, copia en TMPDIR, registro de apksigner, base64: **rojo** | a `$GITHUB_STEP_SUMMARY` y a un archivo junto al APK: **verde** (RP5-3) |
| B-4 | C1 a C5, C7 a C10 y C13: **rojo**. C12: verde, pero no abre nada (Info) | C14 y C15 (`una_firma`): rojo. C16, C17 y C18: **verde** (RP5-4) |
| B-5 | `-F lenient`: **rojo** | `"-F" lenient` entre comillas, `-I x.gradle` y sumas apagadas en `gradlew`: **verde** (RP5-5) |
| B-6 | `\|\| true` en lint, `jvm-check` y `cargo fmt`: **rojo** | tubería, `&`, `set +o errexit`, `shell: bash {0}` e `if: false`: **verde** (RP5-5) |
| `\ # ; exit 0` | **rojo** | línea vacía tras `\`: rojo |
| I-1 | cubierto por `theSumOfTheUnsignedApkIsOneSum`; lo leí y no lo ejecuté aparte | no busqué una variante nueva |

No repetí W10, W11, W15 ni F10.

**B-1, con herramientas reales:**
- Probé cola de ceros, firmante vacío, cola en la firma, dos firmas iguales, cola en la clave pública, cola o cero en el valor, y datos entre las listas. `una_firma` o `apksigner` rechazan todas.
- Solo pasa un relleno de 3 MB de ceros, que no lleva datos: Info.
- «Es el APK sin firmar más una firma v2» ya es exacto, salvo ese relleno de ceros.
- El ensayo de la firma da 15 de 15 en mi máquina. En las CI #186 y #187 está en verde.

### Hallazgos

**RP5-1 (Medio). La firma desde `main` no prueba por sí sola que la copia del dueño funcione.** `README.md`, «Entorno de firma», párrafo «Los secretos del repositorio no se borran todavía» y pasos 3 a 5.
- **Evidencia:** el README dice que, si falta un secreto en el entorno, vale el del repositorio, sin aviso.
- **Escenario:** el dueño escribe mal un nombre en el entorno `firma` o se deja uno. La firma del paso 4 sale con `746398ea…9df9e` usando el del repositorio. La regla parece cumplida, borra en el paso 5 y puede perder la clave, sin vuelta atrás. Es justo lo que R20-2 quiere impedir.
- **Arreglo:** en el paso 4, antes de lanzar: «En *Environments → firma → Environment secrets* tienen que verse los cuatro nombres, escritos igual que en la tabla. Si falta alguno, la firma usa el del repositorio y no prueba tu copia». Lo mismo como condición del paso 5 y en P.10.
- La vía local (firmar en el ordenador con `firmar.sh`) prueba la copia sin esta duda.

**RP5-1 bis (Bajo). Pasos 4 y 5 contra R20-2.** La regla está bien escrita, «cambiar la clave» ya no está y el camino sin SDK sale en el orden correcto (3 → 4 → 5). Falta:
- El camino con ordenador y SDK no está. Leído en orden, el paso 5 parece depender siempre del 4. El informe lo deja para P.10: vale si es puerta.
- El paso 5 manda mirar si hay ejecuciones desconocidas, pero no dice qué hacer: «Si la hay, para y pregunta antes de borrar».
- El encabezado («justo después de fusionar la 1.3.0») y el paso 8 («crea la etiqueta `v1.3.0`») están caducados. Un dueño que siga la lista intentaría crear una etiqueta ya publicada.

**RP5-2 (Bajo). El secreto partido en dos líneas escapa** (`WorkflowHardeningTest.kt:317`, `disguises`).
- **Evidencia:** en YAML, `\` al final de línea dentro de comillas dobles une las dos partes. Un analizador de YAML devuelve `${{ secrets.SEGURIDAD_KEY_PASSWORD }}`, y el test queda en verde.
- **Alcance:** es una alarma para un cambio en revisión, no la barrera. Quien cambie el YAML en su rama también cambia el test (C-3).
- **Arreglo:** rechazar un `${{` que no cierre en su misma línea. Es más general que buscar cada disfraz.

**RP5-3 (Bajo). Dos salidas de la clave que `FirmarTest` no mira:** `$GITHUB_STEP_SUMMARY` y un archivo junto al APK firmado.
- **Evidencia:** F11 y F12 pasan `FirmarTest` y también el ensayo.
- **Alcance:** el resumen es público, y GitHub no tapa valores transformados. El APK sube por su nombre, así que el archivo de al lado no saldría hoy.
- **Arreglo:** en el test, dar `GITHUB_STEP_SUMMARY`, `GITHUB_OUTPUT` y `GITHUB_ENV` como archivos y exigir que queden vacíos. Exigir también que la carpeta de salida tenga solo el APK.

**RP5-4 (Bajo). Ningún caso de prueba cubre el índice ni el final del ZIP** (`comprobar-firma.py:106-107`).
- **Evidencia:** sin la comparación del directorio (C17) o del EOCD (C18), los tests y los 15 casos del ensayo siguen en verde. El guion actual es correcto: firmé APK con un atributo interno, un comentario de entrada y un EOCD cambiados, y los rechaza.
- **Alcance:** es la única comprobación que ve un cambio de metadatos firmado con la clave buena.
- **Arreglo:** dos casos más, «atributo_interno» y «final». También falta uno para el algoritmo distinto (C16).
- C12 en verde no preocupa: por el código, lo que se cuele ahí cae en la comparación del directorio.

**RP5-5 (Bajo). Fallos escondidos y sumas apagadas que no se ven** (`WorkflowHardeningTest.kt:364` y `:1276`).
- **Fallos escondidos:** quedan en verde `… | tee x` en `check-cabeceras.sh`, `| cat` en `comprobar-blake3.sh`, `check-etiqueta-licencia.sh &`, `set +o errexit`, `shell: bash {0}` e `if: false` en el paso de tests de `build`. Un `run:` sin `shell:` es `bash -e` sin `pipefail`, así que la tubería tapa el fallo de verdad.
- **Sumas:** quedan en verde `"-F" lenient`, `-I x.gradle` y `-Dorg.gradle.dependency.verification=off` dentro de `gradlew`. Este no tiene extensión y el recorrido no lo lee.
- **Arreglo:** en `build`, `nucleo` y `jvm-check`, permitir solo los `if:` y `shell:` de una lista exacta, y rechazar `|`, `&` final y `set +` en cualquier forma. Añadir `gradlew` y `gradlew.bat` al recorrido y quitar las comillas antes de comparar.

## P.6

### Lo comprobado

**Archivo de fuentes:**
- Dos veces, con otra `umask` y otra zona horaria: idéntico byte a byte. Son 1 366 archivos en unos 2 s.
- Descomprimido, `diff -r` contra el commit no da ninguna diferencia.
- El control pasa sus 21 casos (37 s). Quitar `NOTICE` se rechaza.
- No lleva claves privadas ni *tokens* con los patrones que busqué.
- Las rutas `/home/…` son genéricas. Los correos que miré, en `SECURITY.md` y `PUBLICAR.md`, son el de contacto publicado a propósito.
- Es el commit entero: lleva `scripts/`, el flujo de la CI, `jvm-check/`, las sumas de Gradle, `Cargo.lock` y las licencias.

**`comparar-apk.py`:**
- Decide por igualdad de todos los bytes. No se le escapa ninguna diferencia en el veredicto, solo en la explicación.
- Siete APK alterados a mano dan código 1: atributo interno, disco, comentario de entrada, campo extra local, hora local, zona de firma y entrada duplicada.

**`reproducir.sh`:** con un Gradle de mentira, igual → 0 y distinto → 1.

**APK sin firmar del árbol del autor:** ninguna ruta `/root/`, `/home/`, `/tmp/`, `.cargo` ni `.rustup` en sus archivos.

**Trabajo `reproducible`:**
- Independencia de `build`: máquina propia, sin cachés y con `CARGO_HOME` y `GRADLE_USER_HOME` vacíos. El artefacto solo se usa para comparar, con su suma y fuera del código.
- Se ponen en rojo quitar la reproducción, quitarlo de `firma`, añadir una caché o `continue-on-error`.

### Hallazgos

**P6-1 (Bajo). `reproducir.sh` no tiene ningún test.**
- **Evidencia:** cinco alteraciones quedan en verde: ignorar el resultado de la comparación, comparar el APK consigo mismo, copiar el artefacto en vez del compilado, usar las cachés de la máquina y activar la caché de compilación. Con la primera, un APK distinto acaba en «da el mismo APK», código 0. El control del final solo prueba `comparar-apk.py`, no este guion.
- **Arreglo:** un test con un archivo de fuentes falso y `gradlew` y `cargo` de mentira. Lo monté y tarda 4 s por caso. Casos: igual → 0; distinto → 1; el `gradlew` falso anota `CARGO_HOME`, `GRADLE_USER_HOME` y sus argumentos.

**P6-2 (Bajo). Faltan instrucciones para compilar el núcleo.**
- **Evidencia:** `README.md:119` pide el JDK, el SDK y el NDK, pero ningún documento publicado nombra `rustup` ni `cargo install cargo-ndk --version 4.1.2 --locked`. Eso solo está en el YAML. Quien siga el README desde el archivo no puede compilar.
- **Cumplimiento:** el flujo va dentro del archivo, así que los guiones que controlan la compilación están. Es un fallo de instrucciones, no un archivo incompleto.
- **Arreglo:** dos líneas en «Compilar» y un apartado corto «Repetir el APK publicado» con la orden de `reproducir.sh`.

**P6-3 (Bajo). El JDK no está fijado.**
- **Evidencia:** `java-version: 21` es la rama, no el parche. El informe dice que «el SDK, el NDK y el JDK son los fijados»: del JDK no es cierto. Si `build` y `reproducible` reciben parches distintos, podría salir un rojo sin causa en el código.
- La versión exacta solo queda en el registro de la CI, que caduca.
- **Arreglo:** fijar la versión completa en los dos trabajos, o al menos escribirla en el resumen y en las notas de la versión.

**P6-4 (Bajo, puerta de P.8). `LICENSE.txt` y `NOTICE.txt` viajan sin suma.**
- **Evidencia:** la salida `fuentes` solo cubre el `.tar.gz`, y el artefacto se sube después de que Gradle haya corrido en esa máquina. Un complemento hostil podría cambiar esos dos textos o el `.sha256`. El `.tar.gz` no, porque su suma se anota antes.
- **Arreglo:** que `publicar` compare el `.tar.gz` con la salida, saque de él los dos textos y vuelva a escribir el `.sha256`.

**Info:**
- **P6-5.** Con una entrada duplicada, `comparar-apk.py:166` acaba en `StopIteration`. Da código 1, pero no explica nada. Además, a una zona de firma la llama «el índice del ZIP», y en el índice da la posición, no el campo. Arreglo: `next(…, None)` y nombrar la zona de firma.
- **P6-6.** `comprueba` acepta datos detrás del final del tar: añadí un texto y dio 0. `git archive` no los pone, así que hoy no es un camino. Arreglo: exigir que lo que queda sean ceros.
- **P6-7.** El `.gz` depende de la versión de `gzip`. Entre máquinas distintas podría cambiar la suma del archivo sin cambiar su contenido. Conviene no prometer lo contrario.
- **P6-8. Lo que `reproducible` no demuestra:**
  - Los dos trabajos comparten flujo, acciones, imagen, SDK, complementos y sumas. Un complemento malo con su suma aceptada da el mismo APK malo dos veces.
  - Los guiones que comparan están en la misma máquina donde acaba de correr Gradle, así que un complemento hostil podría cambiarlos. Es el mismo límite que I-2.
  - Solo corre con etiqueta o a mano, no en cada PR.
  - El README (P.10) debe decir «el código publicado da el APK publicado», no «el APK es seguro».

## Lo no comprobado

- La reproducción completa con Gradle: no la repetí; el informe dice 13 min 26 s en una sola máquina.
- Que salga igual entre dos máquinas: lo dirá la CI #187. En ella, `build`, `nucleo`, `jvm-check` y `ensayo-firma` están en verde; `reproducible` y otros trabajos seguían en marcha.
- La firma con la clave de verdad y los ajustes de GitHub.
- La suite completa: solo ejecuté `WorkflowHardeningTest`, `FirmarTest`, `ComprobarFirmaTest` y `FuentesTest`, compiladas aparte.
- El efecto real de un cambio de parche del JDK en el APK.
- `9ccdb187` y lo que venga después de `2f467dc7`.

## Revisión experto-seguridad-cripto

- **Clave de firma:** no encontré ningún camino nuevo desde una dependencia, un artefacto o una suma. El riesgo mayor sigue siendo C-3 y, al cerrarlo, perder la clave por el reemplazo silencioso de secretos (RP5-1).
- **Bloque v2:** `una_firma` cierra los datos sin firmar que antes pasaban, y `apksigner` cubre los campos que ella no valida.
- **Cadena de suministro:** `reproducible` detecta un cambio hecho solo en la máquina de `build`. No detecta una dependencia mala común a las dos.
- **Primitivas y formatos de Clavero:** sin cambios.

## Revisión Ingeniero Móvil Senior

- **Firma:** solo v2 y `zipalign`, comprobados con las *build-tools* 37.0.0. Contenido, índice y final del ZIP coinciden con el APK sin firmar.
- **MASVS (código y compilación):** correcto. Lo que falta son casos de prueba (RP5-4 y P6-1), no defectos del guion actual.
- **Reproducibilidad:** falta fijar el parche del JDK (P6-3). El límite de 60 min del trabajo deja margen sobre los 13 min 26 s medidos por el autor.

## Revisión Doctor Rust PhD

- **Rutas en la `.so`:** `--remap-path-prefix` cubre `CARGO_HOME`, `RUSTUP_HOME` y `nucleo/` (`gradle/nucleo.gradle.kts`). `reproducir.sh:48-58` tiene un control negativo que exige que una `.so` sin esa opción falle por `CARGO_HOME`.
- **Versiones:** `rust-toolchain.toml` fija la 1.100.1, `Cargo.lock` va con `--locked` y `cargo-ndk` es la 4.1.2. Esta última solo consta en el YAML (P6-2).
- **`unsafe` y puente JNI:** no cambian. No ejecuté `cargo` ni Miri.

## Textos para el Abogado Digital (revisión final)

1. **README, «Entorno de firma»:** la frase de RP5-1 y el encabezado y el paso 8 caducados.
2. **README, «Compilar»:** las instrucciones de Rust y «Repetir el APK publicado» (P6-2).
3. **Fuente correspondiente (GPL-3.0, §1 y §6):** el archivo lleva todo lo propio y los guiones de compilación, pero no el código de las dependencias de Maven y crates.io: solo versiones y sumas. Que confirme si basta con decir en las notas dónde está cada una.
4. **Información de instalación:** el archivo no lleva la clave de firma. Quien modifique la app la instala con su propia clave, tras desinstalar la original. Que confirme si conviene decirlo.
5. **Afirmaciones:** «reproducible» solo con la CI en verde entre dos máquinas, y sin decir que eso demuestra que la app sea segura.
