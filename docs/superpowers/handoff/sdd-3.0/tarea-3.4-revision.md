# Revisión de la tarea 3.4, la variante canario (`af52eadc`)

**Veredicto: se une con arreglos.** No hay Críticos ni Altos. No he visto ninguna vía por la que la variante llegue a lo publicado, ni ningún dato que salga al registro de la CI.

Hay tres Medios. Ninguno invalida el rojo de hoy, pero los tres pueden dar un verde falso cuando `bloqueada` o `java` pasen a `exige`.

**Alcance:** solo lectura. No he ejecutado nada: ni tests, ni compilación, ni emulador, ni la comparación de las `.so`. Tampoco he visto el diff, solo el árbol. Las cifras y los SHA-256 son del autor. Las rutas parten de `/home/user/clavero-parte-3a/`.

## Comprobado leyendo

### Medio

**M-1. La pila del hilo que llama a la bóveda no se mide, y el informe no lo dice.**
- **Dónde:** `app/src/canario/java/app/seguridad/canario/Recorrido.kt:251-258` y `:301-307`.
- **Qué pasa:** cada paso corre en un hilo «canario» que ya ha acabado cuando se barre, así que su pila normalmente ya no existe. En la app, esas llamadas salen del hilo principal (`ui/screens/VaultScreen.kt:479-481`, `VaultEntryScreen.kt:467-469`). En ese hilo se ejecuta lo que no va en `withContext`: `dek?.copyOf()` (`vault/VaultStore.kt:1191`), los `key.fill(0)` y `lock()` (`:1092-1110`).
- **Precondición:** que algo de ese código, o una llamada JNI hecha desde el principal (la 3.18), deje una copia en la pila. No he comprobado que hoy la deje.
- **Efecto:** desde la 3.12, la mira 2 juzga los hilos del núcleo y el principal. El principal saldría limpio porque el recorrido solo lo usa para pintar y copiar.
- **Arreglo mínimo:** lanzar las llamadas a `store` desde el hilo principal, como las pantallas. Inventar y apuntar las agujas puede seguir en el hilo desechable. Si no se hace, escribirlo como límite con nombre antes de la puerta 1.

**M-2. Los veredictos no exigen cobertura: lo que no se lee cuenta como cero.**
- **Dónde:** `nucleo/src/canario.rs:584-590`; `Juicio.kt:54-57`, `:75` y `:134-138`.
- **Qué pasa:** una página que falla se suma a `sinleer`, y eso solo se escribe. `fugas` no lo mira, y `leerInforme` solo pide `leido > 0`. Además, `tramo` (`canario.rs:378-411`) da `None` igual para «no se puede escribir» que para «no se entiende la línea».
- **Precondición:** que una zona de `scudo` o una pila no se deje leer en el barrido juzgado. Los controles no lo cubren: van en barridos posteriores y prueban un bloque, la pila del propio hilo y el montón de Java.
- **Arreglo mínimo:** que el veredicto sea MAL si hay `sinleer` en una región fuera de una lista cerrada (hoy, `goldfish_address_space`). Una línea de `maps` que no se entiende tiene que ser un error. Conviene dejar también una copia con sello en cada barrido que se juzga.

**M-3. Las claves y la maestra en el montón de Java no ponen rojo ningún veredicto.**
- **Dónde:** `Juicio.kt:21-26` (sin `nuncaMostrada`) y `Recorrido.kt:107-109`.
- **Precondición:** que la KEK, la clave de los datos, la del adjunto o la maestra sigan en un array de Java tras bloquear. Saldría «VEREDICTO java: BIEN», con esa fuga solo en las líneas informativas.
- **Nota:** sigue la letra del plan, y el autor lo dice en su duda 2. Coincido con su propuesta: el autor cuenta cero en diez pasadas, así que juzgarlas ya no cuesta nada.
- **Arreglo mínimo:** separar «nunca mostrada» de «se juzga en Java» y poner esas agujas en la segunda. Lo decide el director.

### Bajo

**B-1. El test «no se encuentra a sí mismo» no lo comprueba.**
- **Dónde:** `canario.rs:1085-1091`.
- **Qué pasa:** tras borrar, solo mira que no haya *controles*. Después pide `> 0` copias normales con una puesta adrede. Si el buscador se encontrara a sí mismo, las dos comprobaciones pasarían, y también si no viera la copia nueva.
- **Atenuante:** las 0 copias nativas tras «añadir» indican que hoy no se encuentra. Si pasara, daría un rojo falso.
- **Arreglo mínimo:** guardar la cuenta normal de antes, exigir cero en zonas nativas y exigir que la copia añadida la suba.

**B-2. La prohibición de `not(feature = "canario")` se puede esquivar.**
- **Dónde:** `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:613`.
- **Precondición:** que alguien escriba `not(any(feature = "canario", …))` o `!cfg!(feature = "canario")`. Cambiaría lo publicado sin que lo viera este test ni el marcador. Hoy no hay ninguno.
- **Arreglo mínimo:** exigir que en `nucleo/src` cada `feature = "canario"` esté en un `#[cfg(feature = "canario")]` exacto.

**B-3. Una aguja que Kotlin no conoce se ignora en silencio.**
- **Dónde:** `Juicio.kt:55-56` y `:85-88`.
- **Precondición:** un gancho nuevo en Rust (3.19 o 3.20) con un número que no esté en `AGUJAS`. Sus hallazgos no se sumarían ni saldrían en las líneas.
- **Arreglo mínimo:** que `leerInforme` y `parejas` rechacen un número desconocido.

**B-4. La búsqueda de restos toma un error por «no hay».**
- **Dónde:** `scripts/emulador/canario.sh:41`.
- **Precondición:** que falle ese `adb shell ls`. El `|| true` deja `restos` vacío y la comprobación pasa.
- **Arreglo mínimo:** guardar primero el listado y exigir que contenga `canario.txt`.

**B-5. Partes del barrido sin test propio.**
- **Qué falta:** `presentes` y `pagina` (`canario.rs:415-459`), el corte alrededor del búfer (`:639`) y el cálculo de `pegado` (`:650`). `entre_dos_zonas_pegadas` recibe `pegado` ya decidido.
- **Efecto:** si se rompiera ese cálculo, volvería el fallo que el autor vio en una sola pasada, y la CI lo vería solo a veces.
- **Arreglo mínimo:** sacar el reparto en trozos a una función pura y probarla con zonas contiguas y con el búfer en medio.

### Info

- **I-1.** `prctl` es variádica y espera `unsigned long`; aquí recibe enteros de 32 bits (`canario.rs:771`). En la práctica funciona, pero esa vía no se ha ejecutado nunca. Mejor con `as c_ulong`.
- **I-2.** En `EN_BLOQUE` no hay `black_box` entre escribir las copias y barrer (`canario.rs:744-747`); en `EN_PILA`, sí. Si el optimizador las retrasara, el control saldría en rojo, no en verde.
- **I-3.** El control del volcado son `byte[]`. No prueba por sí solo la forma en que ART escribe un `char[]` o un `String`. El hallazgo de la semilla en un `char[]` indica que se ven.
- **I-4.** Mientras `bloqueada` y `java` sean informativos, un BIEN inesperado pasa sin aviso (`canario.sh:66`). Con un rojo de 10 de 10, merece un aviso.

## Hipotético, a verificar fuera

- **H-1 (Bajo). El anillo puede no atribuir nada en arm64.** Android etiqueta el byte alto de los punteros de `malloc` en 64 bits. `asignador.rs:178` guarda el puntero tal cual, y `canario.rs:655` lo compara con direcciones de `maps`, sin etiqueta. `dueno_canario` daría siempre `None`. No cambia el veredicto del barrido, pero la mira 1 dependerá del anillo desde la puerta 1. El emulador x86_64 no lo enseña. Arreglo: quitar la etiqueta al apuntar, en aarch64.
- **H-2 (Bajo). Nada confirma que lo «mostrado» se pintara o se copiara.** `pinta` y `copySensitive` se encolan sin confirmación (`Recorrido.kt:232`, `CanarioActivity.kt:71`). Con la pantalla bloqueada o sin dibujar, no habría copias del dibujo y el resultado saldría mejor. Arreglo: exigir que tras «abrir la ficha» se vea alguna aguja mostrada.
- **H-3 (Info). La cuenta en las pilas depende del tiempo.** Los hilos ociosos de `DefaultDispatcher` acaban cerrándose y su pila desaparece. Los dos barridos de contaminación van justo antes del primer bloqueo. Antes de pasar a `exige`, conviene medir sin esa espera.
- **H-4 (Info).** El mapa de zonas se lee una vez por barrido (`canario.rs:633`). Lo que se reserve o se mueva después puede no verse. La espera de 3 s lo reduce, no lo elimina.

## Respuestas a las seis preguntas

1. **Verde falso.**
   - Bien resuelto: una aguja que falta, vacía o corta pone rojo; una lista llena deja el recorrido sin informe; un `hprof` cortado se rechaza; los bordes se solapan; el búfer propio se excluye; cada control lleva sello, forma y zona; un veredicto que falta hace fallar el guion.
   - Quedan M-1, M-2, M-3 y B-3.
2. **`unsafe`, memoria y concurrencia.** Sin defectos. La memoria se lee por archivo, sin punteros. El asignador no reserva dentro de su cerrojo, y la suelta se apunta antes de liberar. No veo desbordes ni bucles sin avance en `barrer_tramo`.
3. **Frontera JNI.** Las ocho firmas coinciden entre Rust, el registro y Kotlin. Todas pasan por `entrada`, que captura los *panics* y cambia la excepción pendiente por la suya. No hay arrays críticos ni `Get*ArrayElements`.
4. **Lo publicado.**
   - Un enganche a `crate::canario` sin su `cfg` no compila en el núcleo sin la *feature*, porque el módulo no existe (`lib.rs:37-38`). Lo que se escapa es B-2.
   - `comprobar-so.sh` falla por el marcador, y la CI lo prueba en cada ejecución (`build-apk.yml:1011`).
   - `comprobar-dex.sh` mira el dex y el `mapping.txt`, atados por su identificador.
   - `check-manifest.sh --release` rechaza el paquete exacto. Si solo llegara la pantalla, fallaría por componente exportado.
   - Ninguno de los tres mira `prctl` en la `.so`; eso lo cubre `NucleoFuenteTest.kt:702-711` en el código.
5. **Secretos.** Salen números, nombres de aguja y de región acotados, y la clase y la línea de un error, sin su mensaje. El único artefacto es el APK de prueba. El volcado y la copia se borran en `finally`.
6. **Tests.** `JuicioTest`, `entre_dos_trozos`, `entre_dos_zonas_pegadas`, `un_hprof_cortado_no_vale`, `llena_no_pisa_nada…` y `elCanarioSoloConSuFeature` fallarían con el código mal. Las excepciones son B-1, B-2 y B-5.

**También mirado, sin hallazgos:** los tres sitios de R66, la variante en Gradle con su rama `mergeCanarioJniLibFolders`, el manifiesto y los trabajos `canario` y `emulador-canario`.

## Condiciones

- **Antes de unir:** B-1, B-2, B-3 y B-4, que son de pocas líneas. M-1 y M-2, arreglados o apuntados como condición escrita de la puerta 1.
- **Antes de pasar nada a `exige`:** M-1, M-2, M-3, B-5 y H-2 resueltos. H-1, antes de usar el anillo como prueba en arm64.
- **La tarea no se cierra todavía:** «los controles dan positivo en las dos API» sigue abierto hasta que `emulador-canario` pase en Android 16.
- **R66-2:** la siguiente CI tiene que confirmar que las tres `.so` son las de la #213.

## Revisión experto-seguridad-cripto
- Las agujas se tapan byte a byte desde la referencia (`canario.rs:116-151`, `:247-255`), y la clave de los datos no cruza a la JVM por la prueba.
- `sobre.rs:154-155` y `:174-175` no cambian formato, orden de errores ni parámetros.
- Lo pendiente es de medida (M-1 a M-3), no de criptografía.

## Revisión Ingeniero Móvil Senior
- Variante aislada: identificador propio, no depurable, clave pública de prueba, sin `MainActivity` y con `secureWindow()` (`CanarioActivity.kt:44`).
- El defecto principal es de hilos: el recorrido no reproduce el hilo principal de las pantallas (M-1).

## Revisión Doctor Rust PhD
- El `unsafe` nuevo se limita a `prctl` y al registro JNI, cada bloque con su `SAFETY`. La aritmética de trozos es correcta en lo leído.
- A corregir: I-1, I-2, B-5 y, en arm64, H-1.
- No he ejecutado `clippy`, los tests ni Miri. Miri no cubre `canario.rs` en la CI (`build-apk.yml:923`).

## Textos para el Abogado Digital (revisión final)
Ninguno más que los que ya apunta el autor.
