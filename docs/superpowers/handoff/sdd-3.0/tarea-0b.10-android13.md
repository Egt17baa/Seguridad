# Tarea 0b.10. La fila 18 en Android 13 (CI #199)

Solo lectura y tests locales: el campo, los guiones y la CI no han cambiado.

## Resultado

- **Una letra se perdió de verdad.** No es una lectura temprana del guion.
- **Fue en nuestro lado, por eliminación:** la letra llegó a una conexión que Android daba por buena, y nuestro campo la descartó sin decirlo. Eso pasa cuando la vista ha perdido el foco después de pedir esa conexión.
- **Qué quitó el foco no se sabe.** El registro no lo dice y no lo he reproducido. Hasta medirlo, la causa no está cerrada.
- **Hay un defecto seguro, haya sido esa la causa o no:** una conexión retirada sigue contestando a las lecturas como si estuviera viva. El teclado, y nuestro guion, creen que la letra ha entrado.

## 1. ¿Del campo o del guion?

En la vez 1 de 3, el paso 3 (cambiar de teclado y volver) dejó bien «abcd». En el paso 4 el teclado mandó «e», contestó `hecho`, y el campo siguió en 4 unidades, las de antes de la orden.

| Posibilidad | ¿Encaja? | Por qué |
|---|---|---|
| El guion leyó demasiado pronto | No | `mira` vuelve a leer 1 s después y seguía en 4; `hecho` llega después de que la app conteste a una lectura mandada detrás de la letra, por la misma cola |
| La letra fue a otro campo | No | El resumen lleva los siete campos, y `juicio` habría dicho «hay texto en…» (`emulador.py:166-168`) |
| Android ya había cerrado esa conexión | No | Con la conexión cerrada, las lecturas dan nulo y el teclado contesta `sin respuesta`, no `hecho` (`RemoteInputConnectionImpl`, android-13.0.0_r1, `commitText` y `getTextBeforeCursor`; `OrdenesDePrueba.kt:118`) |
| R-4: una orden por la conexión que Android tira | No | Solo deja sorda a la buena si esta ya había escrito, y aquí aún no había escrito. Además, en Android 13 la tirada tampoco llega al teclado (`startInputInner`) |
| El núcleo rechazó la letra | Muy improbable | El campo siguió escribiendo al tocarlo; un error interno lo habría cerrado |
| **La vista había perdido el foco** | **Sí** | `onFocusChanged(false)` retira todas las conexiones (`CampoSecretoView.kt:276`). Android sigue con la suya, a propósito: no cuenta la pérdida de foco de una vista (`ImeFocusController.onViewFocusChanged`). La lectura da «» y el teclado dice `hecho`. Al tocar el campo se pide otra y vuelve, como dice el registro |

El guion tiene un hueco: `espera_editor` comprueba que el teclado tiene un campo, no que el campo tenga el foco. Tampoco apunta el foco al fallar.

**Comprobado en local** con la vista y las conexiones reales, Robolectric (API 36) y un doble de `RemoteInputConnectionImpl` escrito a partir de Android 13. No es Android 13.

| Secuencia | El teclado dice | Texto |
|---|---|---|
| Cambio normal, y con las dos activaciones de Android 13 | `hecho` | 5, bien |
| Orden por la conexión tirada antes de la «e» | `hecho` | 5, bien |
| Android cierra la conexión antes de la «e» | `sin respuesta` | 4 |
| **La vista pierde el foco antes de la «e»** | **`hecho`** | **4, como en la CI** |
| Lo pierde y lo recupera, y el teclado sigue con la misma conexión | `hecho` | 4, como en la CI |

En la última, el campo pide `restartInput` al recuperar el foco (`CampoSecretoView.kt:273`). Android 13 cerraría entonces la conexión vieja y el teclado diría `sin respuesta`; por eso encaja peor. El doble no sigue ese reinicio.

## 2. Android 13 frente a 16

Leído en AOSP (`android-13.0.0_r1` y `android-16.0.0_r1`). La imagen de la CI es la `google_apis` r17 y puede tener cambios posteriores.

- **Igual en los dos:** al cambiar de teclado, Android desactiva la app, la desune y la vuelve a activar, y cada paso puede pedir otra conexión. Al unirse el teclado pide una más y la tira. Las órdenes por una conexión cerrada se descartan. La pérdida de foco de la vista no cierra la conexión.
- **Distinto:** Android 13 avisa al servicio de teclados con una llamada que espera respuesta, dentro del hilo principal; Android 16 puede hacerlo sin esperar (`Flags.useZeroJankProxy`; no sé cómo lo lleva esa imagen). Cambian los tiempos, no las reglas.
- **Ninguna de esas diferencias quita el foco a la vista.** Por lectura no se explica que falle en 13 y no en 16. Tampoco está demostrado que sea cosa de la versión: la fila 18 salió bien las tres veces en las cinco pasadas de Android 16 con registro guardado que he mirado (#190, #192, #194, #196 y #198), y en Android 13 solo hay tres repeticiones.

## 3. Qué vería una persona

- **Se pierde lo que escriba** hasta que vuelva a tocar el campo. Lo anterior se queda, sin letras de más ni en otro orden. En la CI solo se mandó una letra: que se pierdan las siguientes sale del código.
- **La única señal es que no aparece el círculo nuevo**, y que el campo se pinta sin foco: sin cursor y con el borde fino. El teclado no avisa, y el campo no manda a TalkBack ningún aviso de cambio. Si mira el teclado, puede no notarlo.
- **Al abrir la bóveda** saldría «Contraseña incorrecta»: molesta, no pierde datos.
- **Al guardar la contraseña de una entrada**, que no se repite, se podría guardar incompleta. Es el caso grave.
- **Al crear la maestra**, repetirla lo descubre, salvo que falle igual las dos veces.
- Solo se ha visto tras cambiar de teclado. Si la causa es el foco, otro motivo que lo quite tendría el mismo efecto.

## 4. Propuesta

Es una propuesta: nada de esto está hecho.

1. **Medir antes de tocar el campo.** Al fallar una fila, y **antes** de `retoma`, que toca el campo y borra la prueba, preguntar a la pantalla `foco` y `ventana`, que ya existen. Y contar en la app de prueba las órdenes descartadas y su motivo: conexión relevada, o retirada con todas. Solo cifras.
   - «sin campo» en `foco`: el foco se ha perdido, y hay que buscar quién lo quita.
   - «1» en `foco`, con descartes: el defecto está en el turno.
   - «1» y cero descartes: mi eliminación es falsa.
2. **Que una conexión retirada no parezca viva.** `getTextBeforeCursor` y `getTextAfterCursor` darían nulo, que es lo que Android define para una conexión que ya no vale, y no revelan nada. Así el guion diría `sin respuesta`. **Esto no salva la letra:** hace visible el fallo.
3. **Que el campo se recupere, según lo que salga en 1.** Si la vista tiene el foco y descarta una orden, que pida otra conexión una vez. Si no lo tiene, no debe tomarlo ni aceptar la letra: aceptarla abriría H-8. Entonces el arreglo es la causa que quita el foco.

**El test que falla hoy.** Llega al paso 3, pasa el foco a otro campo y manda «e» por la conexión de antes. Exige que el teclado no conteste `hecho`:

```
z_ROJO_retiradaNoContestaHecho: AssertionError: Values should be different. Actual: hecho
```

Hoy: 7 tests, 1 fallo, ese. Con el punto 2 aplicado a una copia fuera del repositorio: 7 de 7. No está confirmado en la rama, porque la dejaría en rojo. Al aplicarlo hay que cambiar también `CampoDePantallaTest.lasCincoLecturasNoDanNada`, que hoy fija el texto de esas dos lecturas. El test prueba el defecto seguro, no lo que quitó el foco.

**Cuántas repeticiones de la fila 18 en API 33.** Una de tres dice muy poco: el intervalo del 95 % va del 1 % al 91 %.

| Para qué | Repeticiones |
|---|---|
| Volver a verlo, si falla 1 de cada 3 | 8 (96 % de verlo) |
| Volver a verlo, si falla 1 de cada 10 | 29 (95 %) |
| Creerse el arreglo: menos del 10 % de fallos | 29 seguidas sin ninguno (95 %) |
| Menos del 5 % | 59 seguidas |

Propongo **30 para diagnosticar**, sin parar en el primer fallo, y **60 seguidas sin ninguno para cerrar**. Tienen que ser solo de la fila 18 y en API 33. Con 60, un fallo de 1 de cada 100 aún podría no verse. Conviene la misma tanda en Android 16, para saber si depende de la versión.

## Para `progress.md`

- **Fila 18 en Android 13 (CI #199), mirada:** se perdió una letra de verdad; no es una lectura temprana. Por eliminación, la descartó nuestro campo: la conexión seguía viva para Android y retirada para la vista, como cuando pierde el foco. Qué quitó el foco no se sabe ni se ha reproducido: la causa sigue abierta. Defecto seguro: una conexión retirada contesta como viva y el teclado dice `hecho`; hay un test en rojo, descrito y sin confirmar en la rama. Propuesta para el director: medir foco y descartes al fallar, lecturas nulas en la conexión retirada, y 30 repeticiones en API 33 para diagnosticar y 60 sin fallos para cerrar (`tarea-0b.10-android13.md`).

## Revisión experto-seguridad-cripto

- Es un fallo de integridad y disponibilidad: puede guardarse una contraseña incompleta. No revela nada ni escribe en otro campo.
- La propuesta no relaja H-8 ni R-1: una conexión retirada sigue sin escribir (`TurnoDelTeclado.kt:40`, `:65`). El nulo no da más información que «».
- Lo que se añadiría al registro son cifras y las frases fijas que ya admite `campo.sh:43`.

## Revisión Ingeniero Móvil Senior

- `CampoSecretoView.kt:273-276`: al perder el foco se retiran todas; al volver se pide `restartInput`. Las dos ramas hacen lo previsto en el test local.
- `ConexionDelCampo.kt:66` y `:53`: la orden se descarta y la lectura contesta. Ahí está la contradicción.
- El valor que devuelve `commitText` no llega al teclado, así que solo una lectura puede decirle que la conexión no vale.
- Sin comprobar: Android 13 real, un móvil, y si Gboard hace algo útil al recibir el nulo.

## Revisión Doctor Rust PhD

- No toca `nucleo/` ni el puente. El núcleo no aparece como causa: el campo siguió escribiendo después.

## Textos para el Abogado Digital (revisión final)

- Ninguno: no cambia ningún texto de la app ni de la documentación publicada.
