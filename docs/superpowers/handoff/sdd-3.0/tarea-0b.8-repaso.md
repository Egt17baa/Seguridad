# Repaso de la ronda de la 0b.8 (`960342bf` y `169022fe`)

## Veredicto

**Aprobada con dos arreglos cortos del guion (T-1 y T-2). El código del campo está bien.**

- **Las cuatro causas** cuadran con el registro de la #190 y con el código. La 1, la 3 y la 4 se sostienen. La 2 es una deducción buena, pero sin confirmar.
- **S-3** (código del campo) está cerrado, sin hallazgos.
- **S-1, S-2 y S-4** están cerrados. S-5, S-6 y la ventana sin foco están bien apuntados.
- **El cambio de «campo recuperado» sí puede tapar un campo sordo** (T-1), en la misma situación que lo motivó. Se arregla en una línea.
- **La espera del foco no tapa nada.**

T-1 y T-2 deberían entrar antes de dar por buenos B9 y B10. Si la #192 sale verde, todavía no descarta el caso de T-1.

## Hallazgos

### T-1 (Importante, de la prueba): un campo sordo puede acabar en verde si la primera lectura de la pantalla falla
`scripts/emulador/campo.sh`, `enfoca`: `if [ "$intento" -gt 1 ]; then toca_campo "$otro" || true; recuperado="$probado"; fi`

- **Escenario:** «Propio» está sordo y en el intento 1 no se puede leer la pantalla, así que no se toca. En el intento 2 el guion toca antes **otro** campo, que es lo que lo cura. Después toca «Propio», que ya escribe, y `probado` sigue vacío: no hay fallo.
- **Evidencia:** ejecuté la función real con los toques simulados:

| Caso | Hoy | Con el arreglo |
|---|---|---|
| Sano, ilegible dos veces | bien, 0 recuperados | igual |
| Sordo, se toca desde la primera | FALLO, 1 | igual |
| **Sordo, la primera vez no se lee** | **bien, 0 recuperados** | **FALLO, 1** |
| Sordo del todo | «no se puede» | igual |

- **Alcance:** si se llega por `listo` y el campo tenía el foco, queda contado en `n_revividos`, pero eso no pone nada en rojo.
- **Arreglo:** no tocar otro campo hasta haber probado este. Con él, el caso sano de la #190 sigue sin contar.
  ```bash
  if [ -n "$probado" ]; then toca_campo "$otro" || true; recuperado=1; fi
  ```
  Conviene fijar el tercer caso en `WorkflowHardeningTest` o en una autoprueba.

### T-2 (Menor, de la prueba): B10 sale verde si falla el contador de cierres
`scripts/emulador/campo.sh`, `mira_cierres`: `read -r todos malos < <(py cierres …) || true`

- **Escenario:** si `py cierres` no escribe nada, `read` deja las dos variables **vacías** y no a 0. Entonces `[ "" -eq 0 ]` y `[ "" -gt 0 ]` dan error dentro del `if` y no se apunta ningún fallo.
- **Evidencia:** reproduje la misma construcción con una orden que falla. Salen dos «integer expression expected» y el resultado es verde. Antes de esta ronda, `grep -c` daba 0 y salía el fallo del control.
- **Arreglo:** `read -r todos malos < <(py cierres … || echo 0 0) || true`, como ya hacen los eventos.

### T-3 (Info): `n_revividos` es solo un número al final
`listo` cuenta un campo propio que tenía el foco y no escribía, pero no dice en qué medida ni lo pone en rojo. Es lo que pedía S-7 y me vale. Si no sale 0 en la #192, hay que mirarlo antes de cerrar B9 y decir en qué medida pasó.

### T-4 (Info): en `tarde`, «rechazado» no demuestra que la orden llegara
`llega` acepta `hecho` y `rechazado`. Este último sale cuando el lado del teclado devuelve `false` (`OrdenesDePrueba.kt:63`). Según recuerdo de AOSP, que no he vuelto a comprobar, eso puede ser también una llamada que no se entregó. Si en la #192 las seis dan `hecho`, en `tarde` se puede exigir solo `hecho`.

## Las cuatro causas

| Causa | Veredicto | Evidencia |
|---|---|---|
| 1. La escucha de `uiautomator` no se cerraba | Se sostiene | «0 nodos de la app» a las 06:20:14 y el fallo siguiente a las 06:20:37, 23 s después; cuadra con que vencieran los 60 s. `calla_eventos` busca `^uiautomator`, y ahora se comprueba que la accesibilidad queda apagada |
| 2. «Propio no recibía…» era consecuencia de la 1 | Probable, deducida | Cuadra con las horas y con el código anterior, que marcaba `recuperado` en el intento 2 aunque no se hubiera tocado. **Con T-1 sin arreglar, que el mensaje no vuelva a salir no la confirma del todo** |
| 3. «De hoy 2»: la letra se escribía con el foco en «Ver» | Se sostiene | La letra se mandaba tras cada tabulador. Ahora se manda una vez, con el foco ya en «Propio 2» |
| 4. TalkBack: el foco ya estaba en «Propio» al abrir | Se sostiene | «Vacío, y hay texto en Propio 2 (10)» es lo que da un tabulador de más. La orden `nodo` no decía de qué campo hablaba |

**La espera del foco no tapa un foco mal puesto.**
- El bucle se para en el **primer** campo propio que lo tenga, y después se exige que sea justo el esperado. Uno equivocado o «sin campo» es fallo.
- El máximo de tabuladores no ha subido: 3 en el giro y 4 con TalkBack.
- Con TalkBack se prueba más que antes, porque también se llega a «Propio 2» y se escribe en él.
- Se deja de escribir una letra en cada parada intermedia. Eso solo medía el campo de hoy.

## S-1 a S-8

- **S-1, cerrado.** Repetí mis dos casos con la función nueva:
  - el evento con «Clavero-93» sin la marca de contraseña da 1 malo, `TYPE_VIEW_TEXT_CHANGED`;
  - el `TYPE_ANNOUNCEMENT` da 1 malo, con su clase.

  También caen una letra suelta en un cambio de ventana y una línea con registros añadidos. Los eventos de otras apps no se cuentan. Escuchar un campo cada vez evita que la fuga de uno pase por el control del otro.
- **S-2, cerrado**, con el matiz de T-4.
- **S-3, cerrado.** Compilé `TurnoDelTeclado`, `LoteDeCambios` y `LogicaDelCampo` reales con un búfer falso:

| Caso con el lote abierto | Avisos | Texto |
|---|---|---|
| Vaciar y poner 6 unidades | 0 y 6 (antes, ninguno) | el nuevo |
| Orden tardía de la conexión vieja, con otro lote abierto en la nueva | la vieja no escribe; 0 y 1 | solo el nuevo |
| Perder el foco componiendo, y volver | 4 y 5 | nada se pierde |
| Relevo componiendo | 4 y 5 | nada se pierde |
| Cerrar una conexión que nunca se usó | no toca el lote de la buena; 2 al acabarlo | igual |
| Cerrar la que mandaba y poner algo | 3 | igual |

  `endBatchEdit` exige `manda(pase)`, así que uno tardío no cierra el lote de otra conexión. El orden es bueno: el lote se olvida antes de `alRelevar`, y el aviso de `terminar()` ya sale.
- **S-4, cerrado.** El control demuestra que esa vía escribe si no se ha vaciado nada. Tras «Vaciar» se exige el campo vacío.
- **S-5, S-6 y bloquear con la ventana sin foco:** bien apuntados en `docs/superpowers/plans/2026-12-08-clavero-3.0.md`. S-5 y la ventana sin foco están como puertas, y esta última pide `soltar()` con su test.
- **S-7, hecho** como se pidió (T-3). **S-8, hecho:** `cuenta_cierres` tiene sus casos en la autoprueba; le queda T-2.

## Lo no comprobado

- **Los tests de Gradle.** Pedí turno con `gradle-turno.sh`, pero tras más de 9 minutos seguía detrás de unos ocho y lo retiré. No he ejecutado `TurnoDelTecladoTest`, `CampoDePantallaTest` ni `WorkflowHardeningTest`; solo he leído su diff.
- **La CI #192.** Al mirarla, solo había acabado `dependency-metadata`, en verde. Nada de los guiones nuevos está visto en un emulador por mí.
- **El búfer de Rust**, que en mis pruebas del turno era uno falso.

Sí ejecuté la autoprueba de `emulador.py` (bien) y `bash -n` en los seis guiones (bien). Borré mi copia y no he tocado el árbol.

## Revisión experto-seguridad-cripto

- La fuga por accesibilidad se busca ahora en cualquier clase de evento, en el texto, la descripción y el texto anterior. Lo que no se entiende cuenta como malo (`emulador.py`, `cuenta_eventos`).
- Vaciar retira todas las conexiones **antes** de borrar (`TurnoDelTeclado.kt`, `vaciaSinTeclado`), y ninguna orden tardía devuelve lo borrado.
- La orden `foco` devuelve solo un número de 1 a 4 o «sin campo», nunca texto.
- Ni T-1 ni T-2 exponen secretos: afectan a lo que la prueba puede afirmar.

## Revisión Ingeniero Móvil Senior

- El lote pertenece ahora a `TurnoDelTeclado`, y las tres salidas (relevo, cierre y retirada) lo olvidan. Es mejor que depender del bloque que pasaba la vista (`CampoSecretoView.kt:125`).
- Cerrar una conexión sin usar no corta la buena, algo que Android hace al enlazar un teclado.
- Esperar el foco en lugar de contar tabuladores es lo correcto, porque Android puede dar el foco al primer campo al abrir la pantalla.

## Revisión Doctor Rust PhD

No aplica: la ronda no toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

Ninguno: no hay textos visibles nuevos fuera de la app de prueba.

## Para `progress.md`

- Repaso de la ronda de la 0b.8 (`960342bf`, `169022fe`): **aprobada con dos arreglos del guion**. S-1 a S-4 cerrados, S-3 probado con el código real y un búfer falso, y S-5, S-6 y la ventana sin foco bien apuntados para la parte 4.
- **T-1 (Importante):** en `enfoca`, no tocar otro campo hasta haber probado este; si no, uno sordo acaba en verde cuando la primera lectura falla.
- **T-2 (Menor):** en `mira_cierres`, `|| echo 0 0`; si no, B10 sale verde cuando falla el contador.
- **T-3 y T-4 (Info):** si `n_revividos` no es 0 en la #192, mirarlo antes de cerrar B9; en `tarde`, exigir `hecho` si la #192 lo da en las seis.
- La causa 2 (recuperado sin haberlo tocado) sigue siendo deducida: se confirma con T-1 arreglado y una ejecución en verde. Si vuelve «Propio: no recibía…», es del campo y va al director.
- Sin ejecutar por el revisor: los tests de Gradle (cola larga) y el emulador.
