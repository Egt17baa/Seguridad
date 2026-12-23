# Repaso final de la parte 2, zona 1

Sobre `28c76f11` (rango `cdfefe0a..28c76f11`), en una copia propia ya borrada. No he ejecutado nada en Android.

## Veredicto

**R1-1 a R1-4, cerrados. Ningún Crítico, Alto, Medio ni Bajo nuevo.** Quedan tres Info, ninguno bloquea. Para cerrar falta la CI del emulador con el guion entero: lo medido en ART (sección 4) es del autor.

| Hallazgo | Estado |
|---|---|
| R1-1, el oráculo rechaza firmas buenas | **Cerrado.** La explicación necesita un matiz (I-1) |
| R1-2, borrados que no se ejecutan | **Cerrado.** Las cinco alteraciones fallan ya. Quedan formas raras (I-2) |
| R1-3, la pantalla con el montón lleno | **Cerrado.** Esa prueba ya no mira la pantalla |
| R1-4, el UTF-8 no estricto | **Cerrado.** Está en el inventario |

## R1-1

**La opción llega donde debe.** Lo he leído de Gradle ya configurado, no del texto:

| Tarea | Opción |
|---|---|
| `:app:testDebugUnitTest`, `testPruebaAbortUnitTest`, `testPruebaCampoUnitTest` | `-XX:UseAVX=2` |
| `jvm-check`, `:test` | `-XX:UseAVX=2` |
| `jvm-check`, `:medidas` | Ninguna, como se quería |

Las JVM hijas de `NucleoPuenteTest`, `NucleoCargaTest` y `AutopruebaTest` no la heredan, pero esos archivos no usan el oráculo.

**¿Sostiene la evidencia que «no es Bouncy Castle»?** En lo principal, sí. Lo he repetido con un programa mío, quitando solo el segundo compilador (C2) a cada pieza:

| Variante | Procesos que fallan |
|---|---|
| Por defecto | 11 de 12 |
| `UseAVX=2` | 0 de 12 |
| Sin C2 en `verifySignedText` | 0 de 14 |
| Sin C2 en `rfc8032` | 11 de 12 |
| Sin C2 en todo Bouncy Castle | 6 de 6 |
| **`verifySignedText` con C2, sin meter dentro código de Bouncy Castle** | **0 de 12** |

- También confirmo que, con los espacios solo en la firma, falla **una vez por proceso**.
- La primera vez que lo medí corrompía miles de vueltas, porque los espacios caían también en el texto y en el prefijo.

### I-1 · Info · «No es Bouncy Castle» dice un poco de más
- **Qué falta:** el fallo está en el código que C2 genera para `verifySignedText`, pero solo aparece si dentro va código de Bouncy Castle. No es un error de esa biblioteca, y tampoco se puede decir que no intervenga.
- **Consecuencia:** otra función del oráculo podría sufrir lo mismo. La opción elegida vale para todo el proceso, así que la decisión es buena.
- **Dónde:** `tarea-2.14-informe.md:61` y `final-audit-parte-2-ronda.md:142`.
- **Texto propuesto:** «No es un error de Bouncy Castle: es el código que C2 genera para `verifySignedText` cuando mete dentro el de Bouncy Castle».

## R1-2

De 19 alteraciones caza 15, y entre ellas están las cinco del repaso anterior y los cinco borrados quitados. Las tablas nuevas pasan sobre el código de hoy.

### I-2 · Info · Cuatro formas que siguen sin verse
- Un `continue` o un `break` justo delante del borrado.
- Un bloque `if` con la condición en varias líneas.
- Un `throw` en varias líneas delante del borrado.
- **Dónde:** `BorradosTest.kt:22` (`salto`) y `:72` (`startsWith(")")`).
- **Arreglo, si se quiere:** añadir `break|continue` a `salto`, que es una palabra. Lo demás, como límite escrito. No pido otra ronda.

## `PuenteSolo` y la sección 4

Ejecuté la sección 4 con un `adb` simulado, en doce situaciones.

**El verde no puede ser falso en lo que he probado.** Exige la salida entera, línea a línea, con el código 0. Falla si:
- se cuelga;
- da un resultado malo;
- falta el paso del montón lleno;
- acaba con otro código;
- ART no tiene CheckJNI.

`PUENTE_BIEN` exige además que el montón se haya llenado y que la llamada acabe en falta de memoria.

**El control también se sostiene.** Falla si la llamada vuelve, si no llegó a llenar el montón, si las pilas tienen 4 marcos aunque haya muchas, si son de varios hilos o si no hay registro.

### I-3 · Info · El recuento confía en no perder líneas del registro
- **Qué pasa:** `marcos_del_nucleo` (`comun.sh:117`) empieza a contar en cada línea `#00`. Si el registro pierde esas líneas, suma varias pilas. Simulado: seis pilas de 4 marcos dan 24, y el control vale sin haber recursión.
- **Por qué es solo Info:** harían falta cuatro pérdidas seguidas y que, además, la llamada no volviera.
- **Arreglo, si se quiere:** empezar de nuevo cuando el número de marco no sea mayor que el anterior.

**Nada de `prueba-abort` llega a Clavero:**
- Compilé la `.so` de publicación para Android x86_64 con y sin la *feature*. Sin ella no contiene `sinbusqueda` ni importa `__system_property_get`; con ella, las dos cosas.
- El módulo entero va tras `#[cfg(feature = "prueba-abort")]` (`nucleo/src/lib.rs:47`), y en la versión publicada la búsqueda va siempre.
- `PuenteSolo` está solo en `src/pruebaAbort`. No he abierto un APK.

## La lectura nueva de `logcat`

**Conforme.**
- Lee solo el proceso de prueba, y su número se ha comprobado antes.
- No deja archivo y solo pasan dos cifras. Si no lo son, falla sin enseñar lo leído.
- `WorkflowHardeningTest` fija la línea entera.
- Los mensajes de fallo del guion salen de una lista cerrada.

## Qué he ejecutado

- `BorradosTest`, `NucleoFuenteTest` y `WorkflowHardeningTest`: 64 bien, 0 fallos, con las clases ya compiladas del árbol del autor.
- 19 alteraciones de borrados; 86 procesos de la JVM para R1-1; 12 pasadas simuladas de la sección 4.
- Gradle, con la cola y solo la configuración.
- Dos `.so` de Android x86_64. `comprobar-so.sh` rechaza las dos por las rutas de esta máquina, porque compilé sin las opciones de Gradle. No es un fallo del proyecto.

## Qué no he comprobado

- **ART, emulador y móvil:** los tiempos, los 389 marcos y las pasadas buenas son del autor. Tampoco los tiempos con KVM.
- arm64: ni la opción sin C2 ni si es la misma causa.
- Las suites enteras, cuánto las alarga la opción y un APK de publicación.

## Revisión experto-seguridad-cripto

**Conforme.** No cambia ninguna primitiva ni formato. R1-1 afecta al oráculo de los tests; la app no usa esa JVM.

## Revisión Ingeniero Móvil Senior

**Conforme en el código.** Un proceso de ART sin pantalla quita la causa del rojo falso, y no reintentar es lo correcto. Falta verlo en la CI.

## Revisión Doctor Rust PhD

**Conforme.** El `unsafe` nuevo (`prueba_abort.rs`, `sin_busqueda`) es correcto: el nombre acaba en cero y el búfer mide `PROP_VALUE_MAX`. Solo se compila en la prueba.

## Textos para el Abogado Digital (revisión final)

Ninguno.

## Para `progress.md`

- Repaso final de la zona 1, sobre `28c76f11`: **R1-1 a R1-4, cerrados**; nada nuevo por encima de Info. Falta la CI del emulador con el guion entero.
- **R1-1:** `-XX:UseAVX=2` llega a las tres tareas de tests de `app` y a la de `jvm-check`, y no a `medidas`. Repetido: 11 de 12 procesos fallan por defecto y 0 de 12 con la opción.
- **I-1:** matizar «no es Bouncy Castle»: es el código de C2 para `verifySignedText`, y solo falla con el de Bouncy Castle metido dentro (0 de 12 sin él).
- **I-2:** `BorradosTest` no ve un `break` o `continue` delante, ni un `if` o un `throw` de varias líneas. **I-3:** `marcos_del_nucleo` sumaría pilas si el registro perdiera líneas `#00`. Los dos, opcionales.
- La `.so` de publicación x86_64 no lleva `debug.clavero.sinbusqueda` (compilada y mirada).
