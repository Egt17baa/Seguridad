# El director: P.8, la publicación

23-12-2026. Solo lectura. He leído el flujo en `44820768` (los trabajos `puerta`, `firma`, `comprobar-firma`, `publicar` y `comprobar-publicada`), `puerta.sh` y `comprobar-publicada.sh` enteros, el esqueleto de `publicar.py` y la revisión. No he ejecutado nada.

## R24-1. P.8, aprobada con la ronda encargada

**Lo que he visto yo:**
- **B-3, cerrado.** `comprobar-firma` da la suma del APK firmado, y `publicar` y `comprobar-publicada` la exigen.
- **I-3, cerrado.** `puerta` corre antes de pedir la aprobación, y `firma` la espera.
- **R20-3, hecho.** `comprobar-firma` repite `check-manifest.sh` sobre el APK firmado, sin Gradle.
- La escritura solo está en `publicar`, que no ve la clave ni compila.

**Lo que falta para cerrarla:**
1. La ronda (P8-1 a P8-7, RO-2) con su repaso. RO-1 va como dice R24-4.
2. Los dos cambios de R24-2 y R24-3.
3. Una ejecución a mano en la rama: en verde lo que no pide clave, y saltados `puerta`, `firma`, `publicar` y `comprobar-publicada`.

## R24-2. Aprobar `firma` no publica: una segunda aprobación

**`publicar` lleva su propio entorno, `publicacion`:** sin secretos, con el dueño como revisor y solo para etiquetas `v*`.

**Porqué:**
- **Publicar no tiene vuelta atrás.** La *release* es inmutable y su etiqueta queda gastada. Ya pasó con la `v2.1.3`.
- **El mismo botón hace dos cosas distintas.** Desde `main`, aprobar `firma` solo firma. Con una etiqueta, además publicaría.
- **En el móvil, el resumen puede no estar a la vista.** No lo he comprobado. El nombre del entorno sí sale en la petición, y «publicacion» lo dice solo.
- **Además** deja parar después de firmar si algo no cuadra.

**El resumen y el README de P8-2 se hacen igual,** con el texto ajustado: aprobar `firma` firma, y aprobar `publicacion` publica sin vuelta atrás.

**En P.11, paso 6,** el dueño confirma los dos entornos. Uno que no exista se crea solo y sin protección, y publicaría sin preguntar.

**Coste si es un error:** un toque más por versión.

## R24-3. P8-1: repetir `puerta.sh` basta, con un cambio más

- `puerta.sh` como primer paso de `firma` y de `publicar`, con la historia completa.
- **`concurrency` de `publicar` pasa a un solo grupo,** no uno por etiqueta. Dos publicaciones nunca se cruzan, y la segunda repite la puerta al empezar.
- Una línea en el README: si sale otra versión, se cancela la ejecución pendiente de la anterior.
- Test: `v3.0.0` con `v3.0.1` ya creada se rechaza en los dos sitios.
- **Coste si es un error:** queda una ventana de segundos entre la puerta y la última petición. Una versión mayor tarda media hora en llegar ahí.

## R24-4. RO-1: fijar línea a línea, pero en la parte 7

- **Ahora no.** `build`, `nucleo` y `jvm-check` son los trabajos que las partes 2 a 7 van a cambiar, en varios árboles a la vez. Fijarlos hoy sería un conflicto en cada tarea.
- **Lo que protege importa el día de la etiqueta.** Hasta entonces no se firma nada (RP-22), y cada cambio del flujo pasa por su revisión.
- **Se fijan en la parte 7,** con el flujo ya quieto, como puerta del PR final. Hasta entonces siguen los patrones de B-6.
- **Coste si es un error:** un fallo escondido en la CI durante las partes 2 a 7. Lo vería la revisión de esa tarea o la auditoría de su parte.

## R24-5. El orden y lo que se ensaya de verdad

**Orden:** la ronda de P.8, después P.10 y después P.11. P.10 describe el flujo ya con las dos aprobaciones, y P.11 ensaya lo que P.10 dice. P.9 va en paralelo.

**En GitHub, sin publicar nada y sin etiquetas de prueba:**
1. **La ejecución a mano en la rama,** como ya dice el plan.
2. **Dos lecturas contra el GitHub de verdad,** añadidas a P.11:
   - `publicar.py --solo-mirar` con `v3.0.0` tiene que decir que no hay *release*, y con `v2.1.3`, que sí. Prueba el testigo, la API y la lista real, con la *release* vacía incluida.
   - `gh release verify v2.1.3`, para saber si la orden existe y qué permisos pide. El revisor no pudo probarlo.
3. **Con la 3.0 ya en `main` y antes de la etiqueta,** la ejecución a mano desde `main`: `puerta`, la primera firma de verdad, `comprobar-firma` y el APK probado en el móvil.

**No se ensaya un borrador real.** Haría falta un trabajo con escritura fuera de la cadena, y un fallo antes de publicar ya se puede repetir.

**Límite con nombre:** `publicar`, `comprobar-publicada` y la aprobación de `publicacion` corren de verdad por primera vez con `v3.0.0`. Si fallan antes de la última petición, no queda nada publicado y se repite.

## Para el dueño

Nada que decidir. Para su conocimiento: «Al publicar una versión habrá dos preguntas: una para firmar y otra para publicar. La segunda no tiene vuelta atrás.»

## Textos para el Abogado Digital (revisión final)

El resumen de `puerta` y el paso 3 del README, con las dos aprobaciones; los avisos de `comprobar-publicada.sh` tras P8-3.

## Para `progress.md`

- Ruling (director, 23-12-2026, R24-1): **P.8, aprobada con la ronda encargada.** B-3, I-3 y R20-3, cerrados en el flujo. Se cierra con el repaso, los cambios de R24-2 y R24-3 y una ejecución a mano en la rama.
- Ruling (director, 23-12-2026, R24-2): aprobar `firma` no publica. `publicar` lleva su entorno `publicacion`, sin secretos, con el dueño como revisor y solo para `v*`. Motivo: publicar no tiene vuelta atrás, y el mismo botón firmaría desde `main` y publicaría con una etiqueta. El resumen y el README lo dicen. El dueño confirma los dos entornos en P.11. Coste: un toque más por versión.
- Ruling (director, 23-12-2026, R24-3): P8-1 se cierra repitiendo `puerta.sh` al empezar `firma` y `publicar`, con un solo grupo de `concurrency` para `publicar` y una línea en el README.
- Ruling (director, 23-12-2026, R24-4): RO-1, fijar línea a línea `build`, `nucleo` y `jvm-check`, pasa a la parte 7 como puerta del PR final.
- Ruling (director, 23-12-2026, R24-5): orden: la ronda de P.8, P.10 y P.11; P.9 en paralelo. P.11 añade dos lecturas contra GitHub (`--solo-mirar` con `v3.0.0` y `v2.1.3`, y `gh release verify v2.1.3`). No se ensaya un borrador real. Límite con nombre: `publicar` y `comprobar-publicada` corren de verdad por primera vez con `v3.0.0`.
