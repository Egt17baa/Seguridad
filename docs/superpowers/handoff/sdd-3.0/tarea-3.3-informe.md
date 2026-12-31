# Tarea 3.3: lo que dice un `INTERNO` (N-3). Informe

Rama `local/parte-3-k33`, sobre `9addbbb1`. Un *commit*, sin subir. Rutas desde `app/src/main/java/app/seguridad/`.

**Resultado:** hecha. Un fallo interno del núcleo al guardar, al cambiar la maestra o al importar dice qué ha quedado hecho, y con la copia automática ya escrita nunca se dice que no la hay. Los textos son los del plan, sin ninguno nuevo.

## 1. Para el director

1. **La copia de antes de importar tiene un caso parecido a T3, sin tocar.** Si falta memoria al apuntarla (`vault/AutoBackup.kt:849`, cuyo `catch` es solo de `Exception`), sale «No se pudo hacer la copia antes de importar», con la copia ya en la carpeta y sin apuntar. No se importa nada. El plan habla solo de la automática. ¿Entra en la 3.3 bis?
2. **Dos archivos que el plan no nombra.** `imports/ImportFlow.kt`, y no `ImportSession.kt`, porque es quien sabe que la copia terminó. Y `AppContainer.kt`, para «Importar como bóveda nueva».
3. **Crear una bóveda y abrirla siguen igual** ante un `INTERNO`: el texto genérico de hoy. No están en la lista de operaciones del plan.

## 2. Qué cambia

- **`textoDeInterno`** y `esInterno` (`nucleo/NucleoTexts.kt:81`, `:84`). Solo cuenta el código `INTERNO`; los demás siguen como estaban.
- **Guardar, cambiar la maestra e importar una copia** (`vault/VaultStore.kt:2128`, usado en `:1923`, `:2134` y `:2153`): el fallo sale como `CryptoFailure` con lo que se sabe de la escritura, según el mismo `Escrito` de la 3.2 (`:2120`). Lo que se dice sin memoria no cambia.
- **Importar de otra app** (`imports/ImportFlow.kt:61`, `:76`): si no se empezó a escribir, sale `COPIA_HECHA_SIN_IMPORTAR`. Solo se llega ahí con la copia en `CopyResult.Saved`.
- **Importar como bóveda nueva** (`AppContainer.kt:788`): con el archivo escrito, `GUARDADO`, o la duda. También si lo que falla después es guardar su nombre: ese «No se ha cambiado nada» sería falso.
- **La copia automática (T3)** (`vault/AutoBackup.kt:933`, `:966`, `:1011`, `:1015`): desde que `copyTo` la devuelve, cualquier fallo la deja en la lista, con su hora y con el texto de las antiguas. Con la maestra cambiada o la bóveda reemplazada, como hoy. Si los ajustes no se pueden leer, la lista crece desde lo leído antes de la copia (`:774`) y no se promete reintento.
- **Las comparaciones de textos:** `storeSaveErrorText` (`vault/VaultStore.kt:2073`), `ImportFlow` y `copyFailureText` dejan pasar las frases compuestas enteras.

## 3. Pruebas

**Rojo,** solo con `textoDeInterno` escrito: `268 tests completed, 11 failed`. Dos de los once, `copiasAutomaticas` y `reemplazoTrasCambiarLaMaestra`, cayeron por el montaje del test y **no cuentan**. Los otros nueve, por el comportamiento.

**Verde,** con todo: `BUILD SUCCESSFUL in 2m 47s`, 732 tests, 0 fallos. Entran las nueve clases del encargo, `InternoTest`, las que empiezan por `AutoBackup`, `Import` y `AppContainer`, `ErrorTextsTest`, `VaultStoreTest`, `ApartarTest`, `AttachmentsTest`, `CryptoInventarioTest` y los demás de fuente.

**Con el código cambiado a propósito,** y restaurado después: `197 tests completed, 18 failed`. Seis de los dieciocho son tests de antes, que caen por el cambio de la duda.

| Cambio | Test nuevo que falla |
|---|---|
| `AutoBackup.kt` como estaba, y la carpeta solo falla con `IOException` | `copiasAutomaticas`, `reemplazoTrasCambiarLaMaestra`, `reemplazoEnVariasCarpetasConUnaHecha` y los tres de T3 |
| Una copia que falla dice que está hecha | `unaCopiaAMediasNoEstaHecha`, `copiaDeAntesDeImportar`, `nucleoInternoSoloEnSusSitios` |
| La duda dice «guardado» | `sinConfirmarNoDiceGuardado` |
| Cualquier código cuenta como interno | `otroCodigoNoEsUnFalloInterno` |
| Guardar el nombre no se distingue | `importarComoNuevaYaEscritaConUnFalloInternoDiceQueEstaGuardada` |

`ImportStateTest.unFalloInternoAcabaConSuTextoEntero` ya pasaba: fija algo que el código cumplía.

**«Se acepta si»:** `nucleoInternoSoloEnSusSitios` fija los archivos de `NUCLEO_INTERNO`, `textoDeInterno` y `COPIA_HECHA_SIN_IMPORTAR`. Las condiciones del Abogado (§5) las fijan `unaCopiaAMediasNoEstaHecha` y `sinConfirmarNoDiceGuardado`.

**Sin ejecutar:** la batería entera, `assembleDebug` y lint, que van al unir. No se ha visto en una pantalla real ni en ART.

## 4. Riesgos

- **Límite con nombre:** si el fallo ocurre dentro de `copyTo`, con el nombre ya puesto y antes de devolver la copia, sale el texto de hoy y la copia queda sin apuntar. El plan cuenta desde que la devuelve.
- Sigue la puerta P-3.2: con `GUARDADO`, la bóveda abierta conserva lo de antes hasta la 3.13.

## Revisión experto-seguridad-cripto

- Ningún formato, primitiva, clave ni borrado cambia: los `catch` nuevos van por fuera de los que ponen las claves a cero. `BorradosTest` y `CryptoInventarioTest`, en verde.
- Los textos son fijos: nada de la excepción, de rutas ni de la bóveda.
- Un `INTERNO` sigue sin decirse nunca como datos dañados ni como contraseña incorrecta.
- T3 cierra un caso real: una copia con la maestra de antes, sin apuntar, no la borraría A6. `conLaCopiaEscritaNuncaDiceQueNoHay` comprueba que después sí la borra.

## Revisión Ingeniero Móvil Senior

- La cancelación del ámbito sigue saliendo como cancelación (`vault/AutoBackup.kt`, `ensureActive` antes de decidir).
- El objeto donde se apunta la copia se crea antes de escribirla (`:785`): apuntarla no pide memoria.

## Revisión Doctor Rust PhD

No aplica: no se toca Rust ni el puente.

## Textos para el Abogado Digital (revisión final)

«Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.», seguido de una de las cuatro frases de `Sabido`. Las cuatro salen ya en pantalla.
