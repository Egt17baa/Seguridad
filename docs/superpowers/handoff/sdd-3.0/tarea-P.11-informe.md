# 3.0, parte P: P.11 (lo que no depende del dueño), los textos del Abogado y la ronda de P.9 y P.10 (informe)

Cuatro commits sobre `24bd75a0`: `5a358b27`, los textos de `abogado-P.10.md`; `3bba68d1`, P.11 (con el plan de la parte P entero, incluidas sus líneas de H-1 y H-6); y `fc7dc894`, la ronda de `tarea-P.9-P.10-revision.md` y la prueba de abrir la bóveda (R28-5). `dc68b000`: O-1 del Abogado.

## Los textos del Abogado

- **Hechos, tal cual:** O-2, O-3 y R-1 a R-4 (la R-6 de la parte 2, ahora en `PUBLICAR-PLAY.md`). `PublicarTest` los fija.
- **O-1, puesto después**, literal, al final de «cómo pasar a la 3.0» del README, con la condición cumplida según el coordinador (`ejecuciones-firma-antigua.md`, que está en la línea principal y llega a esta rama al unirla). La casilla de `PUBLICAR.md` §9 queda marcada, y en el plan general falta ponerlo en las notas de `v3.0.0`.
- **O-4 y R28:** apuntados en el plan general, delante de la parte 3, con la viñeta literal.

## P.11

| Paso | Resultado |
|---|---|
| 1, en local | `ensayo-firma.sh`: 15 casos. `ensayo-publicar.py`: 82 casos y 60 controles. `fuentes.sh --control`: 23 casos. `avisos-osv.py`: `result: ok`. Los cuatro, salida 0 |
| 2, la CI a mano | La lanza el coordinador |
| 3, la cadena entera | Hecha: `ensayo-publicar.py --sin-firmar <apk> --fuentes <tar.gz>` |
| 4, `puerta.sh` en un clon de este repositorio con remoto local | La buena pasa. Rechazadas, cada una por su motivo: con *release* previa, sin entorno, no es `versionName`, vieja, sin notas y fuera de `main` |
| 5, la subida | Quitado del plan. La sustituye el caso D, con la parte 3 (R28-3) |
| 6 y 8 | Del dueño |
| 7, dos lecturas de GitHub | Hechas, con un límite (abajo) |

**Paso 3.** Con los archivos reales, `firmar.sh` firma con una clave de usar y tirar, `publicar.py` publica en el servidor local y `comprobar-publicada.sh` descarga y compara. Lo descargado pasa con la huella de esa clave. Con la de subida se rechaza, y solo por la firma. `gh` es un sustituto que siempre dice que sí: la atestación no se ensaya. En la CI va dentro de `ensayo-publicar`, en cada ejecución. El archivo de fuentes se hace allí, como en `comprobar-firma`, porque `reproducible` no corre en un PR.

- Rojo antes: el programa no admitía esos argumentos.
- Dos alteraciones que lo ponen rojo: un `comprobar-firma.py` que no mira la clave y un `NOTICE` distinto del del commit.

**Paso 7.**

- `publicar.py --solo-mirar`: `v3.0.0`, ninguna *release*; `v2.1.3`, «ya hay una release publicada…, vacía».
- De paso, `--ya-publicada`: `v2.1.3`, faltan los seis archivos; `v2.1.2`, no es inmutable. Las dos respuestas son ciertas.
- `publicar.py` no usa el proxy de esta sesión, así que se ejecutó con un envoltorio de fuera del repositorio que solo cambia la conexión. Antes de eso, sus cuatro primeras peticiones, solo de lectura, fueron directas y dieron 401.
- `gh release verify` existe, y también `verify-asset`. No llega a terminar aquí: empieza por `GET /meta`, y el proxy de la sesión no lo deja. La atestación de `v2.1.3` sí está: `GET /attestations/sha1:<commit>` da una, y la de `v2.1.2`, 404. Los permisos que pide `gh` siguen sin probarse; el trabajo tiene `attestations: read`.

**La prueba de `VACIO`**, para la rama `claude/prueba-secretos`, sin subir ni lanzar. Mira los cuatro secretos. El guion solo recibe `true` o `false`, y nada escribe un valor; el valor, si lo hubiera, sí llega al runner, que es quien calcula la condición (N-3 de la revisión):

```yaml
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# Whether the repository still has any of the four signing secrets. It says PRESENTE or VACIO and nothing else: the
# step only gets true or false, and nothing prints a value. The runner does work the condition out with the values, so never
# run it or re-run it with debug logging. In an orphan branch of its own (claude/prueba-secretos), which is deleted afterwards.
name: Prueba de secretos

on:
  push:
    branches: [claude/prueba-secretos]

permissions: {}

jobs:
  prueba:
    runs-on: ubuntu-latest
    timeout-minutes: 5
    steps:
      - name: PRESENTE o VACIO
        env:
          HAY: ${{ secrets.SEGURIDAD_KEYSTORE_BASE64 != '' || secrets.SEGURIDAD_KEYSTORE_PASSWORD != '' || secrets.SEGURIDAD_KEY_ALIAS != '' || secrets.SEGURIDAD_KEY_PASSWORD != '' }}
        run: if [ "$HAY" = false ]; then echo VACIO; else echo PRESENTE; fi
```

Va en `.github/workflows/prueba-secretos.yml`. La rama tiene que ser huérfana, con ese archivo solo: `build-apk.yml` corre con cada push a `claude/**`. No ve los secretos de los entornos. No se repite con el registro de depuración activado: la traza evalúa la condición, aunque GitHub tape los valores.

## La ronda

| Hallazgo | Qué se ha hecho |
|---|---|
| **H-1** | `puerta.sh` lee `firma` y `publicacion` con `publicar.py --mirar-entorno`, antes de la salida de `main`. Se para si uno no existe, no pide revisor, no limita ramas y etiquetas (`custom_branch_policies`), da una respuesta que no se entiende o no se puede leer. Un 403, un 5xx o la red dicen «no se ha podido leer…», no «no existe». `actions: read`, solo en `puerta`, `firma` y `publicar`, fijado en `WorkflowHardeningTest` |
| **H-2** | Del coordinador |
| **H-3, H-5** | En el README, pasos 1, 2 y 5 |
| **H-4** | Los seis pasos, literales y en orden |
| **H-6** | El plan (dos filas) y `PUBLICAR.md` §9 |
| **I-1** | «De la 1.1.1 a la 2.1.2», en `SECURITY.md`, el README y `PUBLICAR.md`. He descargado la 1.1.1, la 1.2.0, la **1.2.1**, la 1.2.2 y la 1.3.0: todas llevan `746398ea…9df9e`. Antes no hay APK en *Releases* |
| **I-2** | `V2 Signer: certificate SHA-256 digest: …` |
| **I-3** | Las tres huellas tras `--huella` tienen que ser la de la CI |
| **I-4** | Límite escrito en `avisos-osv.py`, y el de la excepción, en `avisos-aceptados.txt` |
| **I-5** | Una fila en `PUBLICAR.md` §4 |
| **I-6** | Es el commit de EgtKorin: ese repositorio usa el formato SHA-256 de Git (un clon suyo da ese `HEAD`, de 64 cifras). Dicho en `avisos-osv.py` |

**La 3.0, al lado (R28-5, punto 5).** La prueba «3.0, parte 1, abrir la bóveda» del README decía «instalado encima de la 2.1.3». Ahora el APK firmado se instala al lado y se importan las copias. De la misma búsqueda:

- **quitada** la prueba «la copia de antes de la 3.0»: describía el primer desbloqueo de una subida en el sitio, que ya no existe (R28-3);
- **matizado** que el APK de prueba no se instala encima de la 2.1.3: solo mientras no cambie el identificador;
- **R-22**, en el plan general, igual;
- **sin cambios**: las frases de versiones anteriores, que son ciertas, y en el README, «Qué protege la clave», donde «instala ese APK encima» habla de quien ya tenga la 3.0. La línea 5 y la del identificador van con O-4.

Aparte: `comprobar-publicada.sh` decía «con la firma de siempre», y el comentario de `build-apk.yml`, que los secretos seguían en el repositorio.

**Lo que `puerta.sh` no mira:** que el revisor sea el dueño, los patrones exactos (`main`, `v*`) y el salto de administradores. Siguen en la lista del dueño.

**Cambia el orden de los ajustes:** la ejecución a mano desde `main` se para si `publicacion` no existe. Hay que crearlo antes de la primera firma de prueba, no solo antes de la etiqueta. El README ya lo pone antes (3 bis y luego 4).

## Los Bajos de la revisión de P.11

- **N-1:** `mira_entorno` exige una lista, que cada revisor sea `User` o `Team` con su objeto y que la respuesta sea la del entorno pedido. Una clave JSON repetida se rechaza en cualquier respuesta de GitHub. 16 respuestas que pasaban, vistas en rojo una a una, y tres controles nuevos: 82 casos y 63 controles.
- **N-2 y N-5:** el README enlaza el flujo de aquí, con los cuatro secretos y la rama huérfana, y pide `publicacion` antes del paso 4.
- **N-3 y N-4:** el comentario del flujo y la coma de `PUBLICAR-PLAY.md`.

## La auditoría de la parte (AP-1 a AP-8)

De `final-audit-parte-P.md`: tres Bajos y cinco Info, todos arreglados.

- **AP-1:** `puerta.sh` usa `refs/remotes/origin/main` en sus dos líneas. `PuertaTest` prueba la etiqueta hostil `origin/main` en los dos sentidos (un commit fuera de `main` se rechaza, una versión buena pasa) y que no esconde el aviso de los flujos cambiados. De la búsqueda en los demás guiones: `check-tag-order.sh` usa ya `refs/tags/…`. `copiar-oraculo.sh` y el `git describe` de **dependency-metadata** se quedan con el nombre corto de una etiqueta, que Git busca antes que una rama y no decide ninguna firma.
- **AP-2:** el paso 3 y el README piden comparar la suma antes de instalar y dicen el nombre del artefacto. **prueba-abort** y **prueba-campo** ya no corren en `main`. Solo los esperan **emulador** y **emulador-campo**, que tampoco corren ahí; ninguno que firme o publique depende de ellos.
- **AP-3:** `docs/PUBLICAR.md`, «La etiqueta, desde el móvil», y la frase de que la web no sirve.
- **AP-4, AP-5 y AP-8:** la plantilla, el comentario de `firmar.sh` y el límite del entorno `publicacion` en el README.
- **AP-6:** `ubuntu-26.04` en los once trabajos de los que depende publicar, también **nucleo** y **jvm-check**, que **firma** espera. Es la imagen que usó la CI sobre `d4591231` (visto en el registro de **build** y **reproducible**). Un test calcula la lista desde los `needs`.
- **AP-7:** `Clavero-apk` se guarda 35 días: es lo que GitHub deja durar una ejecución entera, con sus aprobaciones (30 días como mucho cada una). Con 30 podría caducar justo mientras espera la segunda. Los demás siguen en los 90 del repositorio (visto en la API), y el test rechaza cualquier plazo menor de 35.

### La etiqueta desde Termux

Las órdenes de `docs/PUBLICAR.md` se ejecutaron aquí de una en una en una terminal de verdad (un *pty*, con `bash` y Git 2.43), contra un repositorio local servido por HTTP con `git http-backend`, que pide usuario y testigo para escribir. Solo cambian la dirección, el commit y la versión; `pkg install git` no se ha ejecutado.

- La etiqueta queda en el servidor sobre el commit pedido, y no se envía nada más.
- El testigo no sale en la pantalla ni queda en ningún archivo de la carpeta personal, tampoco en el historial.
- **Si se corta el envío (RA-1 del repaso):** cortado antes y después de aplicarlo, Git acaba igual, con `Everything up-to-date`. La primera orden del paso 6 distingue los dos casos, y repetir solo la del paso 5 pone la etiqueta. Tras `cd ..` y `rm -rf clavero-etiqueta`, todas las órdenes salen otra vez desde el principio.
- **Una etiqueta `refs/remotes/origin/main` (RA-2):** repetidas en local las órdenes con las que se baja el código, el fallo solo sale con una etiqueta y con toda la historia (`fetch-depth: 0`). Una rama con ese nombre no lo provoca, así que el texto habla solo de la etiqueta. La orden de borrarla funciona contra el servidor local.
- Con un ayudante `store` puesto de antes, general y de esa dirección, tampoco queda. Control: sin `-c credential.helper=`, queda en `~/.git-credentials`.

## Pruebas

- **AP-1 a AP-8, en rojo antes:** 4 fallos de 11 en `PuertaTest`, 3 de 18 en `PublicarTest` y 5 de 28 en `WorkflowHardeningTest`. Después, en verde: 11, 18 y 28. `check-cabeceras.sh`, bien. Sin suites enteras: las pasa la CI.
- **Rojo, con los tests nuevos sobre `24bd75a0`:** 9 fallos de 50 en `PublicarTest`, `PuertaTest` y `WorkflowHardeningTest`. Después, la prueba de «al lado» y la de O-1, cada una en rojo antes de cambiar el texto.
- **Verde:** esas tres clases, 50 de 50; `PublicarTest`, otra vez sobre el último texto, 14 de 14. En `3bba68d1`, por separado, `WorkflowHardeningTest` 27 y `PublicarTest` 13. Compiladas y pasadas con el compilador de Kotlin y JUnit directamente, sin Gradle, por la cola.
- **Guiones, en `fc7dc894`:** los del paso 1, la cadena con los archivos reales, los tests de `avisos-osv.py` y `check-cabeceras.sh`, bien. `ensayo-firma.sh` y la cadena usaron el APK sin firmar que ya había compilado en el árbol, no uno nuevo.
- **La suite entera de `:app` y jvm-check no se han pasado aquí con estos cambios:** las pasa la CI, por decisión del coordinador.
- **La suite de `:app` sobre `9a957901`: 3 220 tests, 1 fallo.** `resistsALongTagOrTitleCostsTheListLinearly` pasa. Falla otro de tiempos, `LimitedMarkupTest.hugeInputIsBoundedAndFast`, con 215 ms y un tope de 200, con la máquina compartida y cargada. No es una pasada limpia: que la causa sea la carga lo confirma o no la CI.

## Sin comprobar

- **La API de entornos con el `GITHUB_TOKEN` real.** La documentación dice que basta leer el repositorio público, y que el permiso fino es `Actions: read`. Aquí el proxy la niega. Se ve en la primera ejecución a mano desde `main`; si no dejara leer, `puerta` se para y no se firma nada.
- Los ajustes reales de los entornos y que los secretos estén borrados (lo dirá `VACIO`).
- El trabajo `ensayo-publicar` con sus pasos nuevos, en la CI.

- **De la ronda de la auditoría:** las órdenes en un Termux de verdad y contra GitHub. Que un testigo con solo *Contents* pueda crear la etiqueta: la documentación no dice cuándo pide además *Workflows* para una etiqueta sobre un commit que ya está en `main`; el texto dice qué hacer si lo pide. Que el *ruleset* deje pasar ese testigo por ser de una cuenta *Admin*.

## Revisión experto-seguridad-cripto

- **Falla cerrado:** no saber cómo está un entorno impide firmar (`publicar.py`, `mira_entorno`; `puerta.sh`, el bucle de los dos entornos). El registro no dice quién aprueba.
- **La clave del ensayo** se crea en una carpeta temporal, su contraseña va por el entorno y todo se borra al acabar (`ensayo-publicar.py`, `firma_desechable`). La cadena comprueba también lo contrario: que esa clave no pasa por la de subida.
- **`actions: read`** en `firma` y `publicar` no da ninguna escritura. El paso con los secretos no cambia.
- **Ronda de la auditoría:** la puerta ya no depende de una etiqueta que puede crear cualquiera que escriba (`scripts/publicar/puerta.sh:30`, `:61`; CWE-706). La suma se compara antes de instalar la app en la que se van a importar las copias. El testigo del móvil: un repositorio, un permiso, un día, sin quedar escrito, y se borra.

## Revisión Ingeniero Móvil Senior

- El APK del ensayo es el que compiló `build`, con su suma comprobada antes.
- La mudanza dice ya lo que faltaba para no confundir ni pisar copias, y la 1.1.0 o anterior tiene su camino.
- La mudanza sigue sin probarse (caso D), y el texto no puede salir antes del cambio de `applicationId` (R28).
- **Ronda de la auditoría:** `Clavero-apk-prueba` lleva la clave de prueba; quien metiera sus copias en ese APK tendría que desinstalarlo, y perder esa bóveda, para poner el publicado. Por eso el nombre exacto del artefacto está en el paso 3 y en el README.

## Revisión Doctor Rust PhD

No toca `nucleo/` ni el puente. Sin hallazgos.
- **Ronda de la auditoría:** no toca `nucleo/` ni el puente. **nucleo** solo cambia de `ubuntu-latest` a la misma imagen con su número.

## Textos para el Abogado Digital (revisión final)

Cambian textos suyos (H-3, H-5 e I-1), y la prueba del README:

- **README, paso 1:** «Si tu Clavero es anterior a la 2.1.2, actualízalo antes a la 2.1.2. Si es la 1.1.0 o anterior, sigue antes [estos pasos](docs/PUBLICAR.md#desde-la-110-o-anterior): la 2.1.2 se instala al lado, vacía.»
- **README, paso 2 (final):** «Guarda cada copia con un nombre distinto: la app propone el mismo para todas.»
- **README, paso 5:** «Mira en la 3.0, **en cada bóveda**, que está todo: contraseñas, códigos 2FA y adjuntos.»
- **`SECURITY.md`:** «Las versiones de la 1.1.1 a la 2.1.2 llevan la anterior, que ya no se usa:»
- **README, huellas:** «de la 1.1.1 a la 2.1.2: … Con esa clave no se firma ninguna versión más.»
- **README, prueba «abrir la bóveda»:** «con el APK firmado desde `main`, después del PR de la 3.0, instalado al lado de la 2.1.2 o la 2.1.3, importa una copia de cada una de tus bóvedas, con los pasos de cómo pasar a la 3.0. Cada una se abre con su contraseña maestra y, al activarla en la 3.0, con la huella; las entradas, los 2FA y los adjuntos están completos. La antigua sigue instalada y abre las suyas. No la desinstales hasta terminar.»

O-1 va tal cual lo escribió. En R-4 se añade una coma: «publicado como borrador en el IETF, para proteger datos del propio usuario» (N-4).

Siguen pendientes O-1 en las notas de `v3.0.0`, O-4, y la web y el manual.

De la ronda de la auditoría (AP-1 a AP-8). El Abogado les dio el visto bueno sobre `4f10b54a` (`abogado-P-ronda-auditoria.md`); aquí están ya con O-1, R-1 y R-2, aplicados tal cual:

- **`SECURITY.md`, «Claves de firma»:** «El artefacto `Clavero-apk` tampoco es para usar: es para probar una versión antes de publicarla, y hasta la 2.1.3 podía llevar la clave de prueba. Descarga Clavero solo desde *Releases*.»
- **`docs/PUBLICAR.md`, apartado 3, paso 3, y README, «Entorno de firma», paso 4:** «Antes de instalarlo, calcula el SHA-256 del `Clavero.apk` descargado: tiene que ser el del resumen de **comprobar-firma**. El artefacto es `Clavero-apk`, no `Clavero-apk-prueba`.» En el paso 3 sigue: «En el móvil sirve el «Laboratorio de hashes» de la 2.x, o `sha256sum` en Termux. Si no coincide, no lo instales. Después, instálalo en el móvil y pruébalo.»
- **`docs/PUBLICAR.md`, apartado 3, paso 4:** «sobre ese mismo commit, desde un ordenador que ya tenga el repositorio. Desde el móvil, con Termux. Desde la web no: ahí una etiqueta solo se crea con una *release*, que es lo que dejó vacía la `v2.1.3`. Si no tienes ordenador ni Termux, no sigas.»
- **`docs/PUBLICAR.md`, apartado 3, «La etiqueta, desde el móvil»:** nuevo entero. Con los dos avisos de R-2: «No añadas `-a`, `-s` ni `-m`: la etiqueta llevaría el nombre y el correo que tenga puestos Git, y serían públicos.» y «El testigo puede seguir en el portapapeles: copia otra cosa encima. No lo enseñes en una captura.»
- **README, «Entorno de firma», paso 3 bis:** «Este entorno protege de los errores del flujo, no de quien ya puede escribir en el repositorio: con su propio flujo podría crear una *release* sobre una etiqueta que ya exista, con los archivos que quisiera, y gastar ese nombre. Sin la clave, no puede firmar un APK como los de Clavero.»
- **README, «Repetir el APK publicado»:** «La CI lo hace en la imagen `ubuntu-26.04` de GitHub.»
- **README, lista de trabajos y tabla:** **prueba-abort** y **prueba-campo**, «a mano, fuera de `main`».
- **Después del visto bueno, sin revisar por el Abogado (RA-1, RA-2 y RA-4 del repaso):**
  - `docs/PUBLICAR.md`, apartado 3, «La etiqueta, desde el móvil», final del paso 5: «Si se corta o da otro error, no te fíes de `Everything up-to-date`: mira con la primera orden del paso 6. Si enseña la etiqueta con su commit, está puesta. Si no enseña nada, repite solo la orden de este paso. Para dejarlo o empezar de nuevo antes de enviarla: `cd ..`, `rm -rf clavero-etiqueta` y borra el testigo (paso 7).»
  - `docs/PUBLICAR.md`, apartado 3: «Si una ejecución desde `main` no arranca y dice `ambiguous object name: 'refs/remotes/origin/main'`, hay una etiqueta con ese nombre, que no debería existir. Si no la has creado tú, mira antes quién puede escribir en el repositorio (apartado 5) y no apruebes ninguna firma hasta saberlo. Después, bórrala con `git push origin --delete refs/tags/refs/remotes/origin/main` y vuelve a lanzarla.»
  - README, lista de trabajos (y la tabla): «**emulador-subida** (a mano, fuera de `main`, después de **build**): en un emulador con la imagen de Google, instala la 2.1.2 publicada, firmada otra vez con la clave de prueba, crea una bóveda, la actualiza con el APK de **build** y comprueba que la copia de antes de la 3.0 es esa bóveda, byte a byte. No deja ningún artefacto.»
- **`.github/pull_request_template.md`:** «los secretos de firma solo existen en el entorno `firma`, solo los lee el paso que ejecuta `firmar.sh` y nunca un trabajo que compila».
