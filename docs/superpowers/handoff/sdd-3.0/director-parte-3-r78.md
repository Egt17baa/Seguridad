# R78 (27-12-2026): las cinco dudas de la 3.7

**Decisión:** la propuesta vale y `UNSUPPORTED` es correcto. `NOT_SAVED_STATE` y `masterFailureMessage` se borran. El anexo y el test de `VaultV3Test`, conformes. Con los cambios de abajo, la 3.7 puede unirse cuando pase la revisión independiente, sin volver al director.

He leído el código de `88608c28` y el resultado guardado del test. No he ejecutado nada.

## 1. El archivo que no dice su versión

**Es correcto y no esconde nada que hoy se abra.**

- **Ninguna versión escribe un archivo así.** La app siempre ha escrito la versión (`Vault.kt:159-168`): sin ella solo queda un archivo cambiado a mano. Si es una v4 a la que se la han quitado, la 2.1.2 tampoco la abría (`CaracterizacionTest`, «sin versión, es una 4»).
- **La 3.0 no puede dejarlo en el disco.** Solo escriben `save` y `saveBookkeeping` (`VaultStore.kt:516, 526`), y `VaultCrypto.write` exige la versión 4 (`Vault.kt:533`). El `applicationId` es otro, así que tampoco lo hereda de la 2.x.
- **Dentro de una copia se sigue leyendo.** Este mismo test lo sigue comparando con el oráculo: la clave, los datos, la versión que autentica y el paso a la 4, también sin versión.
- **Los nueve pares dan lo mismo.** En los dos lados la versión se mira antes que el reloj (oráculo, `Vault.kt:682-688`; hoy, `Vault.kt:681-685`).

La contradicción era del plan: aprobé conservar el test sin ver esa fila.

**`CaracterizacionTest.kt:444-446` queda así:**

```kotlin
        val sinVersion = bovedaAMano(lista, 3, null)
        for ((cuando, marca) in listOf(/* los nueve pares de hoy, sin tocar */)) {
            for (f in listOf(b, con(b, "version", "9"), con(b, "masterCheckedAt", "0"))) foto.igual("la huella en $cuando con la marca $marca") { it.bovedaHuella(f, cuando, marca) }
            // Tarea 3.7 (R46, R78): la única diferencia adrede con la 2.1.2, que pedía la maestra para pasarla a la 4. Suelta ya no se abre; dentro de una copia, sí.
            assertEquals("la 2.1.2, sin versión, en $cuando con la marca $marca", "UPGRADE", DeLa212.bovedaHuella(sinVersion, cuando, marca))
            assertEquals("hoy, sin versión, en $cuando con la marca $marca", "UNSUPPORTED", Hoy.bovedaHuella(sinVersion, cuando, marca))
        }
```

**En el plan de la parte 3:**

- **Línea 874:** «…`CaracterizacionTest` (salvo la fila de la tabla de abajo, R78)…».
- **Tabla, en «Cambia el valor»:** «`CaracterizacionTest.boveda`, la huella de un archivo que no dice su versión, en los nueve pares de hora y marca | `UPGRADE`, igual que el oráculo | El oráculo, `UPGRADE`; hoy, `UNSUPPORTED`; los dos se afirman. Los otros tres archivos siguen comparándose | Desaparece `UPGRADE`; sin versión no es una v4 (R78)».

**Coste si me equivoco:** alguien con un archivo así suelto vería «No es una bóveda compatible». El archivo queda intacto y se abre con la 2.x.

## 2. `NOT_SAVED_STATE`: se borra, sin texto nuevo

Va **«No se pudo guardar»**, el `NOT_SAVED` que ya existe.

La segunda mitad tampoco servía: una identidad repetida sale con su propio texto («Solo puede haber una identidad», `VaultStore.kt:1233, 1972`), y los topes, con el suyo. Lo que queda es un estado inesperado, del que no se sabe la causa.

En `ContactsView.kt` se borra la línea 74, y `saveFailureMessage` acaba así:

```kotlin
    return storeSaveErrorText(e, fallback = NOT_SAVED)
```

En `ContactsViewTest` cambian **dos** aserciones; el informe solo cuenta una:

- `:718` (`aContactSaveRefusedSaysTheStoreText`) y la última de `guardarSinExitoDiceElMotivoYGuardarBienNoDiceNada`, que busca «contraseña maestra» en el mensaje.
- Las dos pasan a `assertEquals("No se pudo guardar", saveFailureMessage(Result.failure(IllegalStateException("x"))))`.

**Fila del plan, «Cambia el valor»:** «`ContactsViewTest`: `aContactSaveRefusedSaysTheStoreText` y `guardarSinExitoDiceElMotivo…`, con un `IllegalStateException` cualquiera | `NOT_SAVED_STATE` | «No se pudo guardar» | Ya no hay paso que pida la maestra (R78)».

**Coste si me equivoco:** un mensaje menos concreto en un caso que no he visto alcanzable. No se guarda ni se pierde nada distinto.

## 3. `masterFailureMessage`: se borra

- **Código:** se va con su KDoc y con `NOT_OPENED` (`ContactsView.kt:72`), que solo usa ella. En `Vault.kt`, en el KDoc de `masterUnlockErrorText`, se quita la frase ««Contactos» checks the master password through it too.», que deja de ser cierta.
- **Test:** se borra `laContrasenaMaestraMalaDiceLoMismoQueLaPantallaDeDesbloqueo`. Los mismos casos siguen en `UnlockErrorTextTest.whatTheStoreTellsApartIsSaid`. Su última línea, `assertEquals("La bóveda está cerrada", VAULT_CLOSED)`, **no se pierde:** pasa a `guardarSinExitoDiceElMotivoYGuardarBienNoDiceNada`.
- **Lista cerrada:** en `SubidaEnElSitioFuenteTest`, la entrada de `vault/ContactsView.kt` queda `"ContactsGate contactsGate NEEDS_MASTER_NOTICE NOT_SAVED_STATE NOT_OPENED masterFailureMessage"`. Se añade antes de borrar, para verla en rojo con esos tres.
- **Plan:** los tres nombres se añaden a la lista de borrado («Contactos»), y el test, a «Se borran».

El oráculo conserva los suyos y no se toca.

## 4. El anexo de textos: conforme

He mirado el diff. Son ocho líneas, llevan los textos de la tabla del plan y sus notas de «provisional para el Abogado», y ningún otro texto cambia.

**Se añade al plan,** bajo la tabla de textos: «y sus ocho líneas del anexo `2026-10-27-seguridad-1.3.0-textos.md`, que `ToolTextsTest` compara letra por letra». `NOT_SAVED_STATE` no está en el anexo: el punto 2 no lo toca.

## 5. `VaultV3Test.cambiarLaVersionDeUnArchivoRompeLaApertura`: conforme

Prueba lo mismo: que la versión va en los datos asociados, con la v4 del disco y con la v2 real, que lee directamente. Se añade a «Cambia el montaje, no el valor».

Un detalle: su comentario «Ahora es la 4 (2.0).» pasa a «Ya es la 4: importar la pasa.»

## Además

El `return.also` que no borraba la clave está bien resuelto: las cuatro salidas vuelven a borrar antes de volver. `BorradosTest` compara texto y no podía verlo; lo vieron tres tests de comportamiento, que se quedan. No hace falta nada más.

## Quién y puerta

- **Autor de la 3.7:** los puntos 1, 2, 3 y 5, en un *commit* encima de `88608c28`.
- **Coordinadora:** los cambios del plan.
- **Revisión independiente:** que mire también ese *commit*.
- **Para unir:** `:app:testDebugUnitTest` y `jvm-check` enteros con **0 fallos**, y `lintDebug` sin errores. Si cambia otro valor que no esté en la lista, vuelve al director.

## Revisiones

- **experto-seguridad-cripto:** el rechazo va antes de derivar y deja el archivo intacto (`VaultStore.kt:715`). Con la huella, la clave se borra sin probarla (`:823-826`). La lectura de v2, v3 y sin versión dentro de una copia sigue atada al oráculo.
- **Ingeniero Móvil Senior:** con `UNSUPPORTED` la pantalla no ofrece la huella ni enseña un aviso (`VaultScreen.kt:508`), y la maestra dice `NOT_A_VAULT`. `attempt` vuelve a lanzar la cancelación (`ContactsScreen.kt:108-114`), así que nunca sale como «No se pudo guardar».
- **Doctor Rust PhD:** no aplica; no cambian `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

- Se retira «No se pudo guardar: hace falta la contraseña maestra o ya existe una identidad». En su lugar sale «No se pudo guardar», que ya existía.
- Siguen apuntados los del informe: la tabla del plan con su anexo, `docs/privacidad.html:45-46` y `README.md:124`.

### Para `progress.md`

- **Ruling R78 (27-12-2026):** las dudas de la 3.7. **(1)** Un archivo suelto que no dice su versión da `UNSUPPORTED`, y es correcto: ninguna versión lo escribe, la 3.0 solo escribe la 4 y dentro de una copia se sigue leyendo; en `CaracterizacionTest.boveda` sale de la comparación y se afirman los dos valores en los nueve pares (la 2.1.2, `UPGRADE`; hoy, `UNSUPPORTED`), y la línea 874 del plan se corrige. **(2)** `NOT_SAVED_STATE` se borra: queda «No se pudo guardar», y cambian dos aserciones de `ContactsViewTest`. **(3)** `masterFailureMessage` y `NOT_OPENED` se borran, con su test, y los tres nombres entran en la lista cerrada de `SubidaEnElSitioFuenteTest`. **(4)** Las ocho líneas del anexo de textos, conformes. **(5)** `VaultV3Test.cambiarLaVersionDeUnArchivoRompeLaApertura`, conforme: cambia el montaje, no el valor. Se une con la revisión independiente y con `:app` y `jvm-check` enteros a 0 fallos.
