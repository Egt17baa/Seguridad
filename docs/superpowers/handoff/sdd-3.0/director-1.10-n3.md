# El director: N-3 (`NUCLEO_INTERNO`) y el arranque de la revisión de la rama

22-12-2026, sobre `62814cdd` (rama `ccr-ad702c64-hbv0n0`). Solo lectura: no he cambiado ni ejecutado nada.

**Resumen:** `NUCLEO_INTERNO` se deja como está y lo cierra la parte 3, con una tarea con nombre en su plan. La revisión de la rama puede empezar ya sobre `0df4ac9..62814cdd`, con cuatro condiciones. No se cierra hasta tener la CI en verde.

## R14-16. `NUCLEO_INTERNO` se deja; lo cierra la parte 3

Sigue la serie de hoy, aunque no es de la Cascada.

**Lo comprobado**
- La premisa del informe hay que corregirla: el núcleo ya puede dar `INTERNO` a las pantallas desde la parte 1, no solo desde la 3.
  - `crypto/` ya llama a Rust, y `traducir` deja `INTERNO` como `NucleoException`, sin texto (`Nucleo.kt:174`).
  - `NucleoException` es una `RuntimeException` (`Codigo.kt:36`).
- Los sitios que he mirado dan su propio texto genérico, que es cierto y no afirma nada sobre lo guardado:
  - «No se pudo abrir la bóveda» (`VaultScreen.kt:480-481`);
  - «No se pudo leer el archivo.» (`SecurityToolsScreen.kt:718-720`);
  - «No se pudo importar la copia» (`VaultBackup.kt:203-204`).
- Eso cumple hoy lo que pedía O-7: que ningún texto afirme lo que no se sabe (`abogado-3.0-inicio.md:115-121`).
- No he seguido los 32 `catch (e: CryptoFailure)` uno a uno. Algunos no tienen un `catch` general justo detrás, por ejemplo `crypto/pk/Message.kt:193`, `vault/Vault.kt:238` e `imports/ImportKdf.kt:93`.

**Ruling: se deja, sin tocar código.**
- No se conecta ahora. Serían unos 200 `catch` con texto visible distinto, en un cierre de parte. Además O-7 (b) pide que cada pantalla de varios pasos añada lo que sabe, y eso es diseño.
- No se quita. Es el texto que eligió el diseño (`:445`), lo aprobó el Abogado y lo fija `NucleoFuenteTest.kt:220`. La parte 3 lo necesitaría otra vez.
- **Lo cierra la parte 3.** Su plan lleva una tarea con nombre, «N-3», que decide una de dos:
  - se conecta, con una sola función que da `NUCLEO_INTERNO` más lo que sabe cada pantalla, y un test por cada operación de varios pasos (la copia de antes de importar, las copias automáticas, A6);
  - o se quita, avisando al Abogado final.
- La parte 5 (importar) sigue lo que decida la 3.
- **Tope:** la parte 7 no empieza con la constante sin usar.
- N-3 pasa a la lista de pendientes con ese dueño. El KDoc de `NucleoTexts.kt:17-21` ya lo dice así.

**Foco añadido a la revisión de la rama.** Seguir un `INTERNO` en cada `catch (e: CryptoFailure)` sin `catch` general detrás, y comprobar tres cosas:
- acaba en un texto genérico cierto;
- nunca en «Contraseña incorrecta o datos dañados»;
- nunca en un cierre de la app con la clave sin borrar.

La revisión de la 1.8 lo miró para el desbloqueo (R8-1), no para todos. Si aparece un caso, es un hallazgo de la rama y se arregla en ese sitio, sin conectar la constante.

**Coste si es un error:** una constante sin usar hasta la parte 3. El riesgo es olvidarla, y lo cubren la tarea con nombre y el tope de la parte 7.

## La revisión de la rama, con la CI #169 en rojo

**Sin reparo en que empiece ya** sobre `0df4ac9..62814cdd`, con estas condiciones:

1. **El rango queda fijo.** Lo que cambie después por el caso de aarch64 se repasa aparte, como un delta, por el revisor de esa zona.
2. **La zona en movimiento va al final.** Son `nucleo/src/cierre.rs`, sus tests, el trabajo `nucleo` de la CI y los scripts del emulador. Sus hallazgos son provisionales hasta el arreglo.
3. **Empezar no es cerrar.**
   - La revisión de la rama no se cierra sin una CI entera en verde sobre el último commit, con `prueba-abort` y `emulador`.
   - Tampoco sin el «después» de FA0-10 medido sobre el árbol unido (R-F).
   - `security-review`, la auditoría y `unsafe-ffi` dan su veredicto sobre el commit que lleve el arreglo, o con el delta incluido.
4. **Vuelve al director** si pasa algo de esto:
   - la causa no es el entorno de la prueba, sino que la guarda no actúa con la pila desbordada en aarch64. Sería un hueco de FA0-10 en la arquitectura de los móviles, que sigue sin medir (R-16);
   - el arreglo salta o relaja el caso «pila», cambia un valor esperado, o fija otro QEMU sin causa conocida;
   - el arreglo cambia la `.so`.

**Una pista para la investigación, sin verificar.** `instalar` no pone su propia pila alternativa: usa `SA_ONSTACK` y cuenta con la que bionic da a cada hilo (`nucleo/src/cierre.rs:74-76`). En el test de Linux esa pila la pone la biblioteca estándar de Rust, no bionic. Con `-cpu max`, un QEMU más nuevo puede activar extensiones que agrandan el marco de la señal hasta que no quepa en ella. Entonces el sistema mata el proceso con la señal 11 sin llamar al manejador, que es lo que se ve.

- Si es eso, el test de Linux no mide lo que hará Android, y el arreglo es de la prueba.
- Aun así hay que explicar por qué en un móvil arm64 la pila de bionic sí basta. Si no se puede explicar, queda con nombre en R-16.

## Revisión experto-seguridad-cripto

- Dejar la constante no cambia qué ve un atacante ni qué queda en memoria. El riesgo real de `INTERNO` es un `catch` que no borre la clave, y por eso va el foco añadido (`VaultStore.kt:602-606` solo borra con `CryptoFailure` y sin memoria; lo demás, según R8-1, `:883-888`).
- El caso «pila» en aarch64 es de seguridad si la guarda no actúa: dejaría un informe con memoria del núcleo.

## Revisión Ingeniero Móvil Senior

- Lo que ve el usuario no cambia en el cierre de la parte 1.
- La parte 3 decide con las pantallas delante, que es donde se sabe qué paso se hizo.

## Revisión Doctor Rust PhD

- `cerrar` solo llama a `_exit` (`cierre.rs:62-65`). El fallo de #169 es de entrega de la señal, no del manejador.
- El test lanza al hijo con el mismo QEMU del *runner* (`cierre.rs:199-222`), así que la versión del QEMU cambia el resultado.

## Textos para el Abogado Digital (revisión final)

- `NUCLEO_INTERNO` sigue sin enseñarse. Vuelve a él en la parte 3, conectado o quitado.

## Para `progress.md`

- Ruling (director, 22-12-2026, R14-16): N-3, `NUCLEO_INTERNO` se deja sin tocar y lo cierra la parte 3, con una tarea con nombre en su plan (conectarlo con lo que sabe cada pantalla, o quitarlo avisando al Abogado); tope, antes de la parte 7. Desde la parte 1 un `INTERNO` ya llega a las pantallas y da su texto genérico, que es cierto (O-7) — coste si es un error: una constante sin usar hasta la parte 3. Foco añadido a la revisión de la rama: un `INTERNO` en cada `catch (e: CryptoFailure)` sin `catch` general no acaba en «Contraseña incorrecta», ni en un cierre, ni con la clave sin borrar. La revisión de la rama empieza ya sobre `0df4ac9..62814cdd`; el arreglo del caso «pila» en aarch64 (CI #169) se repasa aparte; no se cierra sin la CI en verde y el «después» de FA0-10; vuelve al director si la guarda no actúa en aarch64, si el arreglo salta o relaja el caso, o si cambia la `.so`.
