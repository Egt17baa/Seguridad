# El Abogado Digital: la clave de firma nueva

**Veredicto: se puede hacer así, con cambios en los textos.** Ninguna norma pide un aviso formal, pero **las notas y el README no bastan**: la web descarga el APK sin pasar por ellos, y el manual dice hoy lo contrario de lo que habrá que hacer. Nada de esto frena los pasos de la clave.

Desde los textos, prefiero **instalar al lado**: el aviso deja de proteger de una pérdida y pasa a ser una guía.

## 1. Dónde se avisa

**Marco legal** (de memoria):
- No hay obligación de notificar: Clavero no trata datos y perder una contraseña de firma no es una violación de datos personales (art. 4.12 RGPD).
- La exención de garantía de la GPL (§§15 y 16) no sustituye a un aviso claro de un daño previsible (criterio del art. 1902 CC). La regla de veracidad pide lo mismo.

**O-1. El aviso va donde se descarga, antes del botón o del enlace:**

| Sitio | Qué falta |
|---|---|
| Notas de `v3.0.0` y README | El texto del punto 2, arriba del todo |
| **Web** | Su botón baja el APK directamente (`docs/index.html:152`, en `gh-pages`). El aviso va encima, **en el mismo cambio** que ponga ahí la 3.0 |
| **Manual** (`manual.html:89` y `:102`) y **web** (`index.html:170`) | Dicen «no desinstales Clavero para instalarla» y que solo una actualización falsa llega con otra clave. Con la 3.0 deja de ser cierto |
| **Notas de `v2.1.2`** | Una línea arriba. En una release inmutable las notas se pueden editar (verificado en la documentación de GitHub) |

**Web, encima del botón:**

> **¿Ya usas Clavero 2.1.2 o anterior?** La 3.0 no se instala encima. No desinstales nada todavía: lee antes [cómo pasar a la 3.0](…). Si desinstalas sin una copia, pierdes lo guardado.

**Notas de `v2.1.2`, cuando salga la 3.0:**

> **Para pasar a la 3.0 hace falta una copia de cada bóveda.** No desinstales esta versión sin leer antes los pasos en las notas de la 3.0.

**Web `:170` y manual `:89`, al final:**

> Hay una excepción: la 3.0 cambia de clave. Para pasar a ella, sigue los pasos de «Pasar a la 3.0» y descárgala solo desde la página de *Releases* de Clavero.

**Manual `:102`, al principio:**

> Si vienes de la 2.1.2 o anterior y vas a instalar la 3.0, sigue los pasos de «Pasar a la 3.0». En cualquier otro caso: …

**R-1.** Avisar en persona a quien se sepa que la usa. La 2.1.x no puede avisar.

**R-2.** En la app no hace falta texto nuevo: la primera pantalla ya ofrece «Importar una copia exportada» (`VaultScreen.kt:435`).

## 2. Los textos para las notas y el README

**O-2.** Uno de los dos, según lo que decida el dueño. Los nombres de los botones son los de la 2.1.2. Si la 3.0 cambia alguno, cambia el texto.

Dos riesgos que R27-4 no recoge y que estos textos cubren:
- **«Importar copia» reemplaza la bóveda abierta.** Quien la use para la segunda copia pierde la primera: hay que decir «Importar como bóveda nueva».
- **Las copias se llaman igual** (`seguridad-boveda-` y la fecha): con varias bóvedas hay que apuntar cuál es cuál.

### Variante A: al lado

> ## Si ya usas Clavero: cómo pasar a la 3.0
>
> La 3.0 se instala como una app aparte y empieza vacía. **No borres la antigua hasta terminar.**
>
> 1. Si tu Clavero es anterior a la 2.1.2, actualízalo antes a la 2.1.2.
> 2. En la app antigua, abre una bóveda y ve a Ajustes → «Exportar bóveda». Hazlo **con cada bóveda** y apunta qué archivo es de cuál.
> 3. Instala la 3.0 y pulsa «Importar una copia exportada». Te pedirá la contraseña maestra de esa bóveda.
> 4. Si tienes más bóvedas, ve a «Bóvedas» → «Importar como bóveda nueva» con cada copia. No uses «Importar copia»: reemplaza la bóveda abierta.
> 5. Mira en la 3.0 que está todo: contraseñas, códigos 2FA y adjuntos.
> 6. Solo entonces, desinstala la antigua. Se borrará lo que quede en ella.
>
> Desde que importes, usa solo la nueva: lo que cambies en la antigua no pasa a la 3.0. Tendrás que volver a poner los ajustes, la huella y la copia automática. Guarda las copias y sus contraseñas: sin la contraseña maestra, una copia no se puede abrir.

### Variante B: en su sitio

> ## Si ya usas Clavero: lee esto antes de instalar la 3.0
>
> **La 3.0 no se instala encima de tu versión: hay que desinstalarla antes, y al desinstalar se borran todas tus bóvedas.** Sin una copia y su contraseña maestra, lo guardado no se puede recuperar.
>
> 1. Si tu Clavero es anterior a la 2.1.2, actualízalo antes a la 2.1.2.
> 2. Abre una bóveda y ve a Ajustes → «Exportar bóveda». Hazlo **con cada bóveda** y apunta qué archivo es de cuál.
> 3. En Ajustes → «Comprobar una copia», comprueba **cada archivo** con su contraseña maestra. Tiene que decir que no se ha encontrado ningún problema. **Si alguno falla, no sigas.**
> 4. Guarda las copias también fuera del móvil.
> 5. Descarga la 3.0 y, con todo lo anterior hecho, desinstala la antigua e instala la nueva.
> 6. Pulsa «Importar una copia exportada» y elige la primera copia.
> 7. Si tienes más bóvedas, ve a «Bóvedas» → «Importar como bóveda nueva» con cada copia. No uses «Importar copia»: reemplaza la bóveda abierta.
>
> Tendrás que volver a poner los ajustes, la huella y la copia automática.
>
> **¿Ya la has desinstalado sin exportar?** Si tenías la copia automática, busca en su carpeta los archivos `.sgbak`: se importan igual, con la contraseña maestra que tenía la bóveda cuando se hizo la copia. Tendrán lo guardado hasta ese día.

**Condición para las dos:** el caso D de R27-4 en verde sobre el APK final, siguiendo estos pasos. El implementador completa con su lista del código lo que «tendrás que volver a poner».

## 3. El porqué del cambio

**La frase propuesta es cierta, pero no basta.** No dice la causa, y «ninguna filtración conocida» sugiere más de lo que aclara. Tampoco dice qué hacer con un APK firmado con la clave antigua.

**O-3. Texto para las notas y el README, después de los pasos:**

> **Por qué cambia la clave de firma.** Se perdió la contraseña de la copia de seguridad de la clave anterior. No hay indicios de que alguien la haya copiado o usado. No habrá más versiones firmadas con ella: si te llega un Clavero más nuevo que la 2.1.2 con la firma antigua, no lo instales. Descarga Clavero solo desde la página de *Releases* de este repositorio.

**Condiciones:**
- **«No hay indicios» se comprueba antes de publicar.** Una vez y apuntado: las ejecuciones que firmaron y quién ha tenido permiso de escritura. Yo solo comprobé, en su día, que los diez APK publicados de la 1.3.0 a la 2.1.2 llevan la misma huella. Si aparece algo, el texto vuelve a mí.
- **«No habrá más versiones» solo es cierto** cuando se hayan borrado los secretos. Hasta entonces no se publica.
- **No se escribe** que la clave «nunca estuvo expuesta» ni que estuvo «siempre protegida». Que los secretos estaban a nivel de repositorio ya consta en documentos públicos: no hace falta en las notas, pero no se niega si alguien pregunta.
- **Un arreglo urgente de la 2.1.x antes de la 3.0** iría ya con la clave nueva. Entonces todos estos textos son para esa versión, y «más nuevo que la 2.1.2» sigue valiendo.

**O-4. «Claves de firma» de `SECURITY.md`** sustituye a mi O-3 de `abogado-partes-P-0bis-inicio.md`:

> ## Claves de firma
>
> Desde la 3.0, los APK de Clavero publicados en *Releases* están firmados con un certificado cuya huella SHA-256 es:
>
> `[HUELLA NUEVA]`
>
> Las versiones de la 1.3.0 a la 2.1.2 llevan la anterior, que ya no se usa:
>
> `74:63:98:EA:37:06:5C:F0:F3:B2:AC:A2:23:FB:8C:DB:79:16:7C:B4:C5:3B:8D:21:EF:E3:C0:71:17:93:DF:9E`
>
> Para comprobarla: `apksigner verify --print-certs Clavero-vX.Y.Z.apk`. Si no sale la que le toca a esa versión, no lo instales. Los APK de prueba de *Actions* llevan una clave de prueba pública: no son versiones de Clavero para usar.
>
> Si se supiera que la clave está comprometida, se avisaría en el README y en los avisos de seguridad de este repositorio en GitHub, con lo que hay que hacer. No se promete un plazo.

El bloque fijo de las notas (mi O-1 de ese dictamen) lleva la huella nueva. La web y el manual, que hoy enseñan la antigua, también.

## 4. Política, `NOTICE` y ficha

| | Por la clave | Por el nombre de paquete (solo variante A) |
|---|---|---|
| **Política** | No cambia | **Sí:** `docs/privacidad.html:22` lo nombra. Cambian la línea y su fecha, el día de la fusión, y la copia de `gh-pages` |
| **`NOTICE`** | No cambia | No cambia: no lo nombra |
| **Ficha** | No cambia | No cambia: no lo nombra |
| **README** | La sección del punto 2 | **Sí:** `:3` («se instala encima») y `:23` |
| **`PUBLICAR.md`** | §1 y §4 (R27-3) | **Sí:** `:3`, `:67`, `:68` y el permiso de `:105` |

**O-5. Política, `:22`, solo en la variante A:**

> App Android «Clavero», antes «Seguridad» (`[IDENTIFICADOR NUEVO]`; hasta la 2.1.x, `io.github.egt17baa.seguridad`), y su web.

- `README.md:3` hay que revisarlo en las dos variantes: «se instala encima de la 1.2.2» sigue siendo cierto de la 1.3.0, pero ya no de la versión actual.
- El identificador nuevo no puede llevar datos personales, solo el seudónimo. En Google Play es definitivo desde la primera publicación.
- La licencia no cambia con ninguna de las dos decisiones.

**Qué he comprobado:** los textos y botones en la etiqueta `v2.1.2`, la web y el manual en `origin/gh-pages`, y los documentos en la rama. No he probado la mudanza ni he visto los ajustes de GitHub. Los hechos sobre la contraseña y los indicios son los de tu mensaje. Solo lectura, sin cambios.

## Para `progress.md`

- **Abogado, la clave de firma nueva (23-12-2026):** visto bueno con cambios, O-1 a O-5. No frena los pasos de la clave. Prefiere instalar al lado.
- **O-1:** las notas y el README no bastan. La web lleva el aviso encima del botón, en el mismo cambio que enlace la 3.0. Se corrigen la web (`index.html:170`) y el manual (`:89` y `:102`), que hoy dicen no desinstalar. Se añade una línea a las notas de `v2.1.2`.
- **O-2:** textos en dos variantes (al lado o en su sitio), a elegir con la respuesta del dueño. La segunda bóveda entra con «Importar como bóveda nueva»: «Importar copia» reemplaza la abierta. El caso D sigue esos mismos pasos.
- **O-3:** la frase del porqué se sustituye: dice la causa, que no hay indicios de copia ni de uso y que no habrá más versiones con la clave antigua. Antes de publicar: secretos borrados y revisión apuntada de las ejecuciones que firmaron y de quién tuvo permiso de escritura.
- **O-4:** «Claves de firma» de `SECURITY.md`, con las dos huellas. Sustituye a la O-3 de `abogado-partes-P-0bis-inicio.md`. La huella nueva va también en el bloque de las notas, la web y el manual.
- **O-5:** con otro `applicationId` cambian la política (`:22` y su fecha), `README.md:3` y `:23` y `PUBLICAR.md`. Por la clave sola, la política no cambia. `NOTICE` y la ficha no cambian en ningún caso.
- **Pendiente:** la respuesta del dueño sobre el `applicationId`, la huella nueva y la revisión final de estos textos.
