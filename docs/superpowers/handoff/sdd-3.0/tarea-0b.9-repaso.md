# Repaso de la ronda de la 0b.9

## Veredicto

**Aprobada.** U-1, U-2, U-4, U-5, U-6, T-4 y la regla de los `id:` están cerrados. No hay Críticos ni Importantes. Quedan un Menor (V-1) y dos Info (V-2 y V-3).


Código repasado: `c20112d4..6373f305`, en una copia propia ya borrada. No he escrito en el árbol, ni usado Gradle, ni lanzado la CI.

## Hallazgos de la ronda anterior

Ejecuté las funciones reales de los guiones con un Android simulado mío. Pasé `WorkflowHardeningTest` por JUnit directo: 29 tests en verde. Cada alteración de la tabla lo pone en rojo.

| Hallazgo | Estado | Evidencia |
|---|---|---|
| **U-1** | Cerrado | Orden real: foco, «Basura», escribir, primer volcado sin otra «Basura». Si el recolector pasa mientras se escribe, da 0 de 1. Rojo sin la «Basura» previa y sin `ya_hay_basura=1` |
| **U-2** | Cerrado | El texto nombra las letras sueltas y la tabla las cuenta. El aviso de 4 a 7 está guardado: sin él, rojo. Véase V-1 |
| **U-4** | Cerrado | Control/«Propio» 1/0: pasa. 0/0: «no prueba nada». 2/1: fallo. Con 25 sesiones nuevas y el historial de 20 lleno: fallo. Las del control no se cuentan como de «Propio» |
| **U-5** | Cerrado | Con otro texto de 24 unidades, «letra a letra» da fallo. Se mira tras los dos volcados y antes de vaciar. Sin ello, rojo |
| **U-6** | Cerrado | `vuelca_memoria`. Lo de R8 está bien razonado; que la cadena aparece lo dirá la CI |
| **T-4** | Cerrado | Solo vale `hecho`. Admitir `rechazado` pone rojo el test |
| **`id:` de los pasos** | Cerrado | Quitar `listo`, `arranque` o `sonda` pone rojo el test. Con una copia en Python de la regla, también `sin-firmar`, `fuentes` y `firmado` |

## Android 9

- **El parche aplica limpio** sobre `6373f305` y `WorkflowHardeningTest` queda en verde (29 tests).
- **`esperar.sh`:** si no hay `getconf`, lee `KernelPageSize` y exige el mismo valor. No afloja nada.
- **Los cierres** no se miden por debajo de Android 11 (`campo.sh:428`), como pide el plan.
- El parche quita también los pasos de pantalla, memoria y sonda. Por eso va en un commit que después se deshace.

## La app publicada

- **Sin cambios** en `app/src/main`, `nucleo/`, `.github`, `app/build.gradle.kts`, `gradle/` y `settings.gradle.kts` (diff vacío).
- **`ControlActivity` no puede llegar al APK.** Solo está en `app/src/pruebaCampo`. Si llegara, la pararían dos guardas que he leído y no ejecutado:
  - `check-manifest.sh:218`, por componente exportado no permitido;
  - `comprobar-dex.sh:36`, por el paquete `pruebacampo`.

## Hallazgos nuevos

### V-1 (Menor, de la medida): un trozo de 4 es lo normal por azar
`0bis-medidas.md:63` y `campo-memoria.sh`, `medido`

- **Problema:** el documento dice «por azar se esperan de 3». Esa cifra salió de mi prueba con bytes al azar y no vale para un montón real.
- **Evidencia:** busqué patrones al azar, nunca escritos, en 60 MB de contenido de *jars*:

  | Alfabeto | Máximo 3 | Máximo 4 | Máximo 5 |
  |---|---|---|---|
  | Letras y cifras (25 patrones) | 6 | 18 | 1 |
  | Solo letras (25 patrones) | 3 | 22 | 0 |

- **Consecuencia:** el aviso «MIRAR ANTES DEL VEREDICTO» saldrá casi siempre, y se dejará de mirar.
- **Arreglo:** buscar en cada volcado un segundo patrón de `azar` que no se escribe y apuntar su máximo al lado. El aviso, solo si «Propio» lo supera. Como mínimo, corregir la frase y avisar desde 5.
- **No invalida la pasada en marcha.** Los 4 de la #194 encajan con el azar, aunque no lo demuestran.

### V-2 (Info): el control del autorrelleno a 0 no es rojo
Es correcto, porque puede no haber un servicio puesto. Pero el paso queda en verde sin haber medido nada. La 0b.10 debe leer la cifra: «Propio» 0 solo vale con el control en 1 o más, las tres veces.

### V-3 (Info): cabecera desactualizada
`campo-memoria.sh:11` aún dice que «Basura» se crea «just before each dump without a collection». Desde U-1 no es así en el primer volcado.

## Lo no comprobado

- Nada en un emulador. La pasada entera es de la CI, tampoco las cifras nuevas de B6 ni si «Basura» aparece.
- `CampoDePantallaTest` lo leí, no lo ejecuté.
- Para compilar `WorkflowHardeningTest` sustituí `newMasterProblem` por una función que siempre acepta, así que su regla de la contraseña de `subida.sh` no quedó probada.
- Si la imagen de Android 9 arranca.

## Revisión experto-seguridad-cripto

- El patrón sale de `secrets`, no se imprime, y el volcado se borra tras buscar y al salir.
- El historial del autorrelleno se lee por tubería y no se guarda. El control solo recibe dos letras inventadas.
- El alcance de B6 está bien escrito: el montón de Java, letra a letra, trozos de 8 o más.

## Revisión Ingeniero Móvil Senior

- `ControlActivity`: `noHistory`, `FLAG_SECURE`, sin estado guardado y sin Compose. Es un control válido.
- `proceso_nuevo` cierra por número y comprueba que cambia, sin tocar el teclado de prueba.
- `nuevas_sesiones` usa `toca_campo` y no `enfoca`, como se pidió.

## Revisión Doctor Rust PhD

No aplica: no toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Sigue la frase de B6 ya acordada, sin «no queda en la memoria».

## Para `progress.md`

- Ronda de la 0b.9 (`75f033ee` a `6373f305`): **aprobada**. U-1, U-2, U-4 a U-6, T-4 y la regla de los `id:`, cerrados, con sus alteraciones repetidas en rojo por el revisor. `WorkflowHardeningTest`: 29 tests, 0 fallos.
- Android 9: el parche aplica y deja el test en verde. Falta ejecutarlo.
- El APK publicado no cambia, y `ControlActivity` no puede llegar a él.
- **V-1 (Menor):** un trozo de 4 es lo normal por azar, no de 3. Comparar con un patrón que no se escribe, o avisar desde 5, y corregir `0bis-medidas.md:63`.
- **V-2 (Info):** en la 0b.10, el 0 del campo propio solo vale con el control en 1 o más. **V-3 (Info):** cabecera de `campo-memoria.sh:11`.
