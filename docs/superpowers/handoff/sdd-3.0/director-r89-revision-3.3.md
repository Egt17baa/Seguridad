# R89: la revisión de la 3.3

## Veredicto: APROBADO CON CAMBIOS

La 3.3 se une tras la ronda de arreglos, con las decisiones de abajo. Tres arreglos propuestos no cierran lo que dicen: el del vector teórico, el de B-1 (condición 2) y el de B-2. Doy el arreglo bueno de cada uno. No hay nada que preguntar al dueño y no hace falta el revisor adversarial.

Solo he leído; no he ejecutado nada. Rutas de código desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`. Plan: `/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`.

---

## Decisiones

**R89-1. Duda (a): se trata como el disco lleno, y en esta ronda.** La copia vale, sale `Saved` y la importación sigue.
- `recordImportCopy` recoge la falta de memoria (M-1). Los `catch` de `vault/AutoBackup.kt:841`, `:852`, `:865` y `:1069` usan `esDeLaCarpeta`, con la cancelación por delante, como hoy.
- **Motivo:** la copia está entera, así que «No se pudo hacer la copia» es falso. Ya está decidido igual para el disco lleno (`:853`).
- No importar sería peor: el usuario repetiría, y cada intento dejaría otra copia sin apuntar.
- `COPIA_HECHA_SIN_IMPORTAR` se queda para cuando lo que falla es la importación.

**R89-2. Duda (b): se acepta, como límite L-3.3.**
- Cerrarlo pediría reconocer la copia por su nombre, y la app solo apunta y borra por id (`:1267-1269`).
- La copia está cifrada y entera. A6 la cuenta al terminar y dice que se borre a mano (`:1338-1341`, `:202-227`).
- El límite reúne los tres casos de copia sin apuntar: ajustes que no se pueden guardar, un fallo dentro de `copyTo` y el A-4 de la 2.1.2.

**R89-3. B-3: se arregla ahora.** Cambia C3 de R88, que dejaba pasar todo `CryptoFailure`.
- Es la función que esta tarea ya toca (`AppContainer.kt:788-793`), y repetir crea otra bóveda.
- La lista va al revés de lo propuesto: se nombra lo que **se queda**, no lo que se cambia.
- Con `escrita != NO`, todo `CryptoFailure` pasa a la frase de lo que se sabe. Se quedan como están `VAULT_NO_MEMORY` y los textos que ya llevan esa frase.
- Así tampoco sale «contraseña incorrecta o copia dañada» con la bóveda ya en la lista.

**R89-4. El vector teórico: se cierra ahora, pero cambiar el orden no basta.**
- Al importar, `nextGeneration()` va **antes** de olvidar la lista (`vault/VaultStore.kt:1862` y `:1864`). En medio se escriben los ajustes en el disco.
- Si los dos datos se leen en ese hueco, sale la generación nueva con la lista vieja, en cualquier orden. La exportación espera al mutex (`:1680`) y copia ya la bóveda nueva.
- Si después fallan las lecturas de los ajustes, la lista vieja se apunta a la nueva. Una rotación borraría copias de la bóveda anterior.
- **Arreglo:** ninguna lista leída antes de la copia se escribe nunca.
  - `trasEscribirla` y `oldPassword` dan solo el id nuevo, con una marca de «añadir» en `AutoBackupResult`.
  - `recording` (`settings/Settings.kt:410`) lo suma, sin repetir, a la lista que haya. Ocurre dentro del mutex de los ajustes y con la generación comprobada, como ya hace `withImportCopy` (`:369-380`).
  - `replaceTargets` es el de la petición; si no tiene, `null` («se queda lo guardado»).
- `antes` queda solo para `replaceTold`.

**R89-5. Detalle menor 5: basta la 3.3 bis,** con el texto T-4 y su test. Hoy el aviso es inexacto, pero no hace daño, y la 3.3 bis va justo después.

**R89-6. Dos arreglos propuestos se corrigen.**
- **B-1, condición 2.** Apuntarla directamente seguiría dando por existente, y con hora, una copia ya borrada (contra O-3). En cuanto `removed` da verdadero (`AutoBackup.kt:1096`), lo primero es poner `written` a nulo en `EnCurso`. Un fallo posterior cuenta entonces como copia no hecha, sin hora. El resto de B-1 está bien: `trasEscribirla` no toca la carpeta.
- **B-2.** El respaldo de `:994` no puede ser `antes`. En el hueco de R89-4 daría por hecha una petición de la bóveda anterior y diría «se borraron» sin haber borrado nada. El respaldo es el destino leído en `:973`, **después** de la copia: una sola lectura para `owned` y para `replacePending`.

**R89-7. Visto bueno a un cambio en un ayudante de test (R49.2, R62).** `AutoBackupTest.kt:190` sustituye la lista a mano. Pasa a tomarla de `withResult`, como hace la app. No cambia ningún valor esperado. Si cambia alguno, vuelve a mí.

---

## Textos para el plan

**T-1. Tarea 3.3, «Archivos» (línea 749).** Tras `` `imports/ImportSession.kt` ``, añadir:

> , `AppContainer.kt`, `settings/Settings.kt`

**T-2. Tarea 3.3.** *Sustituye* al párrafo «**La copia automática ya escrita (R88, T3).**» (línea 770):

> **La copia automática ya escrita (R88, T3; R89).** Desde que `copyTo` devuelve la copia, ningún fallo da `AUTO_BACKUP_NO_MEMORY` ni `AUTO_BACKUP_FAILED`. La copia queda en la lista de su carpeta, con su hora, y sale `AUTO_BACKUP_OLD_NOT_DELETED`, o su `_NO_RETRY` sin petición guardada. Sin apuntarla, A6 no la borraría.
> - **Se añade, no se sustituye.** El resultado lleva solo el id nuevo, y se suma a la lista de los ajustes dentro de su mutex y con la `generation` comprobada. Ninguna lista leída antes de la copia se escribe: al importar, la generación sube antes de olvidar la lista, y leerlas en otro orden no lo cierra. Test `importarMientrasEmpiezaLaCopiaNoApuntaLasDeAntes`: la importación parada entre las dos cosas, la copia empezada ahí y los ajustes ilegibles después. Tiene que verse en rojo también con el orden de lectura cambiado.
> - **La petición de A6** se mira en los ajustes leídos después de la copia, nunca en los de antes.
> - **Bóveda reemplazada mientras se escribía:** no se apunta.
> - **Maestra cambiada:** se apunta como la que la carpeta no dejó borrar, sin volver a tocar la carpeta. Si ya se había borrado, cuenta como no hecha, sin hora.
> - Test `conLaCopiaEscritaNuncaDiceQueNoHay`, con `OutOfMemoryError` y con otra excepción, fuera de `rotate`.
>
> **La copia de antes de importar, ya entera (R89).** Si falla apuntarla, por disco o por memoria, la copia vale y la importación sigue. Test con una y con dos carpetas: no se hace una segunda copia.
>
> **Límite L-3.3 (R89): una copia entera puede quedar sin apuntar.** Pasa si no se pueden guardar los ajustes, si algo falla dentro de `copyTo` con el nombre definitivo ya puesto, o en el A-4 de la 2.1.2. No se rota y A6 no la borra. A6 la cuenta por su nombre al terminar y dice que se borre a mano; si nunca se pide A6, no se dice nada. En el segundo caso, además, sale «No se pudo hacer la copia» con una copia en la carpeta. No se apunta ni se borra nada por su nombre. Al Abogado en la revisión final.
>
> **Importar como nueva, ya escrita (R89; cambia C3 de R88).** Con `escrita != NO`, un `CryptoFailure` da también la frase de lo que se sabe. Solo se quedan `VAULT_NO_MEMORY` y los textos que ya la llevan. Test: `KDF_NO_MEMORY_NOW`, `KDF_OUT_OF_MEMORY` y el error genérico en la segunda derivación; hay una sola bóveda nueva en la lista.

**T-3. Tarea 3.13 bis.** Al final del punto «- **Sin memoria al hacer la de antes de importar (R88),**» (línea 1364):

> Con la copia ya entera y comprobada, que falle apuntarla no la invalida: la importación sigue (R89). Una copia que se queda con su nombre definitivo sin poder comprobarse también se apunta en su lista; si no, A6 no la borraría.

**T-4. Tarea 3.3 bis.** *Sustituye* a «- Si no era A6 y no había ninguna copia de más, no se avisa.» (línea 791):

> - Si no era A6 y no había ninguna copia de más, no se avisa. Vale en los tres sitios: `rotate`, el `catch` que lo rodea y `trasEscribirla` (R89). En los dos últimos no hay lista de fiar: «ninguna de más» es que la última lista leída de los ajustes tenía menos copias que `keep`. Ese dato solo decide si se avisa; con él no se apunta ni se borra nada. La copia queda apuntada y con su hora. Rojo: `laPrimeraCopiaConUnFalloDespuesNoAvisa`, con el fallo en `rotate` y tras `copyTo`; con `keep` copias ya apuntadas, sí avisa.

**Para `progress.md`:**

> **Ruling R89 (31-12-2026):** la 3.3 se une con M-1, M-2, B-1 a B-3 y los detalles 1 a 3 arreglados. La copia de antes de importar que no se puede apuntar por falta de memoria vale, como con el disco lleno, y la importación sigue. Una copia entera puede quedar sin apuntar (límite L-3.3): A6 la cuenta por su nombre y no la borra. Importar como nueva, con el archivo escrito o en la duda, dice lo que se sabe también ante un `CryptoFailure`, salvo `VAULT_NO_MEMORY` (cambia C3 de R88). Tras un fallo, la copia nueva se añade a la lista de los ajustes y nunca se escribe una lista leída antes de la copia: cambiar el orden de lectura no cerraba el hueco, porque al importar la generación sube antes de olvidar la lista. Corrige dos arreglos de la revisión: en B-1, una copia ya borrada cuenta como no hecha; en B-2, la petición de A6 se mira en lo leído después de la copia. No avisar si no hay copias de más vale también en `trasEscribirla` y va en la 3.3 bis. La 3.13 bis aclara que una copia que se queda se apunta siempre. Entero: `director-r89-revision-3.3.md`.

---

## Riesgos nuevos

- **La lista puede llevar un id de más** tras un fallo: el de una copia ya borrada, o una copia por encima de `keep`. La rotación siguiente lo olvida o la borra (`AutoBackup.kt:1280-1284`). No se pierde nada.
- **`oldAfterListed` guarda el mismo resultado dos veces.** Por eso se añade sin repetir. `SettingsTest.recordingTheSameResultAgainOnlyChangesTheTargets` tiene que cubrir la marca nueva.
- La duda (a) no abre ningún riesgo nuevo. Si después falta memoria al importar, eso ya tiene su texto (`imports/ImportFlow.kt:76-79`).

## Condiciones

1. **Autor de la 3.3, antes de unir:**
   - Los arreglos, con cada test visto en rojo y la salida en su informe.
   - En M-2, afirmar que el fallo se alcanzó.
   - Si R89-4 obliga a tocar algo más que `AutoBackup.kt`, `Settings.kt`, sus tests y ese ayudante, para y vuelve a mí.
2. **Revisor (`security-ffi-reviewer`), antes de unir:** solo ese diff. Atención a `recording`, `oldPassword`, `trasEscribirla` y `loQueSeSabe`.
3. **Quien orquesta, antes de unir,** desde `/home/user/clavero-parte-3`:
   - `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1`
   - `./gradlew -p jvm-check test --no-daemon --max-workers=1`

   Espero 0 fallos. Si cambia un valor esperado en `AutoBackupTest`, `AutoBackupF3Test`, `AutoBackupTargetsTest`, `A6InFlightCopyTest` o `InternoTest`, R89-4 vuelve a mí.
4. **Quien orquesta, al unir:** pega T-1 a T-4 y la entrada del registro. T-4, antes del encargo de la 3.3 bis.
5. **Abogado Digital, revisión final:** L-3.3, y «Lo que has cambiado sí está guardado» cuando lo que se ha hecho es importar una bóveda nueva. No hay textos nuevos.

## Lo que no he podido comprobar

- Nada se ha ejecutado. El hueco de R89-4 lo he visto leyendo. Lo demuestra su test, en rojo con los dos órdenes; si con el orden cambiado sale verde, me equivoco y basta con ese cambio.
- No he visto cómo se inyecta la falta de memoria en la segunda derivación de B-3. Si no hay por dónde, que el autor lo diga.
- No he repasado M-1, M-2 ni los detalles 1 a 3, más allá de que M-1 cierra la duda (a).
- Cómo responde un proveedor de carpetas de verdad que renombra y luego falla.

**Revisión experto-seguridad-cripto:** no cambian primitivas, claves ni formatos. R89-4 y B-2 evitan borrar copias de otra bóveda y decir que se borró lo que no se borró. Queda L-3.3: una copia cifrada, quizá con la maestra anterior, que A6 cuenta y no borra.
**Revisión Ingeniero Móvil Senior:** con M-1, quedarse sin memoria al apuntar una copia ya no cierra la app.
**Revisión Doctor Rust PhD:** no aplica.
