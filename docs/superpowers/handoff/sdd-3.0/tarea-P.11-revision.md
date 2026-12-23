# Repaso de la ronda de P.9 y P.10, y revisión de la P.11

Rango: `24bd75a0..d86a020d` (cinco commits). He trabajado en una copia propia, ya borrada.

## Veredicto

| Parte | Veredicto |
|---|---|
| H-1 (los entornos) | **Cerrado**, con un Bajo: acepta una lista de revisores sin ningún revisor dentro (N-1). |
| H-3 a H-6, I-1 a I-6 | **Cerrados.** De I-4 a I-6 solo he leído los textos. H-2 sigue siendo del coordinador. |
| P.11, lo que no depende del dueño | **Aprobada.** La cadena usa los archivos reales y rechaza la clave de usar y tirar cuando se pide la buena. |
| Textos del Abogado | **O-1, literal.** O-2, O-3 y R-1 a R-3, aplicados. En R-4 falta una coma (N-4). |
| Flujo `VACIO` | **Sirve y no enseña ningún secreto.** Su comentario no es exacto, y el README conserva otra receta peor (N-2, N-3). |
| `LimitedMarkupTest` | **P no lo toca.** Es la carga de la máquina. |

No hay Críticos, Altos ni Medios. Hay 3 Bajos y 3 Info. Ninguno impide seguir. N-2 conviene arreglarlo antes de que el dueño haga el paso 7.

La CI #191 (`24bd75a0`) acabó en verde. Queda cumplida la condición de R24-1 para P.8. La #193 (`d86a020d`) sigue en curso, sin fallos en la última consulta. El trabajo `ensayo-publicar`, con sus pasos nuevos, aún no había empezado.

## H-1 y el permiso

**¿Pide `actions: read` de verdad? Sí.** La página de GitHub «Permissions required for GitHub Apps» pone `GET /repos/{owner}/{repo}/environments/{environment_name}`:
- en el apartado **Actions**, con acceso `read`;
- marcada como válida para los testigos de instalación, que es lo que es `GITHUB_TOKEN`;
- sin permisos adicionales.

La página de esa llamada dice además que en un repositorio público se puede leer sin autenticación. Un 403 no es lo esperable. Si llegara, `puerta` se para antes de pedir la firma, y se ve en la ejecución a mano desde `main`, no el día de la etiqueta.

**El permiso está solo en `puerta`, `firma` y `publicar`.** Ponerlo global, cambiarlo a `write` o quitarlo de `publicar` pone rojo `WorkflowHardeningTest`.

**33 respuestas contra un servidor local:**

| Respuesta | Resultado |
|---|---|
| 401, 403, 404, 429, 301, 204 | Se para |
| JSON cortado, vacío, HTML, lista, `null`, dos documentos, UTF-8 malo | Se para |
| Sin reglas, `null` o de otro tipo; revisores `[]` o `null` | Se para |
| Ramas `null`, `{}`, solo protegidas, `"true"` o `1` | Se para |
| **Revisores `[null]`, `[{}]`, `"x"`, `true`, `{"a":1}` o un revisor nulo** | **Pasa (N-1)** |
| Otro `name` en la respuesta, o una clave repetida | **Pasa (N-1)** |

Quitar uno de los dos entornos del bucle, o añadir `|| true`, pone rojo `PuertaTest`.

## Hallazgos

### N-1 (Bajo). `mira_entorno` no mira qué hay en la lista de revisores
- **Dónde:** `scripts/publicar/publicar.py:291`. Basta con que `reviewers` no esté vacío.
- **Escenario:** GitHub no documenta ninguna respuesta así, y por eso es Bajo. Pero el control existe para no fiarse de lo que no se entiende.
- **Arreglo:** exigir:
  - que `reviewers` sea una lista;
  - que cada elemento sea un objeto con `type` `User` o `Team` y un `reviewer` que sea un objeto;
  - que `entorno["name"]` sea el pedido.

  Añadir esos casos a `el_entorno_protegido`.

### N-2 (Bajo). El README conserva una receta de `VACIO` peor que la del informe
- **Dónde:** `README.md:352`: `test -n "${{ secrets.SEGURIDAD_KEY_ALIAS }}" && echo PRESENTE || echo VACIO`.
- **Qué falla:**
  - mira solo **uno** de los cuatro secretos: con el almacén y sus contraseñas aún puestos diría `VACIO`;
  - mete el valor dentro del guion que se ejecuta; el registro lo taparía, pero no hace falta.
- **Arreglo:** poner ahí el flujo del informe, o enlazarlo, y que la rama sea huérfana.

### N-3 (Bajo). El comentario del flujo `VACIO` dice algo que no es cierto
- **Dónde:** `tarea-P.11-informe.md`: «GitHub only hands the runner true or false, never a value».
- **Por qué:** el `env` de un paso lo calcula el propio *runner*, así que el valor, si existe, sí le llega. Esto lo digo por cómo funciona el *runner*; no lo he probado.
- **Lo que sí se cumple:** el guion solo recibe `true` o `false`, y el registro solo enseña eso. No ejecuta ninguna acción ni descarga código, y `permissions: {}` no da nada.
- **Además:** mira los cuatro nombres que usa el flujo real, y si algo falla dice `PRESENTE`, que es el lado seguro.
- **Arreglo:** «The step only gets true or false, and nothing prints a value.» Y no repetirlo con el registro de depuración activado: la traza evalúa la expresión, aunque GitHub tape los valores.

### Info
- **N-4.** `docs/PUBLICAR-PLAY.md:44` dice «publicado como borrador en el IETF para proteger datos del propio usuario»: parece que el IETF lo publicara para eso. Falta una coma tras «IETF». Viene del texto del Abogado (R-4).
- **N-5.** `README.md:342` pide crear `publicacion` «antes de la primera etiqueta de la 3.0». Ahora hace falta antes del paso 4, porque la ejecución desde `main` también se para. Mejor «antes del paso 4».
- **N-6.** El informe ya dice que `puerta.sh` no mira los patrones de cada entorno. Se podrían leer con el mismo permiso (`…/deployment-branch-policies`). No lo pido: hay revisor, y el dueño lo comprueba.

## La ronda anterior

| Punto | Estado | Evidencia |
|---|---|---|
| H-1 | Cerrado, con N-1 | Arriba |
| H-3 y H-5 | Cerrados | README, pasos 1, 2 y 5 |
| H-4 | Cerrado | Quitar «en cada bóveda» del paso 5 pone rojo el test |
| H-6 | Cerrado | Plan y `PUBLICAR.md` §9 |
| I-1 | Cerrado | «De la 1.1.1 a la 2.1.2». La 1.2.1, que me faltaba, la descargó el autor |
| I-2 y I-3 | Cerrados | `V2 Signer: …`, y la huella tras `--huella`, fijada por `PublicarTest` |
| I-4, I-5 y I-6 | Cerrados | Límites escritos, fila nueva en §4 y origen explicado |

## P.11

**Archivos reales.**
- La cadena entera pasa aquí en 12 segundos, con el APK sin firmar ya compilado en el árbol (5,6 MB) y el archivo de fuentes de `d86a020d`.
- En la CI, el APK es el artefacto de `build`, con su suma comprobada antes.
- La firma, la publicación y la descarga las hacen los guiones de verdad.
- Sustitutos, dichos en el código: el servidor, `gh`, que siempre dice que sí, y el commit, que es inventado.

**La clave de usar y tirar.**
- Se crea en una carpeta temporal que se borra al acabar, con contraseña aleatoria por el entorno, validez de 2 días y el nombre «Ensayo, no publicar».
- El APK firmado con ella no se sube como artefacto, y el trabajo no tiene acceso a los secretos.
- Con la huella buena se rechaza, y el ensayo exige que sea **solo** por la firma.

**Alteraciones que lo ponen rojo:** firmar también con v1, un `NOTICE` distinto, un `comprobar-firma.py` que no mira la clave y desactivar el paso en el flujo.

**Límite:** la preparación de los seis archivos la hace aquí el ensayo en Python, no los pasos del trabajo `publicar`. Esos pasos corren por primera vez con `v3.0.0`, como ya dice R24-5.

## Textos
- **O-1:** idéntico al del Abogado y en su sitio (`README.md:44`). La condición está cubierta por `ejecuciones-firma-antigua.md`: 191 ejecuciones de `build-apk.yml`, todas de la misma cuenta. Ese documento dice lo que no demuestra, y no se han mirado las *deploy keys* ni otras aplicaciones. «No hay indicios» se sostiene con lo mirado; «nadie la copió» no se podría decir, y no se dice.
- **Instalar encima:** en el README, PUBLICAR, SECURITY y la ficha no queda nada que lo dé por hecho para la 3.0. Lo que queda es de versiones anteriores, o de quien ya tenga la 3.0. La línea 5 del README (mismo identificador) espera a O-4, como está decidido.
- **Dentro de la app** siguen los textos de `seguridad-antes-de-3-0-`: es lo de R28-3.

## `LimitedMarkupTest.hugeInputIsBoundedAndFast`
- Ningún commit de P toca `LimitedMarkup.kt` ni su test. Frente a la `v2.1.2`, los dos cambian solo en las dos líneas de la cabecera de licencia.
- Repetido aquí tres veces con el mismo código: dos bien y una con **409 ms**, con la máquina cargada. Es el reloj, no el código.
- Si vuelve a molestar, el arreglo es del test: comparar el tiempo de un texto con el del doble de largo, o quedarse con el mejor de varios intentos. No es de la parte P.

## Lo ejecutado
- 55 tests de `WorkflowHardeningTest`, `PuertaTest`, `PublicarTest` y `NotasDeVersionTest`, sin Gradle: bien.
- 10 alteraciones que tenían que fallar: las 10 fallan.
- La cadena real y las 33 respuestas de la API.

## Lo no comprobado
- La lectura de los entornos con el `GITHUB_TOKEN` real y los ajustes reales: el proxy lo impide.
- El trabajo `ensayo-publicar` nuevo en la CI.
- Que los secretos estén borrados: lo dirá `VACIO`.
- El caso D.
- La suite entera, como se pidió. Tampoco he repetido los 82 casos de `ensayo-publicar.py`.

## Revisión experto-seguridad-cripto
- El control de los entornos falla cerrado ante todos los errores de red y de formato probados. Queda N-1 (`publicar.py:291`).
- `actions: read` no da escritura, y el paso que recibe los secretos no cambia.
- La clave de ensayo no puede pasar por la buena: se compara la huella entera, y se prueba el rechazo.

## Revisión Ingeniero Móvil Senior
- El APK del ensayo es el de *release*, con la misma firma (solo v2) y la misma comprobación de alineación a 16 KB.
- La mudanza ya no confunde copias ni apps. Sigue sin probarse en un dispositivo (caso D).

## Revisión Doctor Rust PhD
Los cinco commits no tocan `nucleo/` ni el puente. Sin hallazgos.

## Textos para el Abogado Digital (revisión final)
- La coma de N-4, en su propio texto de R-4.
- Los cambios de H-3, H-5 e I-1 que lista el autor, y la prueba «abrir la bóveda» del README.
- Pendientes: O-1 en las notas de `v3.0.0`, O-4, las notas de `v2.1.2`, y la web y el manual.

## Para `progress.md`
- P.8: la CI #191 (`24bd75a0`), en verde. Cumplida la condición de R24-1.
- Ronda de P.9 y P.10: H-1 y H-3 a H-6, e I-1 a I-6, cerrados. H-2 (`CLAUDE.md`), del coordinador al unir.
- La lectura de los entornos pide `Actions: read` según la documentación de GitHub, y vale para `GITHUB_TOKEN`. Se ve de verdad en la primera ejecución a mano desde `main`.
- P.11 (lo que no depende del dueño): aprobada. Quedan **N-1** (mirar cada revisor), **N-2** (la receta de `VACIO` del README, antes del paso 7) y **N-3** (el comentario del flujo), Bajos; N-4 a N-6, Info.
- `LimitedMarkupTest.hugeInputIsBoundedAndFast`: depende de la carga; P no lo toca.
- Falta la CI #193 (`d86a020d`) en verde, con `ensayo-publicar` y sus pasos nuevos.
