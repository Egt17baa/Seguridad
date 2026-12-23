# Repaso de `c9ff1f8e` (N-1 a N-5)

**Veredicto: aprobado, sin cambios.** N-1 a N-5 están cerrados. El rechazo de claves repetidas en todas las respuestas se puede quedar como está. Quedan dos notas Info que no piden nada. El flujo de `prueba-secretos.yml` se puede subir tal cual.

## ¿Puede parar una publicación buena?

**Con una respuesta real, no lo espero.** Leí del GitHub real, solo con GET, 8 respuestas:
- la lista entera de releases (17, 94 KB) y una página vacía;
- `latest`, `v2.1.2` y `v2.1.3`;
- dos etiquetas y un 404.

Ninguna repite una clave. No pude ver las respuestas de crear, subir y publicar (son escrituras) ni la de `environments` (el proxy la rechaza).

**A mitad, si llegara a pasar, falla hacia el lado seguro.** Usé el servidor de mentira y puse una clave repetida e inofensiva en la respuesta, con el trabajo ya hecho en el servidor:

| Dónde | Resultado |
|---|---|
| Al leer la etiqueta, siempre | Se para sin crear nada |
| Una sola lectura (releer, listar o etiqueta) | Reintenta y publica bien |
| Al crear, o al subir el archivo 1 o el 6 | No publica, borra el borrador y dice que se puede repetir |
| Al listar, siempre | Igual: no publica y borra el borrador |
| Al releer siempre, o al crear o subir y en todas las lecturas siguientes | No publica. Queda «INCOMPLETO, no publicar: …», y dice que se borre a mano |
| En la petición que publica | Relee, comprueba y sale en verde |
| En la que publica y en todas las relecturas | Queda publicada y sale en rojo: «no se sabe si se ha hecho. Míralo en Releases antes de repetir nada». No borra nada |

En los 13 casos no publicó nada incompleto ni borró nada publicado. Son los mismos caminos que ya seguía un JSON cortado: el cambio no crea ningún estado nuevo.

**Recomendación:** no limitarlo a `--mirar-entorno`. Sería más código para un caso que no se espera.

## N-1 a N-5

- **N-1, cerrado.** Pasé 37 respuestas a `--mirar-entorno publicacion`. Solo salen con 0 las tres buenas: `User`, `Team` y las dos clases de ramas a la vez. Todas las que antes se colaban dan ahora 1 y un motivo claro. `ensayo-publicar.py el_entorno_protegido normal`: bien los dos.
- **N-2 a N-5, cerrados** (leídos). El ancla `#p11` del README corresponde a «## P.11» del informe.

## `prueba-secretos.yml`

- Es idéntico al bloque del informe (`diff` vacío) y el YAML se lee bien.
- Tiene un solo disparador, `permissions: {}`, un paso y ninguna acción de terceros.
- Los cuatro nombres son los que usa `build-apk.yml`.
- Ejecuté su `run`: solo `false` da `VACIO`. `true`, vacío y cualquier otra cosa dan `PRESENTE`, así que un fallo no se confunde con «no hay secretos».
- En un clon, `git switch --orphan` deja la carpeta vacía, y al añadir el archivo la rama lleva solo ese.

## Notas Info

- **I-1, `scripts/publicar/publicar.py:302`.** El nombre del entorno se compara distinguiendo mayúsculas. Si el dueño lo creara como «Publicacion» y GitHub respondiera con ese nombre, la puerta diría «ha respondido con otro entorno», que despista un poco. Se para antes de firmar, y el README ya pide «ese nombre exacto».
- **I-2, al subir la rama huérfana.** `git switch --orphan` conserva los archivos sin seguimiento. Hay que añadir solo `.github/workflows/prueba-secretos.yml`, nunca `git add -A`.

## Sin comprobar

- Las suites enteras, los 63 controles y `PublicarTest`, como se pidió. La #193 de CI es de `d86a020d`, no de este commit, y seguía en marcha. De las cuatro últimas ejecuciones, ninguna es de `c9ff1f8e`.
- Las respuestas reales de crear, subir, publicar y `environments`.
- `prueba-secretos.yml` en GitHub: ni subido ni lanzado.

Borré mi copia de trabajo y no escribí en el árbol.

## Revisión experto-seguridad-cripto
Lo ambiguo se rechaza (`publicar.py:157`, `:278-286`, `:302-308`), y ningún camino publica de más.

## Revisión Ingeniero Móvil Senior
No toca la app, el manifiesto ni la firma.

## Revisión Doctor Rust PhD
No aplica: no hay Rust ni puente.

## Textos para el Abogado Digital (revisión final)
La coma de N-4 en `docs/PUBLICAR-PLAY.md:44` («publicado como borrador en el IETF, para proteger…»). No cambia el sentido.

## Para `progress.md`

- Repaso de `c9ff1f8e` (N-1 a N-5 de P.11): **aprobado, sin cambios**; todos cerrados.
- N-1: 37 respuestas a `--mirar-entorno`; solo pasan las 3 buenas.
- Las claves JSON repetidas se siguen rechazando en todas las respuestas. En 8 lecturas reales de GitHub no hay ninguna. En 13 simulaciones nunca publicó algo incompleto ni borró algo publicado. Lo peor: un borrador «INCOMPLETO» que se avisa, o un rojo después de publicar que manda mirar *Releases*.
- `prueba-secretos.yml`: igual que el del informe y listo para subir en la rama huérfana, añadiendo solo ese archivo.
- Falta: la CI de `c9ff1f8e`; ver las respuestas reales de crear, subir, publicar y `environments` en la primera ejecución.
