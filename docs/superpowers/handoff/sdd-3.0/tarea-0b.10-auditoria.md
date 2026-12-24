# Revisión final y auditoría independiente de la parte 0 bis (campo propio de contraseña)

**Veredicto: se puede cerrar por lo que toca a esta revisión. No hay hallazgos Críticos, Altos ni Medios en el prototipo.** Nada de la variante de prueba con código detrás llega al APK publicado.

- Hay **cuatro puertas nuevas para la parte 4** (P-1 a P-4). P-1 podría perder datos si el tope se hereda tal cual.
- R41-5 pide además `code-review` y `security-review`. No los he hecho y siguen pendientes para cerrar.

## Rango

- **Código:** de `6756a1f8` («el búfer del campo», 22-12-2026) a `c323855d` («B8 en Android 13…», 24-12-2026), dentro de `4d3bd9dc`. La base del diff es `6756a1f8~1`.
- **Asuntos:** 114 commits de ese tramo llevan «parte 0 bis»; el último es la unión `a213772d`.
- **Con otro asunto** solo tocan esas rutas `37705815` (el `applicationId`, `campo.sh:8`) y la fusión `c6bf1a03`.
- Los planes (`61c572b6`) son anteriores y solo son documentos.

## Hallazgos

Rutas abreviadas: `PC/` es `app/src/pruebaCampo/java/app/seguridad/pruebacampo/`. **Ninguno bloquea la 0 bis.**

### Puertas de la parte 4 (Medio si se heredan tal cual)

**P-1. El tope del campo es menor que datos que la bóveda ya admite.**
- **Dónde:** `nucleo/src/campo.rs:22` (`TOPE` = 4 096 unidades) frente a `vault/VaultLimits.kt:24` (`FIELD_VALUE_MAX` = 10 000 puntos). La contraseña de una entrada solo la limitan los 64 KiB de la entrada (`:21`).
- **Precondición:** un campo oculto (`EntryFields.kt:338`) o una contraseña de más de 4 096 unidades, guardados o importados.
- **Efecto comprobado:** el campo rechaza ese texto y se queda vacío.
- **Efecto deducido:** si la pantalla definitiva guarda lo que hay en el campo, se pierde el valor.
- **Arreglo mínimo:** que el tope salga del dato (10 000 puntos son hasta 20 000 unidades), o no dejar editar ni guardar ese valor y decirlo. Test: abrir y guardar sin tocar una entrada con un valor de 10 000 puntos.

**P-2. 32 campos pueden no bastar.**
- **Dónde:** `campo.rs:25` y `:178`. La tabla fija `[Mutex<Hueco>; 32]` del plan general hereda el número.
- **Precondición:** un acceso con contraseña, secreto 2FA y 30 campos ocultos (`FIELDS_MAX`) suma 32; un diálogo que pida la maestra es el 33.
- **Comprobado:** con 32 abiertos, el 33 no se abre.
- **Hipótesis:** que la pantalla definitiva los tenga todos abiertos a la vez.
- **Arreglo mínimo:** subir el número con la cuenta escrita, o abrir solo los visibles. Test con la entrada llena más el diálogo.

**P-3. Tras `INTERNO`, el campo queda muerto y nada lo dice.**
- **Dónde:** `PC/LogicaDelCampo.kt`, en `orden` (`if (e.codigo == Codigo.INTERNO) soltar()`), y `PC/ConexionDelCampo.kt:57`.
- **Precondición:** un fallo del núcleo a mitad de una orden.
- **Comprobado con la vista de verdad:**
  - no hay repintado, y la conexión sigue viva y lee `""`, no `null`;
  - tocar el campo no lo cura: `commitText` devuelve `false` y el texto es `null`.
- **Deducido:** los puntos de antes siguen dibujados. Bloquear con `soltar()` tiene el mismo problema; en la app de prueba lo tapa `PruebaCampoActivity.kt:402-403`.
- **Arreglo mínimo:** que soltar avise a la vista: repintar, retirar la conexión, decirlo y poder abrir otro campo. Ahora `unFalloDelNucleoNoSale` (`LogicaDelCampoTest.kt:244`) fija el silencio.
- No es la causa del campo sordo de la #202: allí tampoco respondía «De hoy».

**P-4. Lo que no cabe se rechaza en silencio.**
- **Dónde:** `ConexionDelCampo.kt:28` y `:72`; pegar, `CampoSecretoView.kt:184-191`.
- **Comprobado:** con más de 4 096 unidades, `commitText` devuelve `false` y el campo no cambia. Android no enseña ese `false` a quien escribe.
- **Efecto:** alguien puede creer que ha pegado su contraseña.
- **Arreglo mínimo:** un aviso visible y para TalkBack, sin el texto.

### Bajos (a la parte 4)

**B-1. `ponerTexto` no es «todo o nada».**
- `CampoSecretoView.kt:460-465` vacía antes de confirmar. Un texto demasiado largo se rechaza antes de vaciar y no hay pérdida.
- Si `confirmar` falla por memoria o `INTERNO`, el texto anterior se pierde. **Comprobado** forzando el fallo: devuelve `false` y el campo queda vacío.
- **Arreglo:** una orden del núcleo que sustituya de una vez, o corregir el comentario.

**B-2. Intro mantenido repite la acción.**
- `CampoSecretoView.kt:221`. **Comprobado:** una pulsación con tres repeticiones da 4 acciones.
- Con «Siguiente» saltaría varios campos; con «Hecho», repetiría el envío. **Arreglo:** exigir `event.repeatCount == 0`.

**B-3. El menú vacía con cualquier orden que no sea «Pegar».**
- `CampoSecretoView.kt:332`, y «Vaciar» usa `Menu.NONE`. **Por lectura.** **Arreglo:** un id propio y comparar los dos.

**B-4 (hipótesis).**
- Cambiar `numerico` o `siguiente` con el campo enfocado no pide otra conexión, así que el teclado conservaría el tipo anterior.
- `onKeyMultiple` no se trata.

### Tests que dan verde sin probar (Bajo; no bloquea)

**T-A. Las guardas de turno, orden por orden.**
- Quité a la vez la guarda de ocho órdenes de `ConexionDelCampo.kt` (`:76`, `:78`, `:81`, `:84`, `:87`, `:92`, `:97`, `:100`).
- **Ninguno de los tests que ya existían falló.** Solo cayó el mío, `ningunaOrdenPorUnaRetirada`, que se para en la primera orden (`setComposingText`). Las otras siete no están comprobadas una a una.
- **Causa:** solo `commitText` pasa por la conexión de verdad ya retirada; `TurnoDelTecladoTest` imita a la conexión. En el emulador, la prueba de la conexión vieja solo manda una tecla.

**T-B. La vista de verdad.** Ocho cambios a la vez en `CampoSecretoView.kt`, y tampoco falló ningún test existente:

| Cambio | Resultado |
|---|---|
| `updateSelection` siempre con `0, 0, -1, -1` (`:127`) | No lo ve ningún test, tampoco los míos |
| Retroceso que no borra (`:211`) | No lo ve ningún test de la JVM; B7 lo mira en el emulador |
| Evento de accesibilidad con el texto de antes | No lo ve ningún test de la JVM; B8 mira los eventos en el emulador |
| `ponerTexto` sin vaciar | Solo se ve en mi salida impresa (queda «vieja») |
| Tecla o pegado con composición abierta, usando `confirmar` y no `insertar` | Cae `laVistaDeVerdad`, mío: se pierde lo compuesto |
| `quitar()` sin retirar la conexión (`:114`) | Cae `quitarRetira`, mío |
| Perder el foco sin `terminar()` (`:294`) | Inocuo, por lectura: `TurnoDelTeclado.kt:62` lo termina con la siguiente conexión |

- **Límites:** cada grupo se aplicó junto, no mutante a mutante, y no se pasó por el emulador.
- **Arreglo:** llevar esos tests a la parte 4, más uno para los argumentos de `updateSelection`, otro para Retroceso y otro para el evento.
- Los dos tests los guarda la sesión coordinadora, fuera del repositorio, como base para la parte 4.

**T-C. El borrado de memoria en Rust sí está probado.** Al quitar los dos `zeroize`, fallan `sustituir_final_borra_lo_que_quita` y `quitar_antes_de_la_cola_borra_el_hueco`.

### Informativo

**I-1.** Las diez declaraciones `probarCampo*` van en el dex publicado, sin código detrás. Ya consta, y su borrado está en los pendientes de la parte 4.

## Qué hay que cambiar sí o sí en la parte 4

Además de P-1 a P-4 y de lo que ya dice el plan general:
1. **`probarCampoResumen`** (`prueba_campo.rs:55`) es un SHA-256 sin sal del secreto. No puede pasar al puente definitivo.
2. **Entregar el texto a Argon2id:** copiarlo a un `Secreto`, soltar el cerrojo del campo y derivar después. Si se deriva con el cerrojo tomado, `onDraw` esperaría en el hilo principal.
3. **«Ver»** debe apagarse al soltar o bloquear; hoy sigue puesto (`CamposViewModel.kt:58`, `:66-69`).
4. **Estado deshabilitado** mientras se deriva. El prototipo no lo tiene.
5. **Hilo único:** hoy es una convención, sin ninguna comprobación.
6. **`comprobar-dex.sh`** solo busca `pruebacampo`. Si contadores, rastro u órdenes se mueven a `main`, no los vería. No deben moverse, o hay que ampliar la guarda.
7. **`CampoDePantallaTest`** se apoya mucho en el texto fuente. El definitivo necesita tests de conducta.

## Qué ejecuté

| Qué | Resultado |
|---|---|
| `testPruebaCampoUnitTest`, paquete `pruebacampo` | 88 tests existentes, 0 fallos, más mis 7 |
| Mutantes A y B | Solo caen tests míos |
| `Revision2Test` (Intro y 33 campos) | Pasa; los datos, en B-2 y P-2 |
| `cargo test --locked --features prueba-campo --lib -- campo secreto` | 35 bien, 0 fallos; con el mutante C, 2 fallos |
| `cargo clippy --all-targets --features prueba-campo -- -D warnings -W clippy::pedantic` y `cargo fmt --check` | Limpios |
| `NucleoFuenteTest` | 31 tests, 0 fallos |
| `cargo tree -e features` en las tres ABI, sin pedir *features* | Ninguna *feature* de prueba activa |
| `comprobar-so.sh`, `.so` normales y de `pruebaCampo` (compiladas el 22-12) | Las normales pasan en las tres ABI; las de prueba se rechazan por `CLAVERO_FEATURE_PRUEBA_CAMPO` |
| APK de *release* de la CI #210 | Sus tres `.so` pasan; en el dex, 10 nombres `probarCampo*` y 0 clases de la variante |
| APK de `pruebaCampo` de la #210 | Lo rechazan `comprobar-dex.sh`, `check-manifest.sh --release` y `comprobar-so.sh` |

`check-manifest.sh` da dos errores en el APK de *release* de la #210 porque es anterior al cambio de `applicationId`. `comprobar-dex.sh` no se lo pasé, porque necesita su `mapping.txt`; en ese dex busqué los nombres directamente.

El *worktree* propio está borrado. No he cambiado nada del repositorio.

## Qué no miré

- Emulador, CI y móvil de verdad: no los ejecuté. Las medidas B1 a B11 las tomo de los registros.
- Miri no lo ejecuté; la CI lo lanza sobre el campo y `secreto`.
- Leídos solo en parte: `campo-gboard.sh`, `campo-memoria.sh`, `campo-contrato.sh` y `emulador.py`. `TecladoDePruebaTest.kt` lo ejecuté sin leerlo.
- No compilé un APK de *release* de `4d3bd9dc`.
- Los commits posteriores a `4d3bd9dc`, salvo los documentos de la 0 bis.
- M-1 no se reabre: no hay ningún hecho nuevo.

## Revisión experto-seguridad-cripto

- **Memoria:** el texto vive en Rust, y lo que se quita se borra (mutante C). Los arrays de Kotlin que recibe el campo se ponen a cero. El `CharSequence` del teclado o del portapapeles no se puede borrar (`ConexionDelCampo.kt:22-24`, límite ya aceptado).
- **Lo que ve el teclado:** `""` o `null`, nunca el texto (`ConexionDelCampo.kt:51-70`).
- **Portapapeles:** solo se lee, y solo el primer elemento como texto (`CampoSecretoView.kt:191`). No hay copiar ni cortar.
- **Pantalla y sistema:** `FLAG_SECURE`, sin captura de contenido y sin estado guardado. Accesibilidad recibe solo puntos.
- **Aislamiento:** Gradle, *feature* de Rust, marcador en la `.so`, dex y manifiesto. Las guardas rechazan la app de prueba.
- **Primitivas nuevas:** ninguna.

## Revisión Ingeniero Móvil Senior

- **`InputConnection`:** composición, borrado por unidades y por puntos, conexiones relevadas y foco son correctos por lectura y en los tests de la JVM. Sin fallos nuevos aparte de B-2 a B-4.
- **Ciclo de vida:** los campos viven en el ViewModel y se sueltan en `onCleared`; la rotación conserva el campo. El bloqueo de verdad es de la parte 4 (P-3).
- **MASVS:** STORAGE, PLATFORM y CODE, sin hallazgos en el prototipo. La orden externa de la app de prueba exige el permiso `DUMP`.
- **Tests:** la vista y la conexión de verdad tienen poca cobertura en la JVM (T-A y T-B).

## Revisión Doctor Rust PhD

- **`unsafe`:** en el código de la parte, solo los diez `NativeMethod::from_raw_parts` (`prueba_campo.rs`), además de los tests. Las firmas coinciden y una guarda las compara.
- **Frontera:** el tope se mira antes de copiar (`campo.rs:73`). Un pánico llega como código y no cruza JNI. Un número viejo da `ARGUMENTO_INVALIDO`.
- **Propiedad:** `Tabla` presta por `Arc<Mutex<Campo>>`, y el orden de soltado en `con` es correcto.
- **Pendiente ya conocido:** `Tabla::crear` sin memoria aborta. Lo cierra la tabla fija, cuyo tamaño hay que decidir con P-2.

## Textos para el Abogado Digital (revisión final)

La 0 bis no publica ningún texto. La parte 4 traerá al menos dos avisos nuevos, aún sin redactar: el texto que no cabe (P-4, y P-1 si se opta por no dejar editar) y el campo que ha dejado de funcionar (P-3).

## Para `progress.md`

> **0b.10, paso 4: revisión final y auditoría de la 0 bis (24-12-2026), sobre `4d3bd9dc`.** Código de `6756a1f8` a `c323855d`. Ningún Crítico, Alto ni Medio en el prototipo; se puede cerrar por esta revisión. Faltan `code-review` y `security-review` (R41-5). Puertas nuevas de la parte 4: P-1 (`TOPE` de 4 096 unidades frente a valores de hasta 10 000 puntos), P-2 (32 campos), P-3 (tras `INTERNO` o `soltar()` el campo queda muerto sin decirlo) y P-4 (lo que no cabe se rechaza en silencio). Bajos: `ponerTexto`, Intro mantenido, el id de «Vaciar» y el cambio de tipo con foco. Tests: con ocho guardas de turno quitadas y ocho cambios en la vista, los 88 tests de la variante siguen en verde; la parte 4 necesita tests con la conexión y la vista de verdad.

**Queda para quien coordina:** apuntar P-1 a P-4, B-1 a B-4, T-A, T-B y la lista de la parte 4 en el plan general. No he escrito en ningún documento.
