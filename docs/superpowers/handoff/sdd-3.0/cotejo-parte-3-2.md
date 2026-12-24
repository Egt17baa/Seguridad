# Segunda entrega: C-1 a C-9, C-18 a C-31, notas del diseño, y R50 a R54 frente al código

Solo lectura: no he modificado, compilado ni ejecutado nada. Las líneas del plan (P) son las de `1b940c7a`; al terminar, el archivo seguía sin R50 a R54 pegadas.

Rutas:
- **P:** `/home/user/clavero-parte-3/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`
- **VS:** `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/vault/VaultStore.kt`
- **VST:** `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/vault/VaultStoreTest.kt`
- Los demás archivos de código, en `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`, y los tests, en `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/`.

## Resumen

- **Cotejo:** todos los puntos están aplicados. Queda un resto de C-2 (P143).
- **Lo más grave (D4, Alta):** tal como está escrito, un bloqueo a mitad de guardar, importar o cambiar la maestra pierde un cambio que hoy se guarda. Hay tests de hoy que lo fijan, y el plan dice que no cambian.
- **R50 choca con el código en la profundidad del JSON.** En los datos de la bóveda, el tope de 16 se aplica siempre, no solo en las copias.
- **R52 deja fuera tres archivos** que importar sigue usando hasta la parte 5.
- **3.8 y 3.10** necesitan una corrección corta cada una. **3.11 a 3.13** no pueden empezar sin decidir D4.

## 1. Cotejo

| Punto | Estado | Líneas del plan |
|---|---|---|
| C-1 | Cumplido, literal | P107-109, P113 |
| C-2 | Cumplido, con un resto | P146-157. P143 aún dice «`Sesion` tiene un `Vec<Entrada>`» y debe ser `Vec<Hueco>`; `Hueco` no se define |
| C-3 | Cumplido | P165, P167, P184-186, P193-195 |
| C-4 | Cumplido | P203, P211, P214 |
| C-5 | Cumplido, firmas idénticas | P224-256, P277 |
| C-6 | Cumplido | P199 |
| C-7 | Cumplido | P325-326 |
| C-8 | Cumplido | P343, P350-362, P365 |
| C-9 | Cumplido | P367 |
| C-18 | Cumplido | P641 |
| C-19 | Cumplido | P670, P672 |
| C-20 | Cumplido, con todos los tests | P698, P702-705 |
| C-21 | Cumplido | P730, P736, P739 |
| C-22 | Cumplido; lo corrige R52 | P53, P68-75, P752-753, P757, P769 |
| C-23 | Cumplido; lo corrige R53 | P788, P791, P793-796, P800 |
| C-24 | Cumplido | P812, P817, P821, P863, P865 |
| C-25 | Cumplido (véase D1) | P874 |
| C-26 | Cumplido | P935, P942, P947 |
| C-27 | Cumplido | P954 |
| C-28 | Cumplido, tabla idéntica | P974-986 |
| C-29 | Cumplido | P1004-1014, P1031, P1037, P1039, P1045, P1055 |
| C-30 | Cumplido | P1064, P1072, P1083-1088 |
| C-31 | Cumplido | Diseño, líneas 130, 232, 234, 312, 315 y 491 |

Las seis condiciones de D3-11 están recogidas.

## 2. Defectos comprobados: pueden perder datos

**D4. Alta. Un bloqueo a mitad de una operación pierde lo que hoy se guarda.**
- P181 dice que un guardado empezado termina, pero solo con el turno tomado. Con el turno libre, P182 borra la clave; mientras se abre, P184 da `BLOQUEADA`. Derivar y calcular en Kotlin van con el turno libre (P199, P751). La fila nueva de R51 añade otro caso.
- Choca con P758 («sin cambiar un valor esperado»), y la §2.2 no lo admite:

| Test de hoy | Qué fija | Con el plan |
|---|---|---|
| `VST:342-353` | Bloqueo durante el cálculo de `upsert`: se guarda | `reemplazarDatosTemporal` da `BLOQUEADA`: cambio perdido |
| `VST:354-359` | Lo mismo al cambiar la maestra: abre la nueva | La nueva no se guarda |
| `VST:752-784` (BOV-2) | Bloqueo al importar en vacío: queda `Locked`, con lo importado | No se escribe nada: sigue en `NoVault` |
| `VST:825-841` (BOV-3) | Bloqueo durante Argon2id con la maestra buena: `resets == 1` (`VS:847`) | Rust corta tras derivar, sin decir si la maestra era buena |

- *Mínimo:* que el director decida, operación por operación, si termina o se corta. Si termina, hace falta un modo de «bloqueo pendiente» en el que la clave viva hasta acabar. Si se corta, va a la §2.2 y a la lista de tests que cambian.

**D5. Media. La marca del reloj de la papelera no llega a Rust.**
- Hoy es `purgedTrash(at, mark)` (`VS:814, 828`). Ni `vaciar_caducadas(e, ahora)` (P667) ni `sesionNuevaMaestra`/`Clave` (P232-233) la reciben. `vaciar_caducadas` tampoco recibe el almacén, que necesita para leer `deletedAt`.
- Precondición: el reloj salta hacia delante y la marca se omite. La papelera se vacía. `TrashTest:199-217` lo fija.
- *Mínimo:* un parámetro `marca: Long` en las dos entradas y el almacén en la función. Cambia firmas de la §3.5: al director.

**D3. Media. R3 no dice cuándo se «sabe» que no se escribió.**
- Leído literalmente, un disco lleno al abrir bloquearía, contra P107, P697 y `VST:457-470`.
- `core/AtomicFile.kt:21-38`: tras el movimiento atómico no hay ninguna operación más que pueda fallar. Una `Exception` de esa función significa, por tanto, «no escrito». Solo un `Error` deja la duda.
- *Mínimo:* escribirlo así en R3. Ante un `Error`, vale el aviso de escritura terminada que ya existe (`save(checked) { written = true }`, `VS:2078`); sin él, bloquear.

**D2. Media. Importar mueve los adjuntos antes de escribir `vault.bin`, y el plan no dice qué hacer con ellos en la duda.**
- Hoy decide `written`: solo se devuelven si no se escribió (`VS:2095-2099`), y tras escribir un `Error` no para la importación (CR-3, `VS:2079-2081`). El plan no nombra CR-3 ni ese aviso.
- Precondición: un `Error` cerca del final de la escritura y un implementador que aplique R3 sin más. Devolver los antiguos rompe la bóveda nueva; no devolverlos los pierde al borrarse la carpeta temporal (`VS:1997`).
- *Mínimo:* conservar `written`, CR-3, CR-4 y CR-5 por su nombre en el paso 3 de la 3.13. Sin saber el resultado, no se borra la carpeta temporal.

**D1. Media. 3.19, P874: «si falla el segundo, se borra el primero».**
- Es seguro si «falla» es una `Exception` de la escritura. No lo es si incluye un `Error` tras escribir, o que `confirmar` dé `BLOQUEADA`: `vault.bin` nombraría un adjunto borrado. Hoy se deja para la recolección (`VS:1682-1693`).
- *Mínimo:* «se borra solo si se sabe que `vault.bin` no se escribió; si no, lo recoge la siguiente apertura».

## 3. R50 a R54

| Regla | Veredicto |
|---|---|
| **R50, enteros** | Sin choque visto |
| **R50, profundidad (P595)** | **Choca con el código. Media, bloquea la 3.8** |
| **R51** | Encaja con «confirmar no falla». Su fila de bloqueo es parte de D4 |
| **R52** | **Lista incompleta. Media** |
| **R53** | Encaja: en `app/src/main`, `searchHost` solo lo llama `EntryQuery.kt:119`. Hay que quitarlo de P791, que le manda usar las tablas de Rust |
| **R54** | Encaja. «Abierta» como fallo desde la puerta 1 obliga a cambiar P486 y P767, como ya dice |

**La profundidad.** «El de 16 es de la forma de una copia» solo vale para el archivo exterior.
- `VaultCrypto.read` llama a `jsonNestingWithin` siempre, antes de mirar si es una copia (`vault/Vault.kt:465-466`). El tope es 16 (`VaultLimits.kt:56`), y el oráculo hace lo mismo (`oraculo/vault/Vault.kt:462`).
- `nucleo/formatos/CaracterizacionTest.kt:431-435` fija que 16 niveles abren y que 17 y 100 000 se rechazan.
- Con R50 literal, `unCampoDesconocidoMuyHondo` saldría distinto del oráculo en los datos.
- *Mínimo:* `leer_datos`, tope 16 siempre, comprobado antes de construir nada; `leer_archivo`, sin tope. El test de los 100 000 niveles espera que el archivo se acepte y que los datos se rechacen.

**La lista de R52.** Faltan `VaultLimits.kt`, `EntryHistory.kt` y `History.kt`. Los tres nombran esos tipos, y `MergePlan.kt` los usa hasta la parte 5:
- `withNewPassword` (`:439`) y `withVersion` (`:442`);
- `entryLimitProblem` (`:210`), `fitted` y `jsonBytes` (`:494`).

Además, `VaultEntryScreen.kt:585` usa `entryLimitProblem`, y `applyImport` usa `entryLimitProblem`, `fitted` y `jsonBytes` (`VS:1365-1370`). P50 los da por quitados en la 3.10 y la 3.17. *Mínimo:* añadirlos a la lista «hasta la parte 5», limitados a esas funciones. `ImportScreen.kt` no nombra los tipos: no hace falta.

## 4. Ambigüedades de la 3.9 a la 3.13

| | Sev. | Qué obliga a adivinar | Mínimo |
|---|---|---|---|
| E1 | Media | Al importar sobre una abierta hay dos sesiones, y P749 dice una sola `SesionBoveda?` | `lock()` revoca la abierta y la que se prepara |
| E2 | Media | Cuándo se publica el número reservado para que `lock()` lo vea | Bajo `opening` y solo si `epoch == since`; si la época cambió al publicar el estado, bloquear y soltar |
| E3 | Media | `cadaEntradaConNumeroViejo` exige «siempre `BLOQUEADA`» (P736), pero `sesionDescartar`, `sesionSoltar` y `sesionBloquear` van en `finally` y no deben lanzar | Excepciones por nombre |
| E4 | Media | Releer la lista tras confirmar (P752) puede quedarse sin memoria con el cambio ya guardado; hoy no se relee nada (`VS:612-613`) | Decir qué pasa. Propuesta: bloquear con el texto `GUARDADO` |
| E5 | Media | Importar tiene hoy textos distintos para copia dañada, varias identidades, adjuntos que pasan del total y JSON con adjuntos. No hay códigos, y `sesionNuevaImportada` no lleva `resultado` | Fijar código y detalle de cada uno |
| E6 | Media | La huella distingue «la clave no autentica» (se desactiva) de «autentica y no se decodifica» (se conserva) | Qué código da `sesionNuevaClave` en cada caso |
| E7 | Media | `sesionAdjuntos` no da el tamaño, y `attachmentInCopy` lo compara (`BackupCheck.kt:329-333`). R5 niega las lecturas antes de confirmar, pero importar necesita la lista antes de escribir | Añadir el tamaño y la excepción en R5 |
| E8 | Media | Hay tres revisiones: la del archivo (sube siempre), `_revision` (solo cambios del usuario) y `Estado.revision` | Decir cuál exige `reemplazarDatosTemporal` y cuál compara `applyImport` |
| E9 | Media | Si `borrar_pila` comprueba el sitio dentro de la función que reserva `[u8; ZONA]`, la pila ya se ha tocado (P730-731) | La comprobación, en una función exterior |
| E10 | Media | `ajustar` da `Result<(), NoCabe>` (P665), pero reserva huecos al recortar el historial | Que pueda dar `SIN_MEMORIA` |
| E14 | Media | La diferencia 6 (P107) contradice `OrganizeStoreTest:153-177` (`markUsedWithAFailedWrite`), que espera el último uso en memoria tras el fallo. P758 y P848 dicen que ese archivo no se toca | Nombrar ese test como excepción |
| E11 | Baja | `usar` es `suspend` y `KdfLock.derive` recibe un bloque que no lo es | Cómo se deriva en `NucleoHilos.sesion` con el `id` privado |
| E12 | Baja | Qué lleva `datos` en `sesionNuevaCreada`; que la lista temporal es todo `VaultData`; que «si subir el coste no cabe, se conserva» falta en la 3.11; que `masterChanges` debe subir tras un cambio de maestra dudoso; que `writeFile` pasa a bytes y cambia `VaultFileWritesSourceTest` | Una línea cada uno |
| E13 | Baja | P366 no cuenta la 3.16 entre las que tocan `VaultStore.kt`, pero cambia `VaultState.Unlocked`, que está ahí. P81 dice que la lista sale de `VaultState` en el tramo 3; P832, en el 2 | Corregir las dos |

De los tramos 2 a 5 solo bloquean D1 y la lista de R52.

## 5. Vectores teóricos, sin verificar

- Que un `Error` caiga justo entre el movimiento atómico y la vuelta de `writeBytesAtomically` (D1 a D3): posible por falta de memoria, no reproducido.
- Que el prólogo de `borrar_pila` desborde la pila (E9): depende del compilador y de `ZONA`.
- `AtomicFile` no sincroniza la carpeta tras el movimiento. Un corte de luz puede dejar el archivo de antes. Ya es así hoy.

## 6. Veredicto

| Bloque | Veredicto |
|---|---|
| C-1 a C-9, C-18 a C-31 y diseño | **Cotejado.** Corregir P143 |
| 3.8 | Falta la profundidad de R50 |
| 3.9 | Puede empezar |
| 3.10 | Puede empezar tras D5 y E10 |
| 3.11 a 3.13 | **No,** hasta decidir D4 y cerrar D2, D3, E1 a E9 y E14 |
| 3.14 a 3.18 | Sin bloqueos; aplicar R53 en P791 |
| 3.19 | Corregir D1 |
| Tramo 4 | Completar la lista de R52 |

**Al director:** D4, D5 (cambia firmas), la profundidad de R50 y la lista de R52. Lo demás lo puede cerrar el autor.

## 7. No comprobado

- No he leído los `SKILL.md` que pide `CLAUDE.md`. Las secciones de revisión salen del código y del plan.
- El efecto del plan en los tests de D4 y E14 es lectura, no ejecución.
- La lista de R52 la he buscado en `app/src/main/java/app/seguridad`; no he seguido todas las funciones que usa `MergePlan.kt`, así que puede faltar algún archivo más.
- No he repetido las pruebas de números ni de Punycode del director, ni he medido memoria o pila.

## Revisión experto-seguridad-cripto

Sin primitivas nuevas ni cambio en lo que se autentica. Riesgos: E6 (desactivar la huella por error, o conservarla cuando no toca), D4 si se elige terminar (la clave vive más tras el bloqueo; debe medirse, P705) y la profundidad de R50 (aceptaría datos que hoy se rechazan).

## Revisión Ingeniero Móvil Senior

El riesgo principal es salir de la app a mitad de una operación (D4, `VST:342-359, 752-784, 825-841`), junto con la publicación del número (E1, E2) y la memoria al releer (E4).

## Revisión Doctor Rust PhD

`ajustar` no puede declarar la falta de memoria (E10), `vaciar_caducadas` no tiene los datos que necesita (D5) y la comprobación de la pila debe ir en un marco exterior (E9). Una lista de índices sobre `Vec<Hueco>` es coherente con «confirmar no reserva».

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Si D4 se resuelve cortando la operación, hará falta un texto para «se bloqueó antes de guardar».

## Para `progress.md`

- Cotejo del plan de la parte 3, segunda entrega, sobre `1b940c7a`: C-1 a C-9, C-18 a C-31 y las notas del diseño, aplicados. Queda P143 (`Vec<Hueco>`).
- D4 (Alta), al director: un bloqueo a mitad de guardar, importar, cambiar la maestra o abrir da un resultado distinto del de hoy; lo fijan `VaultStoreTest:342-359, 752-784, 825-841`.
- D5 (Media), al director: falta la marca del reloj de la papelera en las firmas de la 3.10 y la §3.5.
- R50: el tope de 16 niveles vale siempre en los datos (`Vault.kt:465`, `CaracterizacionTest:431-435`); sin tope, solo el archivo exterior.
- R52: faltan `VaultLimits.kt`, `EntryHistory.kt` y `History.kt`, que importar usa hasta la parte 5.
- D1 a D3 (Medias): definir en R3 cuándo se sabe que no se escribió, y conservar `written` y CR-3 a CR-5. E1 a E14, al autor.
- Pueden empezar: la 3.9; la 3.8 y la 3.10, tras su corrección. La 3.11 a la 3.13 esperan a D4.
