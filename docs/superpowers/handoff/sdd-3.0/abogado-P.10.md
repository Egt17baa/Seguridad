# El Abogado Digital: los textos de P.10 y de la clave

**Veredicto: bien, con cambios.** Hay cuatro obligatorios (O-1 a O-4, por la regla de veracidad del proyecto) y cuatro recomendados. No invoco ninguna norma nueva. Leído con `git show` en `9a957901`, sin tocar nada.

Sin cambios: `SECURITY.md`, `scripts/publicar/bloque-notas.md` y `docs/ficha-google-play.md`.

## Obligatorio

**O-1. Falta decir por qué cambia la clave.** El README solo dice que cambió (`README.md:317`). Debajo de los pasos, después de la línea 42:

> **Por qué cambia la clave de firma.** Se perdió la contraseña de la copia de seguridad de la clave anterior. No hay indicios de que alguien la haya copiado o usado. No habrá más versiones firmadas con ella: si te llega un Clavero más nuevo que la 2.1.2 con la firma antigua, no lo instales. Descarga Clavero solo desde la página de *Releases* de este repositorio.

- **Cuándo:** la rama es pública. El párrafo no se sube hasta que estén apuntadas las ejecuciones que firmaron y quién tuvo permiso de escritura (O-3). Si algo no cuadra, vuelve a mí.
- El mismo párrafo va en las notas de `v3.0.0`, que aún no existen.

**O-2. Los secretos antiguos ya están borrados,** y tres sitios dicen que hay que borrarlos.

- `README.md:330`, en lugar de «Los cuatro `SEGURIDAD_*` del repositorio son los de la clave antigua y se borran ya.»:
  > Los cuatro `SEGURIDAD_*` del repositorio, que eran los de la clave antigua, ya están borrados.
- `README.md`, paso 5 (línea 347), entero. La frase actual «después, nadie puede firmar con esa clave» tampoco es exacta: borrar los secretos solo impide que firme la CI.
  > - [x] 5. **Borrar los secretos del repositorio:** hecho por el dueño (23-12-2026). Eran los de la clave antigua. No se vuelve a poner ninguno en *Repository secrets*: cualquier trabajo sin entorno los podría leer, también el de una rama con el YAML cambiado. El paso 7 lo comprueba.
- `README.md`, sobre la lista: quitar «El paso 5 no espera a los demás.»
- `docs/PUBLICAR.md:35`:
  > - **Los cuatro `SEGURIDAD_*` del repositorio ya están borrados** (23-12-2026). Eran los de la clave antigua: no se recuperan, y no hace falta.

La fecha es la de vuestro aviso. Si el dueño los borró otro día, se pone ese.

**O-3. `docs/PUBLICAR.md` §9 no recoge lo que falta.** Añadir:

> - [ ] **Antes de publicar por qué cambia la clave:** apuntar las ejecuciones que firmaron con la antigua, quién las lanzó y quién ha tenido permiso de escritura en el repositorio. Sin eso no se escribe «No hay indicios de que alguien la haya copiado o usado».
> - [ ] **Las notas de `v2.1.2`:** añadir arriba «**Para pasar a la 3.0 hace falta una copia de cada bóveda.** No desinstales esta versión sin leer antes los pasos en las notas de la 3.0.»
> - [ ] **La web y el manual, el mismo día que la 3.0:** el aviso encima del botón de descarga, los pasos para pasar a la 3.0 y las dos huellas, cada una con sus versiones.

**O-4. El identificador, en el commit de R28-4 y no antes.** Además de la política, `README.md:3` y `:23`, faltaba `docs/PUBLICAR-PLAY.md`. Una viñeta más en su cabecera:

> - **El `applicationId` cambió en la 3.0:** es `io.github.egt17baa.clavero`. Los apartados 3.1 y 3.5 citan el de la 2.x, `io.github.egt17baa.seguridad`. El permiso propio del apartado 3.5 cambia igual.

## Recomendado

**R-1. Cómo distinguir las dos apps** (`README.md:40`). «La que empieza vacía» deja de servir en cuanto se importa, justo antes de desinstalar una:

> Las dos apps tienen el mismo nombre y el mismo icono. Antes de desinstalar, mira la versión en la información de la app, en los ajustes de Android: la nueva es la 3.0, y la antigua, la 2.1.2.

**R-2. La lista de ajustes** (`README.md:38`). La app no dice «nivel», sino «Coste de Argon2id para lo nuevo» (`SettingsSearch.kt:30`), y faltan las sugerencias de «Salud» (`Settings.missionsOff`):

> Tendrás que volver a poner los ajustes (aspecto, bloqueo, portapapeles, modo sencillo, sugerencias de «Salud» y coste de Argon2id), la huella y la copia automática, y dar otra vez el permiso de la cámara.

**R-3. `docs/PUBLICAR.md:111`,** fila **comprobar-firma**: cambiar «la huella no es la de siempre» por:

> la huella no es la de la clave nueva (apartado 1)

**R-4. La frase del cifrado se ha mudado.** Mi R-6 de `abogado-parte-2-inicio.md` citaba `docs/PUBLICAR.md:100`; ahora está en `docs/PUBLICAR-PLAY.md:44`. Se aplica ahí, con su mismo texto:

- la lista de algoritmos: «solo con algoritmos publicados: estándar (AES, ChaCha20-Poly1305, Twofish, Serpent, Camellia, Argon2id y, desde la 1.2.0, Ed25519, HPKE y HKDF) y el KEM híbrido X-Wing, publicado como borrador en el IETF»;
- «esta app usa únicamente primitivas estándar publicadas» pasa a «esta app usa únicamente criptografía publicada».

## Sin comprobar

- Que los secretos estén borrados: me baso en vuestro mensaje. Lo confirma el `VACIO` del paso 7.
- Los pasos de la 2.x a la 3.0 en un móvil: los prueba el caso D.

## Para `progress.md`

> **El Abogado, textos de P.10 y de la clave (23-12-2026, sobre `9a957901`): bien, con cambios.** O-1: el porqué del cambio de clave, en el README y en las notas de `v3.0.0`, solo cuando estén apuntadas las ejecuciones que firmaron y quién tuvo permiso de escritura. O-2: los secretos antiguos, en pasado (README, dos sitios más la frase sobre la lista; `PUBLICAR.md` §1). O-3: tres pendientes nuevos en `PUBLICAR.md` §9 (las ejecuciones, las notas de `v2.1.2`, y la web y el manual). O-4: el `applicationId` nuevo en la cabecera de `PUBLICAR-PLAY.md`, en el commit de R28-4. R-1 a R-4: distinguir las apps por la versión, la lista de ajustes, la fila de **comprobar-firma** y la frase del cifrado, que ahora está en `PUBLICAR-PLAY.md:44`. Sin cambios: `SECURITY.md`, `bloque-notas.md` y la ficha. Si se aplican tal cual, no hace falta que vuelvan al Abogado antes de la revisión final; las notas de `v3.0.0` sí.
