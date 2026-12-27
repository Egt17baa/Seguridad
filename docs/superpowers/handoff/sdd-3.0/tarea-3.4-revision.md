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


---

# Repaso corto de la tarea 3.4, *commit* `a41ba404`

**Veredicto: se une con arreglos.** No hay Críticos ni Altos. N-1 y N-2 son de pocas líneas. Pueden ir antes de unir o quedar escritos como condición de la puerta 1, antes de que `bloqueada` pase a `exige`. No hace falta otro repaso mío.

**Alcance:** solo he leído, no he ejecutado nada (ni tests, ni compilación, ni emulador, ni comparación de las `.so`).
- Registros en `/home/user/Seguridad/.superpowers/sdd/registros-canario/`: enteros, `ronda-android13-3.txt`, `-6.txt` y `ronda-previa-testigo-al-final.txt`. De las otras ocho pasadas, solo líneas filtradas (testigo, contraseña de la entrada 1, totales y veredictos).
- No he visto el diff. En esta ronda tampoco he releído `WorkflowHardeningTest` ni el README.

Rutas bajo `/home/user/clavero-parte-3a/`. `Recorrido.kt` y `Juicio.kt` están en `app/src/canario/java/app/seguridad/canario/`; los `.md`, en `docs/superpowers/handoff/sdd-3.0/`.

## Hallazgos nuevos

### N-1 (Medio para la puerta 1; hoy `bloqueada` es informativo): el testigo puede tapar una copia nuestra
`Juicio.kt:156-166`, `Recorrido.kt:247` y `:257`.

**Comprobado leyendo:**
- `sobraBloqueada` compara totales y no mira la forma, aunque el informe ya la trae.
- El testigo se pinta dos veces (búsqueda y ficha). La contraseña, la web, las notas, el campo oculto y el adjunto se pintan solo en la ficha.
- El umbral depende de dónde se pinte. Al final, el testigo deja 1 copia nativa y saltan 14 (`ronda-previa…txt:181`, `:203`). En medio deja 2, 10 de 10. El autor lo cuenta (`tarea-3.4-informe.md:32`), pero la posición se eligió después de ver esas cifras.
- La forma distinta ya ha salido. En la pasada 6, tras bloquear, la contraseña tiene una copia nativa en **UTF-8** (`ronda-android13-6.txt:190`), que el testigo nunca deja. `medidas-parte-3.md:54` dice «no sé de qué». Saltó solo porque además había 3 en UTF-16.

**Precondición:** un campo mostrado con 1 copia en UTF-16 y 1 en UTF-8, en bloques `s` o `-`, frente a un testigo con 2 en UTF-16. Como 2 no es mayor que 2, no salta.

**¿Sesga ponerlo en medio?** En medio recibe el mismo trato que los campos, y eso es razonable. Lo que da holgura es pintarlo dos veces y comparar totales.

**Arreglo mínimo:**
1. Comparar por forma: una forma que el testigo no deja es fallo.
2. Usar un segundo testigo que solo salga en la ficha, para los campos que solo salen ahí.
3. Un test con el caso «1 UTF-16 + 1 UTF-8 frente a 2 UTF-16».

La copia en UTF-8 de la pasada 6 queda como pendiente con nombre hasta saber de dónde sale.

### N-2 (Bajo): ningún veredicto de Java juzga la clave del adjunto en Base64
`Juicio.kt:29` y `:172`, `Recorrido.kt:131-135`.

- Es de clase `CLAVE`, así que no entra en `java`, y tampoco está en `CLAVES_EN_JAVA`. Solo suma en «lo demás», que es informativo.
- Es justo la forma en que la app la tiene en Java (`AttachmentRef.key`).

**Precondición:** que ese texto siga en el montón tras bloquear. `claves-java` y `java` no lo dirían. Es el único verde falso nuevo que veo posible hoy en un veredicto que se exige. El autor lo señala y mide 0 en 10 pasadas.

**Arreglo mínimo:** añadir `CLAVE_DEL_ADJUNTO_64` a `CLAVES_EN_JAVA`, con su test. Amplía la letra de R68-3, así que lo decide el director.

### N-3 (Bajo): la semilla se genera en otro hilo que en la app
`Recorrido.kt:173`. La prueba llama a `newIdentityEntry` en el hilo desechable; la app, en el principal (`ui/screens/IdentityScreen.kt:133-134`).

**Precondición (hipotética):** que esa llamada deje restos en la pila. Aquí se irían con el hilo.

**Arreglo mínimo:** llamarla dentro de `enPrincipal`, o apuntarlo como límite. Lo mismo, como Info, con `totpCode` y `query`, que también corren en el desechable.

### N-4 (Info): dos textos afirman más de lo medido
- `tarea-3.4-informe.md:133`, «Es del dibujo de Android»: el testigo lo indica, pero no lo prueba. Poner «parece».
- `medidas-parte-3.md:53` y `:68`, la pila del principal «sale limpia»: se mira al menos 3 s después y tras volver a dibujar (`Recorrido.kt:325-331`), no al acabar la llamada. Decirlo así.

### N-5 (Info): «bloque que el núcleo ya soltó» puede salir en una pila
En `ronda-previa…txt:8` y `:177`, dos copias de la clave de los datos en la pila de `DefaultDispatch` llevan esa etiqueta. Lo probable es que la pila ocupe direcciones de un bloque grande que el núcleo ya había soltado; no lo he comprobado.

No da verde falso: en las pilas cuentan los tres dueños (`Juicio.kt:159-160`). **Arreglo mínimo:** no poner la etiqueta en la zona `p`, o explicarlo en `medidas-parte-3.md`.

## Los siete puntos

| Punto | Estado |
|---|---|
| 1. M-1 | Cerrado, salvo N-3. Las llamadas a `store` van por `enPrincipal` (`Recorrido.kt:348`) y el control exige la región `principal`. Lo de `Dispatchers.IO` es cierto: `VaultAttachments.kt:69-73`, `VaultBackup.kt:97-100`, `ImportScreen.kt:408` |
| 2. M-2 | Cerrado. `cobertura` se exige en todos los pasos y controles. La lista de zonas conocidas es cerrada y por nombre exacto |
| 3. H-1 | Cerrado en el código. La etiqueta se quita solo para comparar y se libera el puntero original. Falta medir en arm64 real |
| 4. Anillo | Cerrado. Gana el suceso más nuevo y no hay un «vivo» falso. Un sitio soltado y reutilizado sale como `s`: está documentado y no da verde falso (N-5) |
| 5. B-1 | Cerrado: test en `canario.rs:1131-1171` |
| 5. B-2 | Cerrado |
| 5. B-3 | Cerrado |
| 5. B-4 | Cerrado |
| 5. B-5 | Cerrado |
| 5. M-3 | Cerrado según R68-3, salvo N-2 |
| 5. H-2 | Cerrado; las esperas no tienen test propio (lo declara el autor) |
| 5. I-1 | Cerrado, sin test propio (lo declara el autor) |
| 5. I-2 | Cerrado, sin test propio (lo declara el autor) |
| 5. I-4 | Cerrado |
| 6. R68-6 | Bien la forma de cada copia, el 2FA «nunca mostrado» y el paso «abrir y bloquear sin más». El testigo, N-1 |
| 7. Medidas | Las 33 agujas y los 65 patrones cuadran con el código. La frase del testigo cuadra con lo que he leído de los registros. Matices, N-4 |

## Sigue abierto
- `emulador-canario` en Android 16 y la comparación de las tres `.so` con la #213, antes de cerrar la tarea.
- Las 30 pasadas de R68-5, después de unir y antes de la 3.13.

## Revisión experto-seguridad-cripto
Los registros que he leído solo llevan números, nombres de aguja y regiones, ningún valor. Pendiente: N-1 y N-2, para que el verde de la puerta 1 signifique lo que dice.

## Revisión Ingeniero Móvil Senior
Los hilos de la prueba son los de las pantallas en adjuntos y copias; la excepción es N-3.

## Revisión Doctor Rust PhD
Sin hallazgos nuevos en `nucleo/src/canario.rs` ni en `asignador.rs`: orden de apuntar y liberar, comparación sin etiqueta y `prctl` con `c_ulong`, correctos al leerlos. No he ejecutado `clippy`, los tests ni Miri.

**Textos para el Abogado Digital:** ninguno nuevo por mi parte.


---

# Tarea 3.4: la opción sin reservas y sus 30 pasadas (`6ee55542`, `2a835a55`)

**Veredicto: se une.** No hay Críticos, Altos ni Medios. Hay dos Bajos de documento y tres Info. **B-1 tiene que llegar al director antes de la 3.13.**

**Alcance:** no tengo terminal, así que no he ejecutado nada. Tampoco he visto el diff de los dos *commits*: he leído los archivos como están en el árbol. No he abierto el `.jar` de `kotlinx.serialization`.

Rutas bajo `/home/user/clavero-parte-3a/`. Los registros están en `/home/user/Seguridad/.superpowers/sdd/registros-canario/`.

## Hallazgos

### B-1 (Bajo): la pasada 18 cumple una condición de «vuelve al director», y el documento no lo dice
- R70, B3 (`director-parte-3-r70.md:125`): una copia en UTF-8 en un bloque del núcleo, «vivo o soltado», puede ser nuestra. «Si aparece, vuelve a mí».
- Ha aparecido: `sinreservas-android13-18.txt:182`, «nativas 1 (scudo:primary, UTF-8, bloque que el núcleo ya soltó)», tras copiar. Tras bloquear ya no está (`:211`).
- `medidas-parte-3.md:114` la apunta en la tabla, sin avisar de la condición. `tarea-3.4-informe.md:32` solo dice «una o dos copias en UTF-8».
- **Precondición:** si una copia así siguiera tras bloquear, la excepción de la 3.13 no la cubriría y la puerta 1 saldría roja por azar.
- Puede ser el portapapeles sobre un sitio reutilizado; no está probado.
- **Arreglo mínimo:** una frase en los dos documentos, y que el encargo al director nombre la pasada 18.

### B-2 (Bajo): «1 de 23» junta tandas que el propio documento no compara
- `medidas-parte-3.md:94` y `:100`. La única aparición es de la primera tanda (`android13b-6.txt:205-218`), hecha con otro código. `:5` dice que esas diez pasadas «no se comparan» con las siguientes.
- Con el código posterior a la ronda y con reservas ha salido 0 de 14: diez de la ronda, tres finales y `cierre-normal.txt`. Por eso, el 0 de 30 no demuestra que la opción quite esa copia.
- Las dos cuentas son correctas: 0,9³⁰ = 4,2 % y (22/23)³⁰ = 26 %. Con la pasada de cierre serían 1 de 24 y 28 %.
- El 26 % aún es optimista, porque da por exacta una frecuencia vista una sola vez. Si la opción no hiciera nada, que ese único caso cayera en las 23 con reservas tendría un 43 % (23 de 53).
- **Arreglo mínimo:** añadir «la única vez fue con el código anterior a la ronda; con el de después, 0 de 14 con reservas». «Se da por la misma, sin probar» está bien: es la regla de R68-5.

### I-1 (Info): cómo ver caer sola la línea que falta
`WorkflowHardeningTest.kt:1987`. `emulatorJob` (`:948-972`) no mira los `env:`. Basta añadir `env: CANARIO_SIN_RESERVAS: 1` al paso del canario (`build-apk.yml:1663`): por lo que leo, en ese test solo caería la línea nueva. **No es redundante.** Solo mira ese archivo: un `export` en otro guion de `scripts/emulador/` no lo vería.

### I-2 (Info): ningún test une `onCreate` con `dicho()`
`SinReservas.kt:20-23` y `:35`. Si `pedida` no se guardara, los tres tests seguirían verdes. Lo cazaría `canario.sh:64` en una pasada a mano con la opción, así que no da un resultado falso. Se puede dejar.

### I-3 (Info, para la coordinadora): una frase ambigua en `progress.md`
`/home/user/Seguridad/docs/superpowers/handoff/sdd-3.0/progress.md:954`: «`bloqueada`, en rojo […] (14 de 30 tras el último bloqueo)». `bloqueada` está en rojo en las 30; 14 son las pasadas en que sigue la copia de abrir.

## 1. La opción
- **Quita las reservas en la medida.** El proveedor pone la propiedad antes de que arranque la aplicación. `sinReservas` lee por reflexión el tope que la biblioteca ha tomado y falla si no es 0 (`SinReservas.kt:43-49`). La línea sale en los 30 registros.
- **No se confunde con la pasada normal.** `canario.sh:64` lo exige en los dos sentidos, e `instala` desinstala antes, así que la marca no se hereda.
- **No llega al APK publicado.** Vive solo en `app/src/canario/`, y en `app/src/main` no aparece. Si llegara, `comprobar-dex.sh:38` rechaza el paquete `app/seguridad/canario`, y `check-manifest.sh --release` rechaza la variante (`:116-121`).
- **La CI no la pide:** no aparece en los workflows.
- **El proveedor no se exporta** (`AndroidManifest.xml:28`), y sus métodos no devuelven ningún dato.

## 2. Las cuentas, contra los registros

| Afirmación | Resultado |
|---|---|
| `java` y los otros cinco veredictos en BIEN | `java`, 30 de 30. De los otros cinco he visto parte de las líneas, y todas las pasadas acaban con `salida 0`, que `canario.sh` no da si uno falla |
| `bloqueada` en rojo | 30 de 30 |
| Volcado: 7 copias del adjunto y 1 de la contraseña, sin semilla ni entradas | 30 de 30 |
| Copia de abrir | 12 de 30 y, tras el último bloqueo, 14 de 30 |
| KEK en la 11 y la 12; clave del adjunto tras el primer bloqueo en la 30 | Cuadra |
| UTF-8 en 6, 13, 18, 23, 26 y 28; tras bloquear, solo 26 y 28 | Cuadra, siempre desde «copiar» |
| De 277 a 661 s, carga de 2,3 a 11,6, parada de 2,7 a 11,8 s | Cuadra |
| Semilla con reservas | En las 23 y en `cierre-normal.txt`; en `cierre-sin.txt`, no |
| La 20 cortada | Solo tiene la cabecera, sin resultado. No cuenta, y la 20 está repetida entera |

**No consta en los registros:** que las 30 usaran el mismo APK. Ninguno guarda su suma; lo afirma el autor.

## 3. Las conclusiones
- **«La causa de la semilla queda probada»:** se sostiene. Sale 24 de 24 con reservas y 0 de 31 sin ellas, y el mismo resultado con el APK de cierre en los dos modos.
- **«La 3.13 puede poner la propiedad»:** cumple la regla de R68-5.
- **Límites bien dichos:** la propiedad no borra nada, y las frecuencias nativas no se comparan entre tandas.
- Lo de las dos entradas, con B-2.

## 4. Los tests
Leídos, los tres de `SinReservasTest` caen si se quita lo que protegen: la marca, el nombre o el valor del campo, y el `check`. En `WorkflowHardeningTest` caen por el guion (`:1578-1579`, con contraprueba en `:1986`) y por el proveedor (`:1988-1989`). La línea de la CI, en I-1.

## Sigue abierto en la 3.4
`emulador-canario` en Android 13 y 16, y la comparación de las `.so`, que el autor dice no haber repetido.

## Revisión experto-seguridad-cripto
No cambian formatos, claves ni permisos. En los registros que he leído solo hay cuentas y nombres de aguja. Pendiente: B-1.

## Revisión Ingeniero Móvil Senior
Un `ContentProvider` es el sitio correcto: Android lo crea antes de `Application.onCreate`. Si la reflexión fallara, el recorrido acabaría en ERROR, no en verde.

## Revisión Doctor Rust PhD
En lo que he leído de este encargo no hay Rust. No he ejecutado `cargo`; las cifras del informe son del autor.

**Textos para el Abogado Digital:** ninguno nuevo.


---

# Revisión corta de `0afd7a88` (R76, punto 2)

**Veredicto: se une.** No hay hallazgos de Bajo en adelante; solo dos Info.

**Alcance:** solo he leído, sin ejecutar nada ni ver el diff. Los «rojos» y los números de tests son del autor. Del código público de Android me fío de lo que cita R76. De los registros he leído el tramo final de la pasada 3; de las tres, líneas filtradas.

Rutas bajo `/home/user/clavero-parte-3a/`. `Juicio.kt` y `Recorrido.kt` están en `app/src/canario/java/app/seguridad/canario/`.

## 1. `en_un_parcel` y `Marca`: bien
- **Son los bytes de R76** (`nucleo/src/canario.rs:713-728`): delante, `1` y el largo en 4 bytes LE; detrás, de 1 a 4 ceros (el del final y el relleno) y `FF FF FF FF`. Con un largo múltiplo de 4 pide 4 ceros, que es lo correcto.
- **Lecturas:** van por `/proc/self/mem`, a búferes de 8 bytes. `ceros + 4` nunca pasa de 8, y `checked_sub` cubre el principio. Pueden asomarse a la zona vecina, pero si no se puede leer da `false`, sin acceso inválido.
- **El 2 no esconde el sello.** El control se mira primero (`:682-691`), y un `Parcel` solo puede salir de lo que antes era 0. No pueden coincidir: las dos marcas ocupan los mismos 8 bytes de delante con valores distintos.
- **Kotlin sigue contando el 2 como copia:** `control` es solo `"1"` (`Juicio.kt:110`), así que entra en `fugas`, en claves, pilas y volcado.
- El test cambia cada byte de alrededor, prueba los cuatro rellenos y las copias a caballo entre dos lecturas (`:1256-1308`).

## 2. `delPortapapeles`: las cuatro condiciones, sin relajar nada
- **Solo se resta** de la contraseña de la entrada 1, en UTF-8 y en la comparación con el testigo (`Juicio.kt:173`). Claves, lo nunca mostrado, pilas y bloques vivos se cuentan aparte y sin restar (`:178-180`).
- **Falla del lado seguro:** si había una copia en el paso anterior, o no se pasa ese informe, no se perdona ninguna (`:195`). Una buena no tapa a una mala.
- **Copia nuestra que se colara:** no he encontrado ningún camino.
  - El JSON lleva comillas delante.
  - El núcleo borra antes de soltar, y un bloque vivo es fallo.
  - Tendría que ser otro `ClipData` nuestro con esa contraseña. En ese paso solo la copia `copySensitive`.
- **No mirar el montón de Java en el paso anterior está bien.** Con la bóveda abierta, la contraseña está siempre ahí en UTF-8 (`r76-android13-3.txt:131`). Contarla anularía la excepción siempre. La condición 3 de R76 ya habla solo de memoria nativa, y el volcado de Java tiene sus propios veredictos.

## 3. El control y el veredicto `portapapeles`: bien
- **Se exige** (`scripts/emulador/canario.sh:26`), y `WorkflowHardeningTest.kt:1612` y `:2024` lo fijan. Si falta el veredicto, también falla.
- **Cae si la marca falla:** pide el testigo en UTF-8, en memoria nativa, fuera de un bloque vivo y con la marca (`Juicio.kt:199-204`). Una excepción acaba en `ERROR`.
- **No puede pasar por otra copia:** los testigos nunca van al portapapeles.
- **El `Parcel` está vivo durante el barrido:** se recicla en el `finally` (`Recorrido.kt:148-156`).
- **No toca lo ya juzgado:** `bloqueada`, los testigos y el volcado de Java se miden antes (`:91-97`). Los demás controles, también.
- **Ponerlo antes de escribir los veredictos es correcto:** así `cobertura` incluye ese barrido y un posible desborde del anillo (`:134`, `:139`).

## 4. Los registros: cuadran con el documento

| Afirmación de `medidas-parte-3.md` | Registro |
|---|---|
| Tres pasadas, de 289 a 360 s | 326, 360 y 289 s, las tres con `salida 0` |
| El control pasa 3 de 3, siempre en un bloque ya soltado | Pasada 1, `:205`; 2, `:248`; 3, `:221` |
| Copia real solo en la 3: 0, 2 y 1, todas con la marca | `:131`, `:160`, `:189` y el resumen `:208`. En la 1 y la 2, cero |
| `bloqueada` no las da como fallo y sigue en rojo | `:227`: no nombra ninguna en UTF-8 |

- «Que esta copia venga del portapapeles queda visto» se sostiene: aparece en «copiar», no estaba antes y lleva la marca.
- «De las de antes no se sabe» también es correcto.

## Info
- **I-1. Quedan textos anteriores a R76.** Los del plan y las medidas R76 se los da a la coordinadora; el del informe no lo asigna.
  - `docs/superpowers/handoff/sdd-3.0/medidas-parte-3.md:100` y `tarea-3.4-informe.md:39`: «se da por la misma» debe ser «sin explicar».
  - `medidas-parte-3.md:117` y `tarea-3.4-informe.md:62`: la condición del bloque soltado, que R76 retira.
  - `docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md:1177`: sigue la regla antigua. **Hay que cambiarlo antes de la 3.13**, o se programaría la condición equivocada.
- **I-2. La excepción no tiene tope de copias.** R76 no lo pide, y el número sale en su línea. Si la app copiara dos veces por error, se vería en la cuenta, pero no fallaría.

## Sigue abierto
Que este control pase también en Android 16, puerta de la 3.13 según R76; lo da la CI.

**Revisión experto-seguridad-cripto:** la excepción pide prueba del origen y no afloja claves, pilas ni bloques vivos. En las líneas que he leído solo hay cuentas y nombres.

**Revisión Ingeniero Móvil Senior:** el control usa solo API públicas, y no pone nada en el portapapeles.

**Revisión Doctor Rust PhD:** sin `unsafe` nuevo en lo que cambia, y los índices están acotados. No he ejecutado `clippy`, los tests ni Miri.

**Textos para el Abogado Digital:** ninguno mío; el límite de R-13 ya lo recoge R76.
