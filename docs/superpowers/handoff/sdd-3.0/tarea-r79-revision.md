# Revisión de R79

**Veredicto: con arreglos.** `a75a162c` hace lo que pide R79, §3, y no he encontrado nada de Medio en adelante. Hay tres Bajos: B-1 y B-2 conviene hacerlos **antes de lanzar la CI**, porque cambian lo que esa CI prueba y dice. B-3 puede ir en el mismo *commit*.

**Límites:** aquí solo puedo leer y buscar. No he podido hacer `git show`, ni una copia, ni ejecutar nada. He leído los archivos como están en el árbol. No he probado los arreglos que propongo, y los «rojos» y los números de tests son del autor.

Rutas bajo `/home/user/clavero-parte-3a/`. `Juicio.kt` y `Recorrido.kt` están en `app/src/canario/java/app/seguridad/canario/`.

## Hallazgos

### B-1 (Bajo). `claves-java` se pierde el volcado nuevo (tu punto 5)
`Recorrido.kt:145` solo juzga el del final.
- **Qué se pierde:** la maestra, la KEK, la clave de los datos o la del adjunto en bytes, si quedan en Java tras «abrir y bloquear sin más» y luego se pisan. Se imprimirían (`Recorrido.kt:87`), pero ningún veredicto las daría por malas. R79 añadió el volcado justo porque el final puede perderse copias.
- **Qué haría:** juntar los dos ya. `claves-java` está en `exige`, así que no debe ser menos estricto que `java`.
- **No espero un rojo:** en la CI #217 el barrido de ese paso no encuentra ninguna de las cuatro en Java, en las dos API (`ci217-android13.log:249-270`, `ci217-android16.log:249-270`). En `r79-android13.txt`, el volcado nuevo da «nada» 3 de 3 (`:40`, `:293`, `:529`).
- **Arreglo:** una función como `sobraEnJava`, con `CLAVES_EN_JAVA`, y su caso en `JuicioTest`. Va un poco más allá de la letra de R79, así que díselo al director.

### B-2 (Bajo). Un `java` en rojo se anuncia como «esperado»
`scripts/emulador/canario.sh:77`. Si en la CI sale algo nunca mostrado con las reservas a 0, el trabajo queda verde y dice «rojo esperado hasta la puerta de su tramo». R79, §2, dice lo contrario: eso vuelve al director **antes de la 3.13**.
- **Al revés pasa igual:** un BIEN en `java` avisa de que es «sin que se esperase» (`:76`), cuando ya es lo esperado.
- **Arreglo:** un texto propio para `java`. Si da MAL, `::warning::` con «con las reservas a 0 no se esperaba: vuelve al director (R79)». Sigue siendo informativo.

### B-3 (Bajo). La guarda de fuente tiene dos puntos ciegos
`app/src/test/java/app/seguridad/core/JsonTest.kt:42-43`. Hoy no tapan nada: he buscado todos los `encodeTo…` y `Json` de `app/src/main`, y solo escribe `appJson`.
- **Quita los comentarios antes que las cadenas.** El `/*` de `"*/*"` o `"image/*"` abre un comentario falso, y el código desaparece hasta el siguiente `*/`. Hay 15 líneas así en 12 pantallas, por ejemplo `VaultBackup.kt:231` y `VaultEntryScreen.kt:795`. Un `Json { }` detrás no se vería.
- **Vacía las cadenas con sus plantillas:** `"${Json.encodeToString(a)}"` pasa.
- **Arreglo:** una sola expresión que reconozca a la vez cadenas y comentarios, y que no vacíe las cadenas con `${`. Añadir los dos casos a la lista `bad`.

Las demás formas que he probado a mano caen: `Json(from)`, alias, `typealias`, nombre completo, `with(appJson)`, `it.encodeToString`, `StringFormat`, `appJson::encodeToString` y `Json.Default`.

### Info
- **I-1.** `sobraEnJava(emptyList())` da BIEN (`Juicio.kt:229-230`), y ningún test mira que `Recorrido.kt:147` pase los dos volcados. Hoy los pasa. Bastaría que `canario.sh` exigiera las dos líneas «El volcado de Java, …», como ya hace con la de las reservas (`:63`).
- **I-2.** «BIEN en N de 5» cuenta también una pasada en rojo por otra causa (`canario.sh:97`). Para pasar `java` a `exige` hace falta 5 de 5 **y** el trabajo en verde.

## Lo que preguntabas

**1. La propiedad: bien.**
- **Nombre y sitio:** la cadena exacta está en el dex de las bibliotecas de la variante canario (`external_libs_dex/…/classes3.dex`). La versión fijada es la 1.13.0 (`gradle/libs.versions.toml:13`). Se lee una vez, en el inicializador de `ArrayPoolsKt`.
- **Siempre antes:** solo la leen las reservas, y solo las usa quien escribe. En el `mapping.txt` de release, las únicas que quedan son `CharArrayPool` y `ByteArrayPool`, tomadas desde `encodeToString` y `encodeToStream`. No queda ningún lector con búfer.
- **Otros caminos:** la importación (`ImportJson.kt:204`, `ImportKdf.kt:337`) no las toca. Un `Service`, un `ContentProvider` o un *widget* tampoco se adelantarían: para escribir hay que evaluar `appJson`, y eso pone antes la propiedad. Con varios hilos, el cerrojo del inicializador lo cubre.
- **R8:** `setProperty` tiene efectos, así que no puede quitarlo ni moverlo detrás. En `jsonBytes`, `appJson` se lee antes de tomar el búfer (`mapping.txt:416304-416315`). Ese archivo es de **antes** del *commit* (`getAppJson` sale en la línea 8), y el canario va sin R8: en release no está medido.
- **Otras reservas:** no he encontrado ninguna. Las dos obedecen al mismo tope (`mapping.txt:177185` y `:478839`). Los arrays descartados al crecer y el `String` final siguen yendo al recolector, como dice el KDoc.
- **Coste con 24 MiB: pequeño, por cálculo y sin medir.** Un búfer de más de 2 Mi caracteres ya no se guardaba antes. Solo se pierde el arranque desde uno mediano: menos de un 10 % de lo que se copia al crecer. Me apoyo en que el búfer se duplica, que recuerdo de la biblioteca y no he comprobado en el `.jar`. `jsonBytes` reserva además unos 800 bytes por llamada. Lo dirá la puerta 1.

**2. La guarda:** cae con casi todas las formas; faltan las de B-3. El test del tope es bueno: tiene control sin `appJson` y comprueba el cargador de clases (`JsonTest.kt:28`, `:33-34`).

**3. Los dos volcados: bien.** Uno ausente, cortado o vacío no llega a dar BIEN. El núcleo exige un `hprof` entero y con objetos (`nucleo/src/canario.rs:775-807`), y falla si algo no se lee (`:827`). `leerInforme` rechaza uno sin bytes (`Juicio.kt:112`). Cualquier excepción acaba en `ERROR`, que es rojo.
- El volcado nuevo va después del barrido de su paso, así que no altera `tras solo abrir`. Podría dejar restos nativos para los pasos siguientes; eso daría un rojo de más, no un verde falso.

**4. Las cinco pasadas: bien.**
- La CI pide 5 (`.github/workflows/build-apk.yml:1705`), y `WorkflowHardeningTest.kt:2043-2044` lo fija.
- `(set -e; una)` corre con `set -e` activo (`canario.sh:91-94`), el bucle no tiene salida anticipada y una roja pone el trabajo en rojo (`:96`, `:100`).
- Cada pasada desinstala, instala y borra el resultado anterior.
- **Tiempo:** en la CI #217, una pasada tardó de 52 a 58 s, sin el volcado de más. Cinco caben en los 30 minutos. Si una se cuelga (hasta 1200 s), el paso puede cortarse antes de la quinta, pero en rojo.
- **`SinReservas`:** no queda en código, manifiesto, guiones ni tests. Solo en documentos, como historia, y en el plan (`2026-12-24-clavero-3.0-parte-3.md:1190-1193`), que sigue pidiendo en la 3.13 lo que ya está hecho; R79 se lo encarga a la coordinadora.

## Secciones finales

**Revisión experto-seguridad-cripto:** no se relaja ningún veredicto, y el KDoc dice bien que la propiedad no borra nada (`core/Json.kt:12`). B-1 cierra el único hueco en las claves. En los registros que he leído solo hay cuentas y nombres.

**Revisión Ingeniero Móvil Senior:** el orden de inicialización es correcto en ART y con varios hilos. Quedan sin medir release con R8 y el coste al guardar.

**Revisión Doctor Rust PhD:** según el informe, `nucleo/` no cambia; no lo he comprobado con el diff. He releído `barrer_hprof` y rechaza los volcados incompletos.

**Textos para el Abogado Digital (revisión final):** ninguno nuevo.

---

## Repaso de R79

**Veredicto: se une.** B-1 a B-3, I-1 e I-2 quedan cerrados. No he encontrado nada nuevo que arreglar antes de unir.

**Límites:** solo he leído los archivos del árbol, sin poder hacer `git show` ni ejecutar nada. Los tests y los «rojos» son del autor. Rutas bajo `/home/user/clavero-parte-3a/`.

## 1. Los cinco puntos

| Punto | Estado |
|---|---|
| B-1 | **Cerrado.** `java` y `claves-java` juzgan la misma lista, con los dos volcados (`Recorrido.kt:145-148`, `Juicio.kt:229-230`). `JuicioTest.kt:186-189` prueba una clave en cada uno por separado |
| B-2 | **Cerrado.** Un `java` en MAL avisa de que vuelve al director, y uno en BIEN ya no es «sin que se esperase» (`canario.sh:81-82`). Los patrones nuevos no afectan a `bloqueada` ni confunden `claves-java` con `java` |
| B-3 | **Cerrado.** Una sola expresión trata textos y comentarios, y conserva los textos con `${` (`JsonTest.kt:44-58`). Los dos huecos están entre los casos malos (`:88-89`) |
| I-1 | **Cerrado.** El guion exige los dos volcados (`canario.sh:65-67`). Las dos líneas coinciden con `Recorrido.kt:87` y `:99` |
| I-2 | **Cerrado.** Una pasada en rojo no suma en «BIEN en N de 5», y se dice (`canario.sh:104`, `:107`). El `continue` va después de apuntarla en `rojas`, así que el trabajo sigue acabando en rojo |

`WorkflowHardeningTest.kt:1669-1672` fija lo nuevo, con contrapruebas en `:2082-2084`.

## 2. Los dos límites

**La guarda de `JsonTest`: sí puede dar un verde falso, pero hoy no lo da.**
- **Precondición exacta:** una plantilla con llaves a dos niveles **y** comillas dentro, como `"${ a { b { f("x", Json.encodeToString(a)) } } }"`. El texto se corta en la comilla interior, y lo que va detrás se vacía.
- **Hoy no pasa:** en `app/src/main` no hay ninguna plantilla de una línea con dos niveles de llaves. Además, he buscado aparte los `Json` y `encodeTo…`: solo escribe `appJson`.
- **Hay una segunda red parcial:** si otro `Json` escribiera antes que `appJson` en el recorrido, el tope no sería 0 y el canario fallaría (`Recorrido.kt:101`). Si escribe después, no guarda nada, porque el tope ya se ha leído.
- Se puede dejar como límite. Bastaría una línea en el KDoc que diga que más adentro no se ve; ahora solo dice «one level deep».

**El aviso de `java` que no sale: no da un verde falso.**
- Si cae un exigido, la pasada está en rojo, no cuenta y el trabajo acaba en rojo (`canario.sh:104`, `:108`).
- La línea «VEREDICTO java: MAL…» se escribe antes, con el resto del resultado (`:58`). Solo falta el `::warning::`.
- **Al leer una CI en rojo,** hay que mirar esa línea en cada pasada, no solo los avisos.

**Lo que sí queda verde a propósito:** si solo falla `java`, el trabajo sale verde con el aviso. Es lo que manda R79 hasta tener 5 de 5. Para pasarlo a `exige` hay que leer «BIEN en 5 de 5» en las dos API, no solo ver el trabajo en verde.

## 3. Las cinco pasadas en la próxima CI

**En el código no veo nada que lo impida. Falta unirlo.**
- **La rama principal no lo lleva todavía.** En `/home/user/Seguridad`, `build-apk.yml:1705` llama a `canario.sh` sin el 5, y el guion es el de antes. `progress.md:1018` dice que la CI #218 salió sin R79: **la #218 no vale para el 5 de 5**. La que cuente tiene que lanzarse después de unir `a75a162c` y `cc210b93`.
- **Al unir,** comprobar que quedan el `5` del workflow y las líneas nuevas de `WorkflowHardeningTest`. La rama principal aún tiene allí la de `CANARIO_SIN_RESERVAS` (`:2079`), que debe irse.
- **Cómo lanzarla:** a mano, fuera de `main` y con `fila_18` vacío (`build-apk.yml:1662`). Necesita `nucleo` y `canario` en verde.
- **Tiempo:** en la CI #217, una pasada tardó de 52 a 58 s. Con el volcado de más, sin medir, cinco deberían caber de sobra en los 30 minutos del paso (`:1704`).
- **Las dos API son independientes** (`fail-fast: false`, `:1668`), y una pasada en rojo no corta las demás.
- **Lo único que puede dejar pasadas sin hacer** es que alguna se cuelgue: cada una puede esperar hasta 1200 s, y el paso se cortaría. Saldría en rojo.

## Secciones finales

**Revisión experto-seguridad-cripto:** `claves-java` es ahora más estricto y no se relaja nada. Las líneas nuevas solo llevan nombres y cuentas.

**Revisión Ingeniero Móvil Senior:** `Recorrido.kt` solo cambia qué se juzga, no el orden de lo que mide. El emulador no se ha repetido, y me parece bien: lo dirá la CI.

**Revisión Doctor Rust PhD:** no aplica; el informe no apunta cambios en `nucleo/`, y no lo he comprobado con el diff.

**Textos para el Abogado Digital (revisión final):** ninguno nuevo.
