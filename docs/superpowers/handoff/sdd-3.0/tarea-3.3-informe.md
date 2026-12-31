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
- El objeto donde se apunta la copia se crea antes de escribirla: anotarla en él no pide memoria. Construir el resultado y guardarlo en los ajustes sí la piden (corregido en la ronda de R89).

## Revisión Doctor Rust PhD

No aplica: no se toca Rust ni el puente.

## Textos para el Abogado Digital (revisión final)

«Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.», seguido de una de las cuatro frases de `Sabido`. Las cuatro salen ya en pantalla.

## Ronda de arreglos (R89)

**Resultado:** hecho todo lo de la lista. El detalle 5 va en la 3.3 bis. No cambia ningún valor esperado de los tests de antes, no hay textos nuevos, y R89-4 solo ha tocado lo que permite R89-7.

### Qué cambia

| Punto | Cambio | Dónde |
|---|---|---|
| M-1, R89-1 | Sin memoria al apuntar es como el disco lleno: en los tres que guardan y en los cuatro `catch`, con la cancelación por delante | `AppContainer.kt:1145`, `:1162`, `:1184`; `vault/AutoBackup.kt`, `copyBeforeNow` y `oldAfterListed` |
| B-1, R89-6 | `trasEscribirla` no toca la carpeta. Una copia ya borrada deja de contar como escrita antes de nada más | `vault/AutoBackup.kt:946`, `:1111`, `:1123` |
| B-2, R89-6 | Si no se puede releer la petición de A6, vale lo leído después de la copia | `vault/AutoBackup.kt:1007` |
| R89-4 | `AutoBackupResult.addsCopies`: el resultado lleva solo el id nuevo y `recording` lo suma, sin repetir | `vault/AutoBackup.kt:311`, `settings/Settings.kt:422` |
| B-3, R89-3 | Con la bóveda escrita o en la duda, todo `CryptoFailure` dice lo que se sabe, salvo `VAULT_NO_MEMORY` | `AppContainer.kt:790` |
| Detalles 1 a 4 | Test de `internoSinEmpezar`, tres KDoc, test de importar como nueva en la duda y la frase de este informe | `vault/VaultStore.kt`, tests |

El ayudante de `AutoBackupTest` toma la lista de `withResult`, como la app.

### Pruebas

**`importarMientrasEmpiezaLaCopiaNoApuntaLasDeAntes`,** en rojo las dos veces, con el mismo mensaje: sale la lista con las tres copias de antes y la nueva, en vez de solo la nueva.
- Con el código de `1ccca80c`: `1 test completed, 1 failed`.
- Con solo el orden de lectura cambiado: `1 test completed, 1 failed`. El hueco es real, y el orden no lo cierra.

**Rojo del resto,** con el código de `1ccca80c` más el campo `addsCopies` sin efecto: `279 tests completed, 12 failed`. Tres de los doce cayeron por el montaje y se corrigieron. Segunda pasada de esos tests: `5 tests completed, 4 failed`. Dos de los tres fallan ya por el comportamiento (`sinMemoriaAlApuntarEsComoElDiscoLleno` y `sinMemoriaAlSumarlaALaPeticionSeDiceIgual`). El tercero, `importarMientrasEmpiezaLaCopiaNuncaDaPorHechaLaPeticionDeAntes`, pasa con el código de antes.

**Cuatro tests nuevos pasan con el código de antes,** porque fijan algo que ya se cumplía. Se han visto en rojo con el código cambiado a propósito.

**Mutantes,** uno a uno sobre 228 tests, con el código restaurado después (comprobado idéntico). Los dieciséis caen:

| Cambio | Test que falla |
|---|---|
| `trasEscribirla` sin mirar la generación | `siCambiaLaBovedaOLaMaestraYLuegoFallaSeApuntaLoCierto` |
| `trasEscribirla` sin mirar la maestra | el mismo y `unErrorDeLaCarpetaAlBorrarLaDeLaMaestraDeAntesNoSale` |
| B-2 con lo leído antes de la copia | `importarMientrasEmpiezaLaCopiaNuncaDaPorHechaLaPeticionDeAntes` (pasaba antes) |
| B-2 sin respaldo | `siYaSeBorraronLasViejasNoDiceQueNoSePudo` |
| `target` en vez de `targetOr` al prometer el reintento | `sinPoderLeerLosAjustesConLaPeticionGuardadaNoPrometeNada` (pasaba antes) y `sinPoderLeerLosAjustesLaCopiaEscritaSeApunta` |
| La copia borrada sigue como escrita | `siYaSeBorroLaDeLaMaestraDeAntesCuentaComoNoHecha` |
| Cada uno de los tres `catch` de `copyBeforeNow` | `sinMemoriaAlApuntarLaDeAntesDeImportar` |
| El `catch` de `oldAfterListed` | `sinMemoriaAlSumarlaALaPeticionSeDiceIgual` |
| `internoSinEmpezar` no hace nada | `importarConUnFalloInternoAlLeerLaCopiaNoCambiaNada` (pasaba antes) |
| Cada una de `recordAutoBackup`, `recordImportCopy` y `recordA6` | `sinMemoriaAlApuntarEsComoElDiscoLleno` |
| `VAULT_NO_MEMORY` se cambia también | `importarComoNuevaYaEscritaNoInvitaARepetir` y uno de antes |
| La duda no se apunta al empezar a escribir | `importarComoNuevaConUnFalloInternoEnLaDudaLoDice` (pasaba antes) y siete de antes |

**Verde:** `BUILD SUCCESSFUL in 3m 31s`, 909 tests, 0 fallos, 0 saltados. Entran las clases tocadas, las de `AutoBackup`, `A6`, `Import` y `AppContainer`, y las que vigilan el código. `scripts/check-cabeceras.sh`, sin fallos.

**Cómo se inyecta la segunda derivación de B-3:** el despachador de cálculo (`vaultCompute`) lanza el `CryptoFailure` cuando se le pide esa derivación. No es Argon2id quedándose sin memoria de verdad. Producción no se ha tocado para el test.

**Sin ejecutar:** la batería entera, `assembleDebug`, lint, ART y una carpeta de Android de verdad.

### Riesgos

- **Límite L-3.3 (R89-2):** una copia entera puede quedar sin apuntar si no se pueden guardar los ajustes, si algo falla dentro de `copyTo` con el nombre ya puesto, o en el A-4 de la 2.1.2. A6 la cuenta por su nombre y no la borra.
- **Copia con la maestra de antes, sin A6 en ese intento y con los ajustes ilegibles:** se apunta en la lista, pero no se suma a una petición guardada que no se ha podido leer. La recuerda `oldLeft` mientras viva el proceso. Sale de R89-4, que deja `antes` solo para lo ya dicho.
- **La lista puede llevar un id de más** tras un fallo (R89): la rotación siguiente lo olvida.
- **Falta de memoria justo al construir el resultado en `trasEscribirla`:** sigue saliendo de `attempt`. Está fuera de todo `try` y ningún test lo cubre.

### Revisión experto-seguridad-cripto

- No cambian formatos, primitivas, claves, borrados de memoria ni dependencias. `addsCopies` no se guarda en el disco.
- Ninguna lista leída antes de la copia llega a los ajustes, así que una rotación de la bóveda nueva no borra copias de la anterior.
- Nunca se dice «se borraron» de la petición de una bóveda reemplazada: el test falla cada lectura de los ajustes, una a una.

### Revisión Ingeniero Móvil Senior

- Quedarse sin memoria al guardar los ajustes tras una copia ya no cierra la app, y las copias siguientes se hacen.
- La cancelación sigue saliendo como cancelación en los cuatro `catch` y en los tres que guardan.

### Revisión Doctor Rust PhD

No aplica.

### Textos para el Abogado Digital (revisión final)

Ninguno nuevo. L-3.3, y «Lo que has cambiado sí está guardado», que sale ahora en más casos al importar como bóveda nueva.

## Tras el repaso

Los tres detalles del repaso (`tarea-3.3-repaso.md`), hechos:

- `oldAfterListed` lee la petición con `targetOr(uri, null)`: si no se puede leer, el diálogo se avisa igual. Test `sinPoderLeerLaPeticionTrasApuntarlaSeDiceIgual`.
- `siFallaTrasLaCopiaYLaMaestraCambiaAlApuntarlaSeDice` sujeta `checked = written.id` en `trasEscribirla`.
- El comentario de `sinPoderLeerLosAjustesLaCopiaEscritaSeApunta`, corregido.

Rojo, sin la línea y sin el arreglo: `77 tests completed, 2 failed`, los dos con «told to the dialog expected:<[doc-1]> but was:<[]>». Verde: `BUILD SUCCESSFUL in 29s`, 77 tests, 0 fallos.
