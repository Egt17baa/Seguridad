# Clavero 3.0, parte 0: medidas

## El coste del asignador que pone a cero (R-6, tarea 0.3)

`cargo bench --locked --bench asignador` (`nucleo/benches/asignador.rs`, perfil de *release*), 8-12-2026, en el contenedor de la nube (linux-x86_64, 4 CPU Intel Xeon). Un millón de reservas y liberaciones seguidas del mismo tamaño, escribiendo un byte en cada bloque:

| Tamaño | `System` | `AsignadorQueBorra` | Relación |
|---|---|---|---|
| 64 B | 6,5 ns | 7,1 ns | 1,10× |
| 64 KiB | 16,1 ns | 1 125,1 ns | 70× |

Lectura:
- En bloques pequeños, que son casi todos los del núcleo, el coste es de un 10 %.
- En bloques grandes, el coste es el de escribir 64 KiB de ceros (unos 1,1 µs, a unos 58 GB/s, con el bloque en la caché). `System` no toca la memoria al liberarla, así que la relación es grande, pero el tiempo por bloque sigue siendo de microsegundos. Un archivo de 256 MiB que pase entero por el núcleo costaría del orden de 5 ms más al liberarse, frente a la derivación de la clave (Argon2id, cientos de ms).
- Es una medida en x86_64 de servidor; en el móvil (ARM) será más lenta en proporción a su ancho de banda de memoria. Se vuelve a medir con la bóveda en Rust (parte 3), si hiciera falta.
