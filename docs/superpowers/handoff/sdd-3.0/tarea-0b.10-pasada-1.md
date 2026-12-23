# Parte 0 bis: la pasada 1 de la fila 18 (R39-4 a R39-6)

Solo medida. El campo hace lo mismo que antes: solo se añaden cuentas y una lectura. **Nada de esto ha corrido aún en Android.**

## Cómo se lanza

`gh api -X POST repos/{owner}/{repo}/actions/workflows/build-apk.yml/dispatches -f ref=ccr-ad702c64-hbv0n0 -f 'inputs[fila_18]=30'`

El trabajo `emulador-fila-18` corre solo en Android 13. La pasada 2 vuelve a poner Android 16 en la matriz.

## Qué mide

- **30 parejas** de «Propio» en la ventana antigua y de borde a borde. En las impares va primero la antigua, y en las pares la de borde a borde. Dos parejas de cada cuatro van justo después del control que mueve el foco y lo quita, como en la #202.
- **10 de «Propio del diálogo»**, una cada tres parejas.
- **Cada caso empieza con la pantalla recién abierta.** Desde ahí, y mientras dura la medida de una pérdida, no se vuelve a abrir hasta la tercera cura.

## Tras cada pérdida o fallo

1. **Antes de tocar nada:** ancho, alto y parte a la vista del campo; cuántas vistas, de él hacia arriba, esperan a colocarse; si tiene el foco; a quién sirve el teclado y quién va después; y la ventana del teclado.
2. **Tres curas en orden, con un toque cada una:** nada más, otro proceso del teclado de prueba, abrir otra vez la pantalla. Para en la primera que cura.
3. **Cada toque dice** qué ventana lo recibe, los contadores que suben y una de las frases de la tabla de R39-4.

Si los toques llegan a la pantalla y no a la vista, se toca «De hoy» en ese mismo estado, como pide la tabla. Eso puede curar por sí solo, y el registro lo avisa.

## Cuándo es roja

- **El control:** la ventana antigua se queda sin alto menos de 3 veces en 30.
- **De borde a borde:** algo se queda sin alto, se pierde el foco o la fila falla, aunque sea una vez.
- **Falta algo por medir**, también por falta de tiempo.

Lo que falle en la ventana antigua y en el diálogo solo se apunta.

## Tiempo

Con los 20 s por fila de la #203 son unos 25 minutos, más unos 10 de los controles y uno o dos por cada campo sordo: es una estimación. A los 190 minutos el guion no empieza más casos y dice cuántos faltan; el trabajo tiene 230. Un campo que no se puede preparar se intenta otra vez con otro proceso del teclado y después con otro de la app, y se sigue con el caso siguiente.

## Límites

- `InputMethodManager.isActive()` no se usa: en Android 13 llama a `checkFocus()`, que puede arrancar el teclado otra vez y curar lo que se mide. Se lee en `dumpsys input_method`.
- En el diálogo, los toques se cuentan al llegar a su contenido, no a su ventana. Si no llega ninguno, lo aclara la ventana que lo recibe.
- Leer el estado tarda unos segundos entre la pérdida y el primer toque.
- Las lecturas de `dumpsys input` y `dumpsys input_method` se escribieron desde el código de Android 13 y se prueban con datos inventados. Si no se entienden, el registro dice «no se sabe».

## Lo probado aquí

- En rojo antes: `CampoDePantallaTest` (1) y `WorkflowHardeningTest` (2). En verde después, con `PublicarTest` y `PublishedFilesNameNoModelTest`.
- `emulador.py autoprueba`, con los dos lectores nuevos.
- El guion con un `adb` falso: sin pérdidas (sale roja por el control), con pérdidas que cura un toque, con un sordo por la ventana del teclado, con uno que cura abrir la pantalla y con uno que no cura ninguna de las tres; con el tiempo agotado y con Android 16, que se rechaza.
- **Sin correr:** las suites enteras, `jvm-check`, `shellcheck` y los otros guiones del campo.

## Revisión experto-seguridad-cripto

- De los volcados salen cifras, frases fijas y el nombre de la ventana que recibe el toque; nada se guarda en disco (`emulador.py`, `busca_destino` y `busca_servida`). La orden `vista` da cifras y el número con que Android nombra la vista (`PruebaCampoActivity.kt:192`). `FLAG_SECURE`, H-8 y R-1, igual.

## Revisión Ingeniero Móvil Senior

- `onSizeChanged` solo cuenta (`CampoSecretoView.kt:334`). En el diálogo, el oyente del alto y el de los toques no consumen nada (`PruebaCampoActivity.kt:335`, `:340`).

## Revisión Doctor Rust PhD

- Sin cambios en `nucleo/` ni en el puente.

## Textos para el Abogado Digital (revisión final)

- Ninguno.
