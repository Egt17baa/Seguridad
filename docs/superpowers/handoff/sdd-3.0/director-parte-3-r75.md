# R75. La importación que acaba sobre otra bóveda, y los búferes del puente

**Resumen:**
- **1: se cierra en la 3.13,** con `generation`, pero solo si al empezar había bóveda. No queda como riesgo con nombre.
- **2: se pone en la 3.12,** junto a `borrar_pila`. `pila.rs` no puede vigilarlo.

Lo he leído en el código; no he ejecutado nada.

## 1. N-1

**Por qué se cierra:** se pierde una bóveda entera sin dejar rastro, y cuesta una comparación en un sitio que la 3.13 reescribe de todas formas.

**Por qué no corre prisa:** con `importando` (`2fc55861`), por la pantalla ya no se llega. Tras borrar A, «Crear bóveda» e «Importar una copia exportada» están desactivados hasta que acaba la importación (`VaultScreen.kt:360-438`). Esto es la segunda barrera, en el almacén.

**No vale mirar solo `generation`.** Si se empezó sin bóveda, se creó una y se borró, hoy se importa, y R72 lo mantiene. Son dos casos distintos.

**Texto para el plan, 3.13** (se añade a «Un hueco que deja de estar vacío (R72)»):

> **Una bóveda que ya no es la misma (R75).** `vacia` pasa a ser `antes: Long?`: la `generation` leída al empezar, antes de mirar si hay cabecera, o `null` si no había bóveda. Con el `mutex` tomado y antes de `sesionNuevaImportada`:
> - `null` y ahora hay bóveda: se rechaza (R72);
> - con valor y distinta de la de ahora: se rechaza también.
>
> Sale `REPLACE_NEEDS_OPEN`, y no se tocan ni los ajustes ni los adjuntos. Bloquear, volver a abrir, editar o cambiar la maestra no cambian `generation`: la importación sigue como hoy.
>
> Test `importarNoAcabaSobreOtraBoveda`, con `.sgbak` y con JSON, mientras se lee la copia:
> - bloquear, borrar A y crear B con un adjunto: se rechaza, con el archivo, los adjuntos y los ajustes de B intactos;
> - bloquear y borrar A: se rechaza y no se escribe ninguna bóveda;
> - otra importación acaba antes: se rechaza la segunda;
> - bloquear; bloquear y abrir; editar; cambiar la maestra: se importa.

**Para la §2.2,** en la siguiente fila libre:

> Importar se rechaza si, desde que se pidió, esa bóveda se borró o se sustituyó por otra. En la 2.1.2, la copia entraba encima.

**Efectos que acepto:**
- **La segunda de dos importaciones seguidas se rechaza.** Es lo correcto: quien la pidió vio la bóveda de antes, no la que acaba de entrar. Se repite y entra.
- **El texto puede salir con la bóveda abierta,** como ya aceptó R72. No hace falta uno nuevo.
- **Una importación que falla ya empezada también cambia `generation`.** Otra que estuviera esperando se rechaza de más.

**Límite con nombre:** si la segunda importación se pide cuando la primera ya está escribiendo, lee la `generation` nueva y entra, como hoy. Cerrarlo pediría tomar el `mutex` al empezar con la bóveda abierta, y eso cambiaría lo que fija `VaultStoreTest.kt:411-430`.

No he visto ningún test que empiece con la bóveda abierta, la borre y espere que la copia entre. Si aparece uno al programar, vuelve a mí.

## 2. `#[inline(never)]`

**El autor tiene razón, y mi frase de R74 estaba mal.** Escribí «se mantiene», y solo se mantenía en el plan (3.12, «El búfer de 16 KiB»). En el código nunca ha estado.

**Se pone en la 3.12:**
- Ahí la `.so` cambia igualmente, porque el trabajo pasa a su propia función (R71), y la pila se vuelve a medir.
- Ponerlo hoy no mejora nada. Nadie borra aún la pila, el búfer ya se pone a cero solo, y se perdería la comparación de las `.so`.

**Por qué no basta con `pila.rs`:** no compila el puente. Él mismo dice que esos búferes «solo están en la `.so`» (`pila.rs:1268`). Quien los ve es `pila-puente.sh`, que hoy va a mano, y `pila.sh`, que en ART mide pero no falla por ninguna cifra.

**Qué riesgo hay sin el atributo:** si otra versión del compilador pusiera `anadir_tramo` en línea en las entradas de X-Wing, los 70 336 bytes subirían a unos 87 000 (cálculo), justo el máximo que admiten 128 KiB.

**Texto para el plan, 3.12** (sustituye a «El búfer de 16 KiB»):

> - **El búfer de 16 KiB** (R71, R74, R75): `#[inline(never)]` en `anadir_tramo` y `escribir_tramo`, en el mismo *commit* que `borrar_pila`. `TROZO` sigue en 16 KiB y el búfer no pasa al montón. El atributo no es la prueba: en las tres `.so` con símbolos de R71, las dos existen como funciones aparte y `flujo_lote` las llama.
> - **La medida del puente pasa a ser puerta.** `pila.sh` (ART, Android 13 y 16) y `pila-puente.sh` (x86_64, arm64 y armv7) fallan si una entrada **que borra** pasa de `ZONA` entre 1,5. `pila-puente.sh` entra en el trabajo `nucleo`, que ya tiene qemu y los dos gcc.

Mientras tanto no cambia nada: la 3.5 se cierra con lo medido, y en los lotes el búfer cuenta dos veces en x86_64 y arm64. Un lote sigue siendo la mitad de lo más hondo.

## Coste si me equivoco

- **1:** una importación rechazada de más. La copia sigue ahí y se repite.
- **2:** dos llamadas más por lote, sin medir. Si el tiempo de un lote o de un adjunto de 5 MB empeora, vuelve a mí con la cifra.

## Quién

- **3.13:** el punto 1 y su test.
- **3.12:** el atributo, la comprobación en las `.so` y las dos medidas como puerta.
- **Coordinadora:** los textos del plan, la fila de la §2.2 y la corrección de R74.
- **Autor de la 3.5:** nada en el código. En su informe, la duda queda respondida: va en la 3.12.

**Revisión experto-seguridad-cripto:** en la duda no se pisa ninguna bóveda. La profundidad de la pila deja de depender de lo que decida el compilador sin que nadie se entere.

**Revisión Ingeniero Móvil Senior:** `generation` ya existe y se escribe con el `mutex` tomado. No hay esperas ni bloqueos nuevos.

**Revisión Doctor Rust PhD:** `#[inline(never)]` es una petición al compilador, no una garantía. Por eso se comprueba en el binario.

**Textos para el Abogado Digital (revisión final):** ninguno nuevo. `REPLACE_NEEDS_OPEN` ya está apuntado desde R72.

### Para `progress.md`

- **Ruling R75 (27-12-2026):** N-1 de la 3.1 y los búferes del puente. **N-1 se cierra en la 3.13:** `vacia` pasa a ser `antes`, la `generation` leída al empezar, o `null` si no había bóveda. Con el `mutex` tomado se rechaza si no había y ahora hay (R72), o si había y ya no es la misma. También se rechaza si solo se borró, y la segunda de dos importaciones seguidas; bloquear, abrir, editar o cambiar la maestra no la paran. Fila nueva en la §2.2 y test `importarNoAcabaSobreOtraBoveda`. No corre prisa: con `importando`, por la pantalla ya no se llega. Límite con nombre: la segunda importación, pedida cuando la primera ya escribe, entra como hoy. **`#[inline(never)]`** en `anadir_tramo` y `escribir_tramo`: R74 lo daba por puesto y no lo estaba; va en la 3.12, con `borrar_pila`, y se comprueba en las tres `.so`. `pila.rs` no compila el puente y no puede vigilarlo: desde la 3.12, `pila.sh` (ART) y `pila-puente.sh` (las tres ABI, en el trabajo `nucleo`) fallan si una entrada que borra pasa de `ZONA` entre 1,5.
