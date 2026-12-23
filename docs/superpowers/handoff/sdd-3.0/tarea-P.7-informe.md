# 3.0, parte P, tarea P.7: `publicar.py`, contra un GitHub de mentira (informe)

22-12-2026. Árbol de la parte P, rama local `local/parte-P`, desde `9e7a8555`. Encargo: «Tarea P.7» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`.

**Estado:** hechos los cinco pasos, la revisión (`tarea-P.7-revision.md`) y su ronda de arreglos (abajo). El programa no ha escrito nunca en el GitHub real.

## Qué hay

| Archivo | Qué |
|---|---|
| `scripts/publicar/publicar.py` | Los nueve pasos del plan y `--solo-mirar` |
| `scripts/publicar/github_de_mentira.py` | El servidor, solo en `127.0.0.1`, con fallos preparados |
| `scripts/publicar/ensayo-publicar.py` | 80 casos y 53 controles |

Solo la biblioteca estándar. El flujo no se toca: el trabajo `ensayo-publicar` es de P.8.

## Qué garantiza

- **La única petición que publica es la última que escribe.** Va después de releer el borrador y comparar los seis archivos por nombre, estado, tamaño y `digest`. Los archivos se comparan otra vez al repetir los pasos 1 y 2.
- **Se sube lo que se comprobó:** cada archivo se lee una sola vez.
- **Si falla o se cancela antes de publicar,** borra su borrador, por su `id` y tras releer que sigue en borrador, y el trabajo se puede repetir.
- **Una vez enviada la petición de publicar,** no borra nada ni la repite. Relee hasta seis veces y dice lo que hay, también si la etiqueta ya no está en su commit.

**Cuándo hace falta la mano del dueño** (el mensaje dice qué borrador es):
- la máquina muere a mitad, GitHub no deja borrar el borrador o la limpieza tras cancelar no cabe en su plazo;
- no se puede comprobar que el borrador esté borrado, o alguien ha cambiado sus notas y ya no se sabe si es el propio;
- la petición de publicar se pierde o GitHub la rechaza, y sigue en borrador.

En esos casos no se ha publicado nada. Se borra ese borrador en *Releases* y se repite el trabajo. No se borra solo porque el plan prohíbe tocar borradores de otra ejecución, y porque la petición perdida podría llegar tarde.

## Pruebas

- **Rojo:** el caso de la `v2.1.3` (`etiqueta_con_release_vacia`), el primero. Después, los 54 casos que ejecutan `publicar.py`, en rojo porque no existía. El único verde era el que prueba el servidor.
- **Verde:** `python3 -I scripts/publicar/ensayo-publicar.py` acaba en `Ensayo de la publicación: todos los casos, bien.` en unos 80 s. También con Python 3.11 y 3.12, y con varias copias a la vez.
- **Dos casos añadidos después del programa** (`crear_falla_sin_crear` y `sin_conexion_al_ir_a_publicar`) pasaron a la primera: no se han visto en rojo.
- **Los 53 controles** son copias alteradas de `publicar.py`, y cada una hace fallar su caso. Entre ellas, las dos del plan: publicar antes de subir y no releer. También pedir publicar dos veces, borrar después de pedirlo y no tapar el testigo.
- **Contra el GitHub real, solo lecturas,** con un guion que no se guarda y que rechaza todo lo que no sea `GET`: encuentra la `v2.1.3` y la llama «vacía»; no encuentra ninguna `v3.0.0`; sigue la etiqueta `v2.1.2` hasta su commit; y la dirección de subida, el `digest` y los estados tienen la forma esperada.
- `check-cabeceras.sh`, en verde. **No se ha ejecutado Gradle:** la tarea no toca Kotlin y en el árbol había cambios a medias de P.2 y P.3.

## Ronda de arreglos (22-12-2026)

Cada hallazgo se comprobó en el código, y los siete son ciertos. Primero, los casos: 14 en rojo con el programa de antes. Después, el arreglo. `PATCH` admite en la descripción OpenAPI oficial los siete campos que ahora fija la petición.

| | Qué se ha hecho | Casos |
|---|---|---|
| H-1 | Un 404 ya no es «borrado». Solo lo es si GitHub confirmó el borrado, o si un borrado que GitHub no negó va seguido de no encontrarlo, y además no sale en la lista (`:490`). **Más que lo pedido:** si el testigo deja de ver borradores, la lista tampoco prueba nada, y se pide mirarlo a mano | `borrar_con_404`, `el_testigo_deja_de_poder_escribir`, `respuesta_perdida_al_borrar` |
| H-2 | Tras publicar se vuelve a mirar la etiqueta. Si no está en su commit: «publicada, pero…» y salida 1 (`:435`) | `etiqueta_movida_justo_antes_de_publicar` |
| H-3 | La petición que publica fija etiqueta, commit, título, notas, borrador, *prerelease* y `make_latest` (`:417`). Las notas se comparan antes y después, y la *prerelease* también después | `cambian_el_borrador_justo_antes_de_publicar`, `cambian_las_notas_mientras_sube`, `lo_publicado_no_es_lo_pedido`, `github_cambia_los_saltos_de_linea` |
| H-4 | Todos los casos buscan ahora «está borrado: se puede repetir el trabajo». Hay un doble de `HTTPSConnection` que comprueba los dos servidores, el certificado y el nombre, y se mira el tipo de cada archivo. Todas las filas de su tabla tienen caso y control. Un control que solo rompe el programa no cuenta | `los_dos_servidores_de_github`, `cambian_el_borrador_mientras_sube`, `cambian_los_archivos_en_el_disco`, `archivo_o_respuesta_enormes`, `error_inesperado`, `otra_sennal_mientras_limpia`, `el_borrado_falla_una_vez` |
| H-5 | La relectura va en `al_enviar`, con la marca exigida (`:478`). **Más que lo pedido:** si la respuesta al crear no es la del borrador propio, no se toma su `id`. Lo que queda de la carrera, en «Riesgos con nombre» | `relee_con_la_conexion_de_borrar_abierta`, `crear_devuelve_otra_release` |
| H-6 | Tras cancelar, esperas de 1 s, conexiones de 3 s como mucho y un plazo de 8 s (`:97`). También si la cancelación llega con la limpieza empezada. Con uno o dos fallos pasajeros acaba en menos de 4 s | `cancelado_con_un_fallo_pasajero`, `cancelado_y_github_no_contesta`, `cancelado_mientras_ya_limpiaba` |
| H-7 | El 408 ya no es un rechazo seguro (`:63`), y el PATCH da la pista de los *workflows* (`:309`). Lo demás, en «Para P.8» | `crear_da_408`, `publicar_rechazado_por_los_workflows` |

**Remates del repaso:**
- **N-1:** haber visto el borrador solo cuenta si el `DELETE` pudo aplicarse; ni un 403 ni un 404 cuentan. Caso `el_testigo_deja_de_poder_tras_negarle_borrar`, en rojo antes del arreglo, y su control.
- **Alteración 4:** `publicada_a_mano_a_mitad` prueba también que se publique a mano después de la última subida, con su control. El programa ya lo hacía bien.
- **La guarda de `limpia`:** `fallo_inesperado_despues_de_pedir_publicar` exige que no haya ningún `DELETE`, con su control. El programa ya lo hacía bien.

**Lo que no cabe en los 10 s de una cancelación:**
- que GitHub no conteste durante todo el plazo. Lo dice y pide borrarlo a mano;
- que se atasquen a la vez la conexión, el TLS o la resolución del nombre al final del plazo. Actions podría matarlo antes del último mensaje. Por eso lo primero que escribe al cancelar es cómo se llama el borrador y qué hacer;
- que la señal llegue durante una limpieza que ya estaba esperando a un servidor mudo: esa conexión conserva sus 120 s.

**No se han visto en rojo,** porque el programa ya lo hacía bien y lo que faltaba era el caso: el doble de TLS, los topes, la lectura única, el error inesperado y los cambios de título, etiqueta y *prerelease* del borrador. Los cubre un control cada uno.

## Lo contrastado y lo que no

**Con la documentación oficial y su descripción OpenAPI:** quién ve los borradores, el 502 con un archivo en `starter`, el 422 por nombre repetido, el cambio de nombres con caracteres especiales, `make_latest`, que `target_commitish` crea la etiqueta que falta, qué congela la inmutabilidad y las señales de una cancelación en Actions.

**Sin contrastar** (el servidor lo supone, y se verá en la `v3.0.0`, DP-9):
1. El texto exacto del 422 de una *release* inmutable. El programa no depende de él.
2. Si una etiqueta quemada se rechaza al crear el borrador o al publicar. Aquí, al publicar. En los dos casos el programa falla sin publicar.
3. Si `digest`, `immutable` o el borrador en la lista tardan en aparecer. Por eso relee seis veces, cada 5 s.
4. Que `GET /releases/{id}` devuelva un borrador a quien puede escribir. La documentación solo habla de *releases* públicas. Si no lo hiciera, no se publicaría, y tampoco se podría borrar el borrador: el programa dice que hay que hacerlo a mano.
5. Que el testigo de Actions pueda crear la *release* cuando el commit cambia `.github/workflows`. La documentación avisa de un 403 o un 404 si difiere de la rama principal, y ese testigo no puede tener ese permiso. Con la etiqueta en la punta de `main` no debería pasar. La misma condición vale para el PATCH que publica.
6. Si GitHub cambia los saltos de línea de las notas, o el `target_commitish` de un borrador. Las notas se comparan sin contar los espacios. El `target_commitish` no se compara: se fija al publicar.

## Cambios sobre el plan

1. **Una marca invisible en las notas** (`<!-- publicar.py … -->`, con un número al azar). Si se pierde la respuesta al crear el borrador, no se sabe su `id`: la marca permite borrar el propio y no el de otro. Se queda en las notas publicadas; la página no la enseña.
2. **El borrador lleva `target_commitish` con el commit.** Si la etiqueta desapareciera justo antes de publicar, GitHub la crearía en ese commit y no en la punta de `main`.
3. **En el paso 7, la lista tiene que enseñar el borrador propio.** Si no lo enseña, tampoco enseñaría uno ajeno, y no se publica.
4. **El bloque tiene que llevar los tres huecos,** y no puede quedar ningún `{…}` tampoco en las notas.
5. **`{sumas}`** son cuatro líneas de `sha256sum`: el APK, las fuentes, `LICENSE.txt` y `NOTICE.txt`.
6. **`--espera`** (5 s por defecto) son los segundos entre dos lecturas. El ensayo la baja.

## Para P.8 y P.11

- **Con `exec python3 -I scripts/publicar/publicar.py …`,** nunca `./publicar.py`. Al cancelar, Actions solo avisa al primer proceso del paso: sin `exec` podría no borrar el borrador. Sin `-I`, Python hace caso a `SSLKEYLOGFILE`.
- **`concurrency` por etiqueta,** con `cancel-in-progress: false`. El plan no lo dice.
- **`timeout-minutes` en `publicar` y en `puerta`.** Los 120 s del programa son por silencio, no en total: un servidor que gotea lo tendría esperando.
- **`publicar` depende de `comprobar-firma` y de `puerta`:** el programa no mira la firma, la versión ni de qué commit salen los archivos.
- `puerta` usa `--solo-mirar`, que con un testigo de lectura no ve los borradores. El programa lo dice.
- El APK y los `.sha256` tienen que llegar con el formato exacto de `sha256sum`: `<huella>  <nombre>` y un salto de línea.
- P.11, paso 3: el servidor ya permite descargar lo publicado. Falta que el ensayo acepte los archivos reales.

## Revisión experto-seguridad-cripto

- **Amenazas miradas:** una *release* incompleta o ajena, una etiqueta movida, un archivo cambiado entre comprobar y subir, una respuesta de GitHub manipulada y el testigo en el registro.
- **El testigo** solo entra por `GITHUB_TOKEN` y se valida antes de usarlo, porque `http.client` pondría uno mal formado en su error (`publicar.py:594`). Solo va a `https://api.github.com`, con TLS comprobado, y a `uploads.github.com` (`:575` y `:352`). No se sigue ninguna redirección. Casos: `testigo_que_falta_o_no_vale`, `github_repite_el_testigo`, `upload_url_ajena`, `redireccion`, `los_dos_servidores_de_github`.
- **Lo que llega de GitHub** se escribe en una línea, sin caracteres de control y cortado (`:80`): no puede dar órdenes al flujo.
- **Entradas acotadas:** 200 MiB por archivo, 32 MiB por respuesta, sin enlaces simbólicos (`:250`).
- **SHA-256** para comparar. No hay secretos que comparar en tiempo constante.
- **Riesgos con nombre.** GitHub no borra ni publica con condición, así que quedan dos ventanas de una petición:
  - *Al borrar:* se relee que sigue en borrador y con la marca propia con la conexión del `DELETE` ya abierta (`:478`). Si alguien publica ese borrador a mano entre esa lectura y el `DELETE`, se borra una *release* publicada y, si era inmutable, el nombre queda gastado. El programa no lo ve y dice que se puede repetir.
  - *Al publicar:* entre el paso 7 y el 8 alguien podría mover la etiqueta, tocar los archivos o publicar otra *release*. Las notas, el título, la etiqueta y la marca de *prerelease* se vuelven a fijar en la petición. Lo demás no se impide: se detecta después y se sale con 1.
- `escanear.py` dio dos pistas, ninguna un fallo: un testigo inventado que parecía de GitHub, ya cambiado, y un SHA-1 que imita el identificador de un objeto de git.

## Revisión Ingeniero Móvil Senior

- El APK sube con su tipo de Android y se publica byte a byte igual (`normal` lo descarga y lo compara).
- El programa no mira la firma ni el `versionCode`: son de `comprobar-firma` (P.5) y de P.4. En P.8, `publicar` tiene que depender de ellos.

## Revisión Doctor Rust PhD

No aplica: no toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

- El título provisional: «INCOMPLETO, no publicar: Clavero X.Y.Z». El definitivo: «Clavero X.Y.Z».
- La marca invisible de las notas: no lleva datos de nadie, solo el nombre del programa y un número al azar.
- Las notas publicadas son siempre las que se comprobaron, con el bloque de O-1: la petición que publica las vuelve a fijar.
- Los mensajes del registro no son textos de la app.
