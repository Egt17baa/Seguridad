# 2.1.2: hashes antes y después de reescribir dos asuntos (1-12-2026)

El dueño pidió (1-12-2026) que ningún commit diga en su asunto la expresión prohibida por O-1. Se cambiaron solo dos asuntos, con *force push* a la rama `ccr-0aa27f95-u038cd` (nunca a `main`):
- `177093c` → «2.1.2: diseño de los arreglos de la revisión de seguridad de la 2.1.1 (aprobado por el dueño, 27-11-2026)»;
- `453eb4e` → «2.1.2, tarea 1: registro, informe de la revisión de seguridad de la 2.1.1 y visto bueno inicial del Abogado».

El contenido de cada commit, sus autores y sus fechas no cambian (el árbol final es el mismo, byte a byte), pero todos los commits de la rama desde `7a963dd` tienen un hash nuevo. Los documentos escritos antes citan los hashes de antes: esta tabla da el equivalente de cada uno, con el mismo asunto.

| Antes | Después | Asunto |
|---|---|---|
| `7a963dd` | `7f43d2e` | Parte: para la próxima versión, el «Botón» de la vista previa de Aspecto no reacciona al toque |
| `177093c` | `2a7e928` | 2.1.2: diseño de los arreglos de la revisión de seguridad de la 2.1.1 (aprobado por el dueño, 27-11-2026) |
| `0b16694` | `f15033e` | 2.1.2: plan de implementación |
| `6e1ec2c` | `42a42ea` | 2.1.2: visto bueno inicial del Abogado (con cambios) y su corrección en el diseño y el plan |
| `453eb4e` | `f791009` | 2.1.2, tarea 1: registro, informe de la revisión de seguridad de la 2.1.1 y visto bueno inicial del Abogado |
| `a4557ba` | `af69f03` | 2.1.2, tarea 1: arreglos de su revisión (R-10 en el diseño, sin ruta temporal en el plan, textos del informe) |
| `5e778c7` | `6769d88` | 2.1.2, V-1: la copia automática solo escribe en documentos content:// del mismo proveedor |
| `7f83593` | `859fe15` | 2.1.2, V-1: se usa la cadena comprobada, no el Uri del proveedor; FileNotFoundException también al renombrar |
| `2c2f70f` | `6eba926` | 2.1.2: registro, tarea 2 hecha |
| `cbf889b` | `79fbee7` | 2.1.2, C-1: salir de la app mientras se crea o se importa una bóveda nueva la deja bloqueada |
| `32675e6` | `ecdabca` | 2.1.2, C-1: leer las salidas antes de canAddVault y KDoc al día |
| `232422e` | `f2cf821` | 2.1.2: registro, tarea 3 hecha |
| `dc4da60` | `15f13be` | 2.1.2, C-2: una copia hecha con la maestra que se acaba de cambiar se borra y nunca queda como actual |
| `37a1bbd` | `b4b24c1` | 2.1.2, C-2: una copia borrada no dice «se hizo» y la de antes de importar se suma a la petición de A6 guardada |
| `6dfad3a` | `d88d1e7` | 2.1.2: registro, tarea 4 hecha y aprobada por el director |
| `d6a05b1` | `7d805f6` | 2.1.2, C-3: tope al nombre de carpeta en JSON y preparación de la importación lineal y cancelable |
| `690cffd` | `456f9b8` | 2.1.2, C-3: el mismo tope de carpeta en todos los lectores y prueba de la caché de etiquetas |
| `14296f5` | `7ce5d7c` | 2.1.2: registro, tarea 5 hecha |
| `98f8561` | `eef2d98` | 2.1.2, C-4: los ZWNJ y ZWJ de un dominio se conservan, como en un navegador |
| `cc27d2f` | `cb748a7` | 2.1.2, C-4: sin caracteres invisibles escritos tal cual en el código y los tests |
| `8c3f7db` | `c716bfe` | 2.1.2, C-4: ronda de arreglos (M-1 a M-4) |
| `e9b3665` | `e1757ef` | 2.1.2, C-4: los dos detalles de la revisión de la ronda (solo comentarios) |
| `9eccdcf` | `651dcab` | 2.1.2: registro, tarea 6 hecha |
| `cdf0275` | `0ce7ab9` | 2.1.2, R-1 a R-4: abrir un adjunto, subir la bóveda, borrarla y las acciones en grupo respetan un bloqueo en medio |
| `2182551` | `ce5ad6e` | 2.1.2, R-1 a R-4: ronda de arreglos (M-1 y M-2) |
| `57984bc` | `66078dc` | 2.1.2: registro, tarea 7 hecha |
| `80fb78d` | `0a6a0ef` | 2.1.2, R-5 a R-12: selectores, QR, copia en dos pasos, escáner, Repartir un secreto, PIN y códigos y Cifrar archivo |
| `e9d22aa` | `3a2da38` | 2.1.2: parte para seguir en otra sesión |
| `257fa4b` | `8928719` | 2.1.2, R-5 a R-12: ronda de arreglos (m-1 a m-3) |
| `ecf0a26` | `49accc7` | 2.1.2, R-13 a R-20: A6, temporales, carpetas huérfanas, escrituras fallidas y nombres de carpeta |
| `088f92c` | `1ee9399` | 2.1.2: registro, tarea 8 hecha |
| `2dafc79` | `43d7109` | 2.1.2, R-21 a R-23: topes de piezas en JPEG y PNG, grupos de SLIP-0039 y nombres de campo de Bitwarden |
| `8704c19` | `1ade3e6` | 2.1.2, R-13 a R-20: ronda de arreglos (I-1, I-2 y menores) |
| `c19197b` | `69e1540` | 2.1.2: registro, tarea 9 hecha |
| `9e4dcfb` | `ced0162` | 2.1.2, R-24 a R-28 y R-33: contactos, campos ocultos, contraseñas antiguas y bytes de las fotos |
| `df71b12` | `a5a6cdf` | 2.1.2, R-21 a R-23: ronda de arreglos (m-1) |
| `ac264ae` | `92f5fdc` | 2.1.2, R-23: el test escribe U+2028 y U+2029 como escapes, no tal cual |
| `dcaf5bd` | `12baa7c` | 2.1.2: registro, tarea 10 hecha |
| `961a8c7` | `ddbfdb9` | 2.1.2, R-29 y R-30: el AAB pasa check-manifest y la CI no firma una versión que no sube |
| `982d079` | `f8ba437` | 2.1.2, R-24 a R-28 y R-33: ronda de arreglos (I-1, M-2 y M-3) |
| `2558fdc` | `3646186` | 2.1.2: registro, tarea 11 hecha |
| `1b838e8` | `354637c` | 2.1.2: parte actualizado (tareas 1 a 11 hechas, la 12 en su ronda) |
| `5000d71` | `60f5adb` | 2.1.2, R-29 y R-30: ronda de arreglos (I-1, m-1 a m-5) |
| `184a409` | `98a5a90` | 2.1.2, R-30: ronda de arreglos 2 (m-A a m-C, sin ceros a la izquierda) |
| `3f0e04f` | `d871303` | 2.1.2: versionName, README, KDoc y estado |
| `45537e8` | `4538d39` | 2.1.2: registro, tarea 12 hecha |
| `de1f0ef` | `47f9375` | 2.1.2: ronda de arreglos de la tarea 13 (I-1, m-1 a m-6) |
| `b47484e` | `a932d80` | 2.1.2: ronda 2 de la tarea 13 (RR-1, RR-2) |
| `2e49b47` | `ce487bc` | 2.1.2: ronda 3 de la tarea 13 (RR-3) |
| `e0cdbaf` | `4ad50cf` | 2.1.2: ronda 4 de la tarea 13 (RR-4) |
| `63d5720` | `792fcc9` | 2.1.2: la prueba de C-2 habla de etiquetas importado-… nuevas (RR-5) |
| `1693262` | `1c1552e` | 2.1.2: registro, tarea 13 hecha |
| `961b9b3` | `4da506d` | 2.1.2: registro, los commits sin Co-Authored-By (decisión del dueño) |
| `4c6890b` | `2f69dee` | 2.1.2: la etiqueta desciende de todas las vX.Y.Z anteriores (B2-1) |
| `ece2e35` | `26a4c7a` | 2.1.2: la huella y los lugares, solo de la bóveda aún activa; la época del toque en cinco acciones más (B1-1, B1-2, B1-3) |
| `f6cbcbf` | `9964d66` | 2.1.2: V-1 exige la forma de un documento; una copia nunca listada no cuenta como borrada; temporales de una sola bóveda (A-2, A-3, A-4, A-6, B1-4) |
| `3fd6efa` | `ea22dbf` | 2.1.2: con mi nombre y un contacto que se llama igual, su huella para comparar (B2-2, B2-3) |
| `2d2419f` | `d898a95` | 2.1.2: tests de la revisión final (A-1, A-5, B2-6) |
| `99c4ffb` | `0e3ca48` | 2.1.2: documentos y registro de la ronda de la revisión final (B2-4, B2-5) |
| `791ff55` | `f29d937` | 2.1.2: una salida mientras «Bóveda nueva» espera su turno también deja la bóveda nueva bloqueada (CR-1) |
| `9d677ae` | `bdf659e` | 2.1.2: un host con ZWNJ o ZWJ no sugiere ningún título (CR-2) |
| `da4b453` | `c2975b1` | 2.1.2: mover o borrar una carpeta que el bloqueo deja sin hacer lo dice (CR-3) |
| `851fc32` | `626be44` | 2.1.2: el plan sin la expresión prohibida por O-1 y el comentario de la CI dice lo que hace el script (CR-4, CR-5) |
| `5650bd6` | `0dea47c` | 2.1.2: el KDoc de A-3 dice lo que pasa con una copia guardada fuera de la carpeta (director) |
| `420b9d8` | `a080d74` | 2.1.2: security-review de la rama, sin vulnerabilidades |
| `9240ab5` | `611818d` | 2.1.2: registro de la ronda de arreglos de code-review |
| `2b200a5` | `a8b2b0d` | 2.1.2: la copia vuelve a mirar la maestra tras apuntarse, en la rotación y antes de importar (FA-01) |
| `764386c` | `4791084` | 2.1.2: un test de fuente fija que SafBackupTarget pasa cada URI por documentOfTree (FA-02) |
| `a0667c0` | `af52b08` | 2.1.2: README, las pruebas con el APK firmado y las de depuración, aparte (FB-2) |
| `f614ba7` | `9bf1c59` | 2.1.2: KDoc y comentarios de la re-revisión de code-review (E-1 a E-3) |
| `8c415d0` | `006a81d` | 2.1.2: auditoría completa y registro del security-review y de la auditoría |
| `7a195e9` | `e484afe` | 2.1.2: borrador de las notas de la versión y de las Novedades de Play (O-8) |
| `bdba747` | `a5c0abc` | 2.1.2: «Etiquetar» deshecho por un bloqueo dice SAVE_LOCKED (D-1 del director) |
| `ea63370` | `c414840` | 2.1.2: la copia hecha durante un cambio de maestra se borra o queda apuntada, en los textos (D-2 del director) |
| `4fefff2` | `33f0cc7` | 2.1.2: registrar dos veces el mismo resultado solo cambia replaceTargets, KDoc y test (D-3 del director) |
| `0a038d7` | `d7bc527` | 2.1.2: revisión final del Abogado Digital |
| `287ef40` | `917705b` | 2.1.2: un temporal reciente que frena el reemplazo tiene su texto, y el tocayo de NameIsMine se explica (R-1 y R-2 del Abogado final) |
| `7884a3e` | `accb182` | 2.1.2: textos del dictamen final del Abogado (O-2, R-3 a R-5) y DR-1 del director |
| `dcb00c6` | `3efab42` | 2.1.2: visto bueno del Abogado a lo aplicado de su dictamen final |
| `849296f` | `8bc611c` | 2.1.2: README (DA-1, DA-2 del director), registro, parte y estado de CLAUDE.md al cierre de la revisión final |
