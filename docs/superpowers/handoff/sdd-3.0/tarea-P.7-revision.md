# Revisión de la tarea P.7

**Veredicto: aprobada con cambios.** No he encontrado ningún camino en el que publique sin los seis archivos comprobados sin decirlo. Sí hay tres cosas que arreglar antes de P.8:
- puede decir «borrado» con el borrador todavía ahí (H-1);
- puede salir con 0 con la etiqueta en otro commit o con las notas cambiadas (H-2 y H-3);
- el ensayo no caza varias alteraciones importantes, entre ellas la de la dirección real de subida (H-4).

No hay Críticos ni Altos.

**Qué he hecho:**
- Ensayo original en una copia, con Python 3.13: 57 casos y 17 controles en verde, 29 s.
- 18 ataques propios contra el servidor de mentira y 37 alteraciones propias de `publicar.py`, cada una contra todos los casos.
- Un doble de `HTTPSConnection` para la rama de TLS y un servidor que gotea.
- Contraste con la descripción OpenAPI de GitHub y sus páginas de inmutabilidad y de cancelación.
- Un parche de prueba para H-1, H-2, H-3 y H-5. Los 57 casos siguen en verde. De los 17 controles, uno (`borra sin mirar si sigue en borrador`) hay que reescribirlo, porque cambia el texto que busca.

La copia está borrada y no he escrito en los dos árboles ni en GitHub.

## Hallazgos

| | Gravedad | Dónde | Qué |
|---|---|---|---|
| H-1 | **Media** (Important) | `publicar.py:438-442` | Cualquier 404 al limpiar se cuenta como «está borrado» |
| H-2 | **Media** (Important) | `publicar.py:387-409` | Tras publicar no se vuelve a mirar la etiqueta: sale 0 con otro commit |
| H-3 | **Baja** | `publicar.py:343-348`, `:377`, `:403` | Nadie compara las notas, y la petición de publicar no fija etiqueta, commit ni notas |
| H-4 | **Media** (Important) | `ensayo-publicar.py` | Alteraciones importantes que siguen vivas; «borrado» también casa con «borrador» |
| H-5 | **Baja** | `publicar.py:303`, `:434-437` | La carrera al borrar se puede estrechar, y con el `id` conocido no se mira la marca |
| H-6 | **Baja** | `publicar.py:421-444`, `:481` | La limpieza puede no caber en los 10 s que da Actions |
| H-7 | **Informativa** | varios | 408 al crear, goteo, `SSL_CERT_FILE`, PATCH y *workflows* |

### H-1 · Dice que ha borrado el borrador, y sigue ahí
- **Escenario:** falla una subida. Al limpiar, `GET /releases/{id}` o el `DELETE` dan 404 porque GitHub va con retraso, porque el testigo ya no puede escribir, o porque ese `GET` no enseña borradores. Esto último es el punto 4 de lo que el autor no pudo contrastar: la OpenAPI solo dice «Gets a public release».
- **Evidencia:** con 404 en el `GET` (siempre, o una sola vez) y con 404 en el `DELETE`, imprime «El borrador de esta ejecución (id 1001) está borrado: se puede repetir el trabajo» y el borrador 1001 sigue en el servidor. Con el 404 en el `GET` ni siquiera envía el `DELETE`.
- **Impacto:** el mensaje es falso y manda repetir. La ejecución siguiente se para bien («ya hay un borrador»). El informe del autor dice que en ese caso «habría que hacerlo a mano», pero el programa no lo dice.
- **Arreglo:** un 404 no basta. Tras el 404 o el 204, mirar la lista: si el `id` sigue en ella, lanzar `Fallo("GitHub responde 404 pero sigue en la lista")`, para que reintente y acabe en «Bórralo a mano». Probado: el 404 pasajero acaba borrado de verdad y los otros dos dan el aviso correcto. Hacen falta tres casos nuevos: `GET` 404 siempre, `GET` 404 una vez y `DELETE` 404.

### H-2 · «Publicada», con la etiqueta en otro commit
- **Escenario:** la etiqueta se mueve entre `comprueba_etiqueta` (`:370`) y el PATCH (`:379`). O se borra ahí y el borrador tiene otro `target_commitish`, que tampoco se relee.
- **Evidencia:** en los dos casos, salida 0 y «Publicada: Clavero 3.0.0, inmutable y con los seis archivos», con `refs = v3.0.0 → bbbb…`.
- **Impacto:** es improbable. La ventana es de una petición y, según el plan, el *ruleset* solo deja mover `v*` a un administrador. Pero lo publicado queda fijado al commit equivocado y el programa dice que todo está bien.
- **Arreglo:** en el paso 9, antes de decir «Publicada», llamar otra vez a `comprueba_etiqueta`. Si falla, «publicada, pero…» y salida 1. No lo impide, porque GitHub no publica con condición, pero lo dice. Probado con la etiqueta movida.

### H-3 · Las notas pueden cambiar sin que se note
- **Escenario:** alguien edita en la web las notas del borrador mientras sube, o cambia su etiqueta o su marca de *prerelease* justo antes de publicar.
- **Evidencia:**
  - Notas sustituidas por «NOTAS FALSAS»: publicada, salida 0. Se pierden la licencia, el enlace al código (O-1 del Abogado) y las sumas.
  - *Prerelease* puesta entre el paso 7 y el 8: publicada, salida 0.
  - `tag_name` cambiado entre el paso 7 y el 8: publica en `v3.0.9`. Lo detecta y sale con 1, pero ya no tiene arreglo.
- **Impacto:** hace falta poder escribir en el repositorio, y las notas se pueden corregir después. Por eso es Baja.
- **Arreglo:** que la única petición que publica lo fije todo: `tag_name`, `target_commitish`, `name`, `body`, `draft: false`, `prerelease: false` y `make_latest`. La API los admite todos. Además, comparar `body` en `problema_del_borrador`, y `body` y `prerelease` en el paso 9. Las notas, sin contar los espacios, porque no está documentado si GitHub cambia los saltos de línea. Probado: la etiqueta y el `target_commitish` cambiados se corrigen solos.

### H-4 · El ensayo no prueba todo lo que dice
De mis 37 alteraciones caza 19. Unas pocas de las que sobreviven son equivalentes o redundantes, porque otra comprobación cubre lo mismo. Estas importan:

| Alteración viva | Por qué importa |
|---|---|
| `uploads.github.com` mal escrito, o sin la sustitución de `:309` | El servidor de mentira usa un solo host. En la `v3.0.0` fallaría cerrado, pero no se podría publicar |
| TLS sin verificar (`:89`) | La rama `https` no se ejecuta nunca |
| No mirar el título, la etiqueta ni la *prerelease* del borrador (`:346`) | No hay ningún caso |
| No mirar la etiqueta ni el título en el paso 9 (`:403`) | No hay ningún caso |
| Volver a leer el archivo del disco al subirlo | «Cada archivo se lee una sola vez» no está probado |
| Quitar `make_latest` | Lo pide el plan |
| Quitar los topes de archivo y de respuesta | Sin caso |
| Escribir el texto de un error inesperado (`:533`) | Es una defensa del testigo |
| Limpiar sin ignorar las señales, o sin reintentar | Sin caso |
| No tratar el 404 al borrar | Tapada por lo siguiente |

**La comprobación de «borrado» no sirve.** El caso busca `"borrado"` en la salida, y «No se ha podido borrar el **borrado**r…» también lo contiene. Pasa en unos 15 sitios. Por eso `respuesta_perdida_al_borrar` sigue verde aunque se quite el tratamiento del 404.

**Arreglo:**
1. Buscar «está borrado: se puede repetir».
2. Una prueba con un doble de `HTTPSConnection`, sin red, que exija los hosts `api.github.com` y `uploads.github.com`, `CERT_REQUIRED` y `check_hostname`, y que rechace `uploads.github.com.x`, `http://` y otro `id`. Lo he hecho en mi copia y el código actual lo cumple.
3. Un caso por cada fila de la tabla, y los de H-1 a H-3.
4. Controles nuevos, como mínimo, para el host de subida, el TLS, `:346`, `:403` y la relectura del disco.

### H-5 · La carrera entre releer y borrar
- **Valoración:** no se puede cerrar, porque GitHub no borra con condición, pero sí se puede estrechar con poco. Hoy la ventana incluye abrir una conexión nueva (DNS, TCP y TLS) entre la lectura y el `DELETE`.
- **Impacto:** lo he reproducido. Se borra la *release* publicada, el nombre queda quemado y dice «se puede repetir el trabajo», que ya no es cierto. El daño añadido es pequeño: si se publicó a mano y es inmutable, ese nombre ya estaba gastado.
- **Arreglo:** pasar la relectura al `al_enviar` del `DELETE`, que ya existe y corre con la conexión abierta. Probado. El resto queda como riesgo con nombre, y eso basta.
- **La marca:** en esa misma relectura, exigir que `body` lleve `self.marca`. Hoy, con el `id` conocido, solo se mira `draft`. Con una respuesta de creación que trae el `id` de otro borrador, borró el ajeno (`v9.9.9`). Solo pasa si GitHub responde mal, pero «solo el suyo» quedaría comprobado y no supuesto.
- **Consecuencia:** si alguien cambia las notas, el borrador ya no se borra solo y el mensaje pide hacerlo a mano. Es lo prudente.

### H-6 · Cancelar deja 10 segundos
- **Hecho:** Actions manda SIGINT, espera 7,5 s, manda SIGTERM, espera 2,5 s y mata el proceso.
- **Evidencia:** con la espera real de 5 s y un solo 503 al limpiar, la prueba tardó 8,1 s. Con dos fallos ya no cabe.
- **Impacto:** queda un borrador «INCOMPLETO…». La ejecución siguiente lo nombra y se para. Falla cerrado.
- **Arreglo:** tras una cancelación, limpiar con esperas de 1 s como mucho y un tiempo máximo de conexión corto. O dejarlo escrito en P.8 y en `PUBLICAR.md`.

### H-7 · Informativos
- **408 al crear** (`:295`): se toma por un rechazo seguro y no busca el borrador. Reproducido: queda ahí sin aviso, y la ejecución siguiente lo encuentra. Basta excluir el 408.
- **Goteo:** los 120 s son por cada lectura del *socket*, no en total. Un servidor que manda un byte cada medio segundo lo tenía esperando a los 15 s, cuando corté la prueba. P.8 necesita `timeout-minutes` en `publicar` y en `puerta`.
- **Variables heredadas:** con `-I` se ignora `SSLKEYLOGFILE`; sin `-I`, no. `SSL_CERT_FILE` se respeta aun con `-I`. Quien las controla ya está dentro del trabajo. En P.8, `exec python3 -I`, nunca `./publicar.py`.
- **PATCH y *workflows*:** la OpenAPI pone en el PATCH la misma condición que al crear (404 o 403 si el commit cambia `.github/workflows` respecto a la rama principal). El informe solo la cita al crear. Si `main` avanza entre medias, la *release* se queda en borrador, sin la pista que sí da `:297`. Conviene añadirla.

## Respuestas a lo pedido
- **Publicar algo incompleto o con un archivo cambiado:** no antes del paso 7. Entre el 7 y el 8 queda una ventana de una petición; lo detecta y lo dice, con salida 1.
- **Otra etiqueta u otro commit:** H-2 y H-3.
- **Decir que ha publicado sin hacerlo:** no. Siempre relee.
- **El testigo:** bien.
  - No entra por argumentos, no sigue redirecciones y no usa el proxy del entorno.
  - Solo va a los dos hosts exactos, con TLS verificado.
  - El programa no descarga archivos, así que no hay otro host de descarga.
- **Entradas hostiles:** un listado de 33 MiB, un JSON con 200 000 niveles y unos `assets` mal formados fallan cerrado. Una respuesta truncada también, por lectura del código.
- **El servidor de mentira frente al real:** coincide en lo que comprueban los casos. Se aparta en el host único de subida y en la condición de los *workflows*, que no imita. Con el GitHub real, por lectura: `upload_url`, `digest`, `state` e `immutable` tienen la forma esperada, y la `v2.1.3` sale inmutable y sin archivos.

**Lo que el autor no pudo contrastar:**

| Punto | ¿Falla cerrado? |
|---|---|
| 1. Texto del 422 | Sí, no depende de él |
| 2. Etiqueta quemada | Sí, al crear o al publicar |
| 3. Retrasos | Al publicar, sí. Al limpiar, un 404 pasajero da el mensaje falso de H-1 |
| 4. `GET` de un borrador por `id` | No publica, pero **miente al limpiar** (H-1) |
| 5. Permiso de *workflows* | Sí, también en el PATCH; allí queda un borrador |

## Lo que está bien
- El orden: una sola petición publica, no se repite y después no se borra nada.
- La marca al azar para reconocer su borrador si se pierde la respuesta.
- Exigir que la lista enseñe el borrador propio antes de fiarse de ella.
- Las señales se ignoran justo antes de publicar.
- Los `.sha256` se comparan byte a byte y no se siguen enlaces simbólicos.

## No comprobado
- Nada que escriba en el GitHub real (DP-9): crear, subir, publicar, borrar, los retrasos y si cambia los saltos de línea de las notas.
- Que GitHub rechace de verdad dos *releases* publicadas con la misma etiqueta.
- Los ajustes del entorno `firma` y los permisos por defecto de Actions.
- No he repetido el ensayo con Python 3.11 ni 3.12; lo dice el autor.
- El programa no ata los archivos al commit: eso es de P.6 y P.8.

**Para P.8:** el plan no menciona `concurrency`; solo lo pide el informe del autor. Hay que añadirlo, con `cancel-in-progress: false`, además de `timeout-minutes` y `exec python3 -I`.

## Revisión experto-seguridad-cripto
- SHA-256 del contenido subido contra el `digest` de GitHub (`publicar.py:337-340`): correcto. Es integridad de datos públicos, así que no hace falta tiempo constante.
- La marca sale de `secrets.token_hex(16)`, 128 bits (`:282`): correcto.
- TLS por defecto, con certificado y nombre comprobados (`:89`): correcto, pero sin prueba (H-4).
- El testigo: se valida en `:503`, se tapa en `:71` y solo va a los hosts de `:309` y `:484`. En los errores inesperados solo sale el tipo (`:529-533`).
- Pendientes de esta lista: H-1, H-2 y H-4 (Important).

## Revisión Ingeniero Móvil Senior
- El tipo del APK es el correcto (`publicar.py:44`), aunque ningún caso lo comprueba: la alteración a `text/plain` sobrevive.
- El caso `normal` descarga los seis archivos y los compara byte a byte (`ensayo-publicar.py:177-179`).
- El programa no mira la firma, el `versionCode` ni el `versionName`. En P.8, `publicar` tiene que depender de `comprobar-firma` y de `puerta`, como dice el plan.
- No toca Kotlin, el manifiesto ni ningún formato.

## Revisión Doctor Rust PhD
No aplica: no toca `nucleo/`, el puente ni sus dependencias.

## Textos para el Abogado Digital (revisión final)
- Los títulos «INCOMPLETO, no publicar: Clavero X.Y.Z» y «Clavero X.Y.Z».
- La marca invisible `<!-- publicar.py … -->`, que se queda en las notas publicadas y no lleva datos de nadie.
- H-3 le interesa: el bloque de O-1 (licencia y código fuente) puede desaparecer del borrador sin que el programa lo note. El arreglo lo cubre.
- `publicar.py` no contiene ninguna de las expresiones que prohíbe O-2.
