# Repaso de la ronda de la auditoría de P (`4f10b54a`)

**Veredicto: aprobado, con un Bajo de texto (RA-1).** Conviene arreglarlo antes de la primera etiqueta puesta desde el móvil; no impide cerrar P. AP-1, AP-2 y AP-4 a AP-8 están cerrados. AP-3 lo está en las órdenes, pero falta decir qué hacer si el envío se corta. Hay además tres Info.

## Hallazgos

**RA-1 (Bajo). Si se corta el envío de la etiqueta, el texto deja al dueño sin salida.** `docs/PUBLICAR.md:131-137` («La etiqueta, desde el móvil», paso 5).
- **Evidencia (ejecutada):** corté la conexión antes de que el servidor aplicara el envío y también después. Git enseña lo mismo en los dos casos: `fatal: the remote end hung up unexpectedly` y, debajo, `Everything up-to-date`. En el primero la etiqueta no está; en el segundo, sí.
- **Por qué importa:**
  - El apartado dice «no sigas si algo no sale como dice aquí», y el paso 5 solo explica el fallo de `workflow`.
  - Quien obedece se para con la etiqueta quizá puesta y la ejecución en marcha, sin llegar al paso 6, que lo aclara, ni al 7, que borra el testigo.
  - Volver a empezar tampoco sale: `tag 'v3.0.0' already exists` y `destination path 'clavero-etiqueta' already exists`.
- **Qué lo limita:** no hay daño silencioso. Repetir la orden del paso 5 funcionó en los cuatro fallos que probé, y sin aprobar no se firma nada.
- **Arreglo**, al final del paso 5: «Si se corta o da otro error, no te fíes de `Everything up-to-date`: mira con la primera orden del paso 6. Si enseña la etiqueta con su commit, está puesta. Si no enseña nada, repite solo la orden de este paso. Para dejarlo o empezar de nuevo antes de enviarla: `cd ..`, `rm -rf clavero-etiqueta` y borra el testigo (paso 7).»

**RA-2 (Info). Una etiqueta llamada `refs/remotes/origin/main` impide lanzar desde `main`.** No engaña a la puerta. Pero la orden con la que `actions/checkout` baja una rama, repetida en local, falla con `ambiguous object name` (salida 128). Quien pueda escribir en el repositorio podría parar así las ejecuciones de `main`. Se arregla borrando la etiqueta. El guion no puede evitarlo, porque falla antes.

**RA-3 (Info). El testigo se queda en el portapapeles del móvil**, y quizá en el historial del teclado. El paso 7 lo anula, así que basta con no saltárselo.

**RA-4 (Info, anterior a esta ronda). `emulador-subida` no aparece en el README**, ni en la lista de trabajos ni en la tabla «A mano desde otra rama». Sí está en `PUBLICAR.md:260`.

## AP-1: cerrado
- Probé 14 nombres hostiles con el `puerta.sh` de verdad y un remoto local, en los dos sentidos. Entre ellos, `origin/main`, `main`, `HEAD`, `heads/main` y `refs/remotes/origin/main` como etiquetas, y `refs/remotes/origin/main` y `v3.0.0` como ramas.
- **Un commit fuera de `main`:** rechazado siempre.
- **Una versión buena:** pasa siempre, con la etiqueta y desde `main`. La única excepción es RA-2, que falla en el checkout.
- **Control:** la puerta de `d4591231` se deja engañar por `origin/main` en los dos sentidos.
- **Otros nombres cortos:** no encontré ninguno más que decida una firma.
  - `check-tag-order.sh:50` ya usa el nombre entero.
  - `git describe` (`build-apk.yml:636`) solo elige la base de un resumen.
  - `copiar-oraculo.sh:17` usa `v2.1.2`, un nombre que cubre el *ruleset*.

## AP-2: cerrado
- Leí los `needs` de los 19 trabajos y ninguno queda colgado.
- A `prueba-abort` y `prueba-campo` solo los esperan `emulador` y `emulador-campo`, que tampoco corren en `main`.
- `build`, `jvm-check` y `nucleo` no tienen `if` ni dependencias: corren en cada PR, con el mismo nombre.
- La comprobación de la suma va antes de instalar, en el paso 3 y en el README.

## AP-3: las órdenes funcionan; falta RA-1
Ejecuté las órdenes del documento en una terminal, contra un servidor Git local que pide testigo. Solo sustituí el commit, la versión y la dirección del servidor.

| Caso | Resultado |
|---|---|
| Normal | Etiqueta en el commit pedido y carpeta borrada |
| Testigo mal pegado, o un 403 | Sin etiqueta; repetir el paso 5 la pone |
| Corte antes o después de aplicarla | Mismo mensaje en los dos (RA-1); repetir vale |
| Corte al clonar | No queda carpeta; repetir vale |

El testigo no salió en pantalla ni quedó en ningún archivo de la carpeta personal en ningún caso, tampoco en el historial ni con un ayudante `store` ya configurado.

## AP-6 y AP-7: cerrados
- **`ubuntu-26.04`:** es una etiqueta oficial de GitHub, y la imagen que ya usó `build` en la #194. La llevan los once trabajos de la cadena.
- **Su límite:** fija la distribución, no la versión semanal de la imagen (hoy, `20261214.36.1`). El `gzip` podría cambiar en una actualización, aunque es mucho menos probable, y fallaría del lado seguro.
- **35 días:** GitHub da 35 días a una ejecución, contando las esperas, y 30 como mucho a cada aprobación. El artefacto se crea ya empezada la ejecución, así que no caduca antes que ella.

## Sin comprobar
- Un Termux de verdad, `pkg install git` y GitHub real. Tampoco si basta un testigo con solo *Contents*, ni si el *ruleset* lo deja pasar.
- La CI de `4f10b54a`: no vi ninguna ejecución. La etiqueta `ubuntu-26.04` escrita en el flujo no ha corrido todavía.
- Los tests de Kotlin: los leí, no los ejecuté. Gradle estaba ocupado por otro trabajo.

Borré mi copia y no escribí en el árbol.

## Revisión experto-seguridad-cripto
CWE-706 cerrado en `puerta.sh:30` y `:61`, comprobado también contra la versión anterior. El testigo no queda escrito en ningún archivo.

## Revisión Ingeniero Móvil Senior
La suma se compara antes de instalar una app a la que se importarán las copias (`PUBLICAR.md`, apartado 3, paso 3). No cambia nada de la app.

## Revisión Doctor Rust PhD
No aplica: `nucleo` solo cambia de imagen, de `ubuntu-latest` a `ubuntu-26.04`, la que ya usaba.

## Textos para el Abogado Digital (revisión final)
Los que ya lista `tarea-P.11-informe.md`, más la frase de RA-1 si se aplica. No veo ninguno que afirme algo falso sobre el código.

## Para `progress.md`
- Repaso de `4f10b54a` (AP-1 a AP-8): **aprobado, con un Bajo de texto (RA-1)**. Sin Medios ni superiores.
- **AP-1:** 14 nombres hostiles en los dos sentidos; ninguno engaña a la puerta. La de `d4591231` sí se deja engañar (control).
- **AP-2:** ningún `needs` colgado; `build`, `jvm-check` y `nucleo` siguen corriendo en cada PR.
- **AP-3:** órdenes ejecutadas contra un servidor local; el testigo no queda en ningún archivo.
- **RA-1 (Bajo), pendiente:** `PUBLICAR.md:131-137` no dice qué hacer si se corta el envío. Git acaba en `Everything up-to-date` tanto si la etiqueta llegó como si no. Hay que mirar con `git ls-remote` y repetir solo esa orden.
- **AP-6 y AP-7:** `ubuntu-26.04` es oficial y es la imagen de la #194; los 35 días cubren la ejecución entera.
- **Info:** RA-2 (una etiqueta `refs/remotes/origin/main` rompe el checkout de `main`: borrarla), RA-3 (testigo en el portapapeles) y RA-4 (`emulador-subida` no está en el README; ya faltaba).
- **Falta:** la CI de `4f10b54a`, la primera con `ubuntu-26.04` escrito en el flujo, y la prueba en un Termux de verdad.
