# Parte 0 bis: la medida de la fila 18 (R37-2 y R37-3, diagnóstico)

Encargo: `director-fila-18.md`. Solo se añade la medida. No hay ningún arreglo ni cambian las lecturas de una conexión retirada. Nada de esto ha corrido aún en Android: lo dirá la CI.

## Qué hay

- **Doce contadores de la app de prueba** (`Contadores.kt`), de todo el proceso, para que rehacer la pantalla o la vista no los ponga a cero. La orden `contadores` da solo cifras; los nombres que dice el guion salen de ese archivo.
  - Pérdidas de foco: con la ventana sin foco, por otra vista, y sin que lo tenga nadie.
  - Ganancias de foco, reinicios pedidos al teclado y conexiones pedidas.
  - Órdenes descartadas: por relevada, por tanda retirada (foco perdido, vaciar o vista quitada) y por cerrada.
  - Pantallas creadas, vistas creadas y vistas que dejan el texto (`quitar()`).
- **En el contrato, antes y después de cada paso de cada fila.** Al fallar, y antes de `retoma`, el registro dice `foco`, `ventana` y qué cambió en cada paso.
- **`espera_editor` apunta si el campo tiene el foco.** Lo mira después de decidir, y lo que devuelve no cambia.
- **Control:** tocar otro campo y quitar el foco tienen que verse en los contadores. Si no se ven, el modo corto acaba en rojo; el contrato normal lo dice y sigue.
- **Pérdidas de foco no pedidas:** se apuntan, no ponen nada en rojo. En el contrato se mira cada paso; en Gboard, cuatro pruebas de cada campo; en la pantalla, solo «Medir», porque lo demás mueve el foco a propósito; en la memoria, nada.

## Cómo se lanza

| Modo | Cómo | Qué corre |
|---|---|---|
| Normal | Como siempre, a mano sobre la rama, con `fila_18` vacío | Todo lo de antes, con los contadores |
| Solo la fila 18 | A mano sobre la rama, con `fila_18` = 30 (de 1 a 300) | `emulador-fila-18`, en Android 13 y 16 a la vez |

- Con un número no corren los otros cuatro emuladores, `prueba-abort` ni `medidas-arm64`. Sí corren `build`, `jvm-check`, `nucleo` y los que dependen de ellos: no se les pone condición porque un trabajo obligatorio que se salta cuenta como bueno.
- La pasada normal entera en Android 13 sigue necesitando el *commit* temporal de `google33`.

## Cómo se lee

- «pérdidas de foco … +1» en un paso y después «órdenes descartadas por tanda retirada +1»: el foco se perdió en ese paso.
- `foco` 1 y órdenes descartadas: el defecto está en el turno.
- `foco` 1 y ninguna descartada: el campo no la descartó, y mi eliminación era falsa.
- «vistas creadas» o «pantallas creadas» +1: se rehicieron.

## Límites

- **La medida añade tiempo.** Entre el cambio de teclado y la «e» hay ahora tres lecturas más. Si la pérdida depende de décimas de segundo, su frecuencia puede cambiar.
- Android avisa de la pérdida antes de que otra vista tenga el foco. Quién lo tiene se mira en un mensaje posterior del hilo principal; si para entonces ha vuelto al mismo campo, cuenta como «nadie».
- Que la ventana pierda el foco no hace que la vista lo pierda. Eso lo dice `ventana`, no un contador.
- `finishComposingText` y `endBatchEdit` por una conexión que no está al mando no cuentan como descartadas: no traen letras.

## Lo probado aquí

- **Fila 18 en local** (`Fila18Test`, fuera del repositorio), con las fuentes nuevas: 7 tests, 6 verdes y 1 rojo, `z_ROJO_retiradaNoContestaHecho`, igual que antes.
- **Las tres casillas del foco** y las vistas, en un test local con una ventana de verdad de Robolectric: bien.
- **Tests dirigidos** de la variante, del flujo y de la publicación: 114, 0 fallos. Los de los contadores, primero en rojo; los del flujo se escribieron a la vez que el cambio, y cada regla se pone en rojo con una copia alterada.
- **Los cuatro guiones y el modo corto, con un `adb` falso.** Con una pérdida de foco provocada cada tres cambios, el modo corto la cuenta, dice el paso y sigue hasta el final. Con contadores mudos o ilegibles, para en el control.
- Sin correr: las suites enteras, `jvm-check` y un emulador.

## Revisión experto-seguridad-cripto

- Los contadores son enteros, sin texto ni largo de lo escrito (`Contadores.kt`). El filtro solo deja pasar exactamente doce cifras (`campo.sh:54`), con casos a favor y en contra en su autoprueba.
- `app/src/main` no cambia: el APK publicado y su `.so` son los mismos.
- La entrada `fila_18` llega al guion por el entorno, nunca dentro de una orden (`build-apk.yml:1406`), y el guion rechaza lo que no sea un número de 1 a 300 (`campo-contrato.sh:28`). Ni la firma ni la publicación la leen: lo fija `WorkflowHardeningTest.inputOfRow18`.
- **A revisar:** la lista exacta de lo que hay fuera de los trabajos (`outsideTheJobs`, M-2 de la revisión de P.5) admite ahora esa entrada. Sigue siendo exacta.

## Revisión Ingeniero Móvil Senior

- Las tres llamadas a `restartInput` siguen con su misma condición (`CampoSecretoView.kt:106`, `:197` y `:281`). `cuentaLaPerdida` solo mira (`:297`).
- `TurnoDelTeclado.usa` da lo mismo que antes; el motivo nuevo solo lo lee la cuenta (`TurnoDelTeclado.kt:50`).
- Sin comprobar: qué casilla usa Compose al pasar el foco a uno de sus campos. Por eso el control acepta cualquiera de las tres y apunta cuál sale.

## Revisión Doctor Rust PhD

- No toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

- `README.md`, el trabajo **emulador-fila-18** y la fila «A mano desde otra rama». Es una descripción técnica de la CI.
