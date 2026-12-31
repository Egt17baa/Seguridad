# Tarea 3.11: arreglos de los tests añadidos

## Resultado: arreglados M-1, M-2 y B-1 a B-7, sin ningún rojo

- **M-2 no destapa ningún fallo del código.** «Guardar y bloquear» con `Cerrando` ya se ejercita con cuatro hilos, y sale bien.
- **Los nueve hallazgos eran ciertos.** No he dejado ninguno sin hacer.
- **Mi primer informe daba por probado más de lo que probaba:** sus 683 289 vueltas nunca pasaron por `Cerrando` ya entregado. Las de esta ronda sí.
- **Entrega:** *commit* `1c256fc8`, encima de `cfa566d1`, en `local/verif-3.11`. Sin coautores y sin subir nada. Solo cambia `nucleo/src/boveda/sesion/al_azar.rs` (173 líneas más, 99 menos); el código de producción no se toca.

`A:` es `/home/user/clavero-verif/nucleo/src/boveda/sesion/al_azar.rs` y `S:`, `/home/user/clavero-verif/nucleo/src/boveda/sesion.rs`.

## Qué he cambiado

| | Comprobado antes | Arreglo |
|---|---|---|
| **M-1** | Con `sleep(200 ms)` delante de `soltar` sale `left: Ok(()), right: Err(Bloqueada)`, como decía la revisión | `A:1096`: espera a la marca `Bloqueada` |
| **M-2** | Con `S:1161` cambiado a `== Bloqueada`, `cuatro_hilos` salía verde en 30 s | `A:357`: el aviso solo toma y suelta el cerrojo. Comentario corregido |
| **B-1** | Leído | `A:72` y `A:740`: al final, todo lo entregado sin descartar ni soltar tiene que estar confirmado, siga o no su número en la tabla |
| **B-2** | Leído. El código lo cumple | `A:304`: `Cerrando` con algo pendiente exige que no haya sesión. Se mira en cada entrega |
| **B-3** | Leído | `acaban` es un contador y la excusa se retira (`A:532`). `es_suya` exige no entrar tras un bloqueo total (`A:263`). `entregar` pide una razón si no ha entrado (`A:500`) |
| **B-4** | Leído | `A:153`: un generador por hilo y paso. La cabecera dice qué repite la semilla y qué pasa con el filtro en Miri |
| **B-5** | Caía a los 60 s, por plazo | `A:1133`: mira el borrador en cada vuelta. Ahora cae al momento, con «lo ha descartado» |
| **B-6** | Leído. No lo he reproducido | `A:373`: `creada` y `preparado` se apuntan antes que `dado` |
| **B-7** | Leído | `A:1054`: el hilo avisa justo antes de llamar. Queda una sola vuelta, porque las dos eran la misma. `bloquear_a_mitad…` tiene plazo. El registro va a `nucleo/target/al-azar.txt` |

## Pruebas repetidas

| Prueba | Resultado |
|---|---|
| `cargo fmt --check` y clippy, con y sin `--all-features` | Limpios |
| `cargo test --locked` | 340 de la biblioteca y los de integración, en verde |
| `cuatro_hilos`, `CLAVERO_AZAR_SEGUNDOS=600` | 504 485 vueltas desde la semilla 20 000 000, 600,01 s, 0 fallos |
| Miri con `CLAVERO_AZAR_SELLA=1` | Semillas 1 a 64, de 22 a 60 s cada una (37 de media), 0 fallos |
| Los 9 tests, 100 pasadas de cuatro en cuatro, con la máquina a una carga de 8 a 15 | 0 rojos |

**El camino de M-2 se recorre de verdad.** Con un contador temporal, en 3 675 vueltas hubo 1 798 confirmaciones buenas con `Cerrando`, algo pendiente y sin sesión: una cada dos vueltas.

**Cuánto tarda el archivo:**
- **Miri:** 34 s, sin sellar, como en la CI.
- **armv7 con qemu** (`--release`, como la CI): 6,9 s. `cuatro_hilos` tarda 2,5 s y `bloquear_a_mitad…`, 1,3 s, muy lejos de su plazo de 60 s. Diez pasadas, ninguna roja.

Miri y el nativo largo no han coincidido.

## Mutantes

| Mutante | Lo tumba `cuatro_hilos` | Test dirigido |
|---|---|---|
| **`S:1161`, solo `Bloqueada` (M-2)** | Sí, semilla 5000001: «el 2, entregado, da `Err(Bloqueada)`» | Seis del autor, entre ellos `la_clave_cae_al_entregar` |
| **`S:1115`, la marca de antes de `f` (B-2)** | Sí, semilla 5000043: «sigue tras entregar» | `la_clave_cae_al_entregar` y `abrir_no_suelta_la_que_guarda`, del autor |
| P2, P3, P9, P10, P23, P27, P35, Q44 | Sí, los ocho | Sí, el suyo |
| Q38 | No, como antes: esa orden no está en el test de hilos | `descartar_dentro_de_un_turno_no_hace_nada`, ya por su motivo |

La suite del autor sigue sin ver los nueve míos. Como el aviso ha cambiado, repetí también los tres que borran con el cerrojo tomado (`soltar`, `reservar_numero` y `terminar`): `cuatro_hilos` los sigue tumbando, por plazo.

## Los seis rojos de la primera vuelta

- **11:** el test marcaba como usada la entrada «a» en una bóveda recién creada y vacía. No había nada que cambiar y salía `Interno`. Ahora, si está vacía, añade una entrada.
- **13:** un descarte pedido antes de que existiera ese borrador lo daba por descartado, y la limpieza final lo dejaba puesto. Ahora solo cuenta el que existía.
- **3020, 101177, 201213 y 303495:** los cuatro, por lo mismo. Un hilo confirmaba a ciegas un número que después resultó ser el de otra maestra. Eso acaba la sesión, y no estaba apuntado como razón de `Bloqueada`. Ahora se apunta.

**Cómo lo he demostrado.** En nativo, una semilla no repite el reparto, así que no puedo volver a esos cuatro casos exactos. Quité ese apunte y añadí uno que dice si se confirmó a ciegas una maestra. Salieron seis rojos en seis pasadas, y en los seis era así (semillas 106678, 202101, 312071, 401726, 502689 y 600627).

## Lo que no he podido comprobar
- **B-1 y B-3** no tienen un mutante propio que solo vea la exigencia nueva: los he comprobado leyendo.
- **`bloquear_mientras_confirmar_espera_el_turno`** todavía puede quedar verde sin llegar a esperar, si el hilo tarda más de 100 ms entre avisar y llamar. No da rojos falsos, y `cuatro_hilos` también tumba ese mutante. El comentario lo dice.
- **aarch64 con qemu:** no lo he medido.
- **No he repetido** el resto de los mutantes, el *fuzzing* ni la `.so`: el código de producción es el mismo.

## Cierre
- **Limpieza:** `git status --short` está limpio en mi copia y en `/home/user/Seguridad`. He borrado lo compilado.
- **Riesgos:** ninguno nuevo.
- **Decisiones pendientes:** si entran `cfa566d1` y `1c256fc8`, juntos.

### Revisión experto-seguridad-cripto
- Con `Cerrando` y los bytes ya entregados, la sesión y su clave ya no están. Ahora se exige en cada entrega, con cuatro hilos.
- Un guardado ya entregado se confirma siempre, salvo que se descarte o se suelte.

### Revisión Doctor Rust PhD
- Sin `unsafe` ni dependencias nuevas. Miri no ve carreras ni memoria mal usada en 64 semillas con el camino nuevo activo.
