# Clavero 2.1.2: revisión final del Abogado Digital (antes de publicar)

- **Fecha de referencia:** 1-12-2026.
- **Rama:** `ccr-0aa27f95-u038cd` en `4fefff2`, frente a la 2.1.1 publicada (`0a08629`): `git diff 0a08629..HEAD`. Solo lo que está en commit.
- **Skills:** `abogado-digital:despacho-digital` y `abogado-digital:privacidad-proteccion-datos`. `regulacion-digital-ue` y `propiedad-intelectual-ia` no hacen falta como módulo aparte: el mapa de la §1 de mi dictamen del principio no cambia, y la licencia MIT de la skill `security-audit` se resuelve en la §2 (R-10) con el criterio de ese módulo.
- **Leídos:** `CLAUDE.md` (punto 4); el encargo; mi dictamen del principio `sdd-2.1.2/abogado-2.1.2-inicio.md` (O-1 a O-8, R-1 a R-10); el modelo `sdd-2.1.1/abogado-2.1.1.md`; el diff de `README.md`, `docs/privacidad.html`, `docs/PUBLICAR.md` y `docs/ficha-google-play.md` (sin cambios); las notas `docs/superpowers/handoff/2026-12-01-clavero-2.1.2-notas.md`; el informe `docs/auditorias/2026-11-27-auditoria-2.1.1-security-audit.md` y su `…-findings.json`; los «Textos para el Abogado Digital» de `task-12-fix1-report.md`, `task-13-report.md`, `final-fixes-report.md`, `cr-fixes-report.md`, `audit-fixes-report.md`, `director-fixes-report.md` y `director-final-phases.md`; `scripts/check-tag-order.sh` y el diff de `scripts/check-manifest.sh`; los nombres de los pasos de `.github/workflows/build-apk.yml`.
- **Código mirado para comprobar los textos:** `AppContainer.kt:634-660` y `:701-731` (C-1 en las dos vías); `vault/AutoBackup.kt:140-158`, `:770-850` (copia de antes de importar con la maestra cambiada), `:1006-1057` (`oldAfterListed`, `oldPassword`), `:1236-1295` (rotación y temporales recientes); `imports/ImportTexts.kt:219-220`; `vault/ContactsView.kt:141-227` y `ui/screens/ContactAddScreen.kt:169-213`; `vault/TrashTexts.kt:124-154`, `ui/screens/VaultOrganize.kt:172-193` y `:410-425`, `vault/VaultStore.kt:1178-1195`; `imports/MergePlan.kt:712-717`; `tools/qr/LinkSignals.kt:163-171`; `tools/ImageLimits.kt:21-25` y `tools/photo/PhotoReport.kt:4-5`; `imports/BitwardenJson.kt:150-166`; `tools/slip39/SecretShareTexts.kt:100`.
- **Hechos que doy por ciertos:** los de mis dictámenes de la 2.1.1 y del principio de la 2.1.2: particular sin ánimo de lucro (Egt17baa), residente en España; app gratuita, sin anuncios, compras ni donaciones, Apache-2.0; no recibe datos; única conexión, la consulta k-anonimizada a `api.pwnedpasswords.com` a petición del usuario; publicación en GitHub y quizá en Google Play, fuera de Francia (con ultramar), Rusia y Bielorrusia. Y que, como dice el README (`:89`), ningún formato, permiso, componente exportado, host ni dependencia cambia: el manifiesto solo cambia en `versionName` y en el `versionCode` de la CI. R-14 quedó fuera y el Generador (V-2) no cambia, por decisión del dueño.

## 1. Conclusión

**Se puede publicar, con cambios.**

El mapa normativo de mi dictamen del principio (§1) no cambia: el desarrollador no trata datos personales (art. 4.7 RGPD; lo que hace el usuario en su móvil queda en la excepción doméstica, art. 2.2.c RGPD); el art. 22.2 LSSI y el art. 5.3 de la Directiva 2002/58/CE no se aplican (la 2.1.2 no guarda nada nuevo en el equipo que no sea estrictamente necesario para lo que pide el usuario); TRLGDCU, DSA, Data Act y AI Act no se aplican por falta de comerciante, actividad económica u objeto; el CRA (Reglamento (UE) 2024/2847) y la Directiva (UE) 2024/2853 no se aplican mientras no haya actividad comercial, y sus calendarios siguen **pendientes de verificar a fecha de hoy** (no he consultado EUR-Lex en esta sesión), sin efecto sobre la conclusión. El uso descriptivo de la marca «Cloudflare» en el informe es lícito con la nota de origen que ya lleva (art. 37 Ley 17/2001 de Marcas; art. 14 Reglamento (UE) 2017/1001; arts. 5 y 7 Ley 3/1991 de Competencia Desleal como criterio).

Lo que obliga es la **regla de veracidad** del proyecto. Mis ocho obligatorios del principio se cumplen o, en los de R-14 (O-6 y la parte de O-7 sobre carpetas que ya no se usan), quedan sin objeto porque R-14 no entra. Queda pendiente la parte de O-7 que se hace en la fusión (la fecha de la política).

Pido **dos obligatorios**, los dos de texto y sin tocar el código:
- **O-1:** la fecha de la política, el día de la fusión (es la O-7 del principio, aún pendiente por diseño).
- **O-2:** la «Nota posterior» de la cabecera del informe dice que la 2.1.2 «arregla estos hallazgos», y el informe incluye V-2, que no se arregla.

Y **cinco recomendados** (R-1 a R-5), el más importante R-1: un texto de la app que, en un caso raro de dos bóvedas en la misma carpeta, dice «no se pudieron borrar las antiguas» cuando lo que queda es un archivo a medio escribir.

Las cuatro condiciones técnicas del encargo se cumplen y ninguno de mis cambios las toca: D-2 (ningún texto promete que la copia hecha con la maestra antigua se borre siempre), V-1 («del mismo proveedor de almacenamiento que la carpeta elegida»), V-2 no se presenta como arreglado en lo publicado (salvo la nota de O-2, que es justo lo que se corrige) y R-14 no entra.

La ficha de Google Play (`docs/ficha-google-play.md`) **no cambia y no hace falta**: «Sin auditoría independiente» (`:63`, `:126`) sigue siendo cierta y nada de la 2.1.2 toca lo que describe.

## 2. Comprobación de mi dictamen del principio

| Punto | Dónde | Lo que hay | ¿Se cumple? |
|---|---|---|---|
| O-1 (nada de «auditoría de Cloudflare», «externa», «independiente», «auditada») | README `:89`; política; ficha; notas; informe `:1`, `:11` | «revisión de seguridad hecha por el propio proyecto con un método público (no es una auditoría independiente)»; la cabecera del informe dice que Cloudflare no participó ni la avala. Ni las notas ni el README citan valoraciones del informe. En las «Novedades», ni «Cloudflare» ni «auditoría» | Sí. Dos asuntos de commits (`453eb4e`, `177093c`) dicen «auditoría de Cloudflare»: no son texto publicado de la app; ver §6 |
| O-2 (C-2 en la copia de antes de importar) | `AutoBackup.kt:805-844`; `ImportTexts.kt:219-220` | Con la maestra cambiada no se importa nada (`CopyResult.Failed(IMPORT_COPY_MASTER_CHANGED)`), nunca `Saved`. Si no se borra, va a `importCopies` (`onImportCopy(…, true)`), que A6 borra y la rotación no. El texto es el que propuse, tal cual. La copia de antes de la 2.0 da `Failed` y el usuario elige, sin anunciarse como hecha (`:770-778`) | Sí |
| O-3 («Última copia» no enseña la hora de una copia borrada) | `AutoBackup.kt:1043-1047` | Borrada, `AutoBackupResult(uri, null, …)`: no mueve `lastAt`. Si no se borra, existe y sí la enseña (README `:505`, salida b) | Sí |
| O-4 (C-1 y «Bóveda nueva») | `AppContainer.kt:634`, `:646-657`, `:730-731` | `made` corre siempre y después se bloquea si se salió: en «Bóveda nueva» se crea con su nombre y queda bloqueada; en «Importar como bóveda nueva» la pantalla pasa siempre `""`, así que el nombre es siempre el de la copia, como en la 2.1.1. Las notas dicen solo «al volver la bóveda nueva está bloqueada», que es cierto en las dos vías | Sí |
| O-5 (tarjeta con tu nombre) | `ContactsView.kt:183-192` | Título y cuerpo, los que propuse, tal cual; mismo nivel, botón y pie que `KeysChanged`. El pie (`:207-211`) es el de la 2.1.1 | Sí. Con un contacto que se llama igual sale además su huella (B2-2): ver R-2 |
| O-6 (A6 con carpetas que ya no se usan) | — | R-14 no entra (dueño) | Sin objeto. Lo comprobé: la política no lleva el texto de R-14 y `AUTO_BACKUP_REPLACED` y los resúmenes de A6 no cambian |
| O-7 (la política) | `docs/privacidad.html:22` y `:46` | `:46` lleva la frase de R-1 en la redacción de D-2; `:38` no cambia (R-14 fuera). La fecha sigue en «26 de noviembre de 2026» | Pendiente por diseño: la fecha, el día de la fusión (O-1 de aquí) |
| O-8 (las notas) | `2026-12-01-clavero-2.1.2-notas.md` | Sin palabras ni promesas vetadas; V-1 con «del mismo proveedor de almacenamiento»; C-2 sin «otra copia en la siguiente ocasión» y sin prometer el borrado; nada del Generador; sin nombres de otras apps. «Novedades»: **465** caracteres, recontados por mí como puntos de código y como unidades UTF-16 | Sí. Matices en R-3 |
| R-1 (decir el borrado de C-2) | README `:30`, política `:46` | La misma frase en los dos sitios, con la salida de D-2 | Sí. Redacción alternativa opcional en R-4 |
| R-2 (marca `⟨U+…⟩` en la fila de duplicado) | `MergePlan.kt:712-717` | `visibleText`, sin texto nuevo | Sí |
| R-3 (línea «Bloqueo») | README `:66` | `LOCK_ON_EXIT_HINT` más lo del selector; sin datos del móvil del dueño | Sí |
| R-4 (R-29 y R-30 en `PUBLICAR.md`) | `docs/PUBLICAR.md:19`, `:92`; README CI | Cierto frente a `check-tag-order.sh`: forma `vX.Y.Z` sin ceros, mayor que la anterior, descendiente de todas; `V…`, `-rc` y `vprueba` no se firman ni cuentan; la ejecución a mano no pasa por ahí; el nombre del paso coincide con el workflow (`:76`, `:316`) | Sí |
| R-5 (tope de piezas) | `ImageLimits.kt:21-25`; `PhotoReport.kt:4-5` | 65 536 piezas (una foto real tiene unas docenas); `PHOTO_DAMAGED`, no un texto de tamaño ni de memoria | Sí |
| R-6 (R-17 sin promesas) | política `:78`, README `:20` | Sin cambios | Sí |
| R-7 (R-33, con su límite) | — | No se cuenta | Sí (nada que revisar) |
| R-8 (C-3 en el README) | README `:41` | La frase propuesta, tal cual | Sí |
| R-9 (el nombre del campo de Bitwarden) | `BitwardenJson.kt:150-166` | Una línea y cortado a 1 024 caracteres; el corte solo está en el KDoc | En parte: ver R-5 |
| R-10 (nombre y cabecera del informe) | `docs/auditorias/2026-11-27-auditoria-2.1.1-security-audit.md:1-3` | Nombre sin «cloudflare»; nota de origen con «Cloudflare no ha participado en ella ni la avala. No es una auditoría independiente.»; sin nombres de modelos ni datos del dueño (la ruta `/home/user/…` del JSON es la del contenedor de la nube); no se copia ningún archivo de la skill, así que no hace falta el aviso MIT | Sí, salvo la «Nota posterior»: O-2 |

Además he comprobado, de los textos del encargo:
- `SAVE_LOCKED` y `HISTORY_ALL_LOCKED` en sus sitios nuevos (CR-3, D-1): salen solo si la época del bloqueo cambió desde el toque (`lockedSinceText`), y cada operación es un único guardado (`VaultStore.kt:1178-1195`), así que «no se ha guardado» y «no se ha borrado nada» son ciertos.
- CR-2 (sin título sugerido para un dominio con ZWNJ o ZWJ): no añade texto; README `:25` sigue siendo cierto como descripción general.
- `SLIP39_NOT_SAME_SET` y `PHOTO_DAMAGED`: ciertos, sin palabras prohibidas.
- Los mensajes de la CI (`check-tag-order.sh`, `check-manifest.sh`): ciertos; solo los lee el dueño.
- «Pruebas de la 2.1.2» (README `:499` y siguientes), con FB-2, RC-A1 y la prueba de C-2 de D-2: ciertas y con datos inventados; el matiz de redacción de RC-A1, en R-5.

## 3. Cambios obligatorios (O)

**O-1. La fecha de la política es la del día de la fusión.**
- `docs/privacidad.html:22`. Texto actual: «Última actualización: 26 de noviembre de 2026.»
- Texto nuevo, justo antes de la fusión, con el día en que se fusione: «Última actualización: D de diciembre de 2026.» (por ejemplo, «2 de diciembre de 2026»), en el formato que lee `FinalLegalReviewTest.policyDate` (día sin cero a la izquierda, mes en minúsculas).
- *Base:* la política cambia (`:46`, R-1); regla de veracidad; art. 12.1 RGPD como criterio de transparencia. Es la O-7 del principio.

**O-2. La «Nota posterior» del informe no puede dar por arreglado V-2.**
- `docs/auditorias/2026-11-27-auditoria-2.1.1-security-audit.md:3`. Texto actual: «> **Nota posterior.** Desde entonces, el diseño de la 2.1.2 arregla estos hallazgos: `docs/superpowers/specs/2026-11-27-clavero-2.1.2-design.md`.»
- **Motivo:** el informe trae los cuatro hallazgos confirmados (C-1 a C-4) y dos puntos por validar (V-1 y V-2). «Estos hallazgos» los abarca a todos, y V-2 (el Generador) se queda como está por decisión del dueño. Es una de las condiciones del encargo («V-2 no se presenta como arreglado»), y el informe es público y lo enlaza el README (`:89`). Además, lo que arregla es la versión, no el diseño.
- **Texto nuevo:** «> **Nota posterior.** La 2.1.2 arregla los cuatro hallazgos confirmados (C-1 a C-4) y V-1. V-2 (el Generador) se queda como está, por decisión del dueño. Diseño: `docs/superpowers/specs/2026-11-27-clavero-2.1.2-design.md`.»
- *Base:* regla de veracidad; arts. 5 y 7 LCD como criterio (no inducir a error).

## 4. Cambios recomendados (R)

**R-1. `AUTO_BACKUP_OLD_NOT_DELETED` cuando lo único que queda es un archivo a medio escribir.**
- **Motivo:** desde la 2.1.2 (tarea 9 y B1-4), en una carpeta compartida con otra bóveda, un temporal reciente (`….sgbak.tmp` de menos de 24 h) deja el reemplazo sin terminar (`AutoBackup.kt:1254-1256`, `:1265`, `:1287-1290`), aunque las copias apuntadas sí se hayan borrado. Entonces Ajustes dice «La copia automática se hizo, pero no se pudieron borrar las antiguas. Se volverá a intentar en la próxima copia.» La segunda frase es cierta. La primera no es exacta: las antiguas apuntadas se borraron, y lo que queda puede ser una copia de otra bóveda que se está escribiendo. Peca por prudencia (el temporal también puede ser una copia cortada hecha con la maestra anterior) y el caso es raro, así que no lo hago obligatorio.
- **Texto propuesto**, solo para ese caso (el de un borrado que falla sigue como está): «La copia automática se hizo, pero en la carpeta queda una copia a medio escribir que aún no se puede borrar. Se volverá a intentar en la próxima copia.» Necesita que la rotación distinga ese caso. Si el equipo técnico ve un riesgo en tocarlo ahora, se queda como está y se apunta como riesgo con nombre en el registro.

**R-2. La tarjeta con tu nombre cuando además hay un contacto que se llama igual (B2-2).**
- **Motivo:** en ese caso la pantalla enseña también «Huella del contacto que ya tienes» (`ContactAddScreen.kt:211`), pero el cuerpo del aviso no dice que haya un contacto con ese nombre. Las dos cosas son ciertas, pero el usuario no sabe por qué aparece esa huella.
- **Texto propuesto:** solo con `alsoContact`, añadir al final del cuerpo: «También tienes un contacto que se llama así: abajo ves su huella.» Sin cambio, el texto actual no es falso.

**R-3. Dos matices de las notas.**
- GitHub, cuarta viñeta: «…, el Inspector de QR avisa y no se propone como título.» Lo del título es del formulario de una entrada, no del Inspector. Texto propuesto: «…: al importar no sale como repetido de tu entrada, el Inspector de QR avisa y, al añadir una entrada, no se usa para rellenar el título.»
- Play, cuarta viñeta: «Un dominio con caracteres invisibles ya no se confunde con otro.» Lo arreglado son los de unión (U+200C y U+200D). Texto propuesto: «• Un dominio con caracteres invisibles de unión ya no se confunde con otro.» (474 caracteres en total, por debajo de 500; hay que recontar).
- Si no se aplican, las dos frases se pueden publicar: no son falsas, solo menos precisas.

**R-4. La frase de R-1 y D-2, más fácil de leer (opcional).**
- README `:30` y `docs/privacidad.html:46` mezclan «se estaba haciendo justo cuando cambias» y «ya estaba guardada cuando cambiaste» (la duda del director). Lo que dicen es cierto y cumple D-2.
- **Alternativa, con el mismo contenido:** «Si cambias la contraseña maestra mientras se hace una copia automática, esa copia se hizo con la anterior: la app la borra al terminar o, si no puede o la copia ya estaba guardada en la carpeta cuando la cambiaste, la deja apuntada para que la quiten la rotación o, si lo pides, el reemplazo de las copias.»
- Si se aplica, en los dos sitios a la vez y con `r1` de `PublishedTextsTest`. Si no, la frase actual vale.

**R-5. Dos detalles del README.**
- `:41`, R-9 del principio: el nombre de un campo personalizado de una exportación JSON de Bitwarden se corta a 1 024 caracteres sin decirlo (`BitwardenJson.kt:157-166`). Tras «los campos personalizados y las demás URL van a las notas», añadir: «(el nombre de un campo, en una sola línea y, si pasa de 1 024 caracteres, cortado)». El README ya puede nombrar Bitwarden en ese párrafo.
- `:499`, RC-A1: «Quitarla obliga a desinstalarla, y eso borra sus datos» se lee como una repetición. Texto propuesto: «Para eso hay que desinstalar la versión firmada, y eso borra sus datos: hazlo solo con datos de prueba.»

## 5. Lo que no cambia

- La ficha de Google Play entera, con su descripción que se pega, «Sin auditoría independiente» (`:63`, `:126`) y la sección de datos («No recoge ni comparte datos»).
- `docs/privacidad.html`, salvo `:46` (ya cambiado) y la fecha (O-1): `:38`, `:45`, `:47`, `:72` y `:78` siguen siendo ciertos. La 2.1.2 no trae datos nuevos, lugares de almacenamiento, conexiones ni permisos.
- `README.md:251-254` («no debe considerarse auditado de forma independiente»).
- `IMPORT_COPY_MASTER_CHANGED`, el aviso de `CardCheck.NameIsMine`, `SAVE_LOCKED`, `HISTORY_ALL_LOCKED`, `SLIP39_NOT_SAME_SET`, `PHOTO_DAMAGED` y los mensajes de la CI.
- `LOCK_ON_EXIT_HINT` y `LOCK_ON_EXIT_SHORT`: con C-1 pasan a ser ciertos sin tocarlos.
- El informe y su JSON, salvo la nota de O-2. Las palabras «independent» y «independently» del JSON hablan de que el verificador reprodujo la prueba por su cuenta, no de la revisión, y nombrar en él otras apps (para decir qué exportación se lee) está permitido en los documentos técnicos (R2 de la 1.4.0).

## 6. Para el dueño

1. **Las notas** se publican solo con lo que salga bien en «Pruebas de la 2.1.2». Lo que no salga se quita (la de C-1, si falla su prueba en el móvil: m-7).
2. **El título y la descripción del PR**: sin «auditoría de Cloudflare» (O-1 del principio). Los asuntos de `453eb4e` y `177093c` ya la usan. Cambiarlos exige *force push*, así que quedan como riesgo con nombre, igual que C-2 de la 2.0, salvo que el dueño decida otra cosa. No son texto publicado de la app ni de la ficha. *(Nota posterior, 1-12-2026: el dueño lo decidió; los dos asuntos se reescribieron con* force push *y ya no la usan: `sdd-2.1.2/hashes-reescritos.md`.)*
3. **La fecha de la política** (O-1), el día de la fusión.
4. **Si publica en Play**, las «Novedades» del borrador (con R-3, si se aplica), sin nombres ajenos y por debajo de 500 caracteres.

## 7. Límites de esta revisión

- He comprobado los textos contra el código del commit `4fefff2`. No he visto la app en un móvil ni he ejecutado las suites: me fío de los informes, con 2 869 y 2 741 tests sin fallos.
- Los calendarios del CRA y de la Directiva (UE) 2024/2853 siguen pendientes de verificar a fecha de hoy. No cambian la conclusión mientras no haya actividad comercial.
- Es un borrador profesional para el proyecto. No sustituye el criterio de un abogado colegiado si llega una reclamación.

— el Abogado Digital, 1-12-2026

## Visto bueno de lo aplicado (1-12-2026)

Revisado en `0a038d7..7884a3e` (`287ef40` y `7884a3e`), contra el código y los archivos, con el informe `abogado-apply-report.md`.

**Conclusión: visto bueno, sin más cambios.** Solo queda O-1, la fecha de la política, el día de la fusión.

- **`AUTO_BACKUP_TEMP_LEFT_NO_RETRY` (texto nuevo, no propuesto por mí):** «La copia automática se hizo, pero en la carpeta queda una copia a medio escribir que aún no se puede borrar.» Visto bueno. Es mi texto de R-1 sin la promesa de reintento, y sale solo cuando no hay una petición guardada (`AutoBackup.kt:983-993`), como `AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY` (decisión R-6). Es cierto en los dos casos: las copias apuntadas se borraron (`:1296-1309`, solo con `targetsLeft` vacío y sin un sobrante que haya fallado) y el temporal reciente sigue ahí. No promete el borrado (D-2) ni usa palabras prohibidas. Está en el anexo de textos y en `ALL_TOOL_TEXTS`.
- **R-1:** aplicado con mi texto, tal cual (`AutoBackup.kt:169`). Visto bueno. Solo cambia el texto: qué se borra y cuándo sigue igual.
- **R-2:** aplicado (`ContactsView.kt:186-193`, `:211`), y solo cuando la pantalla enseña la huella del contacto. Visto bueno: la condición evita decir «abajo ves su huella» cuando no sale.
- **R-3:** aplicado en las notas de GitHub (la viñeta de C-4) y en las «Novedades» («de unión»). Visto bueno. Recuento: 474 caracteres, por debajo de 500.
- **R-4:** aplicado en README `:30` y en `docs/privacidad.html:46`, la misma frase en los dos. Visto bueno: cumple D-2. El párrafo «La 2.1.2» del README (`:89`) conserva la redacción anterior, que sigue siendo cierta. No pido igualarla.
- **R-5:** aplicado (README `:41` y `:499`), cierto frente a `BitwardenJson.kt` (`fieldName`). Visto bueno.
- **O-2:** la «Nota posterior» del informe lleva el texto exacto. Visto bueno: V-2 ya no se presenta como arreglado.
- **DR-1 del director:** la línea de C-2 de las notas de GitHub, con «Si era la copia de antes de importar, no se importa nada y, si no se borró, solo la quita el reemplazo de las copias.» Visto bueno. Es cierto frente a `AutoBackup.kt:805-844`: una copia que no se borra va a `importCopies`, que la rotación no toca. Casa con README `:89`.
- **O-1:** pendiente, por diseño. El día de la fusión, `docs/privacidad.html:22` pasa a «Última actualización: D de diciembre de 2026.»

— el Abogado Digital, 1-12-2026
