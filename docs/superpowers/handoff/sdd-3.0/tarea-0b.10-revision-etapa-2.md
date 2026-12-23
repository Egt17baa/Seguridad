# Revisión de la 0b.10, etapa 2 (`f0852d22..92ab629e`)

## Veredicto

**Se puede unir y lanzar la pasada 2 después de arreglar I-1 e I-2, los dos en `campo-contrato.sh`.** Con el guion de hoy, la pasada puede salir verde en dos casos: con el teclado sin esconderse, y con una letra perdida en el diálogo.

- Sin Críticos. 2 Importantes, 6 Menores.
- En los tres cambios del campo no he encontrado ningún fallo que bloquee.
- Robolectric está bien, y nada llega a la firma ni a `main`.

**Base, en una copia de `92ab629e` con Gradle `--offline`:** 115 tests, 0 fallos (los 84 de `pruebacampo` y los 31 de `WorkflowHardeningTest`).

## Hallazgos

### I-1. Importante: la pasada 2 no exige ver que el teclado se esconde
- **Dónde:** `scripts/emulador/campo-contrato.sh:104-113` (`mira_si_se_esconde`) y `:391`.
- **Escenario a:** el cambio 1 de R39-3 no hace nada en Android de verdad. La orden siguiente da `sin respuesta` por el cambio 2, así que la pérdida cuenta como «avisada».
  - Cumple la letra de R39-6 («se esconde, o `sin respuesta`»), pero B11 queda sin medir.
  - Gboard no enseña nada por una lectura nula: quien escribe no se entera.
- **Escenario b:** `asoma` no tiene control positivo. Un 0 fijo, o un 0 de un instante al cambiar de teclado, que es justo cuando ocurre la pérdida, se lee como «se esconde».
- **Evidencia:** simulación con las funciones reales del guion y un `adb` falso.
  - El teclado nunca se esconde: «el teclado sigue ahí; la orden, sin respuesta (4)» y «La fila 18 se cumple».
  - `asoma` siempre 0 y la orden callada: «el teclado se esconde (4)» y «se cumple».
- **Arreglo:**
  1. Antes de cada fila, exigir `asoma` = 1 en esa ventana, también en el diálogo. Si no, «sin medir».
  2. Tras la pérdida, exigir dos 0 seguidos, separados al menos 0,5 s.
  3. Si no se esconde, rojo, aunque la orden dé `sin respuesta`. Esto es más estricto que R39-6; si el director no lo quiere, que al menos lo exija en una pérdida del control.

### I-2. Importante: una letra perdida sin pérdida de foco no pone roja la pasada en el diálogo ni en la ventana antigua
- **Dónde:** `:169` (`callada` pide `perdido`), `:365` (`se_apunta=1`) y `:390`, que solo juzga dentro de `if pierde`.
- **Escenario:** el teclado dice `hecho` y falta una letra, pero ningún contador de foco sube. Pasa, por ejemplo, con una conexión tirada o relevada.
- **Evidencia:** simulada la pérdida en las 10 filas del diálogo, en 13 y en 16. Salen «la fila 18 falla, 10» y «La fila 18 se cumple». De borde a borde, el mismo caso sí da rojo.
- **Por qué importa:** R39-5 dice que el diálogo bloquea si falla B11, y R39-6 pide «nunca `hecho` con la letra descartada».
- **Arreglo:** en la rama `distinto` de `una_fila`, con `veces` puesto y un campo nuestro, apuntar la letra callada aunque no haya pérdida de foco. En `un_caso`, juzgarla fuera de `if pierde`.

### M-1. Menor: el límite declarado es real, y tocar el campo no lo cura
- **Dónde:** `CampoSecretoView.kt` (`performClick`) y `TurnoDelTeclado.seQuedoSin`.
- **Escenario:** si Android tira una conexión sin cerrarla, `vivos` no baja y tocar no pide otra. Si además llega una orden por la tirada, la buena queda relevada y el campo queda sordo.
- **Evidencia:** dos tests míos, en rojo con el código de hoy: `tiradaSinCerrar` y `relevadaPorLaTirada`. Con `if (isFocused) pideOtraConexion()` pasan los dos.
- **Alcance:** no he encontrado un camino de Android que lo provoque. Perder y recuperar el foco cura el caso relevado.
- **Arreglo:** pedir otra conexión en cada toque con foco. Cuesta un `restartInput` por toque, que corta la composición, y cambia `alTocarloConFocoYSinConexionPideOtra`, que hoy exige que no lo pida. No bloquea: basta con dejarlo con nombre y decidirlo antes de la parte 4.

### M-2. Menor: ningún test de la JVM comprueba que se llama a `restartInput`
- Sin `teclado.restartInput(this)` pasa todo: el test mira el contador `REINICIOS`, no la llamada.
- Sin la petición al ganar el foco (`:289`) también pasa todo.
- **Arreglo:** contar las llamadas con un *shadow* de `InputMethodManager`, y añadir un test de perder y recuperar el foco.

### M-3. Menor: un campo sordo recién abierta la pantalla no da rojo si lo cura otro proceso
- **Dónde:** `prepara`, `:262-280`. Solo se apunta, también de borde a borde.
- **Arreglo:** si el motivo es del campo según la tabla de R39-4 (tiene foco y no pide conexión, o no escribe), rojo.
- El sordo **tras perder el foco** sí da rojo desde `92ab629e`; comprobado en la simulación.

### M-4. Menor: el control cuenta cualquier pérdida, no la de la causa
- **Dónde:** `con_perdida[antigua]`. R39-2 pide el contador de la causa.
- **Arreglo:** contar solo las filas con «sin alto» y pérdida a la vez.
- Con 8 de 30 en la #204, pedir 2 de 20 es razonable. Si son independientes, un control sano daría menos de 2 cerca del 2 % de las veces.

### M-5. Menor: la guarda del guion no fija cuatro líneas que pueden dar un verde falso
Con estas alteraciones, `WorkflowHardeningTest` sigue verde:
- quitar `if [ "$caso" = borde ]; then se_apunta=""; fi` (los fallos de borde a borde dejan de juzgarse);
- `callada=""` en lugar de `callada=1`;
- `se_apunta` puesto en el resumen (el control y lo no medido dejan de dar rojo);
- aceptar cualquier respuesta de `asoma`.

**Arreglo:** añadir esas líneas a la lista exacta.

Otras tres tampoco las caza: no abrir la ventana antigua como antigua, que `campo.sh` no pase `antigua`, e `if false` en lugar de `if pierde`. Esas dejan el control a 0, y eso pone roja la pasada.

### M-6. Menor: la guarda de los artefactos fija nombres, no contenido
- Caza `path: app/build`, una carpeta añadida y un paso escrito en una línea.
- `upload-artifact/merge`, `Actions/Upload-Artifact` y `actions/cache/save` no los caza ella, pero sí otras guardas cuando el paso va en `emulador-fila-18`. En otros trabajos no lo he probado.
- No caza `cp app/build/robolectricSinRed/*.jar Clavero-prueba-campo.apk`.
- Es aceptable, porque habría que hacerlo a propósito. Conviene que el comentario diga «por nombre».

## Los cuatro puntos

### 1. El campo
**¿Se esconde cuando no debe?** No he encontrado ningún caso.

| Caso | Qué pasa | Cómo lo sé |
|---|---|---|
| Otra vista toma el foco | No esconde | Test |
| Lo recupera enseguida | No esconde | Test |
| La ventana no tiene el foco (diálogo, otra app) | No esconde | Test |
| Giro o vista retirada | No esconde | Lectura |
| TalkBack | Su foco es otro, y su toque llega a `performClick` | Lectura |
| Paso entre campos de Compose | Solo parpadearía si el foco quedara en «nadie» más allá del `post` | Sin medir; lo diría B9 |

**¿Queda algún descarte en silencio?** Tres casos:
- el de M-1;
- la pérdida con la ventana sin foco (por lectura, Android rehace la conexión al volver; sin medir);
- que el foco lo tome una vista sin editor, como la de Compose. Cuenta como «por otra vista» y el teclado se queda. B11 no lo cubre por diseño; que quede con nombre para la parte 4.

**¿Rompen algo las lecturas nulas?** Por lectura, no. Solo las da una conexión retirada; la viva sigue dando `""`, y Android ya da nulo en una cerrada. El borrado por una retirada ya no hacía nada. Falta verlo con Gboard en 13 y 16 (pasada entera).

**¿Se cuela texto en una conexión que no toca?** No. `vale` es el mismo criterio para leer y escribir, y quitar la tanda lo caza un test.

### 2. Los tests

| Alteración | ¿La cazan? |
|---|---|
| Quitar `hideSoftInputFromWindow` | Sí |
| Esconder sin esperar al `post` | Sí (2 tests) |
| Quitar solo una de las dos comprobaciones de la ventana | No: la otra la cubre |
| Quitar las dos | Sí |
| `getTextAfterCursor` siempre `""` | Sí (2) |
| `vale` sin mirar la tanda | Sí |
| Quitar la petición al tocar | Sí |
| Pedir siempre al tocar | Sí |
| Quitar la petición al ganar el foco | **No** (M-2) |
| Quitar la llamada a `restartInput` | **No** (M-2) |

- Los tests de `FocoSinAltoTest` siguen verdes con las cinco alteraciones del campo en que los ejecuté. Es lo esperado: prueban la causa de Android, no el arreglo.
- Quitar `enableEdgeToEdge` lo debería cazar `conUnPixelODeBordeABordeNo` en 13. Es por lectura; no lo ejecuté.

### 3. El guion y el flujo
- El control con 0 pérdidas, lo que queda sin medir y el tiempo agotado dan rojo. Los verdes falsos son I-1, I-2 y M-3.
- `fila_18` solo decide qué trabajos corren y el número de veces. Usarla en `firma`, por `inputs` o por `github.event.inputs`, da 3 tests en rojo.
- Quitar Android 16 de la matriz, añadir `|| true` o dejar la pasada sin ventana antigua también dan rojo.
- `emulador-fila-18` es manual, no corre en `main` y no tiene secretos ni entorno.

### 4. Robolectric
- **Versiones** fijas: Robolectric 4.18.1, las dos imágenes y Tomcat 9.0.125.
- **Verificación:** en `verification-metadata.xml` solo se añaden componentes. `javax.annotation-api` ya no está en el classpath.
- **Sin descargas:** con la carpeta de imágenes vacía, los 7 tests fallan con «Unable to locate dependency» y la carpeta sigue vacía.
- **Bouncy Castle** sigue en 1.87.
- **Alcance:** solo está en `testPruebaCampoImplementation`; no va en ningún APK (por lectura).
- **Sumas:** eran 71 archivos nuevos en `4f3283ad`; ahora son 70 (salen 3 de `javax` y entran 2 de Tomcat).
  - Contrastados con los repositorios de Maven: 14 por SHA-256 y 53 por SHA-1, que es más débil. El `.jar` de Tomcat está entre estos últimos.
  - Quedan 3 sin contrastar por el límite de peticiones (429): el POM de Tomcat, `guava-33.7.2-android.jar` y el POM de `snakeyaml` 2.7. No es un indicio en contra.

## Lo no comprobado
- Nada en un emulador ni en un móvil: ni que el teclado se esconda de verdad, ni Gboard, ni TalkBack, ni el parpadeo entre campos.
- La simulación del guion usa sus funciones, pero con respuestas inventadas. Prueba la lógica de los juicios, no los tiempos.
- La pasada 1 (#204) la he leído en su registro: 8 de 30, 0 de 30 y 0 de 10, y las 8 vuelven con un toque. Es anterior a los tres cambios: no dice nada de que el teclado se esconda.
- En esa pasada el diálogo se quedó una vez sin alto, sin perder el foco. En el diálogo la causa sigue siendo posible, y por eso pesa I-2.
- La licencia no la he mirado, como pedía el encargo.

No he escrito en el árbol del autor, y mi copia está borrada.

## Revisión experto-seguridad-cripto
- El riesgo es una contraseña guardada incompleta sin aviso. El campo lo reduce (`CampoSecretoView.kt:314`, `ConexionDelCampo.kt:57`); la prueba de que funciona en Android depende de I-1 e I-2.
- Las lecturas nulas no revelan nada nuevo: la conexión viva sigue sin dar texto.
- No se toca cifrado, formatos ni permisos. Las órdenes nuevas (`asoma`, `vista`, `rastro`) son solo de la app de prueba y no dan texto.
- Cadena de suministro: ver el punto 4.

## Revisión Ingeniero Móvil Senior
- Mirar el foco en un `post` y volver a mirar la ventana es lo correcto (`CampoSecretoView.kt:307-316`), y no toma el foco por su cuenta.
- `restartInput` solo cuando hace falta es prudente, pero depende de que Android cierre bien sus conexiones (M-1).
- `forkEvery = 1` está justificado por la `.so` del núcleo.
- Puertas para la parte 4: cada tipo de ventana con campo propio, y el foco en una vista sin editor.

## Revisión Doctor Rust PhD
Sin cambios en `nucleo/` ni en el puente. Los tests usan el núcleo real a través de `BuferNativo`. Nada que señalar.

## Textos para el Abogado Digital (revisión final)
- `README.md`, «Tests del campo de contraseña (3.0)»: es texto publicado nuevo. En lo técnico es cierto que no van en el APK.
- Las notas de la 3.0, si B11 se queda: al perder el foco, el teclado se esconde y hay que tocar el campo otra vez.

## Para `progress.md`
- **Etapa 2 de R39, revisada** (`f0852d22..92ab629e`): 0 Críticos, 2 Importantes y 6 Menores. Se puede unir y lanzar la pasada 2 tras arreglar I-1 e I-2, los dos en `campo-contrato.sh`.
- **I-1:** la pasada queda verde aunque el teclado no se esconda, y `asoma` no tiene control positivo. Exigir 1 antes de la fila y 0 sostenido después. Que no se esconda dé rojo es más estricto que R39-6: para el director.
- **I-2:** una letra perdida con `hecho`, sin pérdida de foco, solo se apunta en el diálogo y en la ventana antigua; tiene que dar rojo.
- **Menores:** M-1, límite con nombre: una conexión tirada sin cerrar no se cura al tocar (decidir antes de la parte 4); M-2, `restartInput` sin test; M-3, sordo recién abierta la pantalla; M-4, control por la causa; M-5, cuatro líneas sin guarda; M-6, artefactos por nombre.
- **Robolectric:** fijo, verificado y sin red; Bouncy Castle sigue en 1.87; 67 de 70 archivos nuevos contrastados con los repositorios de Maven (53 de ellos por SHA-1).
- **Base:** 115 tests, 0 fallos. Nada medido en Android con los tres cambios.
