# Clavero 3.0, parte 0: medidas

## El coste del asignador que pone a cero (R-6, tarea 0.3)

`cargo bench --locked --bench asignador` (`nucleo/benches/asignador.rs`, perfil de *release*), 8-12-2026, en el contenedor de la nube (linux-x86_64, 4 CPU Intel Xeon). Un millón de reservas y liberaciones seguidas del mismo tamaño, escribiendo un byte en cada bloque:

| Tamaño | `System` | `AsignadorQueBorra` | Relación |
|---|---|---|---|
| 64 B | 6,5 ns | 7,1 ns | 1,10× |
| 64 KiB | 16,1 ns | 1 125,1 ns | 70× |

Lectura:
- En bloques pequeños, que son casi todos los del núcleo, el coste es de un 10 %.
- En bloques grandes, el coste es el de escribir 64 KiB de ceros (unos 1,1 µs, a unos 58 GB/s, con el bloque en la caché). `System` no toca la memoria al liberarla, así que la relación es grande, pero el tiempo por bloque sigue siendo de microsegundos. Un archivo de 256 MiB no cabe en la caché: se pone a cero al ancho de banda de la memoria principal (en un móvil, del orden de 10 a 30 GB/s), así que costaría del orden de 10 a 30 ms más al liberarse (corrección del Minor 9 de la revisión de la rama, que señaló que los 5 ms de antes eran con el bloque en la caché), frente a la derivación de la clave (Argon2id, cientos de ms).
- Es una medida en x86_64 de servidor; en el móvil (ARM) será más lenta en proporción a su ancho de banda de memoria. Se vuelve a medir con la bóveda en Rust (parte 3), si hiciera falta.

## El tamaño del APK (R-10, tarea 0.10)

`./gradlew :app:assembleRelease -PfirmaDePrueba=true`, 8-12-2026, en el contenedor de la nube: la rama (`cdae9f8`) frente a `main` en `8cf53f0` (la 2.1.3, el mismo código que la 2.1.2 salvo el foco de «Buscar»). La CI lo vuelve a medir en el PR con el APK firmado.

| | 2.1.3 | Parte 0 | Diferencia |
|---|---|---|---|
| APK entero | 3 369 958 B | 4 703 314 B | +1 333 356 B (+40 %) |
| `lib/arm64-v8a/libclavero_nucleo.so` | — | 465 992 B | +455 KiB |
| `lib/armeabi-v7a/libclavero_nucleo.so` | — | 312 564 B | +305 KiB |
| `lib/x86_64/libclavero_nucleo.so` | — | 516 024 B | +504 KiB |

Lectura:
- Las tres `.so` van **sin comprimir** en el APK (`unzip -lv`: tamaño y tamaño comprimido iguales), alineadas para cargarse sin extraerlas; suman 1 294 580 B. El resto de la diferencia (unos 38 KiB) son los textos de licencias nuevos (`llvm-ndk.txt`, `unicode-3.0.txt`, `mit-rust.txt`) y el código Kotlin del núcleo.
- En un móvil solo cuenta su ABI: con el AAB de Google Play, cada móvil recibe una sola `.so` (+455 KiB en arm64). El APK de GitHub lleva las tres.
- Comprimidas con gzip -9 serían 212, 184 y 224 KiB: lo que cuesta la descarga si la tienda comprime.
- La mayor parte es la biblioteca estándar para las trazas de un *panic* (`addr2line`, `gimli`, `miniz_oxide`, `object` y `rustc_demangle`). Es un punto para la parte 7 (perfil con `panic = "abort"` o sin trazas, si no rompe el foco 1), no un problema de la parte 0.

## El tiempo de `jvm-check`

`./gradlew -p jvm-check test`, una vez cada uno, en el mismo contenedor y con dos revisores leyendo el repositorio a la vez (medida orientativa, con ruido):
- la rama, con `--rerun-tasks` y la caché de Gradle caliente: 151 s, 2 764 tests;
- `main` (2.1.3), en un *worktree* nuevo (compila todo desde cero): 266 s.

La rama añade la tarea `cargoHost` (la `.so` de linux, incremental: segundos si no cambia `nucleo/`) y los tests del puente, del oráculo y de licencias. No se ve un coste que importe; se vuelve a mirar en la CI del PR.
