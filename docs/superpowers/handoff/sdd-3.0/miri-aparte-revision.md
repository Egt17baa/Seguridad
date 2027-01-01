## Revisión del trabajo de Miri

**Resultado: se une con arreglos.** Los tres arreglos son de texto, todos de severidad Baja. No hay hallazgos de severidad Crítica, Alta ni Media. El YAML y los tests están bien como están. Revisión solo de lectura: no he ejecutado ni Gradle, ni Miri, ni la CI.

### Defectos comprobados

**B-1 (Baja). Tres trabajos que no son emuladores pierden la puerta de Miri, y los textos solo hablan de los emuladores.**
- **Dónde:** `prueba-abort` (`build-apk.yml:1182`), `prueba-campo` (`:1568`) y `canario` (`:1665`) tienen `needs: [nucleo]`. Hasta ahora eso incluía Miri.
- **Qué pasa:** con Miri en rojo, ahora compilan y dejan su APK de prueba. `Clavero-prueba-abort` es «for the owner's phone» (`:1178-1179`). A través de ellos la pierden también `emulador`, `emulador-campo`, `emulador-fila-18` y `emulador-canario`.
- **Qué dicen los textos:** `README.md:205` («los emuladores no la esperan») y `build-apk.yml:1064` no nombran los tres primeros.
- **Impacto:** bajo. Son ejecuciones a mano, fuera de `main`, con la clave de prueba y sin publicar.
- **Arreglo mínimo:** decir en los dos sitios que tampoco la esperan **prueba-abort**, **prueba-campo** ni **canario**. Si el director quiere conservar esa puerta para el APK que va al móvil, hay que añadir `miri` a `prueba-abort` y cambiar `WorkflowHardeningTest.kt:893` y `:1405`.

**B-2 (Baja). Hasta que el dueño añada las dos comprobaciones, un PR con Miri en rojo se puede fusionar en `main`, y el paso que él sigue no lo dice.**
- **Antes:** lo impedía `nucleo`, que es obligatoria.
- **Ahora:** está declarado en `PUBLICAR.md:187` y `README.md:237`. Pero `PUBLICAR.md:175` remite, para los pasos uno a uno, al «Entorno de firma» del README, y su paso 1 (`README.md:348`) solo nombra `build`, `jvm-check` y `nucleo`.
- **Impacto:** la firma y la publicación siguen cerradas.
- **Arreglo mínimo:** en `README.md:348`, añadir «y, al preparar el PR de la 3.0, `miri (boveda)` y `miri (resto)`».
- **Para el registro:** ese día también quedan anticuados `README.md:237`, `:348`, `:367` y `PUBLICAR.md:186-187`. `progress.md:1102` solo apunta la línea 17 de `ci-y-publicacion.md`.

**B-3 (Baja, ya existía, en un párrafo que toca el diff).** `README.md:204` enumera lo que no corre sin `nucleo` y se deja **canario**, **emulador-canario** y **emulador-fila-18** (`build-apk.yml:1665`, `:1762`, `:1528`).

### Informativos
- **I-1.** `build-apk.yml:1065` dice «about 15 min each in run 223», pero en esa ejecución Miri era un solo paso de 30 minutos (`progress.md:1095`). Es una estimación del reparto. Mejor escribirlo así, o poner las cifras de la primera ejecución real.
- **I-2.** La comprobación de que nadie más espera a `miri` (`WorkflowHardeningTest.kt:893`) solo ve `needs:` en una línea. No vería una lista en varias líneas. Solo afecta al tiempo, no a la seguridad.

### Lo que se pidió comprobar

**1. No se pierde ningún test.**
- Los 14 filtros antiguos están: 13 en `resto`, contando `boveda::sesion`, y `boveda::` en la otra fila (`:1084-1102`).
- El filtro y `--skip` de libtest buscan la misma subcadena. Todo lo que `boveda` salta lo corre `resto`, y un módulo nuevo de `boveda::` cae siempre en una fila. `boveda::sesion::al_azar` y un futuro `boveda::sesiones` caen en `resto`.
- No cambian ni la *nightly*, ni `MIRIFLAGS`, ni `--locked`.
- `+nightly-…` manda sobre `rust-toolchain.toml`, así que no hace falta instalar la fijada.

**2. La puerta de firma se mantiene.**
- `firma` exige `miri` (`:387`), y su `if` no lleva `always()`, `failure()` ni `!cancelled()` (`:385`). Una fila fallida, cancelada, omitida o fuera de tiempo hace que `firma` se salte.
- `publicar` y `comprobar-firma` exigen `firma` (`:452`, `:532`). `comprobar-publicada` exige `comprobar-firma` en verde (`:593`).
- Un filtro vacío falla en `:1121-1124`. Si falla Miri, `pipefail` y el `bash -e` por defecto paran el paso.
- `miri` no tiene `if`, `needs` ni `continue-on-error`.
- Los únicos que pierden la puerta son los de B-1.

**3. El paso es seguro.**
- Hereda `contents: read` (`:30-31`), sin entorno, secretos ni artefactos.
- `checkout` va fijado por SHA y con `persist-credentials: false`. La *nightly* va fijada por fecha.
- `TESTS` entra por `env`, sale de literales del propio YAML y nada de fuera llega a él.
- `$tests` va sin comillas a propósito, y ningún filtro tiene comodines. `|-` con `<<<` no deja una línea vacía al final.
- Un `#` dentro de `tests:` sería texto, no comentario, y el test no lo vería (`lines()` lo quita). Aun así falla cerrado: no encuentra tests o cargo rechaza el argumento.

**4. Los tests caerían.**
- `miriProblems` compara el trabajo línea a línea, salvo las filas, y las filas contra la lista completa (`:877-896`). Caen al quitar cualquier filtro, `pipefail`, el `grep`, el `exit 1`, la versión o el tope de tiempo, y al añadir `if`, `permissions`, `needs` o `continue-on-error`.
- Quitar `miri` de `firma` cae en `:3169` y en `:3091`.
- `PublicarTest.kt:304-306` ata los nombres de las filas a los dos documentos.
- **Ninguno anterior se ha relajado:**
  - la excepción de la palabra «secrets» es ahora más estrecha (`:441`);
  - los mutantes de Miri que salen de `theCoreRefusesAbort` están todos en el test nuevo, que además prueba los 14 filtros y no solo 8;
  - el mutante de `fail-fast` se ha hecho más concreto para que siga cayendo en `emulador`.
- **Qué no harían caer:** pasar un filtro de una fila a la otra. No pierde cobertura, solo cambia los tiempos.

**5. Los documentos** dicen la verdad, salvo B-1, B-2 y B-3. La tabla de `README.md:227` y `PUBLICAR.md:160` son correctas.

### Solo se sabe ejecutándolo
- **El reparto.** En `nucleo/`, con `cargo test --locked --lib <filtro> -- --list`, la cuenta de `boveda::` tiene que ser la suma de `boveda:: -- --skip boveda::sesion --list` y `boveda::sesion -- --list`, sin ninguno repetido.
- **La primera ejecución en GitHub.** Los *checks* tienen que llamarse exactamente `miri (boveda)` y `miri (resto)`, cada fila tiene que quedar lejos de los 45 minutos, y los tests pasados por filtro tienen que ser los de antes. Conviene verlo antes de que el dueño escriba esos nombres en el *ruleset*.

### Revisión experto-seguridad-cripto
La puerta de la clave se conserva (`build-apk.yml:387`), sin permisos ni secretos nuevos. No se toca criptografía ni formatos.

### Revisión Doctor Rust PhD
Miri conserva el aislamiento, los 8 casos de proptest y los mismos grupos (`:1117-1125`). No cambia ningún `unsafe`. Los `#[cfg_attr(miri, ignore)]` no están en el diff.

**Archivos:** `/home/user/clavero-parte-3a/.github/workflows/build-apk.yml`, `/home/user/clavero-parte-3a/app/src/test/java/app/seguridad/tools/WorkflowHardeningTest.kt`, `/home/user/clavero-parte-3a/app/src/test/java/app/seguridad/tools/PublicarTest.kt`, `/home/user/clavero-parte-3a/README.md` y `/home/user/clavero-parte-3a/docs/PUBLICAR.md`. No he cambiado ninguno.

**Decisión pendiente (director):** si `prueba-abort`, cuyo APK va al móvil del dueño, tiene que esperar a `miri` o basta con decirlo.
