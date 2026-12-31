# Repaso del cierre de la 3.10 (`f5656901` y `735428d1`)

**Veredicto: se une con arreglos.** Son dos, bajos y pequeños (B-1 y B-2). La lógica es la de la 2.1.2 y `ajustar` no cambia. Solo he leído: no he ejecutado nada, y las cifras de memoria y tiempo son cálculo mío.

Rutas, salvo que se diga otra cosa, bajo `/home/user/clavero-parte-3r/nucleo/src/boveda/`. El oráculo es `/home/user/clavero-parte-3r/app/src/test/java/app/seguridad/oraculo/vault/`.

## Las tres preguntas de R87

**1. ¿`ajustar` da lo mismo? Sí, por lectura.**
- Con `pasar = false`, `Recorte::elegir` (`limites.rs:236-282`) es el código de antes, en el mismo orden: contar, reservar, medir, sumar, organización, quitar viejas.
- Después siguen igual los pasos y su prioridad: `comprobar_organizacion`, el límite de la entrada y el de la bóveda (`:137-144`).
- `conservadas[sitio]` no se sale: la lista mide siempre lo que `orden` (`:476-517`).
- El tamaño que recibe `limite_de_ficha` es el mismo, `tamano - fecha` (`:267`).
- `ajustar_no_pasa_las_contrasenas_antiguas` (`:1319`) fija que no cuente la lista antigua.

**2. ¿Alguna reserva sin `reservar`? No.**
- `medidas`, `viejas` y `tramos` se reservan justas (`:248-252`, `:317-324`), así que los `poner` de `anadir` no crecen.
- El historial nuevo se reserva con la cuenta exacta (`:190-193`).
- Las copias van por `copiar_sin_antiguas` y `Texto::de`, que reservan.
- `retain` y `sort_unstable_by_key` no reservan.

**3. ¿Queda algo sin borrar? Ningún texto, tampoco si falla a mitad.**
- La ficha de trabajo, la versión a medias y el historial a medias son valores propios: `?` los suelta. `Texto` los pone a cero, y el asignador también.
- La contraseña que `con_la_antigua` sustituye se borra al asignar (`:219`).
- Lo ya convertido se queda en `datos`, que suelta quien llama (R87-1 g).
- Sale de los tipos. Ningún test mira los borrados tras un fallo de `pasar_a_version_4`.
- Tras `retain` queda en el sitio sobrante del `Vec` una copia de estructuras (punteros y fechas, sin textos) hasta que se suelta. Ver B-1.

## Defectos comprobados (por lectura)

### B-1 (Baja). Un historial propio recortado conserva todo su sitio mientras la bóveda siga abierta
- **Dónde:** `limites.rs:178-183`. `retain` quita versiones, pero no encoge el `Vec`, que `leer_datos` reservó para todas (`json_leer.rs:1071`).
- **Precondición:** una copia de la versión 2 o 3 hecha a mano, con historial propio de muchas versiones mínimas. `comprobar_forma` admite 10 000 por entrada y 262 MiB en total (`forma.rs:18`, `:24`).
- **Cuánto:** una versión ocupa unos 85 bytes de JSON y unos 550 en memoria (la `Entrada` son 592, según el plan). Con 24 MiB, unas 29 entradas de 10 000 versiones:
  - quedan 20 por entrada, es decir, 580 versiones;
  - siguen reservados unos 150 MiB, vacíos, hasta bloquear;
  - la copia se importa: nada de `checkCopyData` la rechaza.
- **Frente al oráculo:** `fittedHistory` hace una lista nueva (`VaultLimits.kt:140`) y la vieja se recoge.
- **Impacto:** solo memoria, sin fuga ni corrupción. Hace falta importar una copia ajena.
- **Mitigación mínima:** si se ha quitado alguna, pasar las que quedan a un `Vec` nuevo reservado con `reservar` y soltar el viejo, que así se borra. Solo se mueven estructuras, no se copian textos. Respeta R87-1 (e), porque no es `shrink_to_fit`.
- **Test:** `capacity() == len()` en las dos entradas de `recorta_en_el_sitio`. La cuenta exacta pasará de 98 a 99.

### B-2 (Baja). Nada comprueba que `pasar_a_version_4` use el tope de 24 MiB
- **Dónde:** `limites.rs:166-168`.
  - El puente de pruebas llama a `pasar_a_version_4_a` y pone `BOVEDA` por su cuenta (`/home/user/clavero-parte-3r/nucleo/src/jni/mod.rs:844`). `pasarUnaCopiaDeVeinticuatroMegas` no pasa, pues, por la función que usará `importar`.
  - Los tests de Rust que sí la llaman no llegan a 24 MiB; el mayor son unos 2 MiB (`:1401`).
- **Cambio que vive:** `pasar_a_version_4_a(datos, usize::MAX)`.
- **Consecuencia si se rompiera:** `checkCopyData` rechazaría copias que la 2.1.2 recorta e importa.
- **Mitigación mínima:** en `probar_reglas`, con `tope == 0`, llamar a `pasar_a_version_4`. El diferencial de 24 MiB ya lo caza. Los tests de `importar` de la 3.11 también lo cubrirían, pero más tarde.

## Los cuatro puntos

**1. La conversión frente a `upgraded` (`Vault.kt:357-367`): igual.**

| Qué | Núcleo | Resultado |
|---|---|---|
| Condición | `sin_pasar`, `:205`: sin historial y con lista, sin mirar el tipo | Igual que `Vault.kt:359` |
| Orden y fecha | El de la lista, con `guardada = changedAt` | Igual |
| Lo que lleva la versión | La ficha sin lista, historial ni adjuntos, con esa contraseña | Igual que `base` (`:362`) |
| Lista antigua | Se conserva | Igual |
| Historial propio | No se añade nada, tampoco si luego se recorta entero: `sin_pasar` se mira antes de quitar | Igual |
| Más de 20 y 64 KiB | Por fecha y, a igualdad, la primera sale antes (`:364`) | Igual que `VaultLimits.kt:123`, `:135` |
| Empate en la bóveda entera | Por fecha y después por el índice global (`:389`), sea convertida o propia | Igual que el `sortedBy` estable sobre `(i, j)` (`:160-166`) |

- Kotlin vuelve a medir y aquí se hace una pasada. Es equivalente: lo liberado de verdad nunca es menos que lo contado.
- El empate entre lo convertido y lo propio de otra entrada solo lo cubre el azar: seis fechas posibles, así que debe salir a menudo. No hay caso con nombre. Conviene uno: dos entradas de la misma fecha, una convertida y otra propia, en los dos órdenes, con tope de un byte menos.
- R87-9 (adjuntos dentro de una versión) está donde dice el director. No es de este diff.

**2. El *panic* por un hueco repetido: es real, pero no se llega desde `leer_datos`.**
- **Cuándo pasaría:** el hueco sale dos veces, la entrada trae historial propio y lista antigua, y el recorte le quita todo el historial. En la segunda vuelta `sin_pasar` da la lista, y `queda` (`:286`) pregunta por más versiones de las que se contaron. Si es la última, se sale; si no, lee las de otra entrada y convierte mal, sin avisar.
- **Por qué no se llega:** `orden` es siempre `0..n` (`json_leer.rs:98-100`), y es el único sitio que construye `Datos` fuera de los tests. Una copia hostil puede repetir ids, no índices.
- **En la `.so` de versión:** `panic = "unwind"` (`/home/user/clavero-parte-3r/nucleo/Cargo.toml:89`), con el *hook* vacío (`jni/mod.rs:1164`). `entrada` lo atrapa y lanza `Interno` (`jni/mod.rs:64-80`). Al deshacer la pila, los datos se sueltan y se borran. No cierra la app ni cruza el FFI.
- **¿Devolver `Interno`? No hace falta:** quien llama ve lo mismo. Basta con escribir el invariante, «sin repetir», en `modelo.rs:54`, y el aviso en el informe, que no lo trae. En la 3.11, `importar` debe llamarla dentro de `entrada` y antes de tocar la sesión.

**3. El coste con datos hostiles: acotado, sin nada cuadrático.**
- **Muchas contraseñas por entrada:** hasta 10 000. Las que pasan de 20 ni se copian ni se miden: cuestan 24 bytes cada una y un orden n·log n.
- **Notas grandes:** hasta 20 medidas de la ficha entera por entrada, como la 2.1.2. En 24 MiB, unos 480 millones de caracteres; calculo uno o dos segundos en un ordenador y varios en un móvil. La ficha de trabajo suma como mucho otra copia de la entrada (48 MiB con una nota de 24 MiB).
- **Muchas entradas:** lo que se crea cabe en 24 MiB de JSON. El peor caso que encuentro son unas 210 000 versiones mínimas, unos 110 MiB. Con lo leído queda por debajo de los 262 MiB.
- **Etiquetas:** `comprobar_forma` ya limita a 10 000 las sobrantes de las entradas, así que las versiones creadas llevan 200 000 como mucho antes de que `checkCopyData` las rechace. No es una vía de agotamiento.

**4. Los números exactos: prueban lo que dicen, con un matiz.** Los he rehecho a mano y cuadran.
- `con_version`, 25: 22 de la ficha, 1 del historial y 2 de medir.
- `pasar_a_version_4`, 98: 3, más 25 de medir, más 70 de crear tres versiones.
- `ajustar`, 110: salen 111 llamadas a `reservar`. La de crecer el almacén (`:426`) no llega al asignador, porque el `insert` del test (`:1203`) ya dejó sitio. Ese fallo sí lo cubre `vaciar_sin_memoria_en_cada_reserva`, con el almacén justo. No hay hueco real; bastaría con decirlo en el comentario.
- `fallando_la` (`/home/user/clavero-parte-3r/nucleo/src/asignador.rs:310`) es correcta. `realloc` pasa por `alloc` y se cuenta una vez. Una reserva que no pueda dar error cierra el proceso, y un fallo tragado cae porque se exige `Err`.
- **Lo que no prueban:** que lo soltado tras el fallo quede a cero, ni el número con otro perfil u otro compilador.

Los arreglos B-1 y B-2 de la revisión anterior están cerrados: las carpetas y vistas nuevas llegan a `por_id` y `madres`, y `el_id_repetido_en_lo_de_antes` (`:1133`) fija la última.

## Vectores teóricos (hay que ejecutarlos)

| Qué | Orden | Qué espero |
|---|---|---|
| Las reservas en *release* | `cd nucleo && cargo test --release --locked --lib boveda::` | Verde. Si el optimizador quita alguna, cambian 25, 98 o 110 |
| B-2 | Cambiar `BOVEDA` por `usize::MAX` en `:167` y pasar `cargo test` y `LimitesDiferencialTest` | Hoy, verde; tras el arreglo, cae |
| B-1 | `capacity()` del historial tras importar 25 versiones | Hoy 25; tras el arreglo, 20 |
| Tiempo con una nota de 24 MiB y 20 contraseñas | Medirlo en arm64 junto a R87-10, que solo lleva notas de 3 KiB | Segundos, y no más que la 2.1.2 |
| Lo que el autor no ejecutó | `./gradlew -p jvm-check test --no-daemon --max-workers=1` y las tres `.so` de *release* | Verde, y las mismas sumas: `boveda/` aún no lo llama nada publicado |

## Revisión experto-seguridad-cripto
- Sin cambios en primitivas, claves ni formatos. La copia sigue siendo dato hostil, acotada antes por `comprobar_forma`.
- `probarReglas` sigue solo con `test-rng`.
- El comentario nuevo de `Texto::igual` (`texto.rs:54-57`) es exacto: no promete tiempo constante y remite los MAC y las etiquetas a su crate.
- Para la 3.11: `checkCopyData` va después de recortar y vuelve a sumar las etiquetas.

## Revisión Doctor Rust PhD
- Sin `unsafe` nuevo fuera de los tests; el de `asignador.rs:375` pide 8 bytes y su `SAFETY` es correcto.
- `&mut Datos` impide usar la función sobre una sesión. Los índices de `retain` y `zip` son los de la lista original.
- Las sumas que pueden crecer saturan o se comprueban, también con 32 bits.

## Revisión Ingeniero Móvil Senior
- Ninguna firma nativa nueva y ningún cambio en pantallas.
- Un fallo de memoria llega como error y no cierra la app. Pendiente: B-1 y la medida de R87-10.

## Textos para el Abogado Digital (revisión final)
Ninguno.

## Decisiones pendientes
Ninguna para el dueño ni para el director. B-1 no contradice R87-1 (e).
