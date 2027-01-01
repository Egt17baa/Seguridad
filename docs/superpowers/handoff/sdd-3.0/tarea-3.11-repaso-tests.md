# Tarea 3.11: repaso de los tests añadidos

## Veredicto: ENTRA CON ARREGLOS (dos, de una línea cada uno)

- M-1, M-2 y B-1 a B-7 están cerrados, salvo un resto de B-3 (R-2).
- No he visto ningún hueco nuevo. Sí un rojo falso posible, que ya estaba en la primera versión y se me pasó (R-1).
- Los dos son de severidad Baja y no tocan el código de producción.

**Método:** solo lectura, no he ejecutado nada. `A:` es `/home/user/clavero-verif/nucleo/src/boveda/sesion/al_azar.rs` y `S:`, `/home/user/clavero-verif/nucleo/src/boveda/sesion.rs`.

---

## Hallazgos nuevos (comprobados por lectura)

### R-1. Baja. La excusa de la maestra confirmada a ciegas tiene una ventana
- **Dónde:** `A:527`, `b.maestra.load() || !b.preparado.load()`.
- **Precondición:**
  1. Un hilo que va a confirmar a ciegas el número `n` lee `maestra` y sale `false`.
  2. Antes de que lea `preparado`, otro hilo prepara y entrega `n` como maestra (`A:410`) y apunta `preparado` (`A:444`).
  3. El primero lee `preparado` como `true`, no apunta `acaban` y confirma. La sesión se acaba sin ninguna razón apuntada.
- **Efecto:** un rojo falso, «no se ha bloqueado». Es la misma causa de las semillas 3020, 101177, 201213 y 303495. Es muy raro: hace falta que el hilo se pare entre dos lecturas seguidas.
- **Arreglo:** leer al revés, `!b.preparado.load(SeqCst) || b.maestra.load(SeqCst)`. `maestra` se apunta siempre antes que `preparado`, así que si `preparado` ya es `true`, `maestra` es la buena.

### R-2. Baja. La excusa de descartar lo que se creaba no se retira nunca
- **Dónde:** `A:572-574`.
- **Qué pasa:** descartar el 1 de una bóveda creada suma en `acaban` aunque ese borrador ya esté confirmado. En ese caso descartar no acaba nada (`S:225-229`), pero desde ahí se perdona cualquier `Bloqueada` sin motivo de ese número. No es raro: `papel_de` da el 1 cuando no hay nada pendiente (`A:708`).
- **Arreglo:** añadir a `crea` la condición `&& !b.confirmado.load(SeqCst)`, leída antes de llamar. Si ya está confirmado, la excusa no hace falta. `acabada` (`A:579`) no cambia, porque con una confirmación `confirman` ya no es 0.

---

## 1. Los arreglos

| | ¿Cierra? | Por qué no abre otro hueco |
|---|---|---|
| M-1 | Sí | `soltar` pone la marca y espera bajo el mismo cerrojo: al verla, ya está esperando |
| M-2 | Sí | Tomar el cerrojo sigue delatando un borrado con él tomado, y la marca no cambia |
| B-1 | Sí | Ver la sección 2 |
| B-2 | Sí | Con `Cerrando`, `pendiente` solo se pone en el turno que borra la sesión (`S:1108-1115`). Si se entregó con `Libre`, bloquear da `Bloqueada` (`S:1226`) |
| B-3 | Menos R-2 | Ver la sección 2 |
| B-4 | Sí | La cabecera dice lo que se repite y lo que no |
| B-5 | Sí | Cae en la primera vuelta, por su motivo |
| B-6 | Sí | `creada` y `preparado` van antes que `dado` |
| B-7 | Sí, con el límite que declara | El plazo de 60 s sobra: 1,3 s en armv7 con qemu |

## 2. B-1 y B-3: ¿la exigencia es la correcta?

### B-1: sí
- `todo_confirmado` (`A:740-753`) exige lo de R90-13: lo entregado que no se ha descartado ni soltado acaba confirmado.
- No da rojos falsos. Un sitio con algo pendiente solo se pierde al soltarlo, y esos se saltan (`A:743`). Si dos hilos confirman a la vez, basta con que a uno le vaya bien.
- **Cómo probarla.** No conozco un mutante natural que solo vea ella, porque `A:551` lo ve antes. Se prueba así:
  1. quitar `&& !s.pendiente` en `S:899`;
  2. quitar para esa prueba la exigencia de `A:551`;
  3. correr `cuatro_hilos`. Espero rojo en `A:750`, «se ha perdido».

### B-3, `acaban`: sí
- Una confirmación solo acaba la sesión si sale bien y es de una maestra. Retirar la excusa en los demás casos (`A:530-533`) no deja a nadie sin la suya, y `maestra` ya está puesta cuando la confirmación sale bien.
- **Mutante sencillo:** `S:1169`, `let acabada = s.acabada || n > s.ultimo;`. Confirmar un número que no existe acabaría la bóveda.
  - Con `1c256fc8` espero rojo: «no se ha bloqueado» o «sigue: Bloqueada».
  - Con `cfa566d1` espero verde en `cuatro_hilos`, porque la excusa se quedaba puesta.

### B-3, las otras dos: correctas
- **`!antes.todo` en `es_suya`** (`A:263`): hoy es una segunda red. Una sesión `Bloqueada` tiene la clave a cero, y eso ya lo veía `A:271`. No hace falta un mutante.
- **`entregar` sin entrar** (`A:500-503`): un mutante que dé un `Bloqueada` de más también lo ven `cambiar` y `leer`. No hace falta uno propio.

## 3. Los seis rojos
- **La explicación cuadra con el código en los tres casos.** Ninguno apunta a un fallo de la tabla.
  - **11:** usar una entrada de una bóveda vacía da `None` (`/home/user/clavero-verif/nucleo/src/boveda/cambios.rs:388-390`), y `prepara` lo convierte en `Interno`.
  - **13:** descartar un número que aún no existe no hace nada, así que no puede contar como descartado.
  - **Los otros cuatro:** confirmar otra maestra acaba la sesión (`S:220`, `S:1175-1177`).
- **Para esos cuatro, la prueba es indirecta,** como dice el autor: ha reproducido la causa con otras semillas, no aquellos casos. Me basta.
- **¿Son justo las excusas que hacen falta?** Sí, con R-1 y R-2.
- **Queda una algo ancha, que acepto:** descartar un número que aún no existe deja `descartan` puesto (`A:573`), y después se perdona que ese borrador no se confirme. Solo pasa con los pocos números elegidos a ciegas, y no resta detección apreciable.

---

## Para unir
1. R-1 y R-2.
2. Repetir la suite, los 600 s en nativo y el mutante de `S:1169`. La prueba de B-1, una vez. Las 64 semillas de Miri no hace falta repetirlas: solo cambian dos apuntes.
3. Si los arreglos son literalmente esas dos expresiones, basta con que la sesión compruebe el diff. No necesito otra vuelta.
4. `cfa566d1` y `1c256fc8` entran juntos, con ese arreglo encima.

## Cierre
- **Archivos y cambios:** ninguno. **Pruebas ejecutadas:** ninguna; las cifras son del autor.
- **Riesgos:** ninguno nuevo. Sin medir, aarch64 con qemu.
- **Decisiones pendientes:** ninguna.

### Revisión experto-seguridad-cripto
- «Guardar y bloquear» ya se prueba con cuatro hilos y con la marca de verdad. Que la clave caiga al entregar se exige en cada entrega (`A:304-309`, `A:458`).

### Revisión Doctor Rust PhD
- Sin `unsafe` ni dependencias nuevas. El contador `acaban` no puede bajar de cero: cada resta sigue a su propia suma (`A:528-533`).
