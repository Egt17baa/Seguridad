# El Abogado Digital: el bloque previo a la parte 3, sin hablar del soporte de la 2.x

**Veredicto: el bloque se puede unir, sin nada obligatorio por el soporte.** Ninguna ley obliga a decirlo y, tal como están los textos, callarlo no hace falso ninguno. O-2 y las partes de O-1 que el dueño ha quitado pasan a recomendación, y las ha rechazado. Solo queda una mejora de redacción (R-1).

Leído en `/home/user/clavero-bloque`, `114fe1d9..26ebb5a2`, y en `origin/gh-pages`. No he ejecutado nada.

## 1. ¿Queda algo falso u obligatorio?

**Texto falso: ninguno que haya encontrado en el README, `SECURITY.md`, la política, la ficha ni `docs/PUBLICAR*.md`.**
- Ninguno dice que la 2.x siga teniendo arreglos.
- El README dice que la 3.0 necesita Android 13 y que en uno anterior no se instala (`:15` y `:31`).
- También dice que no habrá más versiones firmadas con la clave antigua. Con eso, quien lo lea sabe que la 2.x termina.
- `SECURITY.md` pide informes sobre «la aplicación», sin prometer arreglos ni plazos.

**Obligación legal: ninguna.** Corrijo la etiqueta de mi dictamen: puse O-1 y O-2 enteras como obligatorias, y era demasiado.

| Parte | Ahora |
|---|---|
| El requisito de Android 13 y «no se instala encima; no desinstales sin una copia» | **Sigue obligatorio** por la regla de veracidad y porque evita perder datos. **Ya está puesto.** |
| Las tres opciones, la nota de `v2.1.2` sobre los arreglos y «Versiones con arreglos» | **Recomendación, rechazada.** No vuelve a salir. |

- **Las normas de arreglos y actualizaciones** (Reglamento (UE) 2024/2847 y Ley de consumidores) no alcanzan a una app gratuita, libre y sin actividad económica. Es lo que ya dije en `abogado-android-13.md`, §1, con lo que allí constaba de memoria.
- **El artículo 1902 del Código Civil** (de memoria) es una regla general de responsabilidad por culpa, no un deber de avisar del fin del soporte. Aquí el riesgo es muy bajo.

**Dos límites para que siga siendo así:**
- que ningún texto diga que la 2.x tiene arreglos ni la recomiende a quien empieza;
- que se quede la línea de `docs/PUBLICAR.md:271` para las notas de `v2.1.2`: «Para pasar a la 3.0 hace falta una copia de cada bóveda…». No habla de soporte y evita que alguien pierda su bóveda.

No hace falta ninguna frase nueva.

**Privacidad:** los documentos del repositorio son públicos. En ellos basta «decisión del dueño», sin cuántas personas usan la 2.x ni qué relación tienen con él.

## 2. Los textos sin literal mío

| Texto | Decisión |
|---|---|
| `STYLE_MORE` | **Vale.** Las barras se difuminan salvo cuando son opacas, y el mismo texto lo explica después. |
| «Usa los colores que Android calcula del fondo de pantalla.» | **Vale.** |
| `CLIPBOARD_CLEAR_SHORT` | **Vale.** El límite del teclado está en `CLIPBOARD_CLEAR_HINT`, con mi texto. |
| README, Aspecto (2.0 y 2.1.1) y permiso propio | **Vale.** |
| README, «Limpiar foto» | **Vale, con R-1.** |
| README, identificador y «antes «Seguridad»» | **Vale.** |
| README `:214` y `docs/PUBLICAR.md`, **emulador-subida** | **Vale** como descripción. Que pase en la CI está por ver. |
| Ficha, `:3`, `:101`, `:110` y `:111` | **Vale.** |
| La política, línea del identificador | **Vale, sin cambiar la fecha en la rama.** La fecha se pone el día de la fusión, como manda la regla del proyecto: ese día la política habrá cambiado. |
| La política, «desde Android 9» y «desde Android 12» | **Se quedan.** Son ciertas para las dos versiones. |
| La tarjeta que no se lee | **Vale.** Es mi texto. |

**R-1 (recomendado). README, «Limpiar foto».** «Admite JPEG, PNG y WebP; HEIC, HEIF y AVIF. Estas tres…» ha quedado cojo al quitar las versiones. Mejor:

> Admite JPEG, PNG, WebP, HEIC, HEIF y AVIF. Las tres últimas se guardan como JPEG y, si pasan de unos 24 megapíxeles, se reducen a ese tamaño.

## 3. La web y el manual, para 7.W

**Cae** de O-1 de `abogado-android-13.md`:
- **Web:** el párrafo de debajo del botón, «¿Tienes un Android anterior al 13?…», entero. Con él se va el enlace a la 2.1.2.
- **Manual:** nada. Ninguno de sus siete cambios habla del soporte.

**Se queda y es obligatorio el día de publicar,** porque el texto actual sería falso para la 3.0:
- **Web:** «Android 13 o posterior» en `docs/index.html:46` y `:150`, y la última frase de `:192`.
- **Manual** (`fuentes/manual/manual.html`): `:48`, `:1075`, `:1133`, `:1197`, `:1214`, `:1228` y `:1254`, con mis literales.

**Se queda también** el aviso de encima del botón, «¿Ya usas Clavero 2.1.2 o anterior?…». No habla de soporte: evita perder la bóveda al cambiar de app.

El enlace «Todas las versiones» de la web (`:155`) puede seguir. La *release* de la 2.1.2 no se borra: el paso 1 del README la necesita.

## Textos para el Abogado Digital (revisión final)

Vuelven las notas de `v3.0.0`, ahora sin las tres opciones, y la web y el manual. El soporte de la 2.x queda cerrado y no se reabre, salvo que algún texto diga lo contrario de lo decidido.

## Para `progress.md`

> **El Abogado, el bloque previo a la parte 3 (24-12-2026, sobre `26ebb5a2`): se puede unir.** Por decisión del dueño, no se dice nada del soporte de la 2.x. Ninguna ley lo exige y no deja ningún texto falso: O-2 de `abogado-android-13.md` y, de O-1, las tres opciones y la nota de arreglos de `v2.1.2` pasan a recomendación rechazada. Siguen obligatorios, y ya están, el requisito de Android 13 y el aviso de no desinstalar sin una copia. Se queda la línea de `docs/PUBLICAR.md:271` sobre la copia. Los textos sin literal, visto bueno; **R-1**, recomendado: la frase de formatos de «Limpiar foto» en el README. La fecha de la política, el día de la fusión. **7.W:** cae solo el párrafo de debajo del botón de la web; los cambios de Android 13 en la web y los siete del manual siguen obligatorios el día de publicar, y se queda el aviso de encima del botón. En los documentos públicos no se escribe cuántas personas usan la 2.x ni quiénes son.
