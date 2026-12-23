# El Abogado Digital: visto bueno a los textos de P.10 y P.11

**Veredicto: visto bueno. Por mi parte, la parte P se puede cerrar.** Nada obligatorio pendiente en `c9ff1f8e`. Hay un puntero que corregir en el plan general antes de R28-4 y tres recomendaciones, que no frenan el cierre.

## Lo aplicado

| Texto | Decisión |
|---|---|
| **O-1**, el porqué de la clave | Bien, literal. Los hechos lo sostienen: 191 ejecuciones de `build-apk.yml` sin huecos, todas de la misma cuenta, y nunca hubo colaboradores. «No hay indicios» es lo que se puede decir; «nadie la copió», no, y no se dice |
| **O-2, O-3 y R-1 a R-3** | Bien |
| **R-4 y la coma de N-4** | Bien. La coma corrige mi texto: sin ella parecía que el IETF publicó el borrador para proteger datos del usuario |
| **Un nombre distinto por copia** (paso 2) | Bien, con R-2 |
| **Mirar cada bóveda** (paso 5) | Bien. Hace falta: el paso 6 borra lo que quede en la antigua |
| **La 1.1.0 o anterior** (paso 1) | Bien: el identificador cambió en la 1.1.1, así que la 2.1.2 se instala al lado y vacía |
| **«De la 1.1.1 a la 2.1.2»** | Bien en los tres sitios. Yo comprobé la huella de la 1.3.0 a la 2.1.2; las cuatro anteriores, según el informe del autor |
| **La prueba «abrir la bóveda»** | Bien: conserva la app antigua hasta terminar |

## O-4: lo que se lee hoy en la rama

**No hay nada que obligue a cambiar ahora.** El identificador de `README.md:5` y `:25`, la política y `PUBLICAR-PLAY.md` es el que tiene hoy el código, y el de todas las versiones publicadas desde la 1.1.1.

Lo que se adelanta es la mudanza: «La 3.0 se instala como una app aparte» describe la 3.0 que se publicará, no lo que se compila hoy en la rama, que conserva el identificador antiguo. No engaña a quien descarga, porque no hay ninguna 3.0 en *Releases*. La R-1 lo deja claro.

**Condición, que ya está en el plan:** no se publica ni se entrega ninguna 3.0 firmada antes del commit de R28-4. Con ella, estos textos serían falsos.

**Corregir en el plan general, R28-4:** dice «`README.md` (la línea 3 y la 23)», y ahora son la **5** y la **25**; la 3 es el aviso de la mudanza y no se toca. Mejor nombrarlas por su principio. Textos para ese commit:

- «**Clavero, antes «Seguridad».**», entero:
  > **Clavero, antes «Seguridad».** Hasta la 1.2.2 la app se llamaba «Seguridad»; en la 1.3.0 solo cambió el nombre visible. La 3.0 cambia el identificador y la clave de firma, así que se instala como una app aparte: lo guardado pasa con una copia de cada bóveda. Los formatos son los mismos: abre las copias y los archivos de antes. El repositorio y la dirección de la política de privacidad siguen siendo los de siempre.
- «**Identificador:**», la primera frase:
  > **Identificador:** `io.github.egt17baa.clavero` desde la 3.0 (de la 1.1.1 a la 2.1.x, `io.github.egt17baa.seguridad`; antes, `app.seguridad`).

  El resto de ese párrafo se queda, con el enlace de los pasos a «Si ya usas Clavero: cómo pasar a la 3.0».

«Abre las copias y los archivos de antes» no incluye los formatos de CriptoPanel, que se dejaron de leer en la 1.3.1; el README ya lo dice en su sitio.

## Recomendado

**R-1.** Al final de «**Mientras se hace la 3.0:**» (`README.md:11`). Se quita al publicarla:

> La 3.0 aún no está publicada: los pasos para pasar a ella son para cuando salga.

**R-2.** `README.md`, paso 2. El nombre lleva la fecha (`seguridad-boveda-AAAAMMDD.sgbak`), así que solo coincide en el mismo día:

> Guarda cada copia con un nombre distinto: la app propone el mismo para todas las que hagas en un día.

**R-3.** El registro dice que no se han mirado las *deploy keys* ni otras aplicaciones de GitHub. Conviene que el dueño mire *Settings → Deploy keys* e *Integrations → GitHub Apps* y se apunte el resultado antes de publicar la 3.0. Si aparece algo que no reconoce, O-1 vuelve a mí.

## Sin comprobar

- Que los secretos estén borrados: lo confirmará `VACIO`.
- La mudanza en un dispositivo: el caso D.
- La confirmación del dueño sobre los colaboradores: según tu mensaje y el registro.

## Para `progress.md`

> **El Abogado, visto bueno a P.10 y P.11 (23-12-2026, sobre `c9ff1f8e`): cumplida la puerta de R29-3.** O-1 a O-3, R-1 a R-4, la coma de N-4 y los literales nuevos, bien. O-4: nada de lo publicado en la rama obliga a cambiar hoy, siempre que no se publique ni se entregue una 3.0 firmada antes de R28-4. En el plan general, R28-4 tiene que citar `README.md:5` y `:25` (no 3 y 23), con los textos de este dictamen. Recomendado, sin frenar el cierre: decir que la 3.0 aún no está publicada (`README.md:11`), «para todas las que hagas en un día» (paso 2) y que el dueño mire las *deploy keys* y las aplicaciones de GitHub antes de publicar. Siguen pendientes de revisión las notas de `v3.0.0`, y la web y el manual; y de hacerse, la línea en las notas de `v2.1.2`.
