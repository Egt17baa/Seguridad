# Parte 0 bis: la causa de la fila 18 en Android 13

Encargo: buscar la causa, sin arreglar nada (`director-fila-18.md`, R37-3 y R37-4). Lo nuevo es solo de la app de prueba y de sus guiones. **Lo medido en Android es la CI #199 y la #202 (dos veces); lo que añade este *commit* no ha corrido aún en Android.**

## En corto

| Pregunta | Respuesta | Cómo se sabe |
|---|---|---|
| ¿Quién quita el foco? | Android, si el teclado dice por un momento que ocupa toda la ventana: el contenido se queda con alto 0, y `View.sizeChange` llama a `clearFocus`. Ni Compose ni el campo. | Forzado en local con la pantalla real de la app de prueba. **Que en el emulador sea esto, sin medir:** es la hipótesis principal. |
| ¿Le pasa a «De hoy»? | Sí, igual, si se fuerza. En la CI #199 no se vio (3 de 3 bien). | Forzado en local. |
| ¿Por qué en Android 16 no? | Con `targetSdk` 36 la ventana va siempre de borde a borde y el contenido no se encoge. | Forzado en local: con SDK 36 no se pierde nunca. |
| ¿Y en Clavero? | `MainActivity` pide ir de borde a borde, y así no se pierde tampoco en Android 13. La app de prueba no lo pide. **Los diálogos, que tienen su propia ventana, sin comprobar.** | Forzado en local con la app de prueba y `enableEdgeToEdge()`; en Clavero, solo leído (`MainActivity.kt:60`, `:72`). |
| ¿Por qué no vuelve al tocar? | **Sin causa probada.** Lo más probable es que la ventana del teclado se quede con los toques. | Deducido de los tiempos y del código de Android 13. |

## 1. Quién quita el foco

En Android 13, sin borde a borde, con el teclado puesto y quitado (los *insets* se dan a mano en Robolectric, con la ventana con foco y en modo táctil):

| Lo que el teclado deja libre | «Propio» | «De hoy» |
|---|---|---|
| 1 px | conserva el foco | conserva el foco |
| 0 px | lo pierde y no vuelve solo | lo pierde y no vuelve solo |
| 0 px, de borde a borde | conserva el foco | conserva el foco |

El rastro de «Propio», del más cercano al más lejano: `View.clearFocusInternal`, `View.clearFocus`, `ViewGroup.clearFocus`, `View.sizeChange`, `View.setFrame`, `View.layout`. En «De hoy» es el mismo, y encima `AndroidComposeView.onFocusChanged` y `FocusOwnerImpl.releaseFocus`: Compose se entera después. Los contadores dan lo mismo que la #202: «pérdidas de foco sin que lo tenga nadie +1», con la vista y la pantalla sin rehacer.

En AOSP 13: `View.java`, `sizeChange` (alto o ancho 0: `clearFocus`). En AOSP 16 ese código sigue; lo que cambia es que el contenido no se encoge (`PhoneWindow.java`, borde a borde obligatorio).

**Por qué podría ocuparlo todo un momento (leído, sin medir):** al volver, la ventana del teclado es nueva. Hasta que dice qué parte ocupa, Android 13 la cuenta entera (`InsetsSourceProvider.java` resta `mGivenContentInsets` sin mirar `mGivenInsetsPending`), e `InputMethodService.onComputeInsets` da 0 de margen mientras su contenido no está colocado. Es una carrera, y encaja con que no falle siempre.

## 2. Por qué no vuelve al tocar

- Forzado en local, tocar el campo sí le devuelve el foco. No se ha reproducido un campo sordo.
- En la #202, los tiempos cuadran con que ningún toque abriera conexión, **tampoco los que da el guion en «De hoy» para recuperarse**. Eso apunta a toda la pantalla y no a nuestro campo. El guion encontraba el campo en la pantalla, así que tampoco parece que siguiera con alto 0.
- Hipótesis: la ventana del teclado se queda toda la pantalla como zona de toque (`TOUCHABLE_INSETS_VISIBLE` con margen 0). Sería del teclado de prueba en Android 13. El hueco del campo (tocarlo no pide otra conexión) no lo explica por sí solo, porque el foco se había perdido.
- **Mientras no se mida, no se puede decir que a una persona no le pase.** La medida nueva lo separa:

| «Al volver, con N toques» dice | Culpable |
|---|---|
| «toques que llegan a la pantalla»: ninguno | Otra ventana se los queda; la zona de toque del teclado sale al lado |
| Llegan a la pantalla y no a la vista | El sitio o el alto del contenido; salen los altos |
| Llegan a la vista, y no hay ganancia de foco ni conexión | El campo |

## 3. Qué tiene la primera vez

Las tres pasadas de Android 13 que fallan (#199 y las dos de la #202) fallan en la **vez 1** de «Propio». Tras el fallo de la #202 ya no se pudo repetir; en la #199 las veces 2 y 3 fueron bien.

- En la #199, antes hubo toda la vez 1 de «De hoy», con su cambio de teclado. Así que ni «los controles justo antes» ni «el otro teclado arranca de cero» bastan solos para explicar las tres.
- La medida nueva cruza las dos cosas: el otro teclado sin proceso o en marcha, y con los controles justo antes o sin ellos. Con cuatro veces salen las cuatro mezclas.

## 4. Lo que se añade

- **Seis contadores** (`Contadores.kt`): toques que llegan a la pantalla, toques con otra ventana encima, toques que llegan a la vista, veces que la pantalla se queda sin alto, y ganancias y pérdidas de foco de «De hoy».
- **Tres órdenes:** `rastro` (quién quitó el foco la última vez: solo nombres de métodos de Android y Compose, `Rastro.kt`), `altos` (contenido, ventana y teclado) y `borde` (pone la ventana como `MainActivity`).
- **Al perder el foco, antes de tocar nada**, el registro dice el rastro, los altos y las cifras de la ventana del teclado (`di_perdida`, `ventana_del_teclado`).
- **El modo corto, cada vez:** «Propio», «De hoy» y «Propio» de borde a borde, con la pantalla recién abierta (menos «Propio» en la vez 1, que queda como estaba). Si la pantalla nueva sigue sorda, mata el proceso del teclado de prueba y vuelve a abrirla; el registro dice si eso la cura.

## 5. Cómo se lanza

A mano sobre la rama, «Build APK», con `fila_18` = **4**. Corre en Android 13 y 16. La duración no está medida; en la #199, una vuelta entera del contrato en un campo fue de unos 30 a 60 s, y aquí son 12 filas sueltas con la pantalla reabierta. Cada campo que no vuelva suma algo más de un minuto. El trabajo tiene un tope de 230 minutos.

La causa queda **confirmada** si en Android 13 el rastro lleva `View.sizeChange`, sube «veces que la pantalla se queda sin alto» y «de borde a borde» no falla. Queda **descartada** si el rastro es otro.

## 6. Límites

- El test que fuerza la causa no está en la suite: necesita Robolectric, que el proyecto no tiene, y añadirlo es una dependencia nueva. Está en el anexo, para quien lo decida.
- Mirar el rastro y los altos tarda, y va entre el paso 3 y el 4: puede cambiar los tiempos de lo que viene después de la pérdida, no la pérdida.
- Matar el otro teclado es más brusco que un arranque normal.
- `rastro` es el de la última pérdida, sea la de «Propio» o la de «De hoy»; se lee justo después del paso que la cuenta.

## 7. Lo probado aquí

- El test del anexo: bien con SDK 33 y con SDK 36.
- `CampoDePantallaTest` (20), `TurnoDelTecladoTest`, `WorkflowHardeningTest`, `PublicarTest`, `SourceTextsTest` y `PublishedFilesNameNoModelTest`, en verde. `CampoDePantallaTest`, `WorkflowHardeningTest` y `PublicarTest`, otra vez con el código final. Los tests nuevos se escribieron después del código: no hay rojo previo.
- `Fila18Test` (fuera del repositorio): 6 bien y 1 en rojo, el mismo de antes, que espera la decisión de R37-4.
- El modo corto con un `adb` falso: sin fallo, con la pérdida de la fila 18 y con la pantalla sorda. La autoprueba del filtro acepta un rastro y rechaza lo que no lo es.
- `scripts/check-cabeceras.sh`, bien. **Sin correr:** las suites enteras, `jvm-check`, `shellcheck` y los guiones de pantalla, Gboard y memoria, que comparten `campo.sh`.

El *commit* no toca `app/src/main` ni `nucleo/`; no se ha compilado ni comparado el APK publicado.

## Revisión experto-seguridad-cripto

- El rastro no puede llevar datos: una pila solo tiene nombres, solo pasan los de `android.` y `androidx.compose.` (`Rastro.kt`, `nombresDe`), y el guion vuelve a filtrarlos (`campo.sh:57`). `CampoDePantallaTest.elRastroSoloDiceNombres`.
- De `dumpsys window` solo salen cifras (`campo.sh:239`), nunca el volcado. `FLAG_SECURE` no se toca.
- Los contadores no miran el texto ni el sitio del toque. H-8 y R-1 siguen igual: una conexión retirada no escribe.

## Revisión Ingeniero Móvil Senior

- `dispatchTouchEvent` solo cuenta y devuelve lo de siempre (`PruebaCampoActivity.kt:180`); el oyente del alto solo cuenta (`:256`).
- «De hoy» va ahora dentro de un `Box` con `onFocusChanged`: la pantalla de prueba cambia en eso, el campo no.
- La app de prueba no va de borde a borde y Clavero sí. Mientras sea así, en Android 13 la app de prueba no representa a Clavero en esto. Se deja al director.

## Revisión Doctor Rust PhD

- Sin cambios en `nucleo/`, el puente ni la `.so`.

## Textos para el Abogado Digital (revisión final)

- Ninguno: todo es de la app de prueba y de los registros de la CI.

## Anexo: el test que fuerza la causa

Robolectric, en el paquete `app.seguridad.pruebacampo`, con `application = SeguridadApp::class`. Un SDK por ejecución, porque el núcleo no se carga dos veces.

```kotlin
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = app.seguridad.SeguridadApp::class, qualifiers = "w411dp-h891dp-xhdpi")
class ForzadaTest {
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun vistas(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { vistas(v.getChildAt(it)) } else emptyList()
    private fun toca(d: View, y: Float) { val t = SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t + a * 50, a, 300f, y, 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; d.dispatchTouchEvent(it); it.recycle() }
        idle() }
    /** What Android gives a window when the keyboard says that it takes [abajo] px of it. */
    private fun teclado(d: View, abajo: Int) { val i = Insets.of(0, 0, 0, abajo)
        d.dispatchApplyWindowInsets(WindowInsets.Builder().setSystemWindowInsets(i).setInsets(WindowInsets.Type.ime(), i).build()); idle() }
    /** As on a phone: the finger is what is used, and the window has the focus. */
    private fun comoEnUnMovil(d: View) { val i = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(d)!!
        for (que in listOf("mInTouchMode", "mHasWindowFocus")) i.javaClass.getDeclaredField(que).apply { isAccessible = true }.set(i, true) }
    private fun una(hoy: Boolean, borde: Boolean, sobran: Int): Map<Contador, Int> {
        val c = Robolectric.buildActivity(PruebaCampoActivity::class.java).setup(); idle()
        val a = c.get(); if (borde) { a.enableEdgeToEdge(); idle() }
        val d = a.window.decorView; comoEnUnMovil(d); val v = vistas(d).filterIsInstance<CampoSecretoView>().first()
        val y = IntArray(2).also(v::getLocationInWindow)[1]
        toca(d, if (hoy) y + v.height + 84f else y + v.height / 2f)
        assertNotNull(d.findFocus())
        fun foto() = contadores.leer().split(" ").map { it.toInt() }
        val antes = foto(); teclado(d, d.height - sobran); teclado(d, 0)
        val r = foto().zip(antes) { x, z -> x - z }.withIndex().filter { it.value != 0 }.associate { Contador.entries[it.index] to it.value }
        println("SDK ${Build.VERSION.SDK_INT} hoy=$hoy borde=$borde sobran=$sobran -> $r foco=${d.findFocus()?.javaClass?.simpleName}")
        if (r.isNotEmpty()) println("   " + rastro.leer().replace(" ", "\n   "))
        c.pause().stop().destroy(); idle(); return r
    }
    @Test fun sinAltoSePierdeElFoco() {
        val r = una(hoy = false, borde = false, sobran = 0); val h = una(hoy = true, borde = false, sobran = 0)
        val seEncoge = Build.VERSION.SDK_INT < 35
        assertEquals(seEncoge, r[Contador.SIN_ALTO] == 1); assertEquals(seEncoge, r.keys.any { it.ordinal < 3 }); assertEquals(seEncoge, h[Contador.PERDIDAS_DE_HOY] == 1)
        for (hoy in listOf(false, true)) { assertTrue(una(hoy, false, 1).isEmpty()); assertTrue(una(hoy, true, 0).isEmpty()) }
    }
}
```
