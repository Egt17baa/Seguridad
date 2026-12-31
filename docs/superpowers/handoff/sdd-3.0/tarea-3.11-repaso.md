# Tarea 3.11: repaso de los arreglos

## Resultado

**Se une, por mi parte.** Falta que el `verificador` pase la lista de R90-13.

- M1, M2 y B1 a B7 están cerrados, y R90-1 a R90-6, cumplidos. No he visto ningún defecto nuevo que cambie el comportamiento.
- Quedan tres comentarios por corregir (abajo). No tocan código y no obligan a otro repaso.

**Método.** Solo lectura: he leído el diff entero y el código que queda. No he ejecutado nada ni cambiado archivos. El rojo, los 32 mutantes, Miri y el *fuzzing* son cifras del autor.

Las líneas sueltas son de `/home/user/clavero-parte-3r/nucleo/src/boveda/sesion.rs`; `manejador.rs` está en `/home/user/clavero-parte-3r/nucleo/src/`.

## Lo que pedía mirar el director

**`terminar` y `Libera` (`:807-855`): bien.**
- `f(sitio) && !sitio.soltado` ejecuta siempre `f`, así que la marca y lo entregado se apuntan también cuando hay que soltar.
- `soltado` se mira bajo el mismo cerrojo que devuelve la sesión, y `Libera` lo vuelve a mirar al acabar de borrarla. Un `soltar` que llegue entre las dos cosas no se pierde.
- `en_uso` sigue puesto hasta `Libera`. Nadie puede reservar ese sitio antes, y `Libera` no puede liberar el de otro número.
- Si el `Drop` de la sesión entra en *panic* dentro de `quitar` (`:919-925`), pasa por `Drop for Turno`. El sitio queda `Bloqueada` y con `tuvo`, y lo recupera la siguiente reserva.

**El descarte en `ejecutar` (`:1091-1102`): bien.**

| Caso | Qué pasa |
|---|---|
| Prepara y falla | `hay != habia`: se descarta |
| Entrega en esta llamada y falla | `entregado == Some(hay)`: se descarta |
| Falla otra llamada mientras Kotlin escribe | `hay == habia` y sin entregar: se queda |
| No pudo entrar por la marca | No se toca nada |
| Al crear o importar | `acabada` se lee después: se destruye, y el error sale tal cual |

- Corre con el turno y sin el cerrojo, y no reserva.
- El `finally` de Kotlin puede descartar otra vez sin efecto, porque los números no se repiten.

**`tuvo`, `soltado` y `pendiente` juntos: ni pierden un sitio ni sueltan uno en uso.**
- `reservar_numero` (`:896-899`) exige `Bloqueada`, `tuvo`, sin turno y sin pendiente. Cada vuelta libera uno, así que acaba.
- `pendiente` siempre tiene salida: confirmar, descartar o soltar.
- El único sitio que Rust no recupera es el bloqueado que nunca tuvo sesión. Es lo que decide R90-1, y lo cierra la cola de la 3.12.

## Mis hallazgos, uno a uno

| Punto | Estado | Evidencia |
|---|---|---|
| M1 | Cerrado | `:722-724`, `:813`, `:847`, `:899`, `:1260-1263` |
| M2 | Cerrado. El borrado se para de verdad con la sesión a medio soltar. Con el cerrojo tomado, `bloquear` esperaría 1 s | `:2680` y los tres `bloquear_…` |
| B1 | Cerrado en Rust. Depende de que la 3.12 cree el `byte[]` dentro de `f` (P-8) | `:1097-1100` |
| B2 | Cerrado: mira `Bloqueada` y después `tuvo` | `:938-944` |
| B3 | Cerrado: se vacía antes de sellar, y conserva lo del disco | `con_borrador` |
| B4 | Cerrado. Un `entrar` que falla no quita la marca del turno de fuera | `manejador.rs:40-46` |
| B5 | Cerrado por el tipo | `:1126-1132`, `:1145-1151` |
| B6 | Cerrado: 6 miradas con el coste que sube y 5 sin él. Al importar, 5 y 4 | `abrir`, `importar_si` |
| B7 | Cerrado, bajo el mismo cerrojo | `:1193-1195` |
| B8 | A la 3.19, como dice P-12 | |

**Sección 6 de mi revisión.** Los tests con hilos que podían quedarse parados tienen plazo. `editar`, `aLaPapelera` y los adjuntos se comparan ya con el `VaultStore` de la 2.1.2. `importar_con_otra_abierta` cubre «la sesión abierta intacta».

## Detalles menores: solo comentarios

1. **`:64`.** «Lo que hace un test al **empezar** a borrarla» no es cierto. `al_soltar` es el último campo, y Rust suelta los campos en el orden en que se declaran: corre cuando la clave y el almacén ya se han soltado. M2 sigue valiendo, porque la espera ocurre dentro del mismo `drop`. Basta con decir «al acabar».
2. **`:1154`.** «Con lo entregado nunca da `Bloqueada`» tiene otra excepción. Si se confirma dos veces y el bloqueo llega durante la segunda, sale `BLOQUEADA` aunque `n` ya esté confirmado. Conviene añadir: «se confirma una sola vez».
3. **`manejador.rs:15`.** La línea ha quedado sin partir.

**Teórico, sin nada que arreglar.** Si otro hilo llama a `soltar(id)` desde dentro de un turno justo mientras `bloquear` tiene el de `id` (`:1238-1243`), quien borra la sesión entera es `bloquear`, en el hilo principal. Es lo que pide R90-1. Para que no pase, ninguna entrada de la 3.12 debe llamar a `soltar` dentro de un `con`.

## Las tres opiniones

**1. `confirmar` con `Cerrando` y un número descartado o que nunca existió da `BLOQUEADA` (`:1180`). De acuerdo: no esconde un guardado escrito.**
- Si `n` se entregó y no se ha descartado, hay dos caminos. Con la marca ya puesta, `antes` da `Ok` sin mirar la sesión (`:1160-1166`). Con `Libre`, el borrador que hay es `n` y se confirma, aunque el bloqueo llegue a mitad.
- La conversión solo actúa sobre `CambioMientras`, que sale cuando `n` no es el borrador que hay: descartado, inexistente o ya confirmado. Un borrador sin entregar sigue dando `ArgumentoInvalido`.
- Lo que sí escondería un guardado escrito es soltar o descartar antes de confirmar. Lo fija P-10 en la 3.13, y su test `bloquearEnCadaPuntoDeUnGuardado` debe comprobar el archivo del disco, no solo el código.

**2. `probarReglas` acepta el cambio 6. De acuerdo.**
- Está en el módulo `prueba`, que solo se compila con `test-rng` (`jni/mod.rs:534-535`). No añade ninguna entrada al puente ni cambia la firma.
- Permite comparar los adjuntos con la 2.1.2, que era un hueco de mi revisión. No prueba los topes de número y de suma, que son de la 3.19.

**3. El aviso del borrado a mitad (`:65-66`, `:117-118`, `:1271-1294`). Es seguro.**
- El campo, su valor inicial y el tipo van bajo `cfg(test)`, que no es una *feature*: ninguna combinación de *features* lo activa, y `cargo build` no lo pone.
- Si alguien quitara el `cfg` del campo o de su valor inicial, la biblioteca no compilaría sin tests, porque el tipo está en un módulo de tests.
- El autor no ha compilado las `.so` de *release* en esta ronda. La comprobación va abajo.

## Para añadir a la lista de R90-13

1. **En el test de 4 hilos,** cuatro órdenes más: una llamada que prepara y falla, una que entrega y falla, un *panic* dentro de `con_y_termina`, y `soltar` desde dentro del turno propio y del de la otra bóveda. El *fuzzing* de `cambios` no las cubre: allí nada falla después de preparar.
2. **Al final de ese test,** además de la tabla vacía, `sin_borrar()` igual que al empezar.
3. **Mutantes:**
   - evaluar `!sitio.soltado` antes que `f(sitio)`, que dejaría de apuntar la marca y lo entregado. Si queda vivo, mirar si el cambio se nota, porque con `soltado` el sitio acaba libre de todos modos;
   - quitar la conversión de `:1180`;
   - leer `acabada` antes del descarte;
   - quitar el `vaciar` de los dos estados en `con_borrador`.
4. **La `.so` de *release*,** compilada con sus órdenes de siempre: buscar `AlSoltar` en los símbolos antes de quitarlos. Espero 0.

## Cierre

- **Archivos y cambios:** ninguno. **Pruebas ejecutadas por mí:** ninguna.
- **Riesgos:** los que R90 ya asigna a la 3.12 (el `byte[]` dentro del turno, la cola de `soltarLuego` y la pila).
- **Decisiones pendientes:** ninguna.

### Revisión experto-seguridad-cripto
- Tras un bloqueo, abrir e importar se cortan en el siguiente tramo y la clave cae con la sesión a medio hacer. Un guardado en curso no se corta.
- Una llamada que falla ya no deja la memoria por delante del disco, tampoco al cambiar la maestra.
- No cambian los formatos, los *nonces*, los costes ni el azar.

### Revisión Doctor Rust PhD
- Sin `unsafe` ni dependencias nuevas. `_dentro` se declara antes que el turno y se suelta después: la marca del hilo cubre todo el borrado.
- `Dentro(())` solo se puede crear con `entrar()` fuera de su módulo.

### Revisión Ingeniero Móvil Senior
- En `main` solo cambia un comentario de `NucleoNativo.kt`.
- Para la 3.13: confirmar una sola vez, y siempre antes de `soltar`.
