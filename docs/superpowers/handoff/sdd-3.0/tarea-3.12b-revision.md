# Revisión de la 3.12b (sesión de la bóveda por el puente), HEAD `0192c0d9`

**Veredicto: se arregla antes.** Basta una ronda corta: un defecto Medio (el puente deshace una regla de la §3.2), seis Bajos o menores de código y varios huecos de tests. No he encontrado nada Crítico ni Alto.

Todo sale de leer. No he ejecutado tests, compilaciones ni mutantes. Las líneas con «~» son aproximadas, sacadas del diff.

Rutas abreviadas:
- `N` = `/home/user/clavero-parte-3/nucleo/src`
- `K` = `/home/user/clavero-parte-3/app/src/main/java/app/seguridad`
- `T` = `/home/user/clavero-parte-3/app/src/test/java/app/seguridad`

## Defectos comprobados leyendo

### M1 (Media). `N/jni/sesion.rs:291`: un bloqueo anterior a la llamada impide saber si la maestra era buena
- **Precondición:** `bloquear(false)` llega después de `sesionReservar` y antes de que `sesionNuevaMaestra` entre, por ejemplo mientras espera `KdfLock`.
- **Qué pasa:** `SESIONES.sigue(id)?` corta al entrar. Da `BLOQUEADA` sin derivar, no escribe `sucesos[4]`, y una maestra mala también da `BLOQUEADA`.
- **Qué pide la §3.2:** la marca se mira después de abrir la clave envuelta. El intento «sigue hasta saber si la maestra era buena», y una mala da su error, como hoy.
- **Hoy es así:** en `K/vault/VaultStore.kt:747-798`, `unlock` toma `since` antes de esperar, deriva igualmente, lanza el error de la mala y, con la buena, llama a `onClockReset`. Solo después `commit` ve la época. Con el puente se perdería ese `onClockReset`, y la huella seguiría rechazada por el reloj.
- **El núcleo lo hace bien:** `abrir_con_maestra_si` (`N/boveda/sesion.rs:594-596`) pone `maestra_buena` antes del primer `sigue`, y lo prueba `bloquear_al_abrir_con_la_maestra_buena_lo_dice` (`:2812`). El fallo está solo en el puente.
- **Arreglo mínimo:** en esa entrada, comprobar solo que el número existe (que un número viejo siga dando `BLOQUEADA` sin derivar) y no mirar la marca. Las miradas de `:260`, `:330` y `:360` sí cuadran con la §3.2.
- **Test que falta, por el puente:** bloquear y después llamar. Con la maestra buena, `BLOQUEADA` y `sucesos[4] == 1`; con la mala, `AUTENTICACION`.

### B1 (Baja). `N/jni/sesion.rs:668-672` y `:710-716`: se copia y analiza en claro con la bóveda ya bloqueada
- **Precondición:** sesión bloqueada o número viejo.
- **Qué pasa:** `reemplazarDatosTemporal` copia y lee hasta 24 MiB de JSON en claro antes de mirar la marca, y `sesionCambiar`, hasta 512 KiB. Si los datos están mal, el código es `DANADO` o `ARGUMENTO_INVALIDO` en vez de `BLOQUEADA`, contra el KDoc de `NucleoSesion.kt:11-13`.
- **Arreglo:** `SESIONES.sigue_abriendo(id)?` tras `mide`, como hace `sesionEsLoGuardado` (`:593`) con `sigue`.

### B2 (Baja). `K/vault/SesionBoveda.kt:27-35` y `:61-67`: `usar` solo borra si el resultado es un array suelto
- **Precondición:** se cancela a quien llama y el bloque devuelve un `Pair` u otro objeto con el array dentro.
- **Qué pasa:** el secreto queda en el montón de Java sin aviso. Hoy nadie llama así, pero la 3.13 necesita la lista junto con su revisión.
- **Arreglo:** un parámetro `borrar` obligatorio, como en `derivar`. Como mínimo, tratar los tipos que trata `KdfLock.borraLaClave`.

### B3 (Baja). `K/nucleo/NucleoSesion.kt:20-23` y `N/jni/sesion.rs:72-78`, `:219-238`: `sucesos` no siempre se escribe al lanzar
- **Precondición:** el error llega antes de `abrir_y_meter` (`BLOQUEADA`, `DEMASIADO_GRANDE` o un coste malo) y Kotlin reutiliza el array.
- **Qué pasa:** se leería un `maestraBuena = 1` viejo, y la 3.13 decidirá con ese número. El KDoc dice «also when it throws». Con `resultado` ocurre lo mismo.
- **Arreglo:** que `mide` ponga el array a cero.

### Menores de código
- **`N/jni/sesion.rs:112`:** si `poner_a_cero(...)?` fallara, su error taparía el original. Conviene conservar `e`.
- **`N/boveda/sesion.rs:1071` y `:1093`:** al abrir con `Cerrando` nadie corta. Se hace todo el trabajo con la clave viva y solo lo rechaza `meter_abierta`. No da un resultado malo y apenas puede ocurrir, porque abrir se marca con `bloquear(false)`. Basta un comentario, o un `sigue` propio de abrir.
- **`NucleoHilos.kt:22-23`:** el comentario dice que el hilo sustituto toma el nombre del que sustituye. En realidad toma el siguiente de la alternancia, así que puede haber dos «-1».

### Sobre `meter_abierta` (`N/boveda/sesion.rs:1022`)
Sí se ajusta a la §3.2: la lista de lo permitido con `Cerrando` no incluye abrir. No he encontrado interbloqueos ni sesiones sin soltar en la tabla ni en la cola de `SesionBoveda`.

## Huecos de tests (deducidos leyendo; cada uno es un mutante que debería sobrevivir)

| # | Mutante | Por qué no cae | Test que falta |
|---|---|---|---|
| 1 | Quitar `SESIONES.sigue(id)?` en `N/jni/sesion.rs:510` | Nadie bloquea durante esa derivación. Sería un resultado tardío: `true` tras bloquear | Bloquear a mitad de `sesionComprobarMaestra` |
| 2 | `poner_a_cero` (`:120-131`) borra solo el primer trozo de 1024 | Los arrays de `bloquearAlCrearElArrayLoBorra` miden menos de 1024 | Uno de más de 16 384 elementos, en `byte[]` y en `char[]` |
| 3 | Cruzar `ahora` y `marca_papelera` (`:306-307`, `:337`) | Todos los tests y las medidas de pila pasan `9, 9`. De ese orden depende vaciar la papelera para siempre (hoy es correcto) | Valores distintos, con una entrada caducada y otra que no |
| 4 | Cruzar `sucesos[0..3]` o no escribir `sucesos[5]` | Por el puente solo se ve `[0,0,0,0,1,0]` | Casos con coste mantenido, papelera vaciada, saltada, clave vuelta a envolver y `COPIA_CON_MALA_FORMA` con su detalle |
| 5 | `copiar_hasta` por `copiar_bytes` en creada, maestra, clave, importada y nombre | El tope se prueba en otras cuatro entradas | Un archivo de 40 MiB + 1 (512 KiB + 1 en la creada) |
| 6 | Quitar `#[inline(never)]` de `escribir_utf16` (`:155`) | `NucleoFuenteTest.kt:889` y `scripts/nucleo/comprobar-pila-so.sh:109` solo nombran `anadir_tramo` y `escribir_tramo`, y su búfer también es de 16 KiB. Quizá lo vea la medida de pila: no lo sé | Añadirlo a las dos listas; en el script, con `entradas_para_kotlin_temporal` como quien la llama |
| 7 | Cualquier fallo a medias en `sesionCambiarMaestra` | Lo admite el autor: no hay prueba de bloqueo ni de falta de memoria punto por punto | Añadirla a `bloquearEnCadaPuntoDeUnGuardado` y a la de falta de memoria; con 8 KiB de coste es barata. **La pediría en esta ronda** |

Faltan también por el puente las pruebas de falta de memoria punto por punto de crear, importar y reemplazar.

**Guardianes.** No veo ninguno aflojado: `NucleoFuenteTest` pide más que antes, y los demás solo añaden filas con su nombre. La regla de R8 es correcta. Dos límites:
- `laSesionSoloEnSusHilos` (`T/nucleo/NucleoFuenteTest.kt` ~460) no ve `with(NucleoSesion) { … }`, `val n = NucleoSesion` ni los `import` de un miembro o con otro nombre. Las mismas formas sí las caza `CryptoInventarioTest` (`:552-574`), así que el riesgo es bajo. Lo más simple es reutilizar su `escondites`.
- `sinBorrar` (`/home/user/clavero-parte-3/app/src/canario/java/app/seguridad/canario/Juicio.kt:264-267`) admite `clavero-nucleo-`, pero no exige que esos hilos hayan borrado. Hoy la app no los usa. Hay que exigirlo en la 3.13.

## Hipótesis y avisos para tareas siguientes
- **`sesionNombreConMaestra`:** con la maestra buena y los datos del archivo que no autentican, da `AUTENTICACION`, igual que con una maestra mala, y no tiene `sucesos` que lo distinga. Hoy el KDoc de `checkMasterToDelete` solo promete `CryptoFailure` para la maestra mala. No he comprobado qué texto sale hoy con datos dañados, así que no afirmo una regresión. La 3.13 debe decidirlo.
- **Códigos ambiguos para la 3.13:**
  - Una sal que no mide 16 bytes da `ARGUMENTO_INVALIDO`, el mismo código que «dos abiertas».
  - Un JSON mal hecho por Kotlin en `reemplazarDatosTemporal` da `DANADO`, y no debe acabar en «bóveda dañada».
- **Resultado tardío en Kotlin:** la marca puede cambiar entre la última mirada de `dar_leido` y la vuelta. La 3.13 tiene que mirar la época al recibir el array y borrarlo si cambió.
- **Tope de `A_LA_PAPELERA`:** con ids de 36 caracteres caben unos 6.900 en 512 KiB. No he comprobado si la interfaz deja seleccionar más. Lo decide la 3.17.
- **`scripts/emulador/pila.sh:25`:** pasa a 149 medidas con el mismo tope de 180 s por pasada. No sé si caben; lo dirá la línea «… s, con 180 de tope».

Dos dudas resueltas leyendo, que no son defectos:
- `jni` 0.22.4 convierte el `OutOfMemoryError` en `NoMemory` también para `char[]` y `long[]` (`type_array.rs:91-102`). Ningún test provoca uno de verdad en la JVM: `array_nuevo` lo simula.
- `Cambio::Papelera` con muchísimos ids ordena y busca por mitades (`N/boveda/cambios.rs:286-301`), así que no hay coste cuadrático con el turno tomado.

## Las dos dudas del autor (opinión para el director)
1. **`sesionCambiar` con dos cambios (`N/jni/sesion.rs:641`): aceptarlo.** El resto da `ARGUMENTO_INVALIDO`, nadie lo llama aún y el formato cumple la §3.4. Dejarlo escrito como provisional hasta la tabla de la 3.17, que tiene que fijar también el tope de ids.
2. **`SinSecreto` con `JCharArray` y `JLongArray` (`N/pila.rs:49`): aceptarlo.** Son referencias locales y no datos, igual que `JByteArray`; lo piden las firmas de la §3.5, y el test de fuente fija la lista. No ampliarlo a `JObject` ni a arrays de Rust.

## Qué conviene ejecutar
1. **M1:** tomar `KdfLock` con otra derivación, lanzar `derivar { sesionNuevaMaestra }`, hacer `bloquear(false)` mientras espera y soltar. Hoy espero `BLOQUEADA` con `sucesos[4] = 0`, también con la maestra mala. Tras el arreglo, lo que pide el test de M1.
2. **Los mutantes de la tabla,** uno a uno, con `cargo test --locked` y `:app:testDebugUnitTest --tests '*SesionBovedaTest'`. Para el 6, `NucleoFuenteTest`, `comprobar-pila-so.sh` y la medida de pila. Espero que sobrevivan hoy y caigan con los tests nuevos.
3. **B1:** con la sesión bloqueada, `reemplazarDatosTemporal` con `{`. Hoy espero `DANADO`; después, `BLOQUEADA`.
4. **B2:** `usar` que devuelva `Pair(array, 1L)`, cancelado antes de volver. Hoy espero el array sin borrar.
5. **En ART:** `pila.sh` con su tiempo, `EntradasDelPuente` y el canario.

## Revisión experto-seguridad-cripto
- M1 es una regresión de la regla de acceso, no una fuga: no abre nada ni da un resultado tardío.
- Lo que puede dejar secretos en memoria es B2, y B1 alarga la vida del texto en claro tras bloquear.
- Los huecos 1, 2 y 3 tocan las garantías que más importan: resultado tardío, borrado y pérdida definitiva de la papelera. El código actual es correcto en los tres, pero nada lo protege.
- No hay cambio de formato ni de nonces en lo leído.

## Revisión Doctor Rust PhD
- No he encontrado un fallo de memoria ni de `unsafe`. Las 23 firmas cuadran a la vista con Kotlin.
- Lo sellado se crea con el turno tomado, y lo leído, fuera y con la marca mirada otra vez (R90).
- Por corregir: `:112`, que tapa el error original, y `escribir_utf16`, fuera de los dos guardianes de R71 y R75.

## Revisión Ingeniero Móvil Senior
- `soltarLuego`, su cola y `reservar` no pierden números ni se bloquean entre sí, y `sesionBloquear` no espera a nadie en el hilo principal.
- Por corregir: B2, el KDoc de `sucesos` (B3) y el comentario de `NucleoHilos`.

## Cierre
- **Archivos cambiados:** ninguno. **Pruebas ejecutadas:** ninguna, por encargo.
- **Decisiones pendientes del director:** las dos dudas del autor, y si la prueba de `sesionCambiarMaestra` entra en esta ronda (yo la pediría).
- **Textos para el Abogado Digital:** no he visto textos visibles nuevos.
