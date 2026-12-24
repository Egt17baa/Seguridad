## R67. El toque que llega y no pulsa (24-12-2026)

**Decisión:** se mide antes de arreglar, primero en local. En Clavero no veo ningún caso de seguridad que dependa de que ese toque funcione; lo que hay que descartar es que caiga en otro botón. El tercer verde se puede sacar ya.

### 1. Qué se mide

**Primera hipótesis, sin comprobar:** el botón se movió entre leer la pantalla y tocar, y el toque cayó en un hueco. Una pista: el fallo solo sale en Android 13, y la app de prueba no llama a `enableEdgeToEdge`; Clavero sí (`MainActivity.kt:58` y `:70`).

**En `pulsa`,** sin esperas nuevas antes del toque:

- dónde se tocó;
- dónde está el centro de ese botón en la lectura de después;
- los segundos entre abrir la app y tocar.

**En la app de prueba,** tres líneas fijas más, al final y de 40 caracteres como mucho, porque `textos` corta ahí:

- `Soltados: 0; anulados: 0.` (`ACTION_UP` y `ACTION_CANCEL`)
- `En un botón: 0; con foco: 0.` (en el momento del `ACTION_DOWN`)
- `Movidos: 0; a los 0 ms.` (veces que han cambiado de sitio los botones desde el primer dibujo, y tiempo desde él hasta el toque)

Se apuntan en variables normales y se enseñan 300 ms después del `ACTION_DOWN`. El contador de ahora se cambia igual: hoy escribe el estado de Compose en mitad del toque. No es la causa, porque en la #213 no estaba, pero podría estorbar a la medida.

**Primero, en el emulador local de Android 13:** 20 veces instalar de cero, abrir y tocar, y 3 más tras arrancarlo en frío. Los 6 toques de antes llegaron todos, pero no me consta que fueran siempre tras instalar. Si sale ahí, no hace falta otra CI.

| Sale | Causa | Qué se hace |
|---|---|---|
| En un botón: 0 | La pantalla se movió, o el toque iba mal dirigido | **Aprobado ya si además los dos centros no coinciden:** `pulsa` toca solo cuando dos lecturas seguidas dan el mismo centro. No vuelve al director |
| En un botón: 1; anulados: 1 | Alguien cortó el gesto | Vuelve, con ese dato |
| En un botón: 1; ni soltado ni anulado | Falta el final del toque | Vuelve |
| En un botón: 1; soltados: 1 | Compose recibió el gesto entero y no lo tomó | Vuelve **antes de la parte 4:** Clavero usa el mismo Compose |

### 2. Clavero

**Si el toque se ignora, no pasa nada grave,** por lo que he mirado:

- El bloqueo por inactividad se alarga con los toques (`touchesVault`, en `VaultScreen.kt`). Si uno no llega, la bóveda se bloquea antes, no después.
- «Bloquear» solo sale con la bóveda abierta. Si no toma el toque, la bóveda sigue a la vista y se nota.
- FA0-08 da un solo toque en «Entendido» recién instalado Clavero, y si falla sale rojo. En Android 13 funcionó en la #213 y en la #214, los mismos trabajos en los que falló la app de prueba. Es poca muestra, y ese toque va varios segundos después de abrir.

**Lo que sí importaría es que la pantalla se mueva** y el toque caiga en otro botón. Eso es lo que se prueba:

- **Ahora, en `fa0-08.sh` y solo informativo:** cuánto se ha movido «Antes de empezar» entre la lectura que lo encuentra y la siguiente, que ya se hace. Sin más toques ni llamadas. Es la única excepción a R65-3.
- **En la parte 4,** que cambia las pantallas, y como puerta de su cierre: con el APK de *release*, en Android 13 y 16, 20 veces abrir y tocar en cuanto se ve el botón. En la primera pantalla y en «Desbloquear». El toque funciona, o como mucho no hace nada; nunca pulsa otro botón. Se apunta en el plan general, «Pendientes para la parte 4».

La parte 3 no espera a nada de esto.

### 3. El tercer verde

**Sí.** Tu lectura es buena: FA0-10 exige lo mismo, y repetir el toque no decide su resultado.

- Cuando termine la #214, se repite solo `emulador (4k33)`, con el mismo código. Lo que pedía R65-2 en 33 y en 36 con los marcos ya está.
- Si sale verde, son tres, y puede entrar el primer *commit* que toque la bóveda, los formatos o el puente.
- Si el toque se repite ahí, se apunta y no vuelve a mí. El aviso de «dos CI seguidas» queda en suspenso hasta tener la medida.
- Un rojo de FA0-10 sigue poniendo la cuenta a cero.
- La medida va en su propio *commit*, después, y no reinicia la cuenta.

**Del control en Android 13:** la salida 139 es una señal 11 (`SIGSEGV`). Cuadra con que la recursión agote la pila, que es lo que suponía R65-5. El control vale.

**Coste si me equivoco:** otra CI con un toque repetido y escrito. Si la causa fuera de Compose, llegaría a la parte 4 con nombre y con puerta, no publicada.

**Quién:** el autor de `bb6b9938`, sin prisa y detrás de la 3.4.

**Revisión experto-seguridad-cripto:** el riesgo es un toque desviado, no uno perdido. Las líneas nuevas solo llevan números.

**Revisión Ingeniero Móvil Senior:** la medida no escribe estado de Compose durante el gesto. `app/src/main` no cambia.

**Revisión Doctor Rust PhD:** no se toca `nucleo/`.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R67 (24-12-2026):** el toque que llega y no pulsa (#213 y #214, Android 13). Se mide antes de arreglar: dónde se tocó y dónde está el botón después; y en la app de prueba, soltados, anulados, si cayó en un botón, si había foco, cuánto se movieron los botones y el tiempo desde el primer dibujo. Primero en local: 20 instalaciones de cero y 3 arranques en frío. Si el botón se movió, queda aprobado que `pulsa` espere a dos lecturas seguidas con el mismo centro; lo demás vuelve al director. En Clavero, un toque ignorado no alarga el bloqueo; lo que se comprueba es que nunca caiga en otro botón: informativo ya en `fa0-08.sh`, y puerta de la parte 4 (20 veces, Android 13 y 16, primera pantalla y «Desbloquear»). El tercer verde de R65-2 se saca repitiendo `emulador (4k33)` de la #214 cuando termine; un toque repetido ahí se apunta y no lo para. La parte 3 no espera.
