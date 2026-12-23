# Revisión de la tarea P.8

Revisé `f0b345e3` y `44820768` en una copia propia, ya borrada. No toqué el árbol del autor ni usé Gradle, y no hice commits, push ni CI. En GitHub solo hice lecturas. Las claves y los servidores eran de mentira.

## Veredictos

- **P.8: aprobada con cambios.** No encontré ningún camino a una *release* sin `puerta`, `firma` y `comprobar-firma` con el flujo nuevo. Hay **un Medio (P8-1)**, que hay que arreglar antes de cerrar P.8, seis Bajos y varios Info.
- **Ronda de P.5 y P.6: aprobada.** Todas las alteraciones anteriores que repetí se detectan ya. Las variantes nuevas dejan dos Bajos. Los pasos del README ya no llevan a perder la clave; propongo una frase más.
- **La condición que puse para P.6 se cumple:** en la CI #187 (sobre `2f467dc7`), `reproducible` acabó en verde. Es la primera prueba entre dos máquinas. Esa ejecución sale en rojo por `emulador-campo`, que no es de P.

## Hallazgos de P.8

### P8-1 (Medio). Aprobar tarde una versión vieja la publica como la última

`build-apk.yml`, trabajo `publicar`; `publicar.py:422-423`.

- **Escenario:**
  1. `v3.0.0` pasa `puerta` y se queda esperando la aprobación.
  2. Se le ve un fallo y sale `v3.0.1`.
  3. La petición de la `3.0.0` sigue abierta, y el dueño la aprueba por error.
- **Evidencia:** lo repetí con el GitHub de mentira, con la `3.0.1` ya publicada. `publicar.py` sale con 0, publica la `3.0.0`, inmutable, y pide `make_latest: true`.
- **Por qué se escapa:** `puerta` rechazaría esa etiqueta si volviera a correr («no es mayor que v3.0.1»), pero solo corre antes de aprobar. `concurrency` va por etiqueta y no lo ve.
- **Dos etiquetas a la vez:** es el mismo caso, si la menor pasa `puerta` antes de que exista la mayor.
- **Arreglo:** que `publicar` repita el orden y el commit en `main` justo antes de publicar, con historia completa. Lo mejor es ejecutar otra vez `puerta.sh`. También conviene como primer paso de `firma`: así no se firma una versión superada. Test: `v3.0.0` con `v3.0.1` ya creada.

### P8-2 (Bajo). El dueño no lee, donde aprueba, que está publicando

- **Evidencia:** «Aprobar es también publicar» solo está en el informe y en el plan de P.10. No lo dicen el README (paso 3), `PUBLICAR.md` ni el resumen de la ejecución: `puerta.sh` no escribe en `GITHUB_STEP_SUMMARY`.
- **Arreglo:** que `puerta` lo escriba en el resumen, que está en la misma página del botón:
  - con etiqueta: «Si apruebas **firma**, se publica Clavero X.Y.Z, commit …, sin otra pregunta y sin vuelta atrás. SHA-256 del APK sin firmar: en el resumen de **build**»;
  - desde `main`: «Se firma y no se publica nada».
- La misma frase, en el paso 3 del README.

### P8-3 (Bajo). Si `publicar.py` falla después de publicar, no basta con dejarlo como límite

- **Evidencia:** con una *release* «no inmutable», `publicar` acaba en rojo y `comprobar-publicada` se salta. Es justo el caso que más falta hace mirar.
- **Repetir no lo arregla:** la segunda vez dice «ya hay una release publicada… hace falta otra versión». Si lo publicado estaba bien y solo falló la relectura, ese consejo es malo.
- **Arreglo:**
  - `comprobar-publicada` con `if: ${{ !cancelled() && needs.comprobar-firma.result == 'success' && needs.publicar.result != 'skipped' }}`.
  - Que distinga «no está publicada» de «está y no cuadra». Hoy, sin *release*, dice «ya está publicada… saca otra versión», y es falso: lo ejecuté.
  - En el mensaje de la segunda vez, añadir: «si la publicó esta misma ejecución, mira antes si está bien».

### P8-4 (Bajo). `comprobar-publicada` da por buena una *release* con un archivo de más

- **Evidencia:** con un séptimo archivo, `Clavero-v3.0.0-otro.apk`, dice «lo que se descarga es lo que se comprobó» y sale con 0. Solo mira los seis nombres que espera.
- **Alcance:** `publicar.py` sí exige los seis exactos antes y después, y la *release* es inmutable. Falla la segunda comprobación, no la primera.
- **Arreglo:** pedir la lista de archivos con el testigo de lectura y exigir los seis. De paso, que sea inmutable, que no sea borrador y que su etiqueta sea `GITHUB_SHA`.

### P8-5 (Bajo). El archivo de fuentes solo se compara con el commit en la máquina donde corre código ajeno

- **Evidencia:** en `reproducible`, `cargo install cargo-ndk` compila código de terceros antes de `fuentes.sh`. Su suma nace ahí, y `publicar` la da por buena.
- **Escenario:** una dependencia hostil de `cargo-ndk` cambia el archivo sin cambiar el APK. Se publicaría un código que no es el de la etiqueta.
- **Arreglo:** que `comprobar-firma`, que no compila nada, repita `fuentes.sh` sobre `GITHUB_SHA` y exija la misma suma. Tarda unos 2 s.

### P8-6 (Bajo). Mientras no exista `v3.0.0`, una etiqueta nueva sobre un commit viejo usa el flujo viejo

- **Evidencia:** GitHub usa el YAML del commit etiquetado. Una `v3.9.9` sobre el commit de la `v2.1.3` pasa el control de orden de entonces (lo ejecuté). Ese flujo compila junto a la clave y publica con `release-apk`, sin `puerta`.
- **Qué lo frena hoy:** solo la aprobación. Cuando exista `v3.0.0`, el control viejo ya la rechaza, porque el commit no desciende de ella (también ejecutado).
- **Arreglo:** una línea en el paso 3 del README: «El trabajo que pide aprobación se llama **firma**. Si se llama **build-firma** o **play-bundle**, recházalo». RP-22 lo cubre hasta cerrar P.

### P8-7 (Bajo, puede ir en P.10). README caducado

- **Paso 7:** dice que con `vprueba` «**firma** se queda esperando tu aprobación». Ya no: `puerta` falla y `firma` se salta. Tal como está, el dueño creería que su entorno no funciona.
- **Tabla de trabajos (`README.md:198`):** nombra `release-apk` y le faltan `puerta`, `ensayo-publicar`, `publicar` y `comprobar-publicada`.

### Info

- Si el entorno `firma` no tiene revisor, una etiqueta firma y publica sin preguntar. Aquí no pude leer ese ajuste. Es puerta de P.11 antes de la primera etiqueta.
- `puerta` avisa, sin parar, si `main` cambió `.github/workflows` después de la etiqueta. Si GitHub lo rechaza, falla ya firmado y repetir no lo arregla. Conviene una línea en P.10: no fusionar flujos entre la etiqueta y la publicación.
- Casos sin prueba en `PuertaTest`:
  - que las notas sean un archivo normal;
  - que la versión se lea del commit;
  - que la descarga sea solo por HTTPS.

## Lo que pediste mirar

**1. Quién publica o firma, y cuándo**

| Camino | Resultado |
|---|---|
| Un trabajo saltado o fallido en `needs` | `publicar` no usa `always()`, así que se salta |
| Ejecución a mano sobre una etiqueta | `puerta`, `firma` y `publicar` se saltan |
| Repetir todo con la *release* ya hecha | `puerta` se para antes de firmar |
| Repetir solo `publicar` | No toca nada: dice que ya existe |
| Etiqueta movida a mitad | La paran `puerta` y `publicar.py`, que la mira antes de crear el borrador, antes de publicar y después |
| Etiqueta fuera de `main` | La para `puerta` |
| Dos etiquetas a la vez, o aprobación tardía | **P8-1** |
| Etiqueta sobre un commit viejo | **P8-6** |

Las filas de `needs` y de la ejecución a mano salen de leer el flujo. Las demás las ejecuté o las cubre `PuertaTest`.

Se ponen en rojo: quitar `comprobar-firma` o `puerta` de `needs`, `always()`, otro trabajo con `contents: write`, `write-all`, permisos en una línea, otro flujo con escritura y `if: false` en `comprobar-publicada`.

**2. `puerta.sh`**
- Rechaza diez nombres hostiles o raros: `;id`, `$(…)`, comillas invertidas, `/x`, `%0A::notice`, cifras no latinas, `v3.0`, `v03.0.0`, un número enorme y `V3.0.0`. Ninguno ejecuta nada.
- Una rama llamada `v2.1.3` no la confunde.
- De nueve alteraciones, siete en rojo. Las otras dos son los casos sin prueba de arriba.

**3. Las sumas**
- El APK y el `.tar.gz` se comparan con la suma de quien los comprobó. Los dos textos salen del `.tar.gz` ya comparado, y los `.sha256` se vuelven a escribir. P6-4, cerrado. Falta P8-5.

**4 y 5.** P8-3 y P8-4; P8-2.

## Repaso de la ronda

| | Las de antes | Variante nueva |
|---|---|---|
| RP5-1 | Bien: los cuatro nombres, antes de firmar y antes de borrar | Una frase más, abajo |
| RP5-2 | Rojo | Bloque plegado (`>-`) y `toJSON(github)`: rojo |
| RP5-3 | Rojo | Copia en `RUNNER_TEMP` y contraseña al revés en el resumen: rojo. `GITHUB_PATH` y `/dev/shm`: **verde** |
| RP5-4 | Rojo | Índice comparado solo por tamaño: rojo. Final comparado solo en el número de disco: **verde** |
| RP5-5 | Rojo | Seis formas nuevas: **verde** (RO-1) |
| P6-1 | Rojo | Compilar en el código descargado y borrar el recompilado: rojo. Quitar el fallo del `--control`: **verde** |
| P6-2 y P6-3 | Están en el README, y un test compara las versiones | — |
| P6-5 y P6-6 | Rojo sin ellas | Datos detrás del gzip: rechazados |

**RO-1 (Bajo). Aún hay maneras de esconder un fallo** en `build`, `nucleo` y `jvm-check`.
- **Verdes:** `if ! orden; then echo…; fi`, `|| printf`, `exit 0` antes de la orden, `cat <(orden)`, `trap 'exit 0' EXIT` y un `sed` o un `rm` sobre `verification-metadata.xml` dentro del flujo. Si se cambia el propio archivo, sí se ve (`RegenerarMetadatosTest`).
- **Arreglo:** no perseguir más formas. Fijar las líneas exactas de esos tres trabajos, como ya se hace con los ocho de la cadena.

**RO-2 (Bajo). Tres pruebas que completar:** `GITHUB_PATH` en `FirmarTest`, un byte del comentario o de los contadores del final del ZIP, y el `--control` de `reproducir.sh` cuando falla.

**README y la clave.** No veo ningún camino, siguiendo los pasos, que acabe en perderla:
- con un nombre mal escrito, el paso 4 lo dice antes de firmar;
- con un valor equivocado, la firma falla y no usa el del repositorio.

Añadiría al paso 5: «y el `.jks` y sus contraseñas siguen guardados fuera de GitHub, en dos sitios». Después de borrar, los del entorno tampoco se pueden leer. El camino con ordenador y SDK ya es puerta de P.10.

## Lo no comprobado

- El flujo nuevo en GitHub: la #189 (sobre `5b6b2680`) estaba en marcha. En una rama, `puerta` y lo que va detrás se saltan.
- `gh release verify` y `verify-asset` de verdad, y sus permisos.
- Si `upload-artifact` acepta el mismo nombre al repetir `firma`.
- Cuánto tiempo deja GitHub abierta una aprobación pendiente: P8-1 no depende de la cifra exacta.
- Los ajustes del entorno `firma`: el proxy no deja leerlos. Sí leí que las *releases* inmutables están activadas y que hay tres *rulesets* activos, pero no sus reglas.
- La suite completa: ejecuté `WorkflowHardeningTest`, `PuertaTest`, `NotasDeVersionTest`, `ReproducirTest`, `FirmarTest`, `ComprobarFirmaTest`, `FuentesTest` y `RegenerarMetadatosTest`, compilados aparte.
- `ensayo-publicar.py` entero, y los cambios sin confirmar que hay ahora en el árbol del autor.

## Revisión experto-seguridad-cripto

- **Mínimo privilegio:** la clave solo está en `firma` y la escritura solo en `publicar`. Ninguno compila.
- **Momento de la comprobación:** P8-1 es una carrera entre comprobar y usar, con una persona en medio. Hay que repetir la comprobación al usar.
- **Integridad:** cadena completa para el APK. Para las fuentes falta comprobarla en una máquina limpia (P8-5).
- **C-3:** sigue siendo el riesgo mayor. Quien pueda empujar una rama puede leer los secretos del repositorio, y ningún test lo impide.
- **Primitivas y formatos:** sin cambios.

## Revisión Ingeniero Móvil Senior

- **Lo que recibe el usuario:** el APK publicado es el comprobado, con v2, la huella de siempre y el manifiesto de *release* revisado sin Gradle. Se puede instalar encima.
- **Orden de versiones:** Android no deja bajar de versión, pero quien instale por primera vez desde «Latest» recibiría la vieja (P8-1).
- **JDK fijado:** correcto para lo reproducible. Si el proveedor retira esa versión, `build` falla: es ruidoso, no peligroso.

## Revisión Doctor Rust PhD

- `nucleo/`, el puente y las opciones de compilación no cambian en estos dos commits. No ejecuté `cargo` ni Miri.
- `cargo install cargo-ndk --locked` fija las versiones, pero ejecuta código de terceros en la máquina que crea el archivo de fuentes (P8-5).

## Textos para el Abogado Digital (revisión final)

1. El resumen de `puerta` y la frase del README sobre aprobar y publicar (P8-2).
2. Los avisos de `comprobar-publicada.sh`, después de P8-3: hoy uno dice que está publicada una versión que no lo está.
3. `bloque-notas.md`: el título «Sumas SHA-256 de los archivos», que no estaba en O-1.
4. `docs/versiones/README.md`, el texto de lo reproducible: «no sigue si no salen idénticos» es exacto con este flujo. La #187 lo respalda entre dos máquinas, solo para el APK sin firmar.
5. README, «Repetir el APK publicado» y «Entorno de firma», pasos 3, 5 y 7.
