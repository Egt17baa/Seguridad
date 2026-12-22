# El director: las revisiones de la parte 1 y el encargo de la auditoría

22-12-2026, sobre `bae70939` (rama `ccr-ad702c64-hbv0n0`), con el arreglo de CR-1 y CR-2 a medio hacer en el árbol. Solo lectura: no he cambiado ni ejecutado nada; lo comprobado es por lectura del código y de la `v2.1.2`.

**Resumen:** apruebo las dos revisiones, con un complemento: las dos skills tienen que correr como tales, por zonas, sobre el commit final. De tus dos Rulings confirmo el de RBB-7, y corrijo en parte el de la falta de memoria: la mitad de la importación que es del almacén se arregla ahora, y la de las pantallas va a la parte 3. He encontrado un caso más en `writtenVault`, que va al mismo delta. La auditoría va en tres zonas, sobre el commit que cierre ese delta.

## Lo comprobado

- **CR-1 y CR-2, ciertos.** El arreglo en curso ya captura `OutOfMemoryError` en `completeCoreLocked`. Es el mismo criterio que `commit` usa sin guardado obligatorio (`vault/VaultStore.kt:592-604`).
- **RBB-7, bien en lo que cubren las dos revisiones.** `commit` borra la clave ante cualquier `Throwable` con guardado obligatorio. `creationFailed` no toca una clave en uso (`:699-708`).
- **La falta de memoria al importar es anterior a la 3.0.** El bloque de `replace` es idéntico en la `v2.1.2` (allí `VaultStore.kt:1711-1722`). He seguido el caso con adjuntos:
  - Un `Error` en `save(checked)` salta los tres `catch (e: Exception)` (`:2038-2054`).
  - No hay `putBack`, ni `undo`, ni `key.fill(0)`.
  - El archivo de la bóveda no cambia, porque el fallo llega antes de escribir. No he encontrado pérdida de datos.
  - Donde el llamante recoge `Throwable` y el proceso sigue (importar como bóveda nueva), la clave de la copia queda sin borrar en el montón.
- **Un caso nuevo, por lectura y sin reproducir: DIR-1 (Menor).** `writtenVault` (`:711-717`), sin memoria para leer el disco, da por hecho que el archivo que hay es el nuevo.
  - Si `keepAside` no pudo apartar el antiguo (su `renameTo` no se mira, `:497`) y el guardado falló, el disco tiene la bóveda antigua y la memoria la nueva.
  - Al abrir con la maestra nueva, el apunte del desbloqueo escribiría la nueva encima de la antigua, sin apartarla.
  - Hacen falta cuatro fallos a la vez: los tres de CR-2 y la falta de memoria.
  - Ninguna de las dos revisiones lo nombra.

## Rulings

**R14-24. Las dos revisiones se aprueban, con un complemento.**
- **Lo que vale:**
  - los dos Menores de `code-review`, reproducidos con tests;
  - la tabla de descartes de `security-review`, con evidencia de línea y comprobaciones ejecutadas.
- **Lo que falta:**
  - `security-review` no corrió como skill;
  - `code-review` dio un solo candidato sobre 186 commits, y el resto lo hizo un revisor a mano.
- **El complemento,** sobre el commit C (R14-27), en un clon del scratchpad:
  - **`security-review`, la skill.** En el clon se crea la referencia `origin/HEAD`, que es lo que le faltaba. No toca el árbol ni se sube.
  - **`code-review` (alto), la skill, por rutas, tres pasadas:**
    - `nucleo/src`;
    - `app/src/main/java/app/seguridad/nucleo` y `crypto`;
    - `app/src/main/java/app/seguridad/vault`.
- Corre en paralelo con la auditoría. Lo que encuentre va a la ronda de la auditoría; un Crítico o un Importante vuelve al director.
- **Por qué:** el dueño dijo que estas dos y la auditoría son lo que más importa (19-11-2026), y `CLAUDE.md` pide las skills, no su método aplicado a mano.
- **Coste si es un error:** cuatro pasadas más, sin retrasar la auditoría.

**R14-25. Confirmo tu Ruling sobre RBB-7.** Que lo miraran las dos revisiones en lugar de un repaso aparte fue suficiente.
- Las dos siguieron cada salida de `createLocked`, y `code-review` corrió los tests.
- Dejaron fuera DIR-1, que entra en el delta.
- **Coste si es un error:** ninguno; DIR-1 se repasa con CR-1 y CR-2.

**R14-26. La falta de memoria al guardar: corrijo en parte tu Ruling.**
- **Ahora, en el delta: la mitad del almacén de la importación.**
  - En `replace`, los tres `catch (e: Exception)` posteriores a `beforeReplace` y el de `moveIn` (`:2093`) pasan a recoger también un `Error`.
  - Hacen lo mismo que hoy: devolver los adjuntos, borrar la clave y deshacer los ajustes. El `Error` se relanza tal cual.
  - No lleva ningún texto nuevo ni cambia lo que ven las pantallas.
- **A la parte 3, con nombre:**
  - qué dice la app y en qué estado queda cuando guardar un cambio o una importación se queda sin memoria. Hoy el `Error` cierra la app donde nadie lo recoge;
  - `keepAside`, que no mira el resultado de `renameTo`.
- **Por qué:**
  - es el mismo arreglo que RBB-7 hizo en crear, en el archivo que el implementador ya tiene abierto;
  - la regla del dueño es no aplazar menores;
  - una clave sin borrar contradice lo que promete la 3.0;
  - lo de las pantallas sí es diseño, y la parte 3 reescribe la sesión.
- **Coste si es un error:** un delta algo mayor, que se repasa y se audita igual.

**R14-27. El delta, su repaso y el commit C.**
- **El delta lleva:**
  - CR-1, con el mismo `catch` en `completeUpgradeLocked`;
  - CR-2;
  - la mitad del almacén de R14-26;
  - DIR-1.
- **DIR-1:** primero un test en rojo, con `keepAside` y el guardado fallando y sin memoria al leer. Si se confirma, `writtenVault` devuelve `null` en ese caso: nunca se supone qué hay en el disco sin leerlo.
- **Parada.** Vuelve al director si:
  - un test existente cambia un valor esperado;
  - hace falta un texto nuevo;
  - DIR-1 no se reproduce. Entonces se apunta y no se toca.
- **Lo repasa** el revisor de `code-review`, que reprodujo los dos y propuso el arreglo. La seguridad la cubre la skill `security-review` de R14-24, que corre sobre C.
- **C** es el último commit del delta con su repaso aprobado. Sobre C se lanza la CI (OBS-4).
- No vuelve al director sin Críticos ni Importantes.
- **Coste si es un error:** ninguno.

**R14-28. La auditoría completa: tres zonas, sobre C.** El encargo, abajo.

**R14-29. Lo que va en paralelo.**
- **Sí, sobre C:**
  - el Abogado sobre los textos de la parte. Un texto que cambie después por la auditoría vuelve a él como delta;
  - OSV y `cargo audit` a mano. Los hace la zona 3, una sola vez;
  - el repaso de documentos (RP-4), en lo estable. Su pasada final, corta, va después de la ronda de la auditoría;
  - el complemento de R14-24.
- **No:** mi aprobación del cierre, la CI final sobre el último commit y la línea de cierre en `progress.md`. Esperan a la ronda de la auditoría y a su repaso.
- **Coste si es un error:** una vuelta corta al Abogado por un texto.

## El encargo de la auditoría completa

**Común a las tres zonas**
- **Rango:** `0df4ac9..C`.
- **Dónde:** solo lectura en el árbol principal. Las pruebas, en clones del scratchpad, y sin Gradle en el árbol si hay otro en marcha.
- **Informes:** `sdd-3.0/final-audit-parte-1-<zona>.md`, con las tres secciones de revisión y los textos para el Abogado.
- **Hallazgos:** Crítico, Alto, Medio, Bajo o Info, cada uno reproducido con un test o una orden, o marcado «por lectura».
- **Parada:** un Crítico o un Alto para el cierre de esa zona y vuelve al director. Medio, Bajo e Info van a una sola ronda al final (todos se arreglan), que repasa el mismo auditor, y no vuelve.
- **No se repite:**
  - los diferenciales y los vectores, que corre la CI;
  - las mutaciones de la 1.9 bis;
  - la medida de FA0-10 (CI #170);
  - la tabla de descartes de `security-review`. Se parte de ella y se comprueban dos o tres filas por muestreo;
  - RBB-1 a RBB-8, RA-1 a RA-9, CR-1 y CR-2, ya cerrados;
  - los dictámenes del Abogado.
- **Riesgos con nombre** (R-11, R-14, R-15, R-16, R-22 a R-24): no se vuelven a decidir. Solo se comprueba que su texto es cierto.

**Zona 1. El núcleo y el puente**
- **Alcance:** `nucleo/` entero, `app/.../nucleo/`, las reglas de R8, `gradle/nucleo.gradle.kts` y `scripts/nucleo/`.
- **Skills:** `experto-seguridad-cripto`, `seguridad-cripto-rust`, `unsafe-ffi`, `revisar-codigo-rust` y `rust-movil`.
- **Foco:**
  - cada primitiva contra su especificación y su crate, y la autoprueba;
  - el borrado: `Secreto`, `Zeroizing`, el asignador y los límites con nombre;
  - el puente: largos, copias, *panics* y la tabla de códigos;
  - `cierre.rs`: qué es seguro en una señal, y qué queda sin medir en arm64;
  - los controles de la copia de Twofish;
  - las tres `.so` de *release*, compiladas e inspeccionadas: exportaciones, cadenas, rutas, páginas de 16 KB, sin *features* de prueba;
  - Miri en lo que no lo tenga.

**Zona 2. La app sobre el núcleo**
- **Alcance:** `crypto/`, `vault/`, `tools/cipher`, `health`, `net/PwnedPasswords`, las pantallas cambiadas, el manifiesto y las variantes.
- **Skills:** `experto-seguridad-cripto`, `auditoria-seguridad-movil` (MASVS), `seguridad-criptografia-movil` y `auditoria-seguridad`.
- **Foco:**
  - dónde vive hoy cada secreto, en el montón de Java o en memoria nativa, y que ningún texto diga más de lo que hay;
  - la costura de Kotlin a Rust: código, excepción y texto de cada llamada, y `comprobar` frente a `checkSane`;
  - la copia `seguridad-antes-de-3-0-` y la garantía de I-6, con el delta dentro;
  - los caminos de error: `INTERNO`, la falta de memoria, y el estado frente al disco en `VaultStore`, con DIR-1 y `replace`;
  - que lo antiguo se sigue leyendo;
  - `pruebaAbort` fuera de lo publicado;
  - la suite entera de la app y lint sobre C.

**Zona 3. La CI, la cadena de suministro y lo que se afirma**
- **Alcance:** `.github/workflows/`, `scripts/` (salvo `nucleo/`), la verificación de dependencias de Gradle, las licencias y cabeceras, y los documentos que afirman algo comprobable: `CLAUDE.md`, el README, el diseño (§ de riesgos) y `PUBLICAR.md`.
- **Skills:** `auditoria-seguridad` y `experto-seguridad-cripto`.
- **Foco:**
  - secretos y permisos de cada trabajo, y qué espera a qué antes de firmar;
  - los controles que fallan cerrados, y sus controles negativos;
  - OSV y `cargo audit` a mano, y `cargo deny` con y sin dependencias de desarrollo;
  - `NOTICE` frente a `Cargo.lock`, y la etiqueta `apache-2.0-final`;
  - cada afirmación de lo medido frente a su registro de la CI, y que nada diga «auditada», «independiente» ni «tiempo constante»;
  - lo que no se puede ver desde aquí (el entorno `firma`, los *rulesets*, los secretos), en una lista para el dueño.

## Revisión experto-seguridad-cripto

- La clave de una copia puede quedar sin borrar tras un `Error` en `replace` (`vault/VaultStore.kt:2038-2054`), igual que en la `v2.1.2`. R14-26 lo arregla ahora.
- DIR-1 (`:711-717`) es de integridad, no de confidencialidad: suponer el contenido del disco sin leerlo.
- Ninguna de las dos revisiones cambia una primitiva ni un formato.

## Revisión Ingeniero Móvil Senior

- Un `Error` sin recoger en una corrutina cierra la app. El almacén es el sitio para cubrirlo (`commit`, `:592-604`); el texto y el estado en pantalla son de la parte 3.
- La CI #171 corrió sobre `1ab0722a`. Después cambió `VaultStore.kt`, así que hace falta una sobre C.

## Revisión Doctor Rust PhD

- `nucleo/` no cambia con el delta. Lo de Rust en `code-review` fue por lectura y sin `cargo`; por eso la skill pasa por `nucleo/src` y la zona 1 compila e inspecciona las `.so`.

## Textos para el Abogado Digital (revisión final)

- El delta no trae textos nuevos; si necesitara uno, para.
- Va en paralelo sobre C, con la lista acumulada de los informes de la parte. El resultado de estas revisiones es del propio proyecto y no se presenta como auditoría externa ni independiente.

## Para `progress.md`

- Ruling (director, 22-12-2026, R14-24 a R14-29): `code-review` y `security-review` de la parte 1, aprobadas con un complemento: las dos skills corren como tales sobre el commit C, en un clon (`security-review` con `origin/HEAD` creado allí; `code-review` alto por rutas: `nucleo/src`, `app/.../nucleo` y `crypto`, y `app/.../vault`), en paralelo con la auditoría — coste si es un error: cuatro pasadas más.
- Confirmado el Ruling del controlador sobre RBB-7. Corregido en parte el de la falta de memoria: en `replace`, devolver los adjuntos, borrar la clave y deshacer los ajustes también ante un `Error` se arregla ahora, sin textos nuevos; lo que ven las pantallas al guardar sin memoria y el `renameTo` de `keepAside` que no se mira van a la parte 3, con nombre.
- DIR-1 (Menor, del director, por lectura): `writtenVault`, sin memoria para leer el disco, supone que el archivo es el nuevo; con `keepAside` y el guardado fallidos podría pisar una bóveda antigua. Test en rojo primero; si se confirma, devuelve `null`.
- El delta (CR-1 con `completeUpgradeLocked`, CR-2, `replace` y DIR-1) lo repasa el revisor de `code-review`. C es su último commit con el repaso aprobado; sobre C, la CI. No vuelve al director sin Críticos ni Importantes.
- Auditoría completa sobre `0df4ac9..C`, en tres zonas: 1, el núcleo y el puente; 2, la app sobre el núcleo; 3, la CI, la cadena de suministro y lo que se afirma. Un Crítico o un Alto para la zona y vuelve al director; lo demás, una ronda al final con repaso del mismo auditor. Informes en `sdd-3.0/final-audit-parte-1-<zona>.md`.
- En paralelo con la auditoría, sobre C: el Abogado sobre los textos de la parte, OSV y `cargo audit` (zona 3), el repaso de documentos en lo estable y el complemento de las skills. Esperan a la ronda de la auditoría: la aprobación del cierre, la CI final y la línea de cierre.
