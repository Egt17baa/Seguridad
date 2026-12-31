# Ruling R87: importar una copia de antes de la 2.0 recorta, no ajusta (3.10 y 3.11)

## Veredicto: aprobado con cambios

- `ajustar` está bien y no cambia lo que hace.
- La regla de la 3.11 (plan, `:1155`) está mal por dos motivos. Rechazaría copias que la 2.1.2 importa. Y le falta un paso entero: pasar las contraseñas antiguas al historial (`upgraded`). Ese olvido viene de mi texto de R80, que esta decisión corrige.
- Nada de esto es del dueño: no baja ninguna garantía.
- No hace falta el revisor adversarial: el oráculo es claro y el diferencial lo prueba.

**Dos correcciones al encargo:**
- `VaultStore.kt:1109` del oráculo es `applyImport`. `previewDataBytes` está en `oraculo/imports/MergePlan.kt:492-493`.
- El pico de memoria no es de R86, que trata de `Texto::igual`. Sale de `tarea-3.10-revision.md:83`.

---

## Decisiones (para copiar al registro)

**R87-1. La función que falta.** En `boveda/limites.rs`:

```rust
/// Pasa a la versión 4 los datos de una copia de antes: `upgraded` (sin la etiqueta, que pone antes quien llama) y `fitted`. En el sitio.
pub(crate) fn pasar_a_version_4(datos: &mut Datos) -> Result<(), Codigo>;   // solo SinMemoria o Interno
```

Lleva una variante interna con `tope`, como `ajustar_a`, para los tests.

*Conversión:*
- Vale para una entrada de cualquier tipo con contraseñas antiguas y sin historial. El KDoc del oráculo dice LOGIN; el código no lo mira, y manda el código.
- Sale una versión por contraseña, en el orden de la lista, con `guardada` igual a la fecha del cambio. Lleva la ficha sin la lista (`copiar_sin_antiguas`) y con esa contraseña.
- La lista antigua se conserva. Si la entrada ya trae historial, no se añade nada.

*Garantías:*
- (a) El mismo JSON, byte a byte, que `readAsImported(...).imported`, salvo R87-9.
- (b) Nunca rechaza por un límite. Si ni sin historial cabe, lo deja sin historial y decide después `checkCopyData`.
- (c) **Elige antes de copiar.** Solo se crean las versiones que se quedan, con una ficha de trabajo a la vez como mucho para medir. Cada versión se mide una vez, y no más de 20 por entrada (RT-29).
- (d) No ocupa ni libera huecos, ni cambia `orden`.
- (e) Todo se reserva con `reservar`. Sin `shrink_to_fit`, que sin memoria puede cerrar la app.
- (f) Lo quitado queda a cero al soltarse.
- (g) Si falla, quien llama suelta `datos`; no hay nada que deshacer.

**R87-2. `ajustar` no se construye sobre ella, ni al revés.** Las dos usan una función privada común, que mide y decide qué versiones se van (hoy, `limites.rs:122-155`). `ajustar` copia a huecos nuevos porque `disco` sigue usando las entradas; `pasar_a_version_4` trabaja en el sitio. `ajustar` conserva firma y resultados.

**R87-3. Cuándo.** Ni en la ronda B-1/B-2, que es solo de tests y se cierra tal cual, ni dentro de la 3.11. Es un *commit* propio de la 3.10, después de esa ronda y **antes** de empezar la 3.11. Lo repasa el revisor, porque toca código ya comprobado.

**R87-4. Quién llama a `ajustar`.**
- Solo lo que en la 2.1.2 pasa por `modifyData`: `sesionCambiar` (también último uso y copia comprobada), `reemplazarDatosTemporal` y `adjuntoNuevoSellar`. Siempre con `Some(&disco)`.
- **Nunca** al crear (solo se mira el nombre), al abrir (con la maestra o con la huella), al cambiar la maestra ni al importar.
- Una copia de la versión 4 no se recorta.

**R87-5. Dónde se cubre cada `fitted` del oráculo.**

| Sitio en el oráculo | Dónde se cubre |
|---|---|
| `readAsImported`, no v4, al importar (`Vault.kt:638`, desde `VaultStore.kt:1654`) | **3.11**, `importar`; la 3.13 la usa |
| `readAsImported`, no v4, en «Comprobar una copia» (`BackupCheck.kt:110`) | **3.23**, con la misma función |
| `readAsImported`, no v4, al abrir la propia con la maestra (`VaultStore.kt:629`) | No se alcanza: la 3.7 rechaza una v2 o v3 suelta antes de derivar. `abrir_con_maestra` no la llama |
| `changeMaster`, no v4 (`Vault.kt:648`) | No se alcanza: la sesión es siempre v4 |
| `applyImport` (`VaultStore.kt:1109`) y `previewDataBytes` (`MergePlan.kt:492`, tope de 24 MiB menos 1 024) | Siguen en Kotlin hasta la **parte 5** (R58). Allí salen de la función común con su tope, nunca de `ajustar` |
| `withVersion`, que usa `fittedHistory` (`EntryHistory.kt:51`) | Hecho: `recortar_historial` |

*La entrada grande que ya estaba, al guardar después:* se usa `ajustar(…, Some(&disco))`.
- Se conserva si no cambia, o si solo cambia de carpeta, de último uso o de papelera.
- Si se edita y sigue pasando de 64 KiB, `NO_CABE` con detalle 2, como hoy.
- Una bóveda importada entre 24 MiB y 24 MiB + 4 KiB da `NO_CABE` 1 en el primer guardado, también como hoy.

**R87-6. Al importar se recorta en el sitio: sí.**
- `importar` tiene los `Datos` en propiedad y aún no hay `disco`. Pedir `&mut Datos` impide llamarla sobre una sesión.
- Quita la segunda copia de las entradas recortadas (45 MiB en 22 MiB de JSON, según la revisión) y no deja huecos huérfanos.
- I-2 sigue en pie para `ajustar` y `vaciar_caducadas`. Esta última **no** pasa a trabajar en el sitio: al abrir, `disco` tiene que ser lo leído (diferencia 6 de la §2.2).

**R87-7. Orden de `importar`** (cambia el de R80):
1. `comprobar_forma` y `leer_datos`.
2. La etiqueta de la bóveda, si le falta.
3. `pasar_a_version_4`, si los datos no abrieron como versión 4.
4. `checkCopyData` entera.
5. Los adjuntos en un JSON sin sus archivos (detalle 3).
6. Con `etiqueta_nueva`, la etiqueta propia **y `copia_comprobada` a 0**.

Lo que rechaza por contenido es `COPIA_CON_MALA_FORMA`, nunca `NO_CABE`.

**R87-8. Otras funciones parecidas que no hacen lo mismo:**
- `comprobar_organizacion` es `checkStructure`, no `checkCopyStructure`. Le faltan los nombres de carpetas y vistas (60 puntos de código como mucho) y `isVaultTag`.
- `limite_de_ficha` no es `fieldsDamaged`. Le faltan los ids de campo repetidos y las versiones del historial.
- El tope de una copia es 24 MiB **+ 4 KiB**, no `BOVEDA`.
- La etiqueta que falta se pone al abrir con la maestra y al importar; con la huella y al cambiar la maestra, no.
- En la 3.23, la etiqueta que se apunta es la **leída**, nunca la creada.
- En la 3.17, el encargo lleva una tabla de cada `que` con su función del oráculo.

**R87-9. Diferencia con nombre, nueva en la §2.2.** El núcleo suelta al leer los adjuntos y el historial que traiga una versión del historial. La 2.1.2 los mide y los sella al importar, y los quita en el siguiente guardado. Solo pasa con datos hechos a mano. El núcleo puede conservar más historial o aceptar una copia que hoy no cabe, nunca al revés.

**R87-10. Medida.** La fila de importar de la §8.2 gana dos copias de la versión 3 de 24 MiB, con notas de unos 3 KiB: una con 5 contraseñas antiguas por entrada (lo más que escribía la 1.4.3) y otra, hecha a mano, con 20. Si alguna cierra la app, vuelve al director; no se toca antes el tope del árbol.

---

## Motivos

Salvo que se diga otra cosa, el oráculo es `/home/user/Seguridad/app/src/test/java/app/seguridad/oraculo/vault/` y el núcleo, `/home/user/clavero-parte-3r/nucleo/src/boveda/`.

- **`fitted` no rechaza.** Sin versiones que quitar sale del bucle y devuelve lo que hay (`VaultLimits.kt:161`, `:178`, `:188`). `fittedForSave` sí mira los límites después (`:212-215`).
- **La 2.1.2 acepta la entrada grande a propósito.** `VaultLimits.kt:198-203`: una entrada de la 1.4.3 de más de 64 KiB se conserva. `checkCopyData` no mira ese límite (`BackupCheck.kt:219-223`, `:271-289`).
- **Con `ajustar` fallaría siempre.** Con `antes` a `None`, ninguna entrada es «conservada» (`limites.rs:349-351`), y la grande da `Limite::Entrada` (`:144-146`, `:404`).
- **Falta `upgraded`.** `Vault.kt:357-367`. En el núcleo, `leer_datos` lee la lista de una v2 o v3 y no la convierte (`json_leer.rs:91-95`). El plan solo la nombra como algo que se queda en Kotlin (`:925`, `:943`).
- **Por qué elegir antes de copiar.** En Kotlin, las versiones comparten los textos; en Rust, cada una los copia (`modelo.rs:312-347`). Calculado, no medido: una copia de 24 MiB con notas de 3 KiB pediría unos 110 MiB más de JSON con 5 contraseñas por entrada, y unos 400 con 20, antes de recortar. El primer caso es de usuarios de verdad (`MAX_PASSWORD_HISTORY = 5`, `History.kt:10`).
- **Quién no ajusta.** Abrir escribe lo leído menos la papelera (`VaultStore.kt:629`, `:771-773`). Cambiar la maestra de una v4 usa los datos tal cual (`Vault.kt:648`). Una v4 importada solo recibe la etiqueta (`:638`). El margen de 4 KiB existe porque las escrituras de mantenimiento pueden pasar de 24 MiB (`BackupCheck.kt:316-317`). Con R1 leído como está (`:296`), alguien podría poner `ajustar` dentro de `preparar` para los cinco, y una bóveda al límite no podría cambiar su maestra.
- **La fecha de comprobación.** `VaultStore.kt:1663`: con etiqueta nueva, también `lastCheckedBackupAt = 0L`.
- **Una v2 o v3 suelta ya no se abre.** App, `/home/user/Seguridad/app/src/main/java/app/seguridad/vault/VaultStore.kt:713-715`.
- **Versiones con adjuntos dentro.** `json_leer.rs:83`. En el oráculo, `withPlainVersions` va solo sobre lo que se enseña, no sobre lo que se sella al importar (`VaultStore.kt:1668`, `:1675`).

---

## Textos del plan

Archivo: `/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`

**§2.2, tras `:113`:**
> 14. Una versión del historial que trae dentro adjuntos o su propio historial, cosa que solo pasa en datos hechos a mano, los pierde al leerse. La 2.1.2 los medía y los sellaba al importar, y los quitaba en el siguiente guardado. Aquí puede quedar más historial o entrar una copia que hoy no cabe; nunca al revés (R87).

**`:296` (R1), al final:**
> Pasar por `preparar` no es ajustar: los límites (`ajustar`) se aplican solo en `sesionCambiar`, `reemplazarDatosTemporal` y `adjuntoNuevoSellar`, siempre con `disco` como lo de antes. Crear mira solo el nombre; abrir, cambiar la maestra e importar no ajustan (R87).

**`:162`, el comentario:**
> `// una entrada no se modifica: un cambio ocupa otro hueco. Vale desde que hay sesión; antes, importar recorta en el sitio (R87)`

**`:925`, al final:**
> `upgraded` y `fitted` se portan en la 3.10 (`pasar_a_version_4`, R87); los de Kotlin salen de aquí en la 3.23.

**`:1118`, sustituir por:**
```rust
pub(crate) fn ajustar(almacen: &mut Vec<Hueco>, nuevo: &mut Estado, antes: Option<&Estado>) -> Result<(), NoAjusta>;  // fittedForSave: solo al guardar un cambio (R87)
pub(crate) fn pasar_a_version_4(datos: &mut Datos) -> Result<(), Codigo>;   // upgraded (sin la etiqueta) y fitted: en el sitio, y nunca rechaza (R87)
```

**Tras `:1124`, párrafo nuevo:**
> **Recortar no es ajustar (R87).** `pasar_a_version_4` es para una copia de antes de la 2.0: convierte las contraseñas antiguas en versiones y recorta el historial. No mira ningún límite: una entrada de más de 64 KiB entra como está, y lo que ni sin historial cabe lo rechaza después `checkCopyData`. Decide qué versiones se quedan antes de crear ninguna, porque aquí cada versión copia los textos que en Kotlin se comparten. `ajustar` y ella usan la misma función privada para medir y elegir; ninguna llama a la otra.

**`:1130`, al final:**
> Para `pasar_a_version_4` (R87), contra `readAsImported(...).imported`: listas de las versiones 2 y 3 al azar, con contraseñas antiguas (0, 1, 5, 20 y 25, con fechas repetidas), con historial propio y con tipos que no son un acceso, con un tope pequeño y con los 24 MiB. Con nombre: `una_de_mas_de_64_kib_entra_como_esta` (y, de control, `ajustar` sin nada antes da `NoCabe(Entrada)`), `la_que_solo_cabe_recortando_la_boveda_entera`, `la_que_ni_sin_historial_cabe_no_da_error`, `no_crea_lo_que_no_se_queda` (8 entradas de 256 KiB con 20 contraseñas: 160 medidas, ninguna versión creada y memoria acotada), `recorta_en_el_sitio` (los mismos huecos y el mismo orden, y lo quitado a cero) y `pasar_a_version_4_sin_memoria_en_cada_reserva`. Pasan también `vault-1.1.json`, `backup-1.1.sgbak`, `vault-1.4.3.json` y `export-1.0.2.json`. Los tests de `ajustar`, sin cambiar un valor.

**`:1155`, sustituir por:**
> - El orden de abrir es el de hoy: versión, coste, sal, derivar, clave, datos. `importar` va así (R80 y R87): `comprobar_forma`; `leer_datos`; la etiqueta de la bóveda, si le falta; `pasar_a_version_4`, si los datos no abrieron como versión 4 (cuenta la que da `abrir_datos`: un archivo sin versión es de la 3 o de la 2); sobre lo que quede, `checkCopyData` entera: estructura, tamaño y entradas (otra vez las etiquetas sobrantes de RT-25, las identidades, los ids, los campos y los adjuntos); los adjuntos en un JSON sin sus archivos (detalle 3); y, con `etiqueta_nueva`, la etiqueta propia y `copia_comprobada` a 0. Una copia de la versión 4 no se recorta. `importar` no llama a `ajustar` ni da `NO_CABE`: lo que rechaza por contenido es `COPIA_CON_MALA_FORMA`. Las etiquetas se vuelven a sumar siempre, también en una versión 4: en una 3, `comprobar_forma` no cuenta las del historial.
> - `checkCopyData` no es lo que mira `ajustar` (R87). La estructura es `comprobar_organizacion` **más** los nombres de carpetas y vistas (60 puntos de código como mucho) y una etiqueta de la bóveda bien escrita (`isVaultTag`). El tamaño es 24 MiB **más 4 KiB** (`COPY_DATA_MARGIN_BYTES`). Los campos son los tres topes de `limite_de_ficha` **más** ningún id repetido, en la entrada y en cada versión de su historial. Los 64 KiB por entrada no se miran.

**`:1157`, al final:**
> Si a la bóveda le falta la etiqueta, se le pone; con la huella, no. No pasa por `ajustar` (R87).

**`:1158`, al final:**
> No recorta, no mira límites ni pone la etiqueta que falte (R87).

**`:1164`, al final:**
> Al importar no sobra ningún hueco: `pasar_a_version_4` trabaja en el sitio (R87).

**`:1165`:** cambiar el nombre `importar_una_v3_suma_las_etiquetas_despues_de_ajustar` por `..._despues_de_recortar` y añadir al final:
> De R87, por `importar` entero y contra el oráculo:
> - `importar_v2_y_v3_con_una_entrada_grande`: entra igual. Después se guardan moverla, usarla, mandarla a la papelera y editar otra, también con `reemplazarDatosTemporal`. Editarla sin bajar de 64 KiB da `NO_CABE` 2.
> - `importar_la_que_solo_cabe_recortando`.
> - `los_bordes_de_una_copia`: 24 MiB, 4 KiB más y un byte más, en la 3 y en la 4; la última, `COPIA_CON_MALA_FORMA` 0.
> - `una_v4_no_se_recorta`: con 25 versiones y una entrada grande.
> - `abrir_y_cambiar_la_maestra_no_ajustan`: una v4 al límite, con la maestra y con la huella.
> - `importar_como_nueva_borra_la_fecha_de_comprobacion`.
> - `lo_que_solo_mira_checkCopyData`: nombre de carpeta y de vista de 61, etiqueta mala, y campo repetido en la entrada y en una versión.

**`:1483` (3.23), al final:**
> La función común incluye `pasar_a_version_4` y `checkCopyData` (R87). La etiqueta que se apunta al comprobar es la que trae la copia, nunca la que se le pone al leerla.

**Tarea 3.17, regla nueva:**
> El encargo lleva una tabla con cada `que` de `sesionCambiar` y su función exacta del oráculo, con lo que hace de más y de menos (por ejemplo, `addAll` y `upsert` no tratan igual la fecha de la contraseña) (R87).

**`:1569`:** tras «etiquetas de una letra (R80)», añadir:
> ; y dos de la versión 3 con notas de unos 3 KiB, una con 5 contraseñas antiguas por entrada y otra, hecha a mano, con 20 (R87)

y, en el criterio:
> Las dos de R87, como las dos primeras.

**Plan general** (`/home/user/Seguridad/docs/superpowers/plans/2026-12-08-clavero-3.0.md`, «Pendientes para la parte 5», `:535`):
> - [ ] **`previewDataBytes` y `applyImport` recortan, no ajustan** (R87): usan `fitted`, el primero con 24 MiB menos 1 024 bytes. En Rust salen de la función común de `limites.rs`, con su tope, no de `ajustar`.

---

## Condiciones

| Quién | Qué | Cuándo queda hecho |
|---|---|---|
| Autor de la 3.10 | Cerrar B-1 y B-2 sin mezclar nada de R87 | Antes del *commit* de R87 |
| `implementer` | *Commit* propio con `pasar_a_version_4`, la función común y los tests de `:1130`, vistos en rojo antes. En `probarReglas`, una operación más, sin función nueva del puente | Antes de la 3.11 |
| `security-ffi-reviewer` | Repaso del diff: `ajustar` da lo mismo, ninguna reserva sin `reservar`, nada sin borrar | Antes de unir |
| Orquestador | Textos del plan y registro | Antes de empezar la 3.11 |
| Quien lleve la 3.11 | `importar` según R87-7 y sus tests | Con la 3.11 |
| Quien lleve la 3.13 | La medida de R87-10 | Antes de la puerta 1 |
| Quien lleve la 3.23 | La misma función al comprobar | Con la 3.23 |

**La 3.11 no empieza hasta que las cuatro primeras filas estén hechas.**

**Sobre archivos reales:** no hace falta ninguno nuevo. `vault-1.4.3.json` ya trae dos contraseñas antiguas (`/home/user/Seguridad/app/src/test/resources/seguridad/README.txt:8`) y prueba la conversión con un archivo real. Los casos grandes son sintéticos y se sellan como v2 o v3 con el oráculo; ya hay un modelo en `/home/user/Seguridad/app/src/test/java/app/seguridad/vault/EntryHistoryTest.kt:219-228`.

**Lo que hay que ejecutar, y qué cambiaría la decisión:**
- `LimitesDiferencialTest`, `./gradlew -p jvm-check test`, y `cargo test --locked` y `clippy` como dice `nucleo-rust.md`. Si cambia **un solo valor** de `ajustar`, se deshace la función común y cada una lleva la suya (cae R87-2, no lo demás).
- El control de `una_de_mas_de_64_kib_entra_como_esta`. Si `ajustar` no diera `NoCabe(Entrada)`, mi lectura estaría mal y R87 vuelve a mí.
- La medida de R87-10. Si cierra la app donde la 2.1.2 importa, vuelve al director.

---

## Lo que no he podido comprobar

- No he ejecutado nada: todo es lectura. Los arreglos B-1 y B-2 estaban a medias en el árbol que he leído.
- Las cifras de memoria de los motivos son cálculo. `comprobar_forma` cuenta lo que se lee, no las versiones que crea la conversión; por eso pido la medida.
- Los 45 MiB son de la revisión de la 3.10; no los he repetido.
- La sesión 2.1.2 ordena las entradas por título al abrir (`VaultData.kt:102`) y guarda con ese orden tras el primer cambio (`VaultStore.kt:938-939`). Eso decide los empates de fecha al recortar. No he visto en el plan quién lo porta: que lo aclare el encargo de la 3.11. Si no tiene dueño, vuelve al director.
- He buscado sustituciones con el oráculo delante en 3.10, 3.11 y 3.23. Las tareas 3.14 a 3.21 solo las he leído en el plan, y ahí puede haber más. La tabla de la 3.17 cubre los cambios; las lecturas y búsquedas dependen de sus diferenciales.

---

**Revisión experto-seguridad-cripto:** no cambia primitivas, claves ni formatos. La copia sigue siendo dato hostil: `comprobar_forma` va antes y `checkCopyData` después, sobre lo que se sella, y si se rechaza no se ha escrito nada. El riesgo nuevo es la memoria al crear versiones, acotado por R87-1 (c).

**Revisión Doctor Rust PhD:** `&mut Datos` hace que el compilador impida recortar en el sitio una sesión abierta. Reservas falibles, sin `shrink_to_fit` y sin `sort_by_key`, que reserva (`limites.rs:232`). Sin `unsafe` nuevo.

**Revisión Ingeniero Móvil Senior:** ningún cambio en Kotlin ni en pantallas. La medida va en Android 13, 16 y 17.

**Textos para el Abogado Digital (revisión final):** ninguno.

**Para `progress.md`:**
> **Ruling R87 (31-12-2026):** importar una copia que no es de la versión 4 recorta y no rechaza. Función nueva `pasar_a_version_4` (`upgraded` y `fitted`, en el sitio), en un *commit* propio de la 3.10, antes de la 3.11. `ajustar` no cambia y solo se usa al guardar un cambio: ni al crear, ni al abrir, ni al cambiar la maestra, ni al importar. Corrige el orden de `importar` de R80, que olvidaba las contraseñas antiguas. `checkCopyData` se porta entera, con lo que `ajustar` no mira. Diferencia 14 en la §2.2 y dos copias más en la medida de la puerta 1. `previewDataBytes` y `applyImport`, en la parte 5. Por aclarar en la 3.11: quién porta el orden por título al abrir (`sortedForShow`).
