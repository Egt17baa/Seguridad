# Dictamen del Abogado Digital: los textos de la parte 1

- **Fecha de referencia:** 22-12-2026. Rama `ccr-ad702c64-hbv0n0`, sobre `07970ba2`.
- **Versión leída:** durante la revisión la rama avanzó a `43c1856c`, y el árbol tenía sin confirmar la ronda de la auditoría (zonas 1 y 3). De esa ronda he leído solo los textos que cito (R-23, `nucleo/README.md`, README y `PUBLICAR.md`).
- **Alcance:** es el paso 4 del cierre de la parte 1, no la revisión legal final de la 3.0. Solo lectura: no he ejecutado tests, la app ni un emulador.
- Es un borrador profesional del propio proyecto y no sustituye el criterio de un abogado colegiado.

## 1. Veredicto

**La parte 1 se puede cerrar, con cambios.** Hay cinco obligatorios (O-1 a O-5) y ocho recomendados (R-1 a R-8).

- **Se aplican antes del cierre:** O-1, O-2, O-3 y O-5. Son cuatro textos cortos.
- **O-4 solo se apunta ahora:** la fecha de `NOTICE` se queda en `2026-12-19`. Corrige mi adenda y RB-2.
- **R-17 no exige nada por ley ni por licencia.** Propongo una línea en el README de la rama (R-1) y nada en `main`.
- **Licencias y `NOTICE`:** correctos tras quitar `subtle` y añadir la copia de Twofish, salvo la nota de Bouncy Castle (O-3).
- **Veracidad:** ningún texto leído dice «auditada» ni presenta estas revisiones como de terceros. Donde se promete de más es en dos borrados (O-2 y O-5).

Ninguno de los O-n viene de una norma que imponga esa redacción. O-1, O-2, O-3 y O-5 salen de la regla de veracidad del proyecto. O-4 evita conceder una licencia sin querer.

## 2. La lista acumulada

### Pantallas de la app

| Texto | Dónde | Decisión |
|---|---|---|
| «No se pudo cifrar el texto.» y «No se pudo descifrar el texto.» (RBB-1) | `SecurityToolsScreen.kt:324` | **Aprobado.** No culpa al texto ni a la contraseña |
| `KDF_NO_MEMORY_NOW` en «Cifrar texto» y al crear la bóveda | `SecurityToolsScreen.kt:326`; `VaultStore.kt:675`; `Crypto.kt:95` | **Aprobado, sin hablar de otras apps** (§4.1) |
| `KDF_OUT_OF_MEMORY` | `Crypto.kt:87-89` | **Se puede quedar.** Sin otras apps. Mejora en la parte 3: R-2 |
| «No se pudo comprobar.» y «No se pudo completar la comprobación (x de y).» (RBB-4) | `SecurityToolsScreen.kt:1058`; `LeakResults.kt:231` | **Aprobado.** Un fallo del núcleo ya no culpa a la conexión |
| «No se ha podido abrir. Comprueba que está completo.» | `PkActions.kt:87` | **No es falso.** Con un fallo interno lleva a mirar el archivo: R-3 |
| `CORE_COPY_TITLE`, `CORE_COPY_MORE`, los dos botones y los cuatro errores | `VaultUpgrade.kt:177-199` | **Aprobado** |
| `CORE_COPY_BODY` | `VaultUpgrade.kt:178-181` | **O-1** |
| Rechazos `CORE_COPY_PENDING` y `CORE_COPY_COPYING` | `VaultStore.kt:2236`, `:2243-2245` | **Aprobado.** «Si la hay» lo hace cierto también sin carpeta |
| «Copia hecha»: título, los dos cuerpos y «Entendido» | `VaultUpgrade.kt:295-296`, `:307-308` | **Aprobado.** «Se ha escrito» dice lo que la app sabe |
| «Más información» de la copia automática | `VaultUpgrade.kt:297-299` | **O-2** |
| «Más información» de la copia a mano | `VaultUpgrade.kt:300-302` | **Aprobado** |
| Los textos de A6 con «y de la 3.0» | `ToolTexts.kt:512`; `SettingsScreen.kt:405-409`; `AutoBackup.kt:195-236`; `A6Text.kt:194-218` | **Aprobado.** Limitan el borrado a las copias que la app tenía apuntadas |
| `NUCLEO_ABI`, `NUCLEO_NO_CARGA` y `NUCLEO_AUTOPRUEBA` | `NucleoTexts.kt` | **Conforme.** Son los literales de mi dictamen de la 1.8, y la pantalla se desplaza (`NucleoAbi.kt:41`) |
| `NUCLEO_INTERNO` | `NucleoTexts.kt` | **Sin uso.** Vuelve en la parte 3, conectado o quitado |
| Descripciones de AES-256 y de la Cascada | `Crypto.kt:30`, `:35` | **Conforme** (O-5 y R-4 de aquel dictamen) |
| Aviso de la Cascada | `CipherSessions.kt:55`, `:58` | **Aprobado,** con una regla para el móvil: R-4 |
| Texto de la detección, con los seis cifrados | `SecurityToolsScreen.kt` | **Sigue aprobado.** No cambia |

### Licencias, documentos y riesgos

| Texto | Dónde | Decisión |
|---|---|---|
| Cabecera, términos de la §7 y crates | `NOTICE` y `notice.txt` | **Conforme.** Los dos archivos son idénticos. La fecha, O-4 |
| Entradas del núcleo y de `twofish-tablas` | `LicensesScreen.kt:44-55` | **Conforme** |
| Nota de Bouncy Castle | `LicensesScreen.kt:43` | **O-3** |
| Introducción, «Código fuente», tarjeta de `NOTICE` y entrada «Clavero» | `LicensesScreen.kt` | **Aprobado.** El enlace a la etiqueta de la versión, en la parte 7 |
| Ajustes → Acerca de | `SettingsScreen.kt:832` | **Aprobado** |
| Licencia, «Nombre», contribuciones, asistente de IA y oráculo | `README.md:7-13`, `:221` | **Aprobado** |
| «El núcleo en Rust», con la copia de Twofish | `README.md:214-219` | **Aprobado,** también con los crates que añade AU3-5 |
| «Pruebas de la 3.0, parte 1» | `README.md:554-570` | **Aprobado.** No da cifras ni promete resultados. Falta una comprobación: R-5 |
| Reglas de licencias y de primitivas, y la frase del tipo de archivo desconocido | `CLAUDE.md` | **Aprobado** |
| Mensajes de `check-cabeceras.sh`, de `checkAssets` y del `compile_error!` | Los scripts, `app/build.gradle.kts` y `nucleo/src/lib.rs` | **Aprobado.** No van en el APK |
| `.claude/**` sin cabecera | `check-cabeceras.sh` | **No se reabre:** `abogado-3.0-cabeceras.md` |
| Mensaje de la etiqueta `apache-2.0-final` | Etiqueta en `origin` | **Conforme.** Existe y apunta a `542cb62c` |
| Aviso de modificación de la copia de Twofish | `twofish-tablas/src/lib.rs:1-6` | **Conforme** (Apache-2.0, art. 4.b) |
| `CAMBIOS.md` | `twofish-tablas/CAMBIOS.md:13` | **O-5** |
| `nucleo/README.md` | Todo el archivo, también la versión de la ronda | **Aprobado** |
| Riesgos R-14, R-15, R-16, R-22 y R-24 | Diseño, `:356-370` | **Aprobado.** Internos |
| R-23 ampliado | Diseño, `:369` | **Aprobado,** con R-6 |
| El flujo de avisos | `PUBLICAR.md:136` | **Aprobado.** Dice bien que hoy no corre cada semana |

## 3. Obligatorios

### O-1. `CORE_COPY_BODY` promete que el formato no cambia, y a veces cambia

- **Dónde:** `app/src/main/java/app/seguridad/ui/screens/VaultUpgrade.kt:178-181`.
- **El problema:** dice «sin cambiar el cifrado ni su formato». Es cierto con una bóveda de la 2.x, pero no con quien salte de la 1.x a la 3.0.
- **Lo comprobado:** con una bóveda de versión 2 o 3 sale primero este aviso y a continuación el paso al formato v4, que no tiene vuelta atrás (`VaultStore.kt`, `unlockLocked`, `completeCoreCopy` y `afterCoreCopy`). El aviso siguiente se titula «Formato nuevo de la bóveda».

**Texto:**

> Esta versión cambia por dentro el código que cifra la bóveda, sin cambiar el tipo de cifrado. Antes de guardar nada, exporta una copia de la bóveda tal como está.

El comentario de `:174-176` («The format does not change») se ajusta igual. Cambia `CopiaAntesDe30TextosTest`.

### O-2. «Esta también se borra» promete un borrado que depende de la carpeta

- **Dónde:** `VaultUpgrade.kt:297-299`.
- **El problema:** A6 solo borra las copias que la app tiene apuntadas en sus carpetas. Si la persona mueve el archivo o cambia de carpeta, esa copia sigue ahí y se abre con la contraseña antigua. Los demás textos de A6 ya lo advierten.

**Texto:**

> La copia está cifrada con tu contraseña maestra de ahora. Si cambias la contraseña maestra y eliges borrar las copias anteriores, Clavero borrará también esta, si sigue en la carpeta de la copia automática. Puedes revisarla con «Comprobar una copia».

### O-3. La nota de Bouncy Castle ya no es cierta

- **Dónde:** `app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt:43`.
- **El problema:** dice que Bouncy Castle hace, entre otros, Twofish, Serpent y Camellia. Ningún archivo de `app/src/main/java` usa ya esas clases, porque las hace el núcleo. La licencia y el aviso MIT están bien y no cambian.

**Texto de la nota:**

> Algoritmos criptográficos que aún no hace el núcleo en Rust; entre ellos, las firmas Ed25519, HPKE y el cifrado híbrido X-Wing.

Vale sin cambios mientras avancen las partes 2 a 6. La parte 7 la quita o la ajusta, según DC-4.

### O-4. La fecha de `NOTICE` se queda en `2026-12-19`

- **Dónde:** `NOTICE:19-25` y `notice.txt`. **El texto de hoy no cambia.**
- **Qué corrige:** O-10 de mi adenda, RB-2 y el paso «obligatorio» de `director-1.7bis-lectura-L1.md:58`, que pasaban la fecha al día de la fusión. RP-14 tenía razón.
- **Por qué ahora:** aquello suponía una fusión a los pocos días. Con un solo PR al final, la rama publica durante meses material con GPL.
  - La frase concede la Apache-2.0 a todo lo publicado antes de la fecha «that is not marked with another licence».
  - Los documentos, el JSON y los *assets* no llevan cabecera propia. Se podría discutir si están «marcados», y la concesión de la Apache-2.0 es irrevocable (arts. 2 y 3 de esa licencia).
- **El hueco que RB-2 quería cerrar no existe:** los commits del propio 19-12 anteriores al cambio los cubre el hash («up to and including commit»).
- **Qué hacer:** quitar ese commit de la lista del día del PR y apuntarlo en `progress.md`.

**Solo si `main` publica algo con Apache-2.0 antes de la fusión** (por ejemplo, una 2.1.4), se añade a `NOTICE` y `notice.txt`, tras «…is available under the Apache License, Version 2.0.»:

```
What was published on the branch main after that date and before 3.0.0 was
merged into it (up to commit [hash]) is also available under that License.
```

En ese caso, «hasta la 2.1.3» cambia también en `README.md:7`, en la entrada «Clavero» de Licencias y en `CLAUDE.md`.

### O-5. `CAMBIOS.md`: las tablas no se borran del todo

- **Dónde:** `nucleo/terceros/twofish-tablas/CAMBIOS.md:13`. El texto es mío, y ya está publicado en la rama.
- **El problema:** dice que las tablas «se borran al soltar la clave». R-14 documenta que quedan en la pila unas cuatro copias de la clave expandida que nadie borra.

**Texto.** Se cambia la primera frase del punto de `src/lib.rs`:

> los valores de la función `g` se calculan una vez por clave, con las funciones del propio crate, y se guardan en tablas. Al soltar la clave se borran esas tablas (con `zeroize`), pero no las copias que quedan en la pila al mover el cifrado, como ya pasaba con las subclaves del original.

El parche no cambia, y `comprobar-twofish.sh` solo mira en ese archivo que exista y que traiga la suma.

## 4. Las cuestiones concretas

### 4.1 La memoria y las otras apps

**No conviene hablar de otras apps.**

- `KDF_OUT_OF_MEMORY` sale también cuando el coste pasa de tres cuartos del montón de Java (`KdfParams.checkSane`). Es un tope de la app, y cerrar otras apps no lo cambia.
- Con la memoria nativa, no hay ninguna medida de que cerrar otras apps ayude. `medidas-parte-1.md` dice que no se ha visto qué hace Android cuando falta.
- «Cierra Clavero del todo, vuelve a abrirlo e inténtalo otra vez» no promete que funcione.

### 4.2 La Cascada y la frase R-2 de las notas

- **«Más lenta que las demás opciones»** sigue siendo cierta: en las dos arquitecturas medidas tarda entre 1,5 y 1,7 veces lo que Camellia-256, la siguiente más lenta que se ofrece.
- **La R-2 de las notas** («…puede tardar más que en la versión anterior») **se retira.** Abrir es más rápido que en la `v2.1.2` en x86_64 y en un servidor arm64. Solo vuelve si el móvil lo desmiente.
- **Tampoco se puede publicar lo contrario** («más rápida»): no hay medida en un móvil, y AES-256 salió entre 2,3 y 2,4 veces más lento que la `v2.1.2` en esos bancos.

### 4.3 Los atributos de licencia

Comprobado:

- Los 52 crates que da `licencias-crates.sh` son los de `NOTICE`, y todos salen en Licencias (la copia de Twofish, con su propia entrada).
- `subtle` ya no figura en `NOTICE`, Licencias, el README ni `Cargo.lock`. Ya no hay ningún crate BSD-3-Clause en la `.so`, así que no falta ningún aviso.
- `LICENSE` es idéntico a `gpl-3.0.txt`.
- La copia de Twofish conserva sus dos licencias y dice qué cambia y quién lo cambió.

## 5. Recomendados

- **R-1.** La línea del README de la rama, en §6.
- **R-2. `KDF_OUT_OF_MEMORY`, en la parte 3,** cuando se decida si se mantiene el tope del montón (AD-15). Hoy puede decir que «este móvil no puede» cuando quien no lo permite es Clavero:
  > Este móvil no da a Clavero memoria suficiente para este coste de Argon2id, más alto que «Estándar». Cierra Clavero del todo, vuelve a abrirlo e inténtalo otra vez; si sigue igual, Clavero no puede usar ese coste en este móvil.

  Está también en el oráculo, así que hay que mirar los tests diferenciales. El KDoc de `Crypto.kt:82-85` puede decir ya que este dictamen decidió no nombrar otras apps.
- **R-3. El error genérico al abrir** (`PkActions.kt:87`). Primero repetir y después mirar el archivo:
  > No se ha podido abrir. Inténtalo otra vez y, si sigue igual, comprueba que está completo.

  Cambian `InternoTest` y `PkActionsTest`. El oráculo no se toca.
- **R-4. La segunda frase del aviso de la Cascada** se queda hasta medir en el móvil. Si 100 MB tardan menos de unos 10 s, «Cifrar archivo» pasa a usar solo «Más lenta que las demás opciones.»
- **R-5. `README.md:569`:** añadir al final:
  > Sale una vez el aviso «Copia hecha», con el nombre de ese archivo. Sin carpeta, sale antes «Copia antes de seguir», con «Exportar una copia antes» y «Seguir sin copia».
- **R-6. R-23 del diseño.** El límite está bien contado, pero la última frase da por hecho lo que aún no existe:
  > La parte 3 tiene que borrar la zona de pila usada y comprobarlo con el canario (I-5); si no se puede medir de forma fiable, queda como límite (R-13).
- **R-7. Proteger la etiqueta `apache-2.0-final`** (AU3-2). `NOTICE` y el README remiten a ella. Lo hace el dueño en GitHub.
- **R-8. La línea del PR sobre la licencia del parche** (R-1 de `abogado-1.9bis-twofish.md`) pasa al PR único del final.

## 6. R-17: la rama con GPL y `main` con Apache-2.0

**¿Hace falta algo?** Por ley o por licencia, no. Las dos situaciones son ciertas a la vez, y el titular puede publicar versiones distintas con licencias distintas. Cada árbol lleva su `LICENSE`, y la rama lleva además `NOTICE`, el README y las cabeceras.

**Qué pasa si alguien toma código:**

| De dónde | Qué licencia tiene | Qué implica |
|---|---|---|
| `main`, o cualquier etiqueta hasta la `v2.1.3` | Apache-2.0 | La conserva para siempre. La fusión de la 3.0 no se la quita |
| La rama, un archivo nuevo o cambiado desde el 19-12-2026 | GPL-3.0-only, con los términos de la §7 | Si distribuye una obra basada en él, va entera con la GPL (§5.c) |
| La rama, un archivo igual al de `apache-2.0-final` | Las dos | Puede tomarlo de la etiqueta con Apache-2.0 |
| `nucleo/terceros/twofish-tablas/` y su parche | MIT o Apache-2.0 | Sin GPL ni §7 |
| Mezcla de las dos ramas | GPL-3.0-only en conjunto | La Apache-2.0 es compatible con la GPL-3.0, pero no al revés |

**¿Confunde GitHub?** Un poco, sin efecto jurídico.

- Comprobado con su API: para el repositorio da `Apache-2.0`, la de la rama por defecto; para esta rama, `GPL-3.0`.
- Quien mire la rama puede ver «Apache-2.0» en la portada del repositorio. Esa etiqueta la calcula GitHub; la licencia la da el `LICENSE` de cada árbol.
- Se corrige sola con la fusión, y ese día se comprueba.

**Lo que recomiendo (R-1).** En `main`, nada: un PR solo para esto no compensa. En la rama, tras `README.md:7`:

> **Mientras se hace la 3.0:** esta rama es GPL-3.0-only y la rama `main` sigue con Apache-2.0 hasta que se fusione. GitHub enseña en la portada la licencia de `main`; la que vale para cada rama es la de su archivo `LICENSE`.

Se quita en el PR final; conviene apuntarlo en su lista.

**Si hay un arreglo urgente en `main`:**

- Sale con Apache-2.0, como todo `main`, y se añade la frase de O-4.
- Se escribe en `main` y de ahí se fusiona en la rama.
- No se lleva código de la rama a `main` sin decisión del dueño. Puede hacerlo con lo suyo, pero lo concede con Apache-2.0 sin vuelta atrás.

## 7. Normas y licencias usadas

- **Leídas ahora en los textos del repositorio:** GPL-3.0, §2 (derechos irrevocables) y §5.c; Apache-2.0, art. 4.b.
- **De memoria:** Apache-2.0, arts. 2 y 3 (concesión perpetua e irrevocable), y la compatibilidad en un solo sentido entre la Apache-2.0 y la GPL-3.0, que es el criterio publicado por la FSF y la ASF.
- **Normativa de consumo y de contenidos digitales:** vale lo dicho en `abogado-1.8-textos.md` §2, sin volver a verificar su vigencia.

## 8. Lo que queda para la revisión legal final de la 3.0

1. **La política** (`docs/privacidad.html:25`), que en la rama aún dice Apache-2.0, y el prefijo de la copia de antes de la 3.0. Si dice algo del borrado de la memoria, con el límite de R-23.
2. **La web, el manual y la ficha de Google Play,** con lo que pide la adenda y el paso 7.W. La web dice hoy Apache-2.0 y es correcto, porque `main` no ha cambiado.
3. **Las notas y «Novedades»:** O-4 y R-1 de `abogado-1.8-textos.md`. Sin velocidades, sin «tiempo constante» y sin «probado» más allá del emulador. La comprobación del cifrado al arrancar no se presenta como una garantía.
4. **`NOTICE` y Licencias:** la fecha y la frase condicional de O-4, el enlace a la etiqueta de la versión, y Bouncy Castle cuando salga del APK.
5. **`README.md:52`** (R-5 de la 1.8) y quitar la línea de R-1.
6. **`NUCLEO_INTERNO`,** conectado o quitado en la parte 3, y la decisión de R-2.
7. **La medida de la Cascada en el móvil:** R-4 y la retirada de la frase R-2 de las notas.
8. **R-15, R-16, R-22, R-23 y R-24,** si alguno pasa a un texto publicado. Contar el cierre sin informe sigue descartado por defecto.
9. **El día de la fusión:** GitHub enseña GPL-3.0, la etiqueta `apache-2.0-final` sigue en su sitio y la declaración del titular está en el PR.
10. **Las revisiones de la parte 1** se citan siempre como hechas por el propio proyecto.

**Cuándo vuelve antes a mí:** si cambia un literal de O-1 a O-5, si entra un archivo nuevo en `nucleo/terceros/` o si `main` publica algo antes de la 3.0.

---

## Adenda: el delta de la ronda

- **Fecha:** 22-12-2026. Leído sobre `549e8ac3`, solo lectura; no he ejecutado tests.
- **Veredicto: visto bueno, con cambios.** Hay un literal nuevo para O-3 y uno obligatorio en el diálogo del paso a v4 (O-6). Los demás textos están como los dicté.

### 1. O-3: bien parado, mi literal no era cierto

Comprobado en los `import` de `app/src/main/java`: Bouncy Castle sigue haciendo Argon2id, scrypt, PBKDF2, HKDF y AES-GCM al importar (`imports/ImportKdf.kt`). También los resúmenes y HMAC de `HashLab.kt`, el PBKDF2 de `Slip39.kt` y los SHA y HKDF de `Identity.kt`. El núcleo ya sabe hacerlos, así que hablar de usos es lo correcto.

**Literal definitivo** (`LicensesScreen.kt:43`), el de la propuesta sin cambios:

> Operaciones criptográficas que aún no hace el núcleo en Rust; entre ellas, las firmas Ed25519, HPKE, el cifrado híbrido X-Wing, leer exportaciones cifradas de otras apps, el «Laboratorio de hashes» y «Repartir un secreto».

Retiro lo de que valía sin cambios hasta la parte 7. Cada parte que pase uno de esos usos al núcleo lo quita de la lista en el mismo commit.

### 2. CS-6: el adjunto que falta o está dañado

**En el diálogo de la copia de antes de la 3.0** (`VaultStore.kt:2333`): **aprobado.**
- Es cierto y ofrece la salida que existe. El texto anterior pedía quitar el adjunto, algo imposible con ese diálogo delante.
- El aviso basta: el diálogo ya dice «Antes de guardar nada, exporta una copia», y el botón, «Seguir sin copia». Seguir no borra la bóveda, y ese adjunto ya no se podía copiar.
- No aparece fuera de sitio: si falla la copia automática, sale `CORE_COPY_AUTO_FAILED`, no este texto.

**Recomendado (R-9).** Mientras el adjunto siga ahí, tampoco se podrán hacer las copias siguientes. Conviene decirlo:

> El adjunto «X» falta o está dañado y la copia no se puede hacer. Puedes seguir sin copia y, después, quitar ese adjunto de su entrada y hacer una copia.

**En el diálogo del paso a v4: O-6, obligatorio.**
- **El problema:** ese diálogo usa `exportBeforeUpgrade`, que pasa por `export` (`VaultStore.kt:1916` y `:1923`). Sigue diciendo «quítalo de su entrada para poder hacer la copia», y ahí tampoco se puede.
- **A quién le pasa:** a quien venga de la 1.x con un adjunto dañado. Ve primero el texto bueno y, al seguir, el malo.
- **Por qué no vale el mismo texto:** aquí seguir sin copia no tiene vuelta atrás, y conviene repetirlo junto al error.

**Literal,** solo para el diálogo de v4; la segunda frase es `UPGRADE_DOES_NOT_FIT_TODO`, ya aprobada:

> El adjunto «X» falta o está dañado y la copia no se puede hacer. Puedes seguir sin copia: la bóveda pasará al formato nuevo y las versiones anteriores ya no la abrirán.

- «Exportar» en Ajustes y la copia de antes de importar conservan el texto de `:2330`: ahí sí se puede quitar el adjunto.
- **Plazo:** antes de la etiqueta `v3.0.0`. El fallo viene de la 2.0 y no bloquea el cierre de la parte 1, aunque lo natural es hacerlo junto a CS-6.

### 3. Los demás literales

| Texto | Dónde | Estado |
|---|---|---|
| O-1 | `VaultUpgrade.kt`, `CORE_COPY_BODY` | Literal, con el comentario ajustado |
| O-2 | `VaultUpgrade.kt`, `CORE_COPY_DONE_MORE_AUTOMATIC` | Literal |
| O-5 | `twofish-tablas/CAMBIOS.md:13` | Literal |
| R-1 | `README.md:9` | Literal |
| R-3 | `PkActions.kt:87` | Literal |
| R-5 | `README.md:571` | Literal |
| R-6 | Diseño, `:369` | Literal |

También están en el plan la lista del PR final y la frase condicional de O-4.

### 4. O-4 y la web

El director tiene razón, y ajusto la frase. Hoy no hace falta: la última publicación de `gh-pages` es del 3-12-2026, anterior a la fecha de `NOTICE`.

**Sustituye a la frase condicional** en el plan («Lista del PR final de la 3.0: la licencia»). Va en `NOTICE` y `notice.txt` solo si una de esas ramas publica algo con Apache-2.0 antes de la fusión, y nombra solo la que lo haya hecho:

```
What was published after that date under the Apache License, Version 2.0, on
the branch main (up to commit [hash]) and on the branch gh-pages (up to
commit [hash]) is also available under that License, except material marked
with another licence, such as the video of the website.
```

- Si solo publica `main`, se quitan la parte de `gh-pages` y la excepción del vídeo.
- «Hasta la 2.1.3» solo cambia si hay una versión nueva de la app, no por la web.
- **Para la revisión legal final:** comprobar los dos *hashes* y que esta frase no contradiga el `NOTICE` propio de `gh-pages` (O-8 de `abogado-3.0-gplv3-adenda.md`), que fija la fecha de la web por separado.

**Vuelve a mí** solo si cambia uno de estos literales.
