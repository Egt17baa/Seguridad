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

## Pruebas

- **Rojo, con los tests nuevos sobre `24bd75a0`:** 9 fallos de 50 en `PublicarTest`, `PuertaTest` y `WorkflowHardeningTest`. Después, la prueba de «al lado» y la de O-1, cada una en rojo antes de cambiar el texto.
- **Verde:** esas tres clases, 50 de 50; `PublicarTest`, otra vez sobre el último texto, 14 de 14. En `3bba68d1`, por separado, `WorkflowHardeningTest` 27 y `PublicarTest` 13. Compiladas y pasadas con el compilador de Kotlin y JUnit directamente, sin Gradle, por la cola.
- **Guiones, en `fc7dc894`:** los del paso 1, la cadena con los archivos reales, los tests de `avisos-osv.py` y `check-cabeceras.sh`, bien. `ensayo-firma.sh` y la cadena usaron el APK sin firmar que ya había compilado en el árbol, no uno nuevo.
- **La suite entera de `:app` y jvm-check no se han pasado aquí con estos cambios:** las pasa la CI, por decisión del coordinador.
- **La suite de `:app` sobre `9a957901`: 3 220 tests, 1 fallo.** `resistsALongTagOrTitleCostsTheListLinearly` pasa. Falla otro de tiempos, `LimitedMarkupTest.hugeInputIsBoundedAndFast`, con 215 ms y un tope de 200, con la máquina compartida y cargada. No es una pasada limpia: que la causa sea la carga lo confirma o no la CI.

## Sin comprobar

- **La API de entornos con el `GITHUB_TOKEN` real.** La documentación dice que basta leer el repositorio público, y que el permiso fino es `Actions: read`. Aquí el proxy la niega. Se ve en la primera ejecución a mano desde `main`; si no dejara leer, `puerta` se para y no se firma nada.
- Los ajustes reales de los entornos y que los secretos estén borrados (lo dirá `VACIO`).
- El trabajo `ensayo-publicar` con sus pasos nuevos, en la CI.

## Revisión experto-seguridad-cripto

- **Falla cerrado:** no saber cómo está un entorno impide firmar (`publicar.py`, `mira_entorno`; `puerta.sh`, el bucle de los dos entornos). El registro no dice quién aprueba.
- **La clave del ensayo** se crea en una carpeta temporal, su contraseña va por el entorno y todo se borra al acabar (`ensayo-publicar.py`, `firma_desechable`). La cadena comprueba también lo contrario: que esa clave no pasa por la de subida.
- **`actions: read`** en `firma` y `publicar` no da ninguna escritura. El paso con los secretos no cambia.

## Revisión Ingeniero Móvil Senior

- El APK del ensayo es el que compiló `build`, con su suma comprobada antes.
- La mudanza dice ya lo que faltaba para no confundir ni pisar copias, y la 1.1.0 o anterior tiene su camino.
- La mudanza sigue sin probarse (caso D), y el texto no puede salir antes del cambio de `applicationId` (R28).

## Revisión Doctor Rust PhD

No toca `nucleo/` ni el puente. Sin hallazgos.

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
