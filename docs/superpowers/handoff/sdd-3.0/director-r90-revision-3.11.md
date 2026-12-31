# R90: la revisión de la 3.11

## Veredicto: APROBADO CON CAMBIOS

- La 3.11 se une tras una ronda de arreglos, el repaso del mismo revisor y una pasada acotada de un `verificador`.
- De los cinco arreglos que cambian la tabla, B2, B4 y B7 valen. M1 y B1 no cierran todo lo que dicen, y doy el arreglo que falta.
- El tiempo de importar no frena esta unión. Va en una tarea propia, la 3.11 bis, antes de la 3.12.
- Nada para el dueño. No hace falta el revisor adversarial ahora; sigue en la puerta 1.

Solo he leído; no he ejecutado nada.

**Rutas.**
- Código: `/home/user/clavero-parte-3r/nucleo/src/`. `sesion.rs`, `cambios.rs` y `json_leer.rs` están en `boveda/`.
- Plan: `/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`.
- Revisión: `/home/user/Seguridad/docs/superpowers/handoff/sdd-3.0/tarea-3.11-revision.md`.

---

## Decisiones

### 1. Los arreglos de la tabla

**R90-1 (M1): dos marcas en `Sitio`, y una cola en Kotlin.**
- **`tuvo`.** La pone `meter` y solo se quita al liberar el sitio. `reservar_numero` recupera toda `Bloqueada` con `tuvo`, sin turno y sin `pendiente`, tenga o no su sesión.
- **`soltado`.** La pone `soltar` cuando no puede esperar (`sesion.rs:1213-1215`).
  - Con ella, `terminar` nunca devuelve la sesión al sitio, diga lo que diga su `f`. `Libera` deja el sitio `LIBRE`, y no solo sin `en_uso`. Es lo que ya hace `manejador.rs:86-116`.
  - `tuvo` no basta en dos casos. Si lo entregado sigue `pendiente`, `reservar_numero` no recupera el sitio. Y si el turno lo tiene `bloquear`, su `terminar(|_| true)` (`:1198`) devuelve la sesión al sitio, con las entradas dentro.
- **Lo que la revisión no cierra: un número que nunca tuvo sesión.**
  - Tras una maestra mala, `acabar` bloquea y llama a `soltarLuego()`. Si no se puede lanzar, el sitio queda `Bloqueada` y sin `tuvo`. Cuatro veces, y no se abre nada hasta reiniciar: el mismo efecto que M1.
  - Rust no puede saber si esa apertura sigue en marcha. Kotlin sí. Se arregla en la 3.12, con una cola que no reserva (texto P-9). La línea 1242 del plan es falsa en ese caso.

**R90-2 (B1): una llamada que falla no cambia nada.**
- Descartar solo lo entregado se queda corto. Si `f` prepara y falla antes de entregar, el borrador queda dentro. Kotlin puede no conocer su número, y toda edición posterior daría `CAMBIO_MIENTRAS`.
- **Regla en `ejecutar`.** Se apunta `s.borrador()` antes de `f`. Si `f` da error, se descarta el borrador que esta llamada haya preparado (número distinto del apuntado) o entregado (`s.entregado`). `acabada` se lee después. El error sale tal cual.
- **Lo que no se descarta:** el borrador que entregó una llamada anterior. Si otra llamada falla mientras Kotlin escribe, lo entregado se sigue confirmando.
- **El arreglo solo sirve si el `byte[]` se crea dentro de `f`.** El puente de hoy lo crea fuera (`jni/formatos.rs:211-212`, `jni/pk.rs:447-448`). Copiado así en la 3.12, la falta de memoria llegaría con el número ya apuntado como entregado y, con `Cerrando`, con la sesión borrada. Regla para la 3.12, en P-8.
- Lo que se **lee** va al revés, fuera del turno: un array de Java con secretos creado dentro no lo borraría nadie si el bloqueo llega a mitad.

**R90-3 (B2): vale.** `meter` rechaza con `ArgumentoInvalido` si `tuvo`, después de mirar `Bloqueada`. Sustituye a la condición de `:905`.

**R90-4 (B4): vale.**
- Una sola marca por hilo, `Dentro`, en `manejador.rs`, con `entrar()` y una consulta. `sesion.rs` la usa.
- `meter` sigue sin mirarla: `identidadNuevaDeSesion` lo necesita.
- Consecuencia que se escribe en el KDoc: dentro del `con` de cualquier tabla, `descartar` no hace nada y `soltar` no espera.
- Hay una tercera marca que la revisión no nombra, en `campo.rs:234-257`. Es del prototipo, solo con `prueba-campo`, y no se toca. El campo definitivo usará la común (P-13).

**R90-5 (B7): vale.** `descartar` pone `entregado = 0` a la vez que baja `pendiente`, bajo el mismo cerrojo.
- Después, confirmar ese número da `CAMBIO_MIENTRAS` con `Libre` y `BLOQUEADA` en lo demás.
- **Cambia el modelo del *fuzzing*.** `nucleo/fuzz/src/objetivos.rs:948-950` da por bueno confirmar tras descartar. La guarda `!sin_sesion` sobra, y `cambios` se pasa otra vez.

**Juntos no abren otro hueco.**
- El número recuperado por `tuvo` ya daba `BLOQUEADA`, exista o no su sitio.
- `pendiente` sigue protegiendo lo entregado sin confirmar.
- El descarte de R90-2 no reserva, corre con el turno y sin el cerrojo, y los números no se repiten.

**Tests de la ronda, además de los de la revisión:**

| Test | Qué fija |
|---|---|
| `una_acabada_no_ocupa_sitio` | Bloqueo a mitad, *panic*, otra maestra confirmada y creación descartada; cada uno, cinco veces sin `soltar` |
| `soltar_desde_su_turno_libera_el_sitio` | Sin un segundo `soltar`, también con lo entregado pendiente. `un_turno_por_hilo` cambia en eso, con mi visto bueno |
| `una_llamada_que_falla_no_cambia_nada` | Prepara y falla; prepara, entrega y falla; entrega lo de una llamada anterior y falla; lo mismo al crear, que acaba la sesión |
| `un_fallo_no_toca_lo_ya_entregado` | Otro cambio da `CAMBIO_MIENTRAS`, y lo entregado se confirma |
| `lo_descartado_no_se_confirma` | Con `Libre` y con `Bloqueada` |
| `un_turno_por_hilo_entre_tablas` | Los dos órdenes, con plazo |

### 2. B6

**R90-6: se mira.** Al abrir, después de `datos_de`, y en los tramos de `sellar`, al abrir y al importar: `con_borrador` recibe `sigue`.
- En `preparar` y en `crear` sigue `|| Ok(())`: un guardado en curso tiene que acabar, y sellar una bóveda vacía no dura.
- **Motivo.** Hoy, tras un bloqueo, se descifra, se lee y se sella hasta 24 MiB con la clave viva (`sesion.rs:529-545`). Cortar no cambia nada visible: ya salía `BLOQUEADA` en `meter`, y `maestra_buena` está puesta antes. Un dato dañado sigue dando su error, porque la marca se mira después de leer.
- **Test.** `la_marca_se_mira_en_cada_tramo_al_abrir` pasa de «al menos 2» a **exactamente 6** con el coste que sube: antes de descifrar, tras leer, antes de derivar otra vez y los tres de `sellar`. Más uno de `Sesion::sellar` cortado en la 1.ª, la 2.ª y la 3.ª.
- Amplía la §3.2; no la contradice.

### 3. El tiempo de importar

**R90-7: se acelera el Base64 como propone el revisor, en una tarea propia, la 3.11 bis.** Va después de unir la 3.11 y antes de la 3.12.
- **Por qué no en esta ronda.** Es el lector de la 3.8, otra zona. Mezclarlo ensucia el diff de concurrencia, que tiene que leerse solo. El tope rige desde la puerta 1 (plan, 1198 y 1615).
- **Por qué antes de la 3.12.** La 3.12 no admite otra tarea a la vez (plan, 500), y así mide la pila con el lector definitivo.
- **No se relaja el 1,25,** ni se corta una importación en `Cerrando`.
- **La referencia de la 2.1.2 no se puede repetir hoy.** El test no se guardó, y al guardar una entrada dio 312 ms una vez y 647 y 671 otras. Se guarda en `Medidas.kt`; sin eso, 1,33 y 1,23 no son una medida.
- «En arm64 con ART», como pide la revisión, no existe: `medidas-arm64` es una JVM (plan, 1607).
- Las pruebas que exijo están en P-7.

### 4. Las cuestiones b) a e)

- **R90-8 (b): confirmado.** `sucesos[3]` es 1 si la clave se ha envuelto otra vez con más memoria o más pasadas que las del archivo (`sesion.rs:410-419`, `:455`).
- **R90-9 (c): confirmado, con un matiz.** Sin sitio es `ARGUMENTO_INVALIDO`. La fachada lo trata como error interno, sin tocar el archivo, la huella ni los ajustes. No es siempre un error de quien llama: puede pasar de paso, con cuatro operaciones cortadas a la vez, y repetir vale.
- **R90-10 (d): confirmado.** `Sesiones` con métodos, y un solo `static` en la 3.12 con su guarda de fuente. `con` y `con_adjuntos` dan `&Sesion` (B5).
- **R90-11 (e): los dos códigos valen, y se decide ya cómo salen los textos.**
  - **Segunda identidad.** Al crear una, la fachada mira `sesionEstado[9]` con el `mutex` tomado y da `ONLY_ONE_IDENTITY` sin llamar. `ARGUMENTO_INVALIDO` queda de red. No hace falta un detalle.
  - **`YA_NO_ESTA`.** Al mover significa siempre que falta la carpeta: hoy sale `FOLDER_GONE` (`Folders.kt:155`, `:244-245`), y la revisión no lo dice. Al adjuntar, `false` sin texto.

### 5. La línea de la 3.13

**R90-12: falta, y la parte de `sucesos` se corrige.**
- El plan tiene los dos `finally`, el de `sesionDescartar` (289) y el de `acabar` (235-240), pero no dice cuál va dentro.
- «No anunciar `sucesos` hasta confirmar» es demasiado. Solo `papeleraVaciada` y `subida` dependen de que se escriba.
- `costeMantenido` se dice hoy en cuanto la bóveda abre, aunque falle la escritura (oráculo, `VaultStore.kt:648-650`, `:666-670`). Con la regla de la revisión, con el disco lleno dejaría de avisarse. `maestraBuena` vale también con error.

### 6. Quién comprueba

**R90-13: el mismo revisor sobre el diff, y además un `verificador`, una vez y con lista cerrada.** Los dos sobre el *commit* de la ronda; pueden ir a la vez.
- **Motivo.** Es el centro de la parte, y la ronda cambia su tabla. La revisión fue solo de lectura. Los 31 mutantes son del autor, con tests escritos después del código. M2 muestra que un test clave puede quedar verde con el fallo dentro. La puerta 1 llega con la 3.12 y la 3.13 construidas encima.
- **Qué ejecuta:**
  1. **Mutantes,** uno a uno. Cada uno tiene que caer con un test con nombre:
     - soltar la sesión con el cerrojo tomado, en `soltar` y en `reservar_numero`;
     - quitar `tuvo` de `meter` y de `reservar_numero`;
     - quitar `soltado` de `terminar` y de `Libera`;
     - quitar el descarte de R90-2, y dejarlo solo para lo entregado;
     - quitar `entregado = 0`;
     - quitar `pendiente` de `reservar_numero`;
     - quitar cada `sigue()?`;
     - quitar la marca final de `ejecutar`;
     - quitar `borrar_clave` de `bloquear`;
     - `notify_one` en lugar de `notify_all`;
     - dos `DENTRO` separados.
  2. **Un test propio con 4 hilos** y órdenes al azar sobre una tabla: reservar, meter, cambiar, confirmar, descartar, bloquear de las dos formas y soltar. Con plazo. 10 minutos en nativo y 64 semillas en Miri. Comprueba tres cosas:
     - nada sale con `Ok` si `bloquear` ya había vuelto antes de empezar la llamada, salvo lo del guardado en curso;
     - lo entregado se confirma mientras no se descarte ni se suelte;
     - al final la tabla queda vacía.
  3. `scripts/nucleo/fuzz.sh cambios 1500` con el modelo de R90-5.
- **Qué cambia la decisión.** Un mutante vivo: se añade el test antes de unir. Un hilo parado, un resultado tardío o una clave sin borrar tras `Bloqueada` con el turno libre: no se une y vuelve a mí.

---

## Textos para el plan

**P-1. §3.1, línea 176.** Añadir al final del párrafo:

> Si la llamada que los pide falla, el borrador se descarta en ese mismo turno (R90): una llamada que falla deja la bóveda como estaba.

**P-2. §3.2, línea 182.** *Sustituye* a «Abrir solo suelta antes las `Bloqueada` que tengan sesión, el turno libre y ningún número entregado sin confirmar. Nunca suelta una `Cerrando` ni un número reservado: los suelta su propia operación.»:

> Abrir solo suelta antes las `Bloqueada` que ya tuvieron sesión, la conserven o no, con el turno libre y sin ningún número entregado por confirmar (R90). Nunca suelta una `Cerrando` ni un número que aún no ha tenido sesión: los suelta su propia operación. Un número tiene una sesión como mucho.

Y *sustituye* a «Una tercera es `ARGUMENTO_INVALIDO`.»:

> Una tercera, o ningún sitio libre, es `ARGUMENTO_INVALIDO`. La fachada lo trata como un error interno, sin tocar el archivo, la huella ni los ajustes; repetir vale.

**P-3. §3.2, líneas 184 a 190.** *Sustituye* al bloque:

> ```rust
> impl Sesiones {   // la app tiene una sola, un `static` en `jni/sesion.rs`; cada test, la suya (R90)
>     pub(crate) fn con<R>(&self, id: i64, f: impl FnOnce(&Sesion) -> Result<R, Codigo>) -> Result<R, Codigo>;
>     pub(crate) fn con_adjuntos<R>(&self, id: i64, f: impl FnOnce(&Sesion) -> Result<R, Codigo>) -> Result<R, Codigo>;   // solo `sesionAdjuntos`
>     pub(crate) fn con_y_termina<R>(&self, id: i64, f: impl FnOnce(&mut Sesion) -> Result<R, Codigo>) -> Result<R, Codigo>;
>     pub(crate) fn confirmar(&self, id: i64, n: i64) -> Result<(), Codigo>;
>     pub(crate) fn descartar(&self, id: i64, n: i64);         // nunca falla
>     pub(crate) fn bloquear(&self, id: i64, guardando: bool); // nunca espera el turno ni reserva
>     pub(crate) fn soltar(&self, id: i64);                    // espera el turno y borra todo
> }
> pub(crate) enum Marca { Libre, Cerrando, Bloqueada }         // solo avanza
> ```
>
> Un hilo tiene un turno como mucho, de esta tabla o de las de la parte 2: la marca es la misma (R90).

**P-4. §3.2, tabla y párrafos.**
- Línea 200, *sustituye* a «nunca da `BLOQUEADA`»:
  > nunca da `BLOQUEADA`, hasta que ese número se descarta o se suelta
- Línea 204, *sustituye* a «Con la huella, antes de descifrar.»:
  > Con la huella, antes de descifrar. En los dos casos, también al acabar de leer los datos y en cada tramo del sellado (R90).
- Línea 206, *sustituye* a la segunda celda:
  > El borrador se descarta en el mismo turno (R90). El `finally` de la envoltura lo descarta otra vez, y no pasa nada
- Línea 213, *sustituye* a «La usan solo `sesionCambiar`, `sesionCambiarMaestra` (en sus dos tomas del turno), `reemplazarDatosTemporal`, `adjuntoNuevoSellar`, `sesionAdjuntos`, `sesionBorrador` y `sesionConfirmar`; un test de fuente fija la lista.»:
  > La usan solo `sesionCambiar`, `sesionCambiarMaestra` (en sus dos tomas del turno), `reemplazarDatosTemporal`, `adjuntoNuevoSellar` y `sesionBorrador`; un test de fuente fija la lista. `sesionAdjuntos` usa `con_adjuntos`, y `sesionConfirmar`, `confirmar`.
- Línea 215, añadir al final:
  > `sesionDescartar` de ese número lo olvida (R90): confirmarlo después da `CAMBIO_MIENTRAS` con `Libre` y `BLOQUEADA` en lo demás.

**P-5. §3.5, línea 380.** *Sustituye* a «: los primeros, lo que hoy avisan `onCostKept` y `purgedTrash`.»:

> . `costeMantenido` es lo que hoy avisa `onCostKept`. `papeleraVaciada`, cuántas entradas ha quitado `purgedTrash`, y `saltada`, si no la ha vaciado por el reloj. `subida` es 1 si la clave se ha envuelto otra vez con más memoria o más pasadas que las del archivo; pasar de la versión 2 o 3 a la 4 sin subir el coste no cuenta (R90).

**P-6. Tarea 3.11.** Tras la línea 1187, añadir:

> - [ ] **De su revisión (R90):** M1, M2 y B1 a B7, con los arreglos de `director-r90-revision-3.11.md` donde cambian los de la revisión. Antes de unir, el mismo revisor sobre el diff y un `verificador` con la lista de R90-13.

En la línea 1198, añadir al final:

> Al importar se cumple en la 3.11 bis (R90).

**P-7. Tarea nueva, tras la línea 1200.**

> ### Tarea 3.11 bis: leer más deprisa el Base64 de la bóveda (R90)
>
> **Cuándo:** con la 3.11 unida y antes de la 3.12, que mide la pila con este lector. **Archivos:** `formato/base64.rs`, `boveda/json_leer.rs:156-179`, `nucleo/fuzz/src/objetivos.rs`, `nucleo/benches/medidas.rs`, `jvm-check/src/test/kotlin/app/seguridad/medidas/Medidas.kt`; test `JsonBovedaDiferencialTest`.
>
> **Reglas:**
>
> - Solo cambia el texto llano (`de_utf8`): grupos de 4 bytes con una tabla de 256, sin contar el último. El primer grupo con algo que no es del alfabeto, y todo lo que sigue, va al lector de hoy, que sigue decidiendo qué vale. Un texto con escapes va entero por el de hoy.
> - Una sola reserva, del mismo tamaño. Sin `unsafe`, sin crates nuevos y sin instrucciones de un procesador concreto.
> - `leer_como_el_jdk` y `leer_canonico` no cambian: son los de `SG1:` y los demás formatos.
> - Lo que pasa por aquí es público o está cifrado: no pide tiempo constante, y el comentario lo dice. No se usa con un secreto.
>
> - [ ] **Paso 1 (rojo):** la sección `bloqueo` de `Medidas.kt`, con el oráculo: de `lock()` a `key.fill(0)` en las cinco operaciones, con los mismos dos JSON y el mismo coste que `medidas.rs`. Mediana de 20 en los dos lados, en la misma sesión y máquina.
> - [ ] **Paso 2 (rojo):** `por_grupos_es_como_hoy`, contra el lector de hoy: mismos bytes, mismo error, misma capacidad y una reserva. Los 256 valores en cada posición del primer grupo, de uno intermedio, del penúltimo y del último; largos de 0 a 64 con `=` en cada posición; y textos al azar. En `JsonBovedaDiferencialTest`, 5 000 textos buenos y con un carácter cambiado contra `Base64.getDecoder()`. `losTresBase64MalosComoHoy` y `abrir_sin_memoria_en_cada_reserva`, sin tocar.
> - [ ] **Paso 3:** implementar. `json_boveda` compara los dos lectores en los tres textos del archivo; 1 500 s sin fallos.
> - [ ] **Paso 4:** medir en x86_64 y en `medidas-arm64`. Las cinco operaciones, con entradas de 60 KB y de 1 KB, a 1,25 como mucho. Se añade abrir, con la maestra y con la huella, con el bloqueo justo después de mirar la marca antes de descifrar: se apunta, y por encima de 1,25 va al director.
> - [ ] Si importar sigue por encima, el barrido de `cadena()`, en otro *commit* y sin cambiar qué se acepta. Si aun así pasa, al director con las cifras.
>
> **Revisión:** `security-ffi-reviewer`, sobre el diff. **Commit:** «3.0, parte 3: el Base64 de la bóveda, por grupos».

En la línea 489, *sustituye* a `3.11 ────────────────┴→ 3.12`:

> `3.11 → 3.11 bis ─────┴→ 3.12`

**P-8. Tarea 3.12, «Reglas».** Tras la línea 1239, añadir:

> - **Dónde se crea el array de Java (R90).** Los bytes sellados, dentro de `f`, con el turno tomado, y `resultado` también: si no caben, el borrador se descarta ahí mismo. Lo que se lee por `con`, fuera, desde memoria de Rust que se borra; después se mira otra vez la marca y, si ya no es `Libre`, el array se pone a cero y sale `BLOQUEADA`. Una sola función para lo segundo. Tests: `sinMemoriaAlEntregarElBorrador`, con `Libre`, con `Cerrando` y al crear, y que después se puede editar; y `bloquearAlCrearElArrayLoBorra`.
> - Un solo `static` de `Sesiones`, en `jni/sesion.rs` (test de fuente).

**P-9. Tarea 3.12, línea 1242.** *Sustituye* a «Si no se puede lanzar, la clave ya cayó en `bloquear`, y la siguiente apertura suelta el sitio.»:

> Antes de lanzar, apunta la sesión en una cola que no reserva: la enlaza un campo de la propia `SesionBoveda`, y una sola vez aunque se llame dos. Si no se puede lanzar, la clave ya cayó en `bloquear`, y la siguiente `reservar()` vacía la cola, en el hilo del núcleo, antes de pedir número. El núcleo solo recupera por su cuenta las que ya tuvieron sesión: de un número que nunca la tuvo no puede saber si su apertura sigue en marcha (R90). Test `soltarLuegoSinPoderLanzar`: falla solo ese lanzamiento, cinco veces con la maestra mala y cinco con la bóveda abierta y bloqueada; después, abre.

**P-10. Tarea 3.13, «Reglas».** Tras la línea 1282, añadir:

> - **Confirmar o descartar, siempre antes de `soltar` (R90).** El `finally` de `sesionDescartar` va dentro, y el de `acabar`, fuera. Soltado el número, confirmar da `BLOQUEADA` aunque los bytes estén en el disco. `bloquearEnCadaPuntoDeUnGuardado` cubre también abrir e importar.
> - **Qué se anuncia de `sucesos` (R90).** `papeleraVaciada` y `subida` solo son ciertos con el borrador confirmado: antes no se dicen ni se usan. `costeMantenido` se dice si la bóveda ha quedado abierta, una vez por proceso, como hoy, también si el mantenimiento se descartó. `maestraBuena` vale también con error. Ningún aviso nuevo. Test: con el disco lleno y el coste mantenido, el aviso sale.

**P-11. Tareas 3.17 y 3.20.** En la 3.17, tras la línea 1457:

> **Lo que ya no está (R90).** Al mover, `YA_NO_ESTA` es siempre la carpeta: `FOLDER_GONE`, como hoy.

En la 3.20, tras la línea 1502:

> **La segunda identidad (R90).** Al crear una, la fachada mira `sesionEstado[9]` con el `mutex` tomado y da `ONLY_ONE_IDENTITY` sin llamar. El `ARGUMENTO_INVALIDO` del núcleo es la red, sin texto propio. Con su test.

**P-12. Tarea 3.19.** Tras la línea 1489:

> **Los topes (B8 de la 3.11).** El número y después la suma, con la papelera incluida, se miran en el mismo turno que `preparar` y antes de cifrar: `ATTACHMENTS_COUNT_WOULD_PASS` y `ATTACHMENTS_TOTAL_WOULD_PASS`, como hoy. Con `YA_NO_ESTA`, `addAttachment` da `false`, sin texto.

**P-13. §8.2, línea 1615.** *Sustituye* a «(3.11)»:

> (3.11 y 3.11 bis). Al abrir, se apunta

Y en `/home/user/Seguridad/docs/superpowers/plans/2026-12-08-clavero-3.0.md`, línea 498, añadir al final:

> La marca de «un turno por hilo» es la común de `manejador.rs`, no otra (R90).

---

## Condiciones

**Para unir la 3.11:**

| Quién | Qué |
|---|---|
| `implementer`, el mismo de la 3.11 | La ronda: M1, M2, B1 a B7 y los tests y comentarios de la revisión, con R90-1 a R90-6. Cada test nuevo, visto antes en rojo. El modelo de `cambios`, al día |
| El mismo revisor | Solo ese diff. Mira en especial `terminar`, `Libera` y el descarte en `ejecutar` |
| Un `verificador` nuevo | La lista de R90-13, en su copia |
| La sesión | Los textos P-1 a P-13. La lista de `nucleo-rust.md` en los cinco modos y la batería entera, que esta tarea aún no ha pasado |

**Después:**
- **CI.** Se mira cuánto tarda el trabajo que lleva Miri (`build-apk.yml:740`, 60 minutos de tope): esta tarea suma unos 7 y medio. Si pasa de 50, Miri va a un trabajo propio. No se quita ningún test para que quepa.
- **3.11 bis,** unida antes de empezar la 3.12.
- **Puerta 1,** sin cambios: el revisor adversarial sobre la 3.11, la 3.12 y la 3.13, ahora con la 3.11 bis dentro del diff.

---

## Lo que no he podido comprobar

- **Las cifras y los tests del informe:** cargo, Miri, *fuzzing* y medidas son del autor.
- **Que el Base64 por grupos baje de 1,25.** Por las cifras del informe, leer y decodificar son de 370 a 420 ms de 978. Hacen falta unos 60 ms menos con entradas grandes. Lo dirá la 3.11 bis.
- **Cuánto alarga la vida de la clave crear el `byte[]` con el turno tomado,** con 32 MiB y el recolector de ART. Lo dirá el canario de la puerta 1.
- **La pila de las entradas nuevas,** que mide la 3.12.
- **Cuánto margen le queda al trabajo de Miri** en la CI.

---

## Para el registro

> - **Ruling R90 (31-12-2026):** la 3.11 se une con M1, M2 y B1 a B7 arreglados, el repaso del mismo revisor y un `verificador` con lista cerrada (mutantes, cuatro hilos y *fuzzing*). Dos arreglos de la revisión se completan. En M1, `Sitio` lleva `tuvo` y `soltado`, y `soltar` desde el propio turno deja el sitio libre al terminar. Un número que nunca tuvo sesión solo lo puede soltar Kotlin, con una cola que no reserva (3.12): la línea del plan que decía que lo soltaba la siguiente apertura era falsa en ese caso. En B1, una llamada que falla descarta el borrador que haya preparado o entregado, y el `byte[]` de lo sellado se crea dentro del turno; lo que se lee, fuera. Una sola marca de turno por hilo para las dos tablas. Descartar un número lo olvida, y cambia el modelo de `cambios`. Al abrir, la marca se mira también después de leer y en cada tramo del sellado (amplía la §3.2). El Base64 se acelera en la 3.11 bis, antes de la 3.12, con la referencia de la 2.1.2 guardada en `Medidas.kt`; el 1,25 no se relaja. `sucesos[3]`, la tabla llena, `Sesiones` con métodos y los dos códigos, confirmados; al mover, `YA_NO_ESTA` es `FOLDER_GONE`. En la 3.13, confirmar o descartar va antes de `soltar`; solo `papeleraVaciada` y `subida` esperan a confirmar, y `costeMantenido` se avisa como hoy. B8, a la 3.19. Entero: `director-r90-revision-3.11.md`.
