# El director: la ronda de la revisión de la rama, parte 1

22-12-2026, sobre `6bc22a4c` (rama `ccr-ad702c64-hbv0n0`). Solo lectura: no he cambiado ni ejecutado nada; lo comprobado es por lectura del código.

**Resumen:** los hallazgos son ciertos y la propuesta de una sola ronda se aprueba, con cuatro correcciones:
- RBB-2 lleva límites escritos para elegir entre las dos opciones.
- RBB-3 obliga a seguir la excepción en cada llamante.
- RA-5 se arregla ahora, no en la parte P.
- El remate de RBB-6 toca cinco pantallas y entra en el repaso.

`code-review` y `security-review` arrancan al acabar el repaso de la ronda, sin esperar al «después» de FA0-10.

## Lo comprobado

- **RBB-1, cierto.** `TextCryptoViewModel.run` solo captura `CryptoFailure` dentro de `viewModelScope.launch` (`ui/screens/SecurityToolsScreen.kt:300-325`). Un `NucleoException` es una `RuntimeException` y nadie la recoge.
- **RBB-2, cierto.**
  - La relectura de `commit` solo captura `CryptoFailure` y `OutOfMemoryError` (`vault/VaultStore.kt:600-608`).
  - `createLocked` vuelve a `NoVault` con el comentario «Nothing was written» aunque el archivo ya esté escrito (`:685-690`).
  - Esa segunda mitad ya pasaba en la 2.x con `CryptoFailure` y con falta de memoria. Lo nuevo de la rama es la clave sin borrar.
- **RBB-3, cierto.** `catch (e: Exception)` lo convierte todo en `ATTACHMENT_DAMAGED` (`vault/Attachments.kt:171-173`) o en el texto de dañado (`crypto/pk/FileMessage.kt:345-350`).
- **RBB-4, cierto.** `SecurityToolsScreen.kt:1047-1048` y `health/LeakResults.kt:174` con `:223`.
- **RA-1, cierto.** Solo existe `build-apk.yml`, sin `schedule`. Mi fila 3 lo adoptó para la 1.10 (`director-1.7-y-plan.md:263`).
- **RA-5, cierto.** `build-firma` tiene `needs: [nucleo]` (`build-apk.yml:232`).
- **El remate de RBB-6 no es solo el README.** En el árbol hay cambios sin guardar en `PkActionsScreen.kt`, `VaultList.kt`, `VaultOrganize.kt`, `VaultPickerScreen.kt`, `VaultScreen.kt` y dos tests. Están fuera del rango revisado.

## Rulings

**R14-17 (RBB-1). Se arregla como propone la revisión, con la falta de memoria.**
- Detrás del `catch` actual van tres más:
  - `CancellationException`, que se relanza;
  - `Exception`, con «No se pudo cifrar el texto.» o «No se pudo descifrar el texto.» según `encryptNow`;
  - `OutOfMemoryError`, con `KDF_NO_MEMORY_NOW`, que ya existe y es cierto («…para esta operación»).
- Todos solo si `s.isCurrent(run)`. Nunca se enseña `e.message`.
- **Por qué:** es la única pantalla que llama al núcleo sin `catch` general, y el contrato del puente es que un *panic* no cierra la app.
- **Coste si es un error:** ninguno. Un fallo que cerraba la app pasa a dar un texto.

**R14-18 (RBB-2). Opción A con límites; si no caben, opción B.**
- **Opción A:** una función interna nueva en `VaultCrypto` devuelve el archivo, la clave y los datos; `create` la llama y conserva su firma (44 usos en los tests). `createLocked` ordena los datos dentro de `derive` y los pasa en `read`.
  - Desaparece la relectura, y con ella las dos mitades del hallazgo. El comentario de `:688` vuelve a ser cierto, porque `commit` solo puede fallar al guardar.
- **Límites de A:** ningún test existente cambia un valor esperado, y el cambio en `main` es de unas 30 líneas como mucho.
- **Opción B, si A no cabe:** `catch (e: Exception) { key.fill(0); throw e }` en la relectura y el comentario corregido.
  - La mitad del estado, que viene de la 2.0, va con nombre a la parte 3, que reescribe la sesión.
- **Por qué:** A quita el paso que falla en lugar de vestirlo. B evita tocar la máquina de estados de la bóveda en un cierre de parte.
- **Coste si es un error:** con A se pierde la relectura de comprobación al crear. La cubren la autoprueba del arranque y el test que abre lo creado.

**R14-19 (RBB-3 y RBB-4). Se arreglan, siguiendo la excepción en cada llamante.**
- **RBB-3:** `catch (e: NucleoException) { throw e }` antes del `catch` general, en los dos sitios.
  - El implementador sigue esa excepción en **cada llamante** de las dos funciones: la pantalla, las copias, exportar, comprobar una copia y recibir.
  - En cada uno tiene que acabar en un texto genérico que ya exista, sin cierre y con la clave borrada. Si no, este arreglo crea otro RBB-1.
- **RBB-4:** para `NucleoException`, «No se pudo comprobar.» y «No se pudo completar la comprobación (x de y).», sin «Revisa la conexión».
- **Por qué:** un fallo interno no puede decir que un dato está dañado ni culpar a la red (regla de veracidad, O-7).
- **Coste si es un error:** un llamante sin mirar se cerraría con un `INTERNO`. Lo cubren el test por sitio y el repaso.

**R14-20 (RBB-5, RBB-6, RA-2 y los textos). En la ronda.**
- Los comentarios de RBB-5 y RA-2 se corrigen.
- El remate de RBB-6 se guarda en su propio commit, antes de la ronda, y entra en el repaso como delta.
- Los cuatro textos nuevos se ponen ya. Son frases cortas y dos son el principio de textos ya revisados. El Abogado los ve en el paso 4.
- La frase «Cierra Clavero del todo…», con la memoria ya nativa, no se cambia: va al Abogado final con esa nota.
- **Coste si es un error:** un cambio de texto tras el Abogado.

**R14-21 (RA-1). `avisos.yml` ahora, semanal.**
- Cumple mi fila 3 de la 1.7, que quedó sin hacer.
- **Límites con nombre:**
  - no corre hasta que la 3.0 esté en `main`. Hasta entonces los avisos se ven en cada CI de la rama;
  - no se puede probar antes de fusionar, así que su primera ejecución a mano es puerta del PR final;
  - GitHub puede desactivar un `schedule` en un repositorio sin actividad. Hay que comprobarlo en su documentación.
- Ningún texto dice «cada semana» hasta entonces.
- **Coste si es un error:** un flujo roto que se descubre el día de la fusión; se arregla en un PR pequeño.

**R14-22 (RA-3 a RA-6).**
- **RA-3, RA-4 y RA-5:** juntos, con el arreglo del caso «pila», porque todos tocan `build-apk.yml`.
  - RA-5 no se aplaza a la parte P: es una línea (`needs: [nucleo, jvm-check]`) y la regla del dueño es no aplazar menores. La parte P la conserva en su trabajo de firma nuevo.
- **RA-6:** una línea junto a R-15 en la lista de riesgos, en esta ronda. La decisión, antes de la parte 5.
- **Coste si es un error:** firmar a mano espera unos minutos más.

**R14-23. El repaso, la CI y las revisiones siguientes.**
- **Repasan:**
  - el revisor de la zona B: RBB-1 a RBB-6 y RA-2, con el remate;
  - el de la zona A: `avisos.yml` ahora, y RA-3 a RA-5 con el delta de «pila».
- **Vuelve al director** si hay un Crítico o un Importante. Si no, no vuelve.
- **La ronda se cierra** con el repaso aprobado y las suites en local. La CI seguirá en rojo en `nucleo` hasta el arreglo de «pila», y eso no la bloquea.
- **`code-review` y `security-review` arrancan al aprobarse el repaso,** sobre el último commit de la ronda. No esperan al «después»: es una medida, no código.
- **Si después cambia código** (el arreglo de «pila», o un «después» fallido que quite la guarda, R6-3) en `nucleo/src`, `app/src/main` o la `.so`, ese delta pasa por las dos antes de la auditoría.
- **La auditoría completa y mi aprobación del cierre** sí esperan a la CI en verde y al «después» de FA0-10 (R-F).
- **Coste si es un error:** un pase corto de más sobre un delta.

## El encargo para el implementador

**Antes:** el remate en marcha se guarda en su commit.

**No se toca:** `nucleo/`, los formatos, `NUCLEO_INTERNO` (R14-16) ni `build-apk.yml` (va con «pila»).

**Rojo primero** donde se pueda. Un test por sitio, con un `NucleoException(Codigo.INTERNO)` inyectado. Rutas relativas a `app/src/main/java/app/seguridad/`.

1. **`ui/screens/SecurityToolsScreen.kt:314`** (R14-17).
   - Test de fuente en `PlatformSourcesTest`: los tres `catch` nuevos y que no se use `e.message` en el general.
2. **`vault/VaultStore.kt`, y `vault/Vault.kt` si es la opción A** (R14-18).
   - Test: con un `INTERNO` al crear, la clave queda a cero, y el estado y el disco dicen lo mismo.
   - El informe dice qué opción se eligió y por qué.
3. **`vault/Attachments.kt:171` y `crypto/pk/FileMessage.kt:347`** (R14-19).
   - Un test por función: con un dato sano y un `INTERNO`, no sale «dañado».
   - En el informe, la tabla de llamantes con dónde acaba la excepción en cada uno.
4. **`SecurityToolsScreen.kt:1047` y `health/LeakResults.kt:174` y `:223`** (R14-19).
   - Un final propio o una marca para el fallo que no es de red. Los textos de red no cambian.
5. **Comentarios:**
   - `crypto/Crypto.kt:53-58`, `:83` y `:126` (`Uso::Reemplazando`);
   - `crypto/KdfLock.kt:17` y `:54-55`;
   - `nucleo/NucleoNativo.kt:124` (de 0 a 20);
   - `nucleo/NucleoTexts.kt:19-22`, que con el punto 1 vuelve a ser cierto.
6. **`.github/workflows/avisos.yml`** (R14-21).
   - **Cabecera y disparadores:** la cabecera SPDX; `schedule` semanal en un minuto que no sea en punto, y `workflow_dispatch`.
   - **Permisos:** `contents: read`. Sin secretos, caché ni artefactos.
   - **Un trabajo:** el mismo `checkout` fijado con `persist-credentials: false`, la *toolchain* de `nucleo` y `cargo-deny` 0.22.3 y `cargo-audit` 0.23.0 con `--locked`.
   - **Pasos:** `cargo deny --locked check advisories`, el paso con las dependencias de desarrollo de R14-13 y `cargo audit`.
   - **`WorkflowHardeningTest`:**
     - sus reglas generales valen para todos los archivos de `.github/workflows/`;
     - las órdenes y versiones de `avisos.yml` son las del trabajo `nucleo`.
   - **`docs/PUBLICAR.md` y pendientes:** la primera ejecución a mano tras fusionar, y los límites de R14-21.
7. **La línea de RA-6 junto a R-15.** En pendientes: N-3, la mitad de RBB-2 si fue la opción B, y RA-3 a RA-5 «con el arreglo de pila».
8. **Comprobaciones:**
   - la orden completa de la app de `CLAUDE.md`;
   - `jvm-check`;
   - los tests del núcleo, que no cambia;
   - `check-cabeceras.sh`.

**Parada.** Vuelve al director si:
- un test existente cambia un valor esperado fuera de lo que piden estos puntos;
- un llamante de RBB-3 necesita un texto nuevo;
- hace falta un quinto texto visible;
- la opción B deja algo más que la mitad del estado.

El informe cierra con las tres secciones de revisión y los textos para el Abogado.

## Revisión experto-seguridad-cripto

- La única clave que hoy puede quedar sin borrar por un `INTERNO` es la de datos al crear (`vault/VaultStore.kt:602`). R14-18 lo cierra con cualquiera de las dos opciones.
- Relanzar `NucleoException` en `Attachments.kt` conserva el `finally` que borra la clave (`:174-176`).
- El mensaje de `NucleoException` es el nombre del código (`nucleo/Codigo.kt:36`) y no debe llegar a pantalla: por eso los textos son fijos.

## Revisión Ingeniero Móvil Senior

- Una excepción sin capturar en `viewModelScope.launch` cierra la app (`SecurityToolsScreen.kt:300`). El hermano de «Cifrar archivo» ya tiene el patrón correcto (`:712-720`).
- El remate cambia semántica de TalkBack en cinco pantallas. Se repasa por lectura; en un móvil sigue sin probarse.

## Revisión Doctor Rust PhD

- El núcleo no cambia en esta ronda. El contrato del puente (un *panic* es `INTERNO`, nunca un cierre) se cumple en Rust y lo rompía un llamante.
- RA-3 y RA-4 son del trabajo `nucleo` y esperan al delta de «pila», para no cruzar cambios en el mismo archivo.

## Textos para el Abogado Digital (revisión final)

1. «No se pudo cifrar el texto.» y «No se pudo descifrar el texto.» (RBB-1), y `KDF_NO_MEMORY_NOW` en esa pantalla.
2. «No se pudo comprobar.» y «No se pudo completar la comprobación (x de y).» para un fallo que no es de red (RBB-4).
3. RBB-3 no trae textos nuevos: un fallo interno deja de decir «dañado».
4. `KDF_OUT_OF_MEMORY` y `KDF_NO_MEMORY_NOW`: la memoria de Argon2id ya es nativa. No son falsos; el Abogado decide si deben hablar de otras apps.
5. El README tras el remate, y que ningún texto diga que los avisos se revisan cada semana antes de que `avisos.yml` esté en `main`.

## Para `progress.md`

- Ruling (director, 22-12-2026, R14-17 a R14-23): la revisión de la rama de la parte 1 se aprueba con una sola ronda. RBB-1: «Cifrar texto» captura cualquier fallo con un texto fijo, también la falta de memoria. RBB-2: opción A (crear devuelve los datos y no se relee) si no cambia ningún valor esperado y cabe en unas 30 líneas; si no, la B (borrar la clave) y la mitad del estado, que viene de la 2.0, a la parte 3. RBB-3 y RBB-4: un `INTERNO` no dice «dañado» ni «Revisa la conexión», siguiendo la excepción en cada llamante. RBB-5, RBB-6 y RA-2, en la ronda; el remate (cinco pantallas y el README), en su commit y dentro del repaso. RA-1: `avisos.yml`, semanal, solo lectura y sin secretos; no corre hasta estar en `main`, y su primera ejecución a mano es puerta del PR final. RA-3, RA-4 y RA-5 (`needs: [nucleo, jvm-check]`, ahora y no en la parte P), con el arreglo del caso «pila». RA-6, una línea junto a R-15 — coste si es un error: un pase corto de más o un cambio de texto tras el Abogado.
- Repasan la ronda el revisor de la zona B (RBB y el remate) y el de la zona A (`avisos.yml`; RA-3 a RA-5 con el delta de «pila»); no vuelve al director sin Críticos ni Importantes. `code-review` y `security-review` arrancan al aprobarse el repaso, sin esperar al «después» de FA0-10; lo que cambie después en `nucleo/src`, `app/src/main` o la `.so` pasa por las dos como delta. La auditoría completa y la aprobación del cierre esperan a la CI en verde y al «después» (R-F).
- Pendientes con nombre: N-3 (parte 3); la mitad del estado de RBB-2 si se elige la opción B (parte 3); la primera ejecución de `avisos.yml` (PR final); RA-6 con R-15 (antes de la parte 5).
