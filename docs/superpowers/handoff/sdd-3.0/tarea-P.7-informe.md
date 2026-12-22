# 3.0, parte P, tarea P.7: `publicar.py`, contra un GitHub de mentira (informe)

22-12-2026. Árbol de la parte P, rama local `local/parte-P`, desde `9e7a8555`. Encargo: «Tarea P.7» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`.

**Estado:** hechos los cinco pasos. El programa no ha escrito nunca en el GitHub real. Falta la revisión completa que pide R15-7.

## Qué hay

| Archivo | Qué |
|---|---|
| `scripts/publicar/publicar.py` | Los nueve pasos del plan y `--solo-mirar` |
| `scripts/publicar/github_de_mentira.py` | El servidor, solo en `127.0.0.1`, con fallos preparados |
| `scripts/publicar/ensayo-publicar.py` | 57 casos y 17 controles |

Solo la biblioteca estándar. El flujo no se toca: el trabajo `ensayo-publicar` es de P.8.

## Qué garantiza

- **La única petición que publica es la última que escribe.** Va después de releer el borrador y comparar los seis archivos por nombre, estado, tamaño y `digest`. Los archivos se comparan otra vez al repetir los pasos 1 y 2.
- **Se sube lo que se comprobó:** cada archivo se lee una sola vez.
- **Si falla o se cancela antes de publicar,** borra su borrador, por su `id` y tras releer que sigue en borrador, y el trabajo se puede repetir.
- **Una vez enviada la petición de publicar,** no borra nada ni la repite. Relee hasta seis veces y dice lo que hay.

**Cuándo hace falta la mano del dueño** (el mensaje dice qué borrador es):
- la máquina muere a mitad, o GitHub no deja borrar el borrador;
- la petición de publicar se pierde o GitHub la rechaza, y sigue en borrador.

En esos casos no se ha publicado nada. Se borra ese borrador en *Releases* y se repite el trabajo. No se borra solo porque el plan prohíbe tocar borradores de otra ejecución, y porque la petición perdida podría llegar tarde.

## Pruebas

- **Rojo:** el caso de la `v2.1.3` (`etiqueta_con_release_vacia`), el primero. Después, los 54 casos que ejecutan `publicar.py`, en rojo porque no existía. El único verde era el que prueba el servidor.
- **Verde:** `python3 -I scripts/publicar/ensayo-publicar.py` acaba en `Ensayo de la publicación: todos los casos, bien.` en unos 28 s. También con Python 3.11 y 3.12, y con varias copias a la vez.
- **Dos casos añadidos después del programa** (`crear_falla_sin_crear` y `sin_conexion_al_ir_a_publicar`) pasaron a la primera: no se han visto en rojo.
- **Los 17 controles** son copias alteradas de `publicar.py`, y cada una hace fallar su caso. Entre ellas, las dos del plan: publicar antes de subir y no releer. También pedir publicar dos veces, borrar después de pedirlo y no tapar el testigo.
- **Contra el GitHub real, solo lecturas,** con un guion que no se guarda y que rechaza todo lo que no sea `GET`: encuentra la `v2.1.3` y la llama «vacía»; no encuentra ninguna `v3.0.0`; sigue la etiqueta `v2.1.2` hasta su commit; y la dirección de subida, el `digest` y los estados tienen la forma esperada.
- `check-cabeceras.sh`, en verde. **No se ha ejecutado Gradle:** la tarea no toca Kotlin y en el árbol había cambios a medias de P.2 y P.3.

## Lo contrastado y lo que no

**Con la documentación oficial y su descripción OpenAPI:** quién ve los borradores, el 502 con un archivo en `starter`, el 422 por nombre repetido, el cambio de nombres con caracteres especiales, `make_latest`, que `target_commitish` crea la etiqueta que falta, qué congela la inmutabilidad y las señales de una cancelación en Actions.

**Sin contrastar** (el servidor lo supone, y se verá en la `v3.0.0`, DP-9):
1. El texto exacto del 422 de una *release* inmutable. El programa no depende de él.
2. Si una etiqueta quemada se rechaza al crear el borrador o al publicar. Aquí, al publicar. En los dos casos el programa falla sin publicar.
3. Si `digest`, `immutable` o el borrador en la lista tardan en aparecer. Por eso relee seis veces, cada 5 s.
4. Que `GET /releases/{id}` devuelva un borrador a quien puede escribir. La documentación solo habla de *releases* públicas. Si no lo hiciera, no se publicaría, y tampoco se podría borrar el borrador: habría que hacerlo a mano.
5. Que el testigo de Actions pueda crear la *release* cuando el commit cambia `.github/workflows`. La documentación avisa de un 403 o un 404 si difiere de la rama principal, y ese testigo no puede tener ese permiso. Con la etiqueta en la punta de `main` no debería pasar.

## Cambios sobre el plan

1. **Una marca invisible en las notas** (`<!-- publicar.py … -->`, con un número al azar). Si se pierde la respuesta al crear el borrador, no se sabe su `id`: la marca permite borrar el propio y no el de otro. Se queda en las notas publicadas; la página no la enseña.
2. **El borrador lleva `target_commitish` con el commit.** Si la etiqueta desapareciera justo antes de publicar, GitHub la crearía en ese commit y no en la punta de `main`.
3. **En el paso 7, la lista tiene que enseñar el borrador propio.** Si no lo enseña, tampoco enseñaría uno ajeno, y no se publica.
4. **El bloque tiene que llevar los tres huecos,** y no puede quedar ningún `{…}` tampoco en las notas.
5. **`{sumas}`** son cuatro líneas de `sha256sum`: el APK, las fuentes, `LICENSE.txt` y `NOTICE.txt`.
6. **`--espera`** (5 s por defecto) son los segundos entre dos lecturas. El ensayo la baja.

## Para P.8 y P.11

- **Con `exec python3 -I scripts/publicar/publicar.py …`.** Al cancelar, Actions solo avisa al primer proceso del paso. Sin `exec` podría no borrar el borrador.
- **Un solo `publicar` a la vez por etiqueta** (`concurrency`, con `cancel-in-progress: false`). Dos a la vez se frenan entre sí en el paso 7 si los dos borradores ya existen.
- `puerta` usa `--solo-mirar`, que con un testigo de lectura no ve los borradores. El programa lo dice.
- El APK y los `.sha256` tienen que llegar con el formato exacto de `sha256sum`: `<huella>  <nombre>` y un salto de línea.
- P.11, paso 3: el servidor ya permite descargar lo publicado. Falta que el ensayo acepte los archivos reales.

## Revisión experto-seguridad-cripto

- **Amenazas miradas:** una *release* incompleta o ajena, una etiqueta movida, un archivo cambiado entre comprobar y subir, una respuesta de GitHub manipulada y el testigo en el registro.
- **El testigo** solo entra por `GITHUB_TOKEN` y se valida antes de usarlo, porque `http.client` pondría uno mal formado en su error (`publicar.py:503`). Solo va a `https://api.github.com`, con TLS comprobado, y a `uploads.github.com` (`:484` y `:307`). No se sigue ninguna redirección. Casos: `testigo_que_falta_o_no_vale`, `github_repite_el_testigo`, `upload_url_ajena`, `redireccion`.
- **Lo que llega de GitHub** se escribe en una línea, sin caracteres de control y cortado (`:68`): no puede dar órdenes al flujo.
- **Entradas acotadas:** 200 MiB por archivo, 32 MiB por respuesta, sin enlaces simbólicos (`:217`).
- **SHA-256** para comparar. No hay secretos que comparar en tiempo constante.
- **Riesgos con nombre:** entre releer y borrar pasa un instante en el que alguien podría publicar a mano ese mismo borrador, y se borraría una *release* publicada. GitHub no ofrece borrar con condición. Lo mismo entre el paso 7 y el 8 con una *release* ajena; ahí GitHub rechaza dos publicadas con la misma etiqueta (supuesto del servidor).
- `escanear.py` dio dos pistas, ninguna un fallo: un testigo inventado que parecía de GitHub, ya cambiado, y un SHA-1 que imita el identificador de un objeto de git.

## Revisión Ingeniero Móvil Senior

- El APK sube con su tipo de Android y se publica byte a byte igual (`normal` lo descarga y lo compara).
- El programa no mira la firma ni el `versionCode`: son de `comprobar-firma` (P.5) y de P.4. En P.8, `publicar` tiene que depender de ellos.

## Revisión Doctor Rust PhD

No aplica: no toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

- El título provisional: «INCOMPLETO, no publicar: Clavero X.Y.Z». El definitivo: «Clavero X.Y.Z».
- La marca invisible de las notas: no lleva datos de nadie, solo el nombre del programa y un número al azar.
- Los mensajes del registro no son textos de la app.
