# El Abogado Digital: los textos y las licencias de la parte 2

**Veredicto: por textos y licencias, la parte 2 se puede cerrar, con un cambio obligatorio (O-1).** Es un literal que ha quedado viejo en el plan de la parte 7. No toca el código, la app ni el README. Las licencias están completas y no he encontrado ningún texto falso ni prohibido entre los que cambian.

Revisado sobre `5fffad25`, frente a `cff93244`. No he compilado la app ni ejecutado sus tests. Sí he ejecutado `cargo tree`, `licencias-crates.sh` y `cargo deny check licenses bans sources`. Este dictamen no sustituye lo que falta en la CI ni en el *fuzzing*.

## 1. Los ocho puntos

| | Decisión |
|---|---|
| **1. Los 17 crates y `constants.rs:96`** | **Resuelto.** Son siete puntos de orden pequeño de la curva: valores matemáticos, sin atribución. Es lo que dice ya `avisos-revisados.txt:24-25`, con mi texto de `abogado-2.1-puerta.md`. Confirmado sobre la fuente del crate. |
| **2. La nota de Bouncy Castle** | **Resuelto.** Es cierta: solo cinco archivos de la app lo importan, y ninguno para Ed25519, HPKE ni X-Wing. El quinto uso, los certificados (`DistrustedCertificates.kt`), queda cubierto por «entre ellas». |
| **3. `README.md`, formatos y herramientas** | **Resuelto.** El párrafo de los formatos (`:132`) lleva mi O-1 de `abogado-2.9-nfc.md`. La frase de las herramientas (`:288`) nombra `libfuzzer-sys`, `arbitrary` y `jobserver`. Un detalle, en R-1. |
| **4. «Cifrado / exportación»** | **Resuelto.** `docs/PUBLICAR-PLAY.md:44` lleva mi literal, y la coma añadida es correcta. |
| **5. La tarjeta que no se lee** | **Resuelto, sin cambio obligatorio.** Vale para los dos casos. Mejora posible, en R-2. |
| **6. Las notas de la 3.0** | **Falta O-1.** El texto que guarda el plan ya no es el último. |
| **7. La frase de R31-1** | **Resuelto.** `README.md:81` la lleva igual, antes de «No hay auditoría independiente.» |
| **8. X-Wing, dos maneras** | **No se unifican.** Las dos son ciertas hoy: `draft-ietf-hpke-pq` está activo, en la versión 05 y sin RFC (IETF Datatracker, consultado hoy). La ficha necesita la forma corta. Hay que ampliar el aviso de la parte 7: R-3. |

## 2. Los crates

**Todos están atribuidos.**

- **`NOTICE`:** su lista coincide línea a línea con la salida de `licencias-crates.sh`. `assets/licenses/notice.txt` es igual que `NOTICE`.
- **Pantalla de Licencias:** los 17 están. Doce van en la entrada de RustCrypto y otros (Apache-2.0). Los otros cinco tienen entrada propia.
- **Los cuatro BSD-3-Clause:** sus archivos llevan el `LICENSE` completo de cada crate. El de `curve25519-dalek` añade el aviso de The Go Authors.
- **`unicode-normalization`:** código con Apache-2.0 y tablas con Unicode-3.0, con su texto.
- **`tinyvec`:** se ofrece también con Zlib; Clavero usa la Apache-2.0, que está en la lista.
- **`nucleo/deny.toml`:** licencias, prohibiciones y orígenes, bien. No se ha añadido ninguna licencia a la lista.
- **`libfuzzer-sys`:** lleva la NCSA y solo está en `nucleo/fuzz/`, con su propio `Cargo.lock`. No entra en la app ni en `deny.toml`, como se acordó.

## 3. ¿Algo falso o prohibido?

**No, en los textos que cambian.**

- **«Auditada», «independiente», «limpio»:** no aparecen de nuevo. Lo que ya había niega la auditoría independiente.
- **Lo cuántico:** «diseñado para resistir también», solo para el cifrado entre contactos, y se dice que la firma no. No promete nada.
- **«Los formatos no cambian»:** va seguido de sus dos excepciones.
- **El aviso «Ya tienes un contacto con este nombre»:** es mi texto, con la frase recomendada (`ContactsView.kt:212-216`).
- **La política:** no cambia en esta parte, y nada de la parte 2 obliga a tocarla.
- **«Viven solo en Rust»:** bien no decirlo. La semilla de la identidad pasa por Kotlin.

## 4. El párrafo de Robolectric

**Bien puesto y cierto.** Es mi R-1, igual, tras «Herramientas de compilación». Se eligió la salida A:
- `javax.annotation-api` está excluida (`app/build.gradle.kts:153`) y ya no aparece en `verification-metadata.xml`;
- la sustituye `tomcat-annotations-api` 9.0.125;
- el comentario de Gradle es el que propuse.

No falta nada más ni hace falta preguntar al dueño.

## Cambios

### Obligatorio

**O-1. El plan general, «Pendientes para la parte 7».** El punto «Las notas de la 3.0, las firmas y los contactos» manda copiar un texto «tal cual». Su última frase la cambié en O-3 de `abogado-parte-2-aviso.md`, y el plan no la recoge. Si se publica como está, quien siga en la 2.1.2 no sabrá qué hacer. Por la regla de veracidad.

En `docs/superpowers/plans/2026-12-08-clavero-3.0.md:504`, donde dice «Se arregla cuando esa persona, con la 3.0, firma otra vez el texto o te da de nuevo su tarjeta.», pasa a decir:

> Lo arregla esa persona: con la 3.0 (Android 13 o posterior), firmando otra vez el texto o dándote de nuevo su tarjeta. Si sigue con la 2.1.2, antes tiene que quitar esos caracteres del texto o de su nombre.

Y en la referencia de ese punto se añade «y O-3 de `abogado-parte-2-aviso.md`».

### Recomendado

**R-1. `README.md:288`.** `fiat-crypto` está en `nucleo/Cargo.lock` y el README no lo nombra. Tras la frase de `r-efi`, `winapi-util`…:

> También nombra `fiat-crypto`, una opción de `curve25519-dalek` que Clavero no usa y que no se compila.

**R-2. `ContactDetailScreen.kt:115`.** Dije que este texto no cambiaba, y sigue sin ser obligatorio. Pero si la causa es el nombre con marcas nuevas, volver a añadir **la misma** tarjeta fallará. Más útil:

> La tarjeta guardada de este contacto no se puede leer. Puedes borrarlo y volver a añadirlo con una tarjeta nueva que te dé esa persona.

**R-3. El plan, `:518`.** El punto dice que, si X-Wing pasa a estándar, cambian tres textos. Son más. Se añade:

> Cambian también `README.md:79` y `docs/ficha-google-play.md:39` y `:97` («en proceso de estandarización»).

**R-4. Un pendiente con sitio propio.** El plan general no menciona `minSdk = 33`, y de ese *commit* cuelgan tres textos. Conviene apuntarlo en la parte 3, porque va antes de ella (R34-1):

> - [ ] **Con el commit de `minSdk = 33`:** O-2 de `abogado-parte-2-aviso.md` (la última frase de `README.md:132`), y O-1 y O-2 de `abogado-android-13.md` (`README.md` y `SECURITY.md`).

## 5. Lo que queda para otras partes

**Nada de esto frena el cierre por mi lado.**

| Qué | Cuándo | Qué lo bloquea |
|---|---|---|
| La última frase de `README.md:132` y los requisitos de Android en `README.md` y `SECURITY.md` | Antes de la parte 3 | El *commit* de `minSdk = 33`. Hoy es 26, así que el README actual es correcto. |
| Lo que se diga de la semilla de la identidad | Parte 3 | El código de esa parte |
| La nota de Bouncy Castle | Cada parte que le quite un uso; desaparece en la 7 | El código |
| Las notas de `v3.0.0`, con O-1 | Parte 7 | La versión terminada; vuelven a mí |
| La versión del borrador de HPKE que nombran los textos | Parte 7 | Que salga la 06 o pase a estándar |
| La web, el manual, la política y la nota de la 2.1.2 | Al publicar | La *release* publicada |

## Qué he verificado

- **En la fuente:** el campo `license` de todos los crates de la `.so`, los cuatro `LICENSE` BSD, el aviso de Go, la tabla de `constants.rs` y el estado de los dos borradores del IETF.
- **No verificado:** no he abierto la app ni he seguido por el código la comparación de nombres de contacto.

## Textos para el Abogado Digital (revisión final)

Vuelven: O-2 de `abogado-parte-2-aviso.md` ya aplicada, las notas de `v3.0.0`, y la web y el manual. R-2, solo si se usa otro texto.

## Para `progress.md`

> **El Abogado, textos y licencias de la parte 2 (23-12-2026, sobre `5fffad25`): por su lado se puede cerrar, con O-1.** Los ocho puntos, resueltos salvo el 6. **O-1:** el literal de las notas en «Pendientes para la parte 7» del plan general es viejo; su última frase pasa a la de O-3 de `abogado-parte-2-aviso.md`. **Licencias:** los 17 crates están en `NOTICE`, en sus archivos y en Licencias, y `cargo deny` pasa sin licencias nuevas; la tabla de `constants.rs:96` no se atribuye. **Textos:** nada falso ni prohibido; «en proceso de estandarización» y «publicado como borrador» se quedan los dos. **Robolectric:** el párrafo del README vale, con la salida A aplicada. **Recomendado:** R-1, `fiat-crypto` en `README.md:288`; R-2, el texto de la tarjeta que no se lee; R-3, sumar `README.md:79` y la ficha (`:39`, `:97`) al pendiente de X-Wing; R-4, apuntar en el plan los textos que cuelgan de `minSdk = 33`. No sustituye a la CI ni al *fuzzing*, que siguen pendientes.
