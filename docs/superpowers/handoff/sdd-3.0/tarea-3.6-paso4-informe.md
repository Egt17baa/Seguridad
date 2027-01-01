# Tarea 3.6, paso 4: el informe (R94)

## Resultado

**El paso 4 de la 3.6 está hecho**, en el commit `e407daed` de `local/parte-3-medidas`, sin subir y con el árbol limpio.
- **R94-4 se cumple con 5 procesos.** Las dos pasadas seguidas respetan todos los límites. Ninguna fila salió con ruido ni hubo que repetir ninguna medida.
- **Abrir 24 MiB cumple el método por muy poco:** la relación cambia 0,097 entre pasadas, y el tope es 0,10.

## Archivos (en `/home/user/clavero-parte-3b`)

- `jvm-check/src/test/kotlin/app/seguridad/medidas/Medidas.kt`
- `jvm-check/src/test/kotlin/app/seguridad/medidas/MedidasTest.kt`
- `docs/superpowers/handoff/sdd-3.0/medidas-parte-3.md`

## Cambios

- **En caliente** (`Medidas.kt:354`, `:366`): cinco procesos limpios por lado, por turnos, de 10 muestras. La cifra es la mediana de sus medianas. La fila enseña también la menor, la mayor, el p95 de las 50 muestras y la diferencia en ms. Un proceso con ruido en cualquier paso se repite entero, hasta 10 por lado.
- **Límites** (`:326`, `:375`, `:382`, `:389`):
  - 1 000 y 10 000 entradas: 1,10 o 1 ms más al abrir, al guardar y en la primera búsqueda.
  - 24 MiB: 1,25 al abrir y al guardar.
  - Si una fila se pasa, se mide otra vez ese tamaño y se escriben las dos medidas.
  - Pasarse dos veces sale escrito como «SE PASA LAS DOS VECES», pero **no pone la orden en rojo**.
- **24 MiB con 1 GiB** en los dos lados (`:331`). El montón mínimo sale ahora con su memoria residente (`:462`).
- **`medidas-parte-3.md:299`:** las dos pasadas, y las cifras de arm64 de la CI #229 (`:436`). Estas constan como del método anterior, sin darlas por comprobación de los límites, con el 1,95, el 1,35 y el 1,72 en frío.

## Pruebas

**Rojo primero,** con el comportamiento antiguo: `7 tests completed, 4 failed`.
- `oneSlowProcessDoesNotChangeTheRow`: `expected:<2.2> but was:<19.719999999999995>`
- `aLimitCountsOnlyIfItIsPassedTwice`: `expected:<(2, SE PASA LAS DOS VECES)> but was:<(1, SE PASA LAS DOS VECES)>`
- `theLimitIsKeptByTheRatioOrByOneMillisecond`: `+45 %, but 0.9 ms`
- `theProcessesGoByTurnsAndTheNoisyOnesAreRepeated`: esperaba diez turnos alternados y hubo `[v2.1.2, nucleo]`

`eachSizeHasItsHeapAndItsLimits` no se vio en rojo así, porque la tabla de tamaños ya estaba escrita. Lo hacen fallar dos mutantes.

**Mutantes:** los 15 de la primera tanda mueren. Después cambié cómo se escribe una fila y pasé cuatro sobre ese código, que también mueren.

**Final:** `*MedidasTest`, 7 de 7 PASSED, `BUILD SUCCESSFUL in 9s`. `check-cabeceras` y `git diff --check`, sin avisos. El código del commit es idéntico al que se midió.

**Las dos pasadas,** hoy / v2.1.2 en caliente, con la diferencia en ms:

| Qué | Primera | Segunda | Cambio |
|---|---|---|---|
| abrir, 1 000 | 1,06 (+0,12) | 1,01 (+0,04) | no se exige |
| guardar, 1 000 | 1,18 (+0,30) | 1,15 (+0,32) | no se exige |
| primera búsqueda, 1 000 | 1,02 (+0,18) | 1,00 (−0,04) | no se exige |
| abrir, 10 000 | 1,09 (+1,70) | 1,04 (+0,87) | 0,052 |
| guardar, 10 000 | 1,06 (+1,28) | 1,07 (+1,91) | 0,012 |
| primera búsqueda, 10 000 | 0,99 (−1,07) | 1,03 (+4,21) | 0,044 |
| buscar, 10 000 | 1,00 (+0,03) | 0,96 (−0,44) | 0,038 |
| abrir, 24 MiB | 1,12 (+14,07) | 1,02 (+2,90) | **0,097** |
| guardar, 24 MiB | 1,04 (+7,83) | 1,09 (+21,90) | 0,052 |
| ordenar, 24 MiB | 0,99 (−0,22) | 0,95 (−0,91) | 0,036 |
| buscar, 24 MiB | 0,98 (−0,03) | 1,03 (+0,04) | 0,060 |

- **Memoria con 24 MiB** (montón mínimo / residente, en MiB): la v2.1.2, 475 / 499,1 y 495,9; hoy, 375 / 450,1 y 449,4.
- **Carga de la máquina:** de 0,32 a 1,37 en la primera y de 0,44 a 2,22 en la segunda. Mirando cada 10 s, ningún proceso ajeno pasó del 15 % de un procesador.

**Tiempo de `boveda3`:** la orden entera tarda 16 min 5 s y 16 min 53 s en x86_64.
- **Cabe en los 150 minutos, según el cálculo.** En la CI #229 `boveda3` ocupó 4 min 20 s de los 34 del trabajo. Si en arm64 tarda lo mismo que aquí, el trabajo pasa a unos 47 minutos, y a unos 64 si se repitiera entera.
- En arm64 no está medido.

## Riesgos

- **Otra comprobación podría pasar de 0,10 al abrir 24 MiB.** El límite de 1,25 queda lejos: lo más alto fue 1,12.
- **Abrir 10 000 queda cerca de su límite:** 1,09 en la primera pasada, con un tope de 1,10.
- **La segunda pasada fue más lenta en los dos lados,** en casi todas las filas. No sé por qué.
- **La memoria residente con el montón mínimo sale de un solo proceso por pasada.**

## Decisiones pendientes

- **Al director, si lo ve necesario:** si basta ese 0,097 o prefiere 9 procesos. Con la regla escrita, basta.
- **`bloqueo`:** R94-4 le aplica también la segunda medida, pero sus dos lados son dos programas distintos y `Medidas.kt` no los compara. Lo he dejado escrito como paso a mano. Automatizarlo pide tocar otros archivos.

## Revisión experto-seguridad-cripto

- No cambian formatos, primitivas, claves ni dependencias, y todos los datos son inventados.
- Un fallo del núcleo sigue acabando en rojo (`Medidas.kt:309`, test `onlyTheOracleMayFail`).

## Revisión Ingeniero Móvil Senior

- Los dos lados tienen el mismo montón, las mismas muestras y el mismo calentamiento del AES (`:544`, `:546`), y hacen los mismos pasos.
- Hoy carga la `.so` antes de que empiece el reloj (`:531`), como ya hacía.
- Son cifras de una JVM: no dicen lo que tardará un móvil.

## Revisión Doctor Rust PhD

No se ha tocado Rust. La `.so` medida es la de *release* (tarea `cargoMedidas`).
