# Tarea 3.11: revisión de los tests añadidos

## Veredicto: ENTRA CON ARREGLOS

- Los ocho tests dirigidos llegan a su punto y caen por su motivo. Uno cae solo por plazo, y en dos queda una dependencia del reloj.
- **Hay que arreglar antes de unir dos defectos de los tests:**
  - **M-1:** un test puede dar un rojo falso en una CI cargada.
  - **M-2:** el instrumento del test de cuatro hilos cambia el estado que mide.
- Ninguna excepción de los apuntes tapa a la vez todo lo de una regla de R90-13. Tres son más anchas de lo necesario (B-1 a B-3) y se estrechan con pocas líneas.
- Nada de esto llega a la `.so`.
- No he visto ningún fallo del código de producción.

**Método:** solo lectura, no he ejecutado nada. `A:` es `/home/user/clavero-bloque/nucleo/src/boveda/sesion/al_azar.rs` y `S:` es `/home/user/clavero-bloque/nucleo/src/boveda/sesion.rs`.

---

## Defectos comprobados (por lectura)

### M-1. Media. `soltar_vuelve_con_todo_borrado` puede fallar sin que haya fallo
- **Dónde:** `A:1022-1030`.
- **Qué pasa:** el comentario de `A:1026` dice «si no llega, sale igual», y no es cierto. Si en 50 ms el hilo `suelta` aún no ha llamado a `soltar`, `lee` termina con la marca `Libre` y devuelve `Ok(())` (`S:1103-1118`). `A:1030` exige `Err(Bloqueada)`, y sale rojo.
- **Precondición:** un hilo recién creado que tarda más de 50 ms en arrancar. Es raro, pero la suite corre ocho veces en el trabajo `nucleo`, dos de ellas en qemu.
- **Arreglo:** cambiar el `sleep` por esperar a que la marca sea `Bloqueada`, como ya hace `S:3083-3085`. `soltar` pone la marca y se queda esperando bajo el mismo cerrojo (`S:1256-1264`). Así el test llega siempre a su punto y no depende del reloj.
- **Para verlo:** poner `sleep(200 ms)` delante de `t.soltar(id)` en `A:1023`. Espero `left: Ok(()), right: Err(Bloqueada)`.

### M-2. Media. El aviso de borrado cambia la marca, y el test nunca ve `Cerrando` tras entregar
- **Dónde:** `A:327-331`. El comentario dice «no cambia nada».
- **Qué pasa:**
  1. Con `Cerrando`, al entregar, `ejecutar` pone `pendiente = true` y suelta la sesión (`S:1108-1115`, `S:824`).
  2. Al soltarse, el aviso llama a `t.bloquear(id, true)`.
  3. Como hay algo pendiente, `S:1226-1230` elige `Bloqueada`, y la marca sube de `Cerrando` a `Bloqueada`.
  4. En producción se queda en `Cerrando`; lo fija `S:3209`.
- **Qué deja sin probar con cuatro hilos:**
  - confirmar lo entregado con `Cerrando` y sin sesión, que es el camino normal de «guardar y bloquear»;
  - la rama `S:1059-1062` con esa marca;
  - que ese sitio siga ocupado hasta que alguien lo bloquee del todo o lo suelte.
- **Ejemplo de lo que tapa:** cambiar `S:1161` a `sitio.marca == Marca::Bloqueada` daría un guardado perdido. Hoy lo ve `la_clave_cae_al_entregar`, del autor, pero el de cuatro hilos no puede verlo.
- **Arreglo:** que el aviso solo tome y suelte el cerrojo (`drop(t.tomar())`). Sigue delatando un borrado con el cerrojo tomado, y no toca la marca. Hay que corregir también el comentario.
- **Para verlo:** con ese mutante, `cuatro_hilos` debería salir verde hoy y rojo tras el arreglo.

### B-1. Baja. Un guardado perdido queda perdonado en dos casos
- **Con dos confirmaciones** (`A:510-512`): si `confirman > 1`, cualquier error vale, aunque ninguna de las dos haya salido bien.
- **Con el sitio perdido** (`A:703`, `A:711-717`): al final solo se confirman los números que siguen en la tabla. Si una entrega pendiente perdió su sitio y nadie la confirmó durante la vuelta, no se nota.
- **Arreglo:**
  - apuntar en `Papel` que se empezó a confirmar con `en_kotlin` ya puesto. Al final, para todos los números de `1..=ultimo`, exigir `confirmado`, `descartan` o `sueltan`;
  - confirmar también los pendientes de los números que ya no están y no se han soltado.

### B-2. Baja. Una clave viva en `Cerrando`, ya entregado, no se ve
- **Dónde:** `A:290-295` y `A:431`.
- **Qué pasa:** `ha_entregado` solo mira que la sesión haya caído si `antes.algo`, y `mira` da por buena cualquier clave viva con `Cerrando`. Si el bloqueo llega durante el turno y el código devolviera la sesión a su sitio, nadie lo vería: los `CambioMientras` posteriores se perdonan (`A:408`) y el final la limpia.
- **Hoy lo cubre** la segunda mitad de `la_clave_cae_al_entregar` (`S:3211-3221`).
- **Arreglo:** exigir en `mira` que `Cerrando` con `pendiente` implique que no hay sesión, y llamarla siempre desde `ha_entregado`. Por lo leído, el código lo cumple siempre.

### B-3. Baja. Otras excepciones demasiado anchas
- **`acaban`** (`A:491-493`): se pone al confirmar cualquier número que no se sabe preparado, y no se quita.
  - `papel_de` da el 1 cuando no hay nada pendiente (`A:669`), y en una bóveda abierta el 1 no existe nunca (`S:1350`).
  - Desde ahí, un `Bloqueada` sin motivo en ese número queda perdonado (`A:261`). No afecta a las tres reglas de R90-13.
  - Arreglo: retirar la excusa si la confirmación no ha salido bien, con un contador en vez de un booleano.
- **Entrar tras un bloqueo total:** en `cambiar`, `entregar`, `panico` y `soltar_dentro` solo se nota si sale `Ok`. Arreglo: exigir `!antes.todo` en `es_suya` (`A:242-251`).
- **`entregar` sin nada que entregar** (`A:467-471`): acepta cualquier error. Un `Bloqueada` debería pedir `causa()`.

### B-4. Baja. La semilla no repite las órdenes en nativo
- **Dónde:** lo afirma `A:6-7`.
- **Qué pasa:** cada hilo tira de un solo generador, y cuántas veces tira depende de cómo salga cada llamada (`A:388`, `A:395`, `A:420`, `A:654-659`). En cuanto un resultado cambia, cambian todas las órdenes siguientes.
- **Arreglo:** un generador nuevo por orden, sacado de la semilla, el hilo y el número de orden (`A:779`). Aun así, la bóveda elegida depende de `ultimo`: hay que decirlo en el comentario.
- **En Miri sí se repite,** pero con la misma orden entera. Un rojo de la CI sale de `--lib boveda::`, y con el filtro `cuatro_hilos` de `A:14` el reparto puede ser otro. Conviene decirlo ahí.
- **La semilla sale siempre:** con un fallo, con un hilo parado y con un `expect` interno (`A:826-827`).

### B-5. Baja. `descartar_dentro_de_un_turno_no_hace_nada` cae solo por plazo
- **Dónde:** `A:1054-1061`.
- **Qué pasa:** con Q38, la primera vuelta (`otra`) ya descarta el borrador, pero no se mira. La segunda se espera a sí misma, y el test acaba a los 60 s con «bloqueado». La tabla del informe lo dice; el test, no.
- **Arreglo:** tras cada vuelta, exigir `t.con_y_termina(id, |s| Ok(s.borrador())) == Ok(n)`. Cae al momento y por su motivo.

### B-6. Baja. Un orden de apuntes que puede dar un rojo falso
- **Dónde:** `A:344-350`. `dado` se pone antes que `creada`.
- **Qué pasa:** otro hilo que elija ese número entre las dos líneas lo toma por una bóveda ya guardada. Si además se ha bloqueado con `guardando`, `leer` puede fallar con «se lee tras bloquear». Y `descartar` del 1 no apuntaría `acaban`.
- **Probabilidad:** ínfima, son nanosegundos y varios hilos a la vez. No salió en 683 289 vueltas.
- **Arreglo:** guardar `creada` y `papeles[1].preparado` antes de `dado`.

### B-7. Baja. Plazos y detalles
- **`bloquear_mientras_confirmar_espera_el_turno`** (`A:985-986`): si `confirma` no llega a esperar en 100 ms, queda verde sin probar nada. No da rojos falsos, y P27 también lo tumba el de cuatro hilos. Mejora: que el hilo avise justo antes de llamar, y contar los 100 ms desde ahí.
- **Las dos vueltas de ese test son la misma:** con algo pendiente, `guardando` da `Bloqueada` igual (`S:1226-1230`).
- **`bloquear_a_mitad_de_confirmar_y_de_descartar`** (`A:891`, `A:918`) no tiene plazo: si `confirmar` se parara, la suite se quedaría colgada sin decir dónde. Sirve `sin_bloqueo`, midiendo antes cuánto tarda en armv7 con qemu.
- **`A:835-842`** escribe en un nombre fijo de la carpeta temporal común. Solo pasa con `CLAVERO_AZAR_SEGUNDOS`, nunca en la CI. Mejor en `target/`.

---

## 1. Los ocho dirigidos

| Test | Mutante | Cómo cae | ¿Verde sin llegar? |
|---|---|---|---|
| `bloqueada_no_se_lee_ni_para_nada` | P3 | `A:862`, la lectura ha corrido | No |
| `la_que_no_entra_se_borra_sin_el_cerrojo` | P2 | `A:884`, `try_lock` falla | No: si el aviso no corre, también cae |
| `bloquear_a_mitad_de_confirmar_y_de_descartar` | P9, P10 | `A:928`, sigue con su clave | No: exige haber llegado a mitad (`A:931`) |
| `reservar_no_quita_la_que_esta_en_uso` | P23 | `A:946`, el sitio ya no es suyo | No |
| `bloquear_mientras_confirmar_espera_el_turno` | P27 | Da `Bloqueada` en vez de `Ok` | **Sí**, con la máquina cargada (B-7) |
| `soltar_vuelve_con_todo_borrado` | P35 | «ha vuelto antes» | **Sí**; y en ese caso el código bueno da rojo (M-1) |
| `descartar_dentro_de_un_turno_no_hace_nada` | Q38 | Solo por plazo (B-5) | No |
| `confirmar_el_cero_no_vale` | Q44 | `A:1080`, da `Ok` | No |

## 2. El test de cuatro hilos frente a R90-13

| Regla | ¿La exige? |
|---|---|
| Nada sale con `Ok` tras volver `bloquear`, salvo el guardado en curso | Sí (`A:258-259`), y las lecturas ni empiezan |
| Lo entregado se confirma si no se descarta ni se suelta | Sí con una sola confirmación; con dos, B-1. Con `Cerrando` real, no (M-2) |
| La tabla queda vacía | Sí; la mitad de las vueltas, sin llamar a `soltar` |
| Las cuatro órdenes del repaso | Sí, todas |
| `sin_borrar()` igual al acabar | Sí, sumando los hilos (`A:798-801`) |
| Con plazo | Sí, 60 s por vuelta (`A:815`) |

- **Los seis rojos:** el archivo no cuenta qué se corrigió en cada uno. He revisado las excusas que quedan, no las seis correcciones.
- **Las demás excusas son justas:** `descartan` y `sueltan` al confirmar, y `algo` separado de `todo` para el guardado en curso.

## 3. La CI
- `cuatro_hilos` no tiene ninguna exigencia que dependa del reloj, salvo su plazo, y sobra margen.
- Los 36 s de Miri caben: 42 minutos de 60, por debajo de los 50 que pone R90 para separar Miri.
- **Sin medir:** lo que tarda el archivo en aarch64 y armv7 con qemu.

## 5. La `.so`
- `S:3417-3418` lleva `#[cfg(test)]`, que ninguna *feature* activa.
- Todos los ayudantes están también en módulos `#[cfg(test)]`: `S:1271`, `/home/user/clavero-bloque/nucleo/src/asignador.rs:285` y `/home/user/clavero-bloque/nucleo/src/manejador.rs:245`.
- El diff no cambia visibilidades, dependencias ni código de producción.

---

## Vectores teóricos
- «Nunca ha llegado a mitad» (`A:931`) podría salir en una máquina de un solo procesador. Con varios y 100 intentos, no lo espero.

## Qué hacer para unir
1. Arreglar M-1 y M-2, y B-1 a B-7, que son pequeños.
2. Los arreglos cambian los apuntes, así que hay que repetir:
   - la suite;
   - `CLAVERO_AZAR_SEGUNDOS=600 cargo test --locked --lib -- cuatro_hilos`, sin fallos;
   - las 64 semillas de Miri con `CLAVERO_AZAR_SELLA=1`;
   - los nueve mutantes, más el de `S:1161` (M-2) y el de `S:1115` con la marca de antes de `f` (B-2). Los dos últimos tienen que caer también en `cuatro_hilos`.
3. Si tras M-2 sale un rojo nuevo, no darlo por un apunte sin mirarlo: esa combinación no se ha ejercitado nunca con cuatro hilos.

## Cierre
- **Archivos y cambios:** ninguno. **Pruebas ejecutadas:** ninguna.
- **Riesgos:** el código de producción no cambia. Sin M-2, la 3.12 se construye con el camino de «guardar y bloquear» probado solo en un hilo.
- **Decisiones pendientes:** ninguna para el dueño ni para el director.

### Revisión experto-seguridad-cripto
- La clave a cero con `Bloqueada` y el turno libre se exige bien (`A:290-293`). Falta `Cerrando` ya entregado (B-2).
- Los datos y las claves son inventados, y los mensajes de fallo solo llevan números y códigos.

### Revisión Doctor Rust PhD
- Sin `unsafe` ni dependencias nuevas. Los apuntes usan `SeqCst`. El único orden mal puesto que he visto es el de B-6.
- Un *panic* de una exigencia dentro de un turno pasa por `Turno::drop` y no deja parados a los demás hilos.
