# Clavero 3.0 (núcleo en Rust) y 2.1.3: visto bueno del Abogado Digital al principio (sobre los diseños)

- **Fecha de referencia:** 8-12-2026.
- **Objeto:**
  - `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md` («el diseño de la 3.0»);
  - `docs/superpowers/specs/2026-12-08-clavero-2.1.3-design.md` («el diseño de la 2.1.3»).

  Los dos antes de programar (punto 4 de «Skills: siempre juntas» de `CLAUDE.md`).
- **Skills:** `despacho-digital`, `propiedad-intelectual-ia` (licencias libres y marcas), `regulacion-digital-ue` (CRA y responsabilidad por productos) y `privacidad-proteccion-datos`.
- **Leídos:** `CLAUDE.md`; los dos diseños enteros (el de la 3.0, también su §15, «Respuestas al revisor del diseño», DC-1 a DC-6, tal como estaba al escribir esto); `docs/privacidad.html` (sobre todo `:22`, `:29`, `:32`, `:48`, `:60` y `:75`); `README.md` (`:7-9`, `:58`, `:103`, `:188-208`, `:386`); `docs/ficha-google-play.md` (`:3`, `:5`, `:63`, `:126`); `NOTICE`; `config/allowed-licenses.json`; `app/src/main/assets/licenses/`; mi dictamen `sdd-2.1.2/abogado-2.1.2-inicio.md` como modelo y como criterio (allí se rechazó que las fotos «se borran de la memoria» y se pidió «pone a cero su copia»).
- **Comprobado hoy:**
  - Licencias declaradas en crates.io, en la última versión publicada: `hpke` 0.15.2 (MIT/Apache-2.0); `x-wing` 0.1.1 y `ml-kem` 0.3.4 (Apache-2.0 OR MIT); `ed25519-dalek` 3.0.0, `x25519-dalek` 3.0.0 y `subtle` 2.6.1 (BSD-3-Clause); `blake3` 1.8.9 (CC0-1.0 OR Apache-2.0 OR Apache-2.0 WITH LLVM-exception); `unicode-normalization` 0.1.26 ((MIT OR Apache-2.0) AND Unicode-3.0); `jni` 0.22.4, `zeroize` 1.9.2, `twofish` 0.8.0, `serpent` 0.6.0 y `camellia` 0.2.1 (MIT OR Apache-2.0). Coinciden con la §10 del diseño, salvo la tercera opción de `blake3`, que no cambia nada. Las dependencias indirectas **no** las he comprobado: eso es la lista cerrada de la parte 0 (O-4).
  - Texto de la licencia Unicode-3.0 (`unicode.org/license.txt`): permite usar, copiar, modificar, distribuir y vender los datos y el software, gratis, si el aviso de copyright y el de permiso van en cada copia **o** en la documentación que la acompaña. Además, el nombre del titular no se puede usar en publicidad sin su permiso escrito.
  - CRA: según la Comisión Europea, las obligaciones de notificación se aplican desde el 11-9-2026 y las principales desde el 11-12-2027. El texto del DOUE (Anexo III y art. 71) **no** lo he podido abrir en EUR-Lex en esta sesión.
- **Hechos que doy por ciertos:**
  - Los de mis dictámenes anteriores (`sdd-2.1.1/abogado-2.1.1.md:8-15`, `sdd-2.1.2/abogado-2.1.2-inicio.md`): un particular sin ánimo de lucro (Egt17baa), residente en España. La app es gratuita, sin anuncios, compras ni donaciones, con licencia Apache-2.0, y no recibe datos. Su única conexión es la consulta k-anonimizada a `api.pwnedpasswords.com`, que solo hace cuando el usuario la pide. Se publica en GitHub y quizá en Google Play, fuera de Francia (con ultramar), Rusia y Bielorrusia.
  - Los antiobjetivos de la 3.0 (`3.0-design.md:46-53`): no cambia ningún formato, permiso, componente exportado ni host, y no entra ninguna dependencia copyleft ni propietaria.

  Si algo de esto cambia, este visto bueno no vale para lo que cambie.

## 1. Veredicto

**La 3.0: se puede seguir, con cambios.** **La 2.1.3: se puede seguir, con cambios** (uno: la línea de las notas, O-10).

Pasar el núcleo a Rust no cambia el mapa normativo de la app (§5): nadie recibe datos y el desarrollador no es responsable de ningún tratamiento. Lo que la 3.0 cambia de verdad, para el Abogado, son tres cosas:
1. **Las licencias que van dentro del APK.** Entran unas decenas de crates, la biblioteca estándar de Rust y piezas del NDK, todas enlazadas en binarios nativos. Hay que darles su atribución desde la primera parte que las mete en el APK, no solo en la 7.
2. **Lo que se puede decir de la memoria.** Es la razón de ser de la 3.0, y por eso es la frase con más riesgo de prometer de más (veracidad; arts. 5 y 7 LCD como criterio).
3. **Lo que deja de ser igual para el usuario:** los campos de contraseña, algún orden raro de la búsqueda y los móviles x86 de 32 bits. Las notas tienen que decirlo (deber de información, regla de veracidad).

Lo que me preguntaba el encargo, en corto:
- **L-1 (UniFFI, MPL-2.0):** no se usa. Confirmo la propuesta (O-1).
- **L-2 (Unicode-3.0):** se acepta como licencia permisiva de datos, con su aviso completo y sin usar el nombre «Unicode» para promocionar la app (O-2).
- **L-3 (la regla de primitivas):** se acepta, con otra redacción. La propuesta, al pie de la letra, prohibiría lo que el proyecto ya hace y publica: SLIP-0039, BIP-39 y TOTP escritos desde su especificación (O-3).
- **§10 (licencias y atribución):** todas las licencias de la tabla son compatibles con la Apache-2.0 de Clavero. Las obligaciones en un APK con `.so` están en O-4.
- **§11 y §12 (qué se puede decir):** O-5 (la política y el README), O-6 (las notas), O-7 (el texto de `INTERNO`) y R-4 (la ficha).
- **El RGPD, la CRA y lo demás:** no cambian (§5). Hay un punto nuevo de privacidad del dueño en el test canario (O-8).

## 2. Cambios obligatorios (O)

**O-1. L-1: UniFFI no se usa, ni ninguna otra dependencia MPL-2.0 en el APK. El puente se hace con `jni`.**
- **Punto del diseño:** §4 L-1 (`3.0-design.md:96`), §7.2 y §10 (`jni` 0.22).
- **Motivo:** la MPL-2.0 es un copyleft débil, por archivo. Sería compatible con una obra mayor bajo Apache-2.0 (art. 3.3 MPL-2.0), pero obliga a ofrecer el código fuente de los archivos MPL que se distribuyen, y su encaje con el código que genera UniFFI no es claro. La regla del proyecto solo admite licencias permisivas, y el precedente es el mismo: la Public Suffix List (MPL-2.0) ya se dejó fuera del APK (`README.md:206`). El puente a mano con `jni` (MIT OR Apache-2.0) cumple la regla sin dudas.
- **Qué se exige:**
  - `deny.toml` no admite MPL-2.0 ni ningún copyleft (GPL, LGPL, AGPL, MPL, EPL, CDDL, EUPL, SSPL) en lo que se enlaza en la `.so`.
  - Una herramienta de compilación (por ejemplo, `cargo-ndk`) puede tener cualquier licencia libre, porque no va en el APK. Es el mismo criterio que con R8 y JUnit en la R28 de la 1.4.0.
  - Si algún día se quisiera UniFFI, vuelve al dueño y a mí.

**O-2. L-2: la licencia Unicode-3.0 se acepta como licencia permisiva de datos, con su aviso completo.**
- **Punto del diseño:** §4 L-2 (`:97`), §5.3 y §10 (`unicode-normalization`).
- **Motivo:** la Unicode-3.0 es una licencia permisiva al estilo MIT y es compatible con la Apache-2.0. Sus dos condiciones (el aviso y no usar el nombre del titular en publicidad) se cumplen sin coste. Además, la alternativa (una tabla propia del latín) no evita la licencia del todo:
  - Unicode-3.0 entra ya en la compilación por `unicode-ident` (a través de `proc-macro2`, `syn` y `serde_derive`), aunque solo al compilar y sin ir al APK. Esto está por comprobar en el `Cargo.lock` de la parte 0.
  - Las tablas de Unicode de la biblioteca estándar de Rust (`core::unicode`, que usan `to_lowercase` y `is_alphabetic`) sí van en la `.so`. Su régimen de licencia está **por comprobar** en la parte 0 (el archivo `COPYRIGHT` de la distribución fijada).
- **Qué se exige:**
  1. **La regla** (en `CLAUDE.md`, `README.md:190-192` y `config/allowed-licenses.json` o su equivalente para los crates) dice: «Solo dependencias gratuitas y de licencia permisiva (Apache-2.0, MIT, BSD, ISC), y, para datos, CC BY y Unicode-3.0. Nada propietario ni copyleft (GPL, AGPL, LGPL ni MPL)».
  2. **La atribución:** un archivo `app/src/main/assets/licenses/unicode-3.0.txt` con el texto completo y el aviso de copyright tal como lo trae la versión fijada del crate (no se copia de otra fuente). Una línea en `NOTICE` y una entrada en la pantalla de licencias: «Datos de Unicode (tablas de normalización de `unicode-normalization`), © Unicode, Inc., con la licencia Unicode-3.0».
  3. **El nombre:** ningún texto publicado usa «Unicode» para promocionar la app («compatible con Unicode», «certificada»…). Decir qué se hace es uso descriptivo y vale, por ejemplo «busca sin acentos con las tablas de Unicode».
  4. Si en la parte 0 sale que la biblioteca estándar lleva datos de Unicode con su propia licencia, la misma atribución los cubre y se nombran.

**O-3. L-3: la regla de primitivas, con otra redacción.**
- **Punto del diseño:** §4 L-3 (`:98`), §2 (antiobjetivo «Criptografía propia», `:53`), §10 y §15 (DC-3 y DC-4).
- **Motivo:** la propuesta dice «Solo primitivas y construcciones estándar, de los crates de la §10». Leída al pie de la letra, prohíbe lo que el proyecto ya hace y el README publica como cierto: SLIP-0039 (Shamir sobre GF(256), RS1024 y la red Feistel, «escritos desde la especificación», `README.md:58`), la suma de BIP-39, el TOTP de RFC 6238 y la codificación `EXISTING`, que reproduce Bouncy Castle 1.80. Ninguno de ellos tiene un crate en la §10, y en Rust se vuelven a escribir. Una regla que el propio código incumple hace falsa la frase pública. Además, Bouncy Castle sigue en el APK hasta la parte 7.
- **Texto que exijo** (en `CLAUDE.md`, «Reglas del proyecto», y en la §10):
  > «**Solo primitivas estándar.** En el núcleo de Rust, las primitivas criptográficas (cifrados y AEAD, KDF, hashes, MAC, firmas, intercambio de claves, KEM y HPKE) son las de los crates de la lista aprobada (RustCrypto, dalek y `hpke`; `Cargo.lock` y `deny.toml`). `javax.crypto` solo para el Keystore. Bouncy Castle solo en los tests, como oráculo, y en el APK solo hasta la parte 7 de la 3.0 (salvo, si DC-4 lo decide, su módulo de ASN.1 para el bloqueo de eMudhra, con su atribución). Las construcciones estándar (HPKE, RFC 9180; X-Wing, del borrador que se sigue) se pueden componer sobre esas primitivas siguiendo su especificación (DC-3). Los esquemas estándar que no tienen un crate de esa lista (TOTP, RFC 6238; BIP-39; SLIP-0039) se escriben desde su especificación, sobre esas primitivas, y se prueban con sus vectores oficiales. Nada de criptografía propia: ningún algoritmo, modo ni construcción inventados.»
- **Al cerrar (parte 7):** `README.md:103` («Usan solo primitivas estándar de Bouncy Castle») se cambia por «Usan solo primitivas estándar, de las bibliotecas de RustCrypto, dalek y `hpke`», con las mismas RFC y el mismo borrador.

**O-4. La atribución de todo lo que va en las `.so`: desde la parte en que entra, con la licencia elegida y con lo que exige cada una.**
- **Punto del diseño:** §8 («`checkLicense` se amplía…», `:253`), §9 (la parte 7 pone «Licencias, NOTICE» al final, `:275`) y §10 (`:304-305`).
- **Motivo:**
  - Desde la parte 0, el APK lleva la `.so`, y con ella el código de los crates. Los APK que la CI deja como artefactos de un repositorio público, aunque no se publiquen como versión, ya son una copia que se distribuye. Las licencias permisivas condicionan esa distribución al aviso: art. 4 de la Apache-2.0, la cláusula 2 de la BSD-3-Clause y el aviso de la MIT. Dejar la atribución para la parte 7 dejaría semanas de APK sin ella.
  - `cargo deny list` no ve la biblioteca estándar de Rust (`std`, `core`, `alloc` y sus dependencias internas, como `hashbrown`, `compiler_builtins` o `miniz_oxide`, según la versión fijada), que va enlazada en la `.so`. Tampoco ve el desenrollador y los *builtins* del NDK.
- **Qué se exige:**
  1. **En el mismo PR en que un crate entra en la `.so`** se actualizan `NOTICE`, la pantalla de licencias y `assets/licenses/`. El `checkLicense` ampliado compara **solo lo que se enlaza** en la `.so` de Android (las dependencias normales para los *targets* de Android, sin las de `[dev-dependencies]` ni las de compilación, como las *proc-macro* y `build.rs`) con `NOTICE` y con la pantalla, y falla si falta alguna.
  2. **Una elección de licencia apuntada por crate**, cuando la licencia es una alternativa (`A OR B`). Se elige una de la lista permitida: la Apache-2.0 o la MIT en los RustCrypto; la Apache-2.0 en `blake3` (R-3); la MIT en una alternativa MIT/Unlicense; la Apache-2.0 en una Apache-2.0/BSL-1.0. Esa elección es la que se cumple.
  3. **Lo que se reproduce, según la licencia:**
     - **Apache-2.0:** el texto de la licencia (ya está, `assets/licenses/apache-2.0.txt`) y, si el crate trae un archivo `NOTICE`, su contenido en el `NOTICE` de Clavero (art. 4.d). En la parte 0 se busca un `NOTICE` en el código fuente de cada crate fijado.
     - **MIT**, si se elige: el aviso de copyright de cada crate y el texto de la licencia.
     - **BSD-3-Clause** (`ed25519-dalek`, `x25519-dalek`, `curve25519-dalek` y `subtle`, entre otros): el aviso de copyright, las condiciones y la exención de garantía de cada uno, tal como vienen en su `LICENSE`. Por su cláusula 3, ningún texto usa los nombres de sus autores para avalar la app.
     - **Unicode-3.0:** O-2.
  4. **La biblioteca estándar de Rust** («The Rust Project Developers», MIT OR Apache-2.0) y sus dependencias internas, con la versión fijada en `rust-toolchain.toml`, van en `NOTICE` y en la pantalla de licencias. **Las piezas del NDK** que se enlazan (el desenrollador `libunwind` y los *builtins* de LLVM, con la licencia Apache-2.0 WITH LLVM-exception, que no exige atribución en forma binaria) se apuntan igualmente en una línea, por transparencia.
  5. **La lista cerrada de la parte 0** (`Cargo.lock`, cada crate con su licencia y la elección) vuelve a mí antes de fusionar la parte 0. Mi visto bueno de la §10 depende de ella: si sale una licencia que no está en la lista, se cambia el crate o vuelve a mí (R-1).
  6. Cuando Bouncy Castle salga del APK (parte 7), se quitan su línea de `NOTICE`, `assets/licenses/bouncycastle.txt` y su entrada en la pantalla, y se repasa la lista del README (`README.md:386`). Mientras siga en el APK, sigue su atribución; si por DC-4 se queda su módulo de ASN.1, se queda también su atribución, y el README dice para qué se usa.

**O-5. Lo que se dice de la memoria (la política, el README y la app): solo lo que se ha medido, y con sus límites.**
- **Punto del diseño:** §1 (`:20`), §2 (antiobjetivo, `:50`), §9.4 (el canario), §11 (J-1 a J-9), §12 (`:323`) y §13 (R-7 y R-8).
- **Motivo:** la §12 propone decir que el núcleo «los borra de la memoria al bloquear». Dicho así, es falso:
  - lo que se vio en pantalla, lo copiado, lo tecleado y la clave de la huella pasan por la JVM, por el teclado y por el proveedor del Keystore, y la app no puede borrarlos (J-1 a J-5, R-7);
  - mientras la bóveda está abierta, Android puede llevar páginas a la memoria de intercambio comprimida (R-8);
  - es exactamente la frase que rechacé en la 2.1.2 («se borran de la memoria»), y se cambió por «pone a cero su copia».

  Además, el motivo de la 3.0 invita al superlativo, y la ficha ya los prohíbe (`docs/ficha-google-play.md:3`). Una afirmación de seguridad que el usuario no puede comprobar y que no es cierta del todo es una práctica engañosa (arts. 5 y 7 LCD como criterio; arts. 12 y 13 RGPD como criterio de transparencia). Y la regla de veracidad del proyecto obliga en cualquier caso.
- **Qué se exige:**
  1. **Solo se dice lo que confirma el canario (§9.4)** en su ejecución final de la parte 7, con su resultado apuntado. Si en la memoria de Rust queda alguna copia después de bloquear, no se dice que «pone a cero su copia» hasta arreglarlo. Como el canario de DC-2 mide una `.so` con la *feature* `canario` en el APK de depuración, y la frase habla de la de *release*, la ejecución que respalda el texto se compila con el mismo perfil de optimización que la de *release* (un optimizador puede quitar una puesta a cero justo antes de liberar) o, si no se puede, el texto dice lo que se midió.
  2. **Palabras prohibidas**, que se añaden a la regla de la ficha (`docs/ficha-google-play.md:3`) y al alcance de `SourceTextsTest` si cubre estos textos: «nunca» referido a la memoria, «imposible de leer», «memoria segura», «seguro en memoria», «memory-safe», «a prueba de…», «sin rastro», «no deja rastro», «borra todo», «protegido contra root», «a salvo de análisis forense», «blindado» y «auditado» o «auditada», también referido a los crates.
     - La frase técnica «Rust es un lenguaje con seguridad de memoria» tampoco sale en la política, la ficha ni las notas: un usuario la lee como «tus datos están seguros en memoria».
     - La nota «Auditado por NCC (2020, versión anterior)» de la §10 se queda en los documentos técnicos. En el README solo puede salir con toda su precisión: «`aes-gcm` y `chacha20poly1305` tuvieron una revisión de NCC Group en 2020, sobre versiones anteriores a las que usa la app». «Sin auditoría independiente» (`docs/privacidad.html:75`, la ficha `:63` y `:126`, y el README, por ejemplo `:54` y `:91`) se queda y no se toca.
  3. **El texto de la política** (`docs/privacidad.html`, sección «Seguridad», `:75`), si se cambia. Es un borrador y la redacción final vuelve a mí:
     > «Los datos se cifran en el dispositivo con algoritmos estándar. Desde la versión 3.0, la bóveda se descifra y se trata en una parte de la app escrita en Rust, que pone a cero su propia copia de los datos al bloquear la bóveda. Lo que ves en pantalla, lo que copias, lo que escribes con el teclado y la clave que da la huella pasan también por partes de Android que la app no puede borrar, y mientras la bóveda está abierta Android puede guardar parte de la memoria de la app en una zona de intercambio comprimida. Esto reduce lo que queda en la memoria de la app, pero no la protege de quien controla el móvil (por ejemplo, con permisos de administrador o *root*, o con un programa malicioso) mientras la bóveda está abierta. La app no ha pasado una auditoría de seguridad independiente.»

     Con ese cambio, la fecha de la política (`:22`, hoy «2 de diciembre de 2026») cambia.
  4. **El README** dice lo mismo con más detalle técnico (la lista J-1 a J-9 en lenguaje llano) y nombra los riesgos R-4 y R-5 del diseño: los crates de la clave pública son anteriores a la 1.0 y no tienen auditoría pública, igual que Twofish, Serpent y Camellia.
  5. Las frases de la política que hablan de «la memoria de la app» (`:48`, `:60`) siguen siendo ciertas con la 3.0, porque la `.so` está en el mismo proceso. No se tocan salvo que el comportamiento cambie.

**O-6. Las notas de la 3.0: sin «funciona igual», y con lo que cambia para el usuario.**
- **Punto del diseño:** §12 (`:325`), §5.3 (el orden y la búsqueda en casos raros, R-1), §6 (el campo propio) y §8 (sin `x86`, `:240`).
- **Motivo:** «La app funciona igual» es falso en tres cosas que el usuario nota:
  - los campos de contraseña ya no tienen cursor por dentro, selección ni deshacer;
  - la búsqueda y el orden pueden cambiar en casos raros (otras escrituras, ligaduras);
  - la 2.1.2 no depende de una `.so` propia, y la 3.0 sí. Sin la `.so` para x86 de 32 bits (§8), la 3.0 deja de funcionar en un móvil o un Chromebook con ese procesador: según cómo se empaquete el APK (`abiFilters`), Play no se la ofrece o falla al abrir con el error de la ABI. Para ese usuario, la app deja de recibir versiones. Callarlo sería una omisión de lo que necesita saber (art. 7 LCD como criterio; regla de veracidad).
- **Qué pueden decir** (borradores; el texto final vuelve a mí):
  - **GitHub:** «Clavero 3.0 cambia el interior de la app: el cifrado, la bóveda abierta, la búsqueda y lo que se importa pasan a un núcleo nuevo escrito en Rust, que pone a cero su copia de los datos al bloquear la bóveda. Lo que ves en pantalla, lo que copias y lo que escribes con el teclado siguen pasando por Android, que la app no puede borrar; la política de privacidad explica los límites. Los campos de contraseña son nuevos: se escribe y se borra al final, se puede pegar, vaciar y mostrar, y no hay cursor dentro, selección ni deshacer. La búsqueda y el orden de la lista dan lo mismo que antes, salvo en casos raros (algunas letras de otras escrituras). La 3.0 funciona en móviles con procesador ARM (de 32 y 64 bits) y x86 de 64 bits, y deja de funcionar en los x86 de 32 bits. No cambia ningún formato, permiso, componente ni conexión: la 3.0 abre lo mismo que la 2.1.2, y la 2.1.2 abre lo que escribe la 3.0.»
  - **Play («Novedades», menos de 500 caracteres):** «• Por dentro, el cifrado y la bóveda pasan a un núcleo nuevo, que pone a cero su copia de los datos al bloquear. • Campos de contraseña nuevos: se escribe y se borra al final, sin cursor dentro. • La búsqueda puede ordenar distinto algún caso raro. • No cambia ningún formato ni permiso.» (unos 300 caracteres; se cuentan al cerrar). Play filtra los procesadores solo.
  - Cada frase sale solo si su prueba sale bien: la del canario (O-5), «abre lo mismo» (los tests diferenciales de la §5.1) y la lista de procesadores (las ABI del APK firmado). Si el prototipo (§6, parte 3 bis) cambia lo que hace el campo, la frase cambia.
  - Sin nombres de otras apps. El nombre «Rust», como se dice en R-2.

**O-7. El texto de `INTERNO` no puede afirmar lo que no se sabe.**
- **Punto del diseño:** §7.2 (`:206`) y §12 (`:327`).
- **Motivo:** «Algo ha fallado dentro de la app. No se ha guardado nada.» es un texto fijo para cualquier *panic*. Pero hay operaciones de varios pasos en las que Kotlin ya ha escrito un archivo antes de que Rust falle: la copia de antes de importar (R17 de la 1.4.0), las copias automáticas, el paso a v4 o el reemplazo de A6. Ahí, «No se ha guardado nada» sería falso, y además podría llevar al usuario a repetir una operación o a borrar una copia que sí existe.
- **Qué se exige:** una de estas dos cosas, la que elijan `experto-seguridad-cripto` y el Ingeniero Móvil Senior:
  - **(a)** el diseño garantiza, con un test por cada punto de entrada, que un `INTERNO` nunca llega después de una escritura de la misma operación; o
  - **(b)** el texto fijo dice solo lo cierto, por ejemplo «Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.», y cada pantalla con varios pasos añade lo que sabe (por ejemplo, que la copia de antes de importar se hizo y dónde está).

  El texto final, y el de la ABI sin `.so` (que no puede culpar al móvil ni prometer una versión futura: «Esta versión de Clavero no funciona con el procesador de este móvil.»), vuelven a mí en la revisión final.

**O-8. El canario y los volcados de memoria: solo datos inventados, nunca en una bóveda real y nunca fuera del ordenador o del móvil donde se hacen.**
- **Punto del diseño:** §9.4 (`:277-285`), §15 (DC-2, la *feature* `canario`) y la parte 3 («el dueño prueba el APK con su bóveda», `:270`).
- **Motivo:** un volcado de la JVM (`hprof`) o de `/proc/self/mem` es una copia de todo lo que la app tiene en memoria. Hecho en el móvil del dueño, en una app que comparta datos con su bóveda real, contendría sus secretos. La regla «Privacidad del dueño» de `CLAUDE.md` prohíbe subirlo, y en cualquier caso sería un tratamiento de datos innecesario (art. 5.1.c RGPD como criterio).
- **Qué se exige:**
  - El canario corre solo en el APK de depuración o de prueba, con un `applicationId` o unos datos distintos de los del APK firmado, y con una bóveda y unas entradas inventadas (las cadenas «canario»).
  - El código que vuelca la memoria no está en el APK de *release*, y la CI lo comprueba, como con `test-rng`.
  - Los volcados no se suben como artefactos de la CI, no se añaden al repositorio y se borran al terminar. Al informe solo va el recuento.
  - Si se ejecuta en el móvil del dueño, nunca con su bóveda real abierta en esa misma instalación.
  - Lo mismo vale para los corpus del *fuzzing* (§8): solo datos sintéticos.

**O-9. Mientras dure la 3.0, lo publicado en `main` describe la versión publicada. Al cerrar, nada dice ya lo de antes.**
- **Punto del diseño:** D-4 (`:87`), §9 (partes 0 a 7) y §12.
- **Motivo:** `main` es pública y su README es lo que lee quien llega al repositorio. Si una parte cambia el README como si la 3.0 estuviera publicada, describiría una app que nadie puede instalar. Si al cerrar no se cambia, describiría Bouncy Castle y la lista de licencias de antes.
- **Qué se exige:**
  - La documentación de la compilación y de las licencias (README, «Licencias», `NOTICE`, la pantalla de licencias y `PUBLICAR.md`) cambia con cada parte, en el mismo PR (O-4.1). Lo que espera a la parte 7 es la descripción de la app para el usuario.
  - Hasta la parte 7, el README solo dice de la 3.0, si dice algo, «La 3.0 está en construcción y no se ha publicado; la versión publicada es la 2.1.x», y no adelanta sus ventajas.
  - En la parte 7 se repasan, como mínimo:
    - `README.md:103` (O-3);
    - `README.md:188-198` («Licencias»: qué comprueba `checkLicense`, que ahora incluye los crates, y la lista de licencias de O-2);
    - `README.md:386` y los demás puntos de prueba que nombran Bouncy Castle;
    - `NOTICE`, `assets/licenses/` y la pantalla de licencias (O-4);
    - la política (O-5);
    - `docs/PUBLICAR.md`, si describe la compilación (el NDK y `cargo`);
    - `SECURITY.md`, si describe el alcance.

## 3. Cambios recomendados (R)

**R-1. `deny.toml`: la lista de licencias del proyecto, las alternativas y los crates de red.**
- **Punto del diseño:** §8 (`cargo deny`, `:250`) y §10.
- **Recomendación:**
  - `allow` con exactamente: Apache-2.0, Apache-2.0 WITH LLVM-exception, MIT, BSD-2-Clause, BSD-3-Clause, ISC y Unicode-3.0. CC0-1.0, solo si un crate no da otra opción (R-3).
  - En las alternativas (`OR`) basta con que haya una permitida, y la elegida se apunta (O-4.2).
  - Cualquier licencia nueva que pida añadir a la lista (Zlib, BSL-1.0 como única opción, Unlicense como única opción, 0BSD…) vuelve a mí antes de añadirla. No se añade «porque es permisiva».
  - `bans`: prohibir los crates de red (cliente HTTP, TLS, sockets, por ejemplo `reqwest`, `hyper`, `ureq` y `rustls`) en la `.so`. Así sigue siendo cierto «La app no tiene … servidores propios» y «solo `api.pwnedpasswords.com`» (`docs/privacidad.html:29`, `:60`): la red sigue solo en Kotlin (§2, no objetivos) y ninguna dependencia indirecta la trae (art. 25 RGPD como criterio).
  - `sources`: solo crates.io, como dice el diseño.

**R-2. El nombre «Rust»: uso descriptivo, sin logotipo ni aval.**
- **Punto del diseño:** §12 y O-6.
- **Motivo:** «Rust» es una marca de la Rust Foundation. Decir «escrito en Rust» es un uso descriptivo y lícito si no sugiere relación ni aval (art. 37 Ley 17/2001 de Marcas; art. 14 Reglamento (UE) 2017/1001). Su política de marcas vigente queda **pendiente de verificar a fecha de hoy**.
- **Recomendación:**
  - Solo «escrito en Rust» o «en Rust», sin el logotipo (ni el cangrejo «Ferris») en el icono, las capturas, la ficha ni el README.
  - Nada como «Rust oficial», «certificado» o «aprobado».
  - En Play, mejor sin el nombre (como en el borrador de O-6): no aporta nada al usuario y quita una discusión de marcas.

**R-3. `blake3` con la Apache-2.0, y CC0 fuera de la regla.**
- **Punto del diseño:** §3 (`:73`, «CC0» en la lista) y §10 (`blake3`).
- **Motivo:** la §3 añade CC0 a la regla sin explicarlo, y el único crate que la trae, `blake3`, también se ofrece con la Apache-2.0. La CC0 no da licencia de patentes (su cláusula 4.a la excluye expresamente), y por eso la OSI no la aprobó para software (referencia por confirmar). Con la Apache-2.0, que sí la da (art. 3), la regla queda como está.
- **Recomendación:** elegir la Apache-2.0 para `blake3` y no añadir CC0 a la regla de `CLAUDE.md` mientras ningún crate necesario lo exija.

**R-4. La ficha de Google Play no cambia por la 3.0 (o, como mucho, una frase neutra).**
- **Punto del diseño:** §12 (`:326`).
- **Recomendación:**
  - La descripción no menciona la memoria, Rust ni el núcleo nuevo. La protección en memoria es una defensa en profundidad que el usuario no puede comprobar, y en una ficha de tienda se lee como una promesa.
  - Si el dueño quiere decirlo, una sola frase: «El cifrado y la bóveda van en un núcleo escrito en Rust que pone a cero su copia de los datos al bloquear; lo que se ve en pantalla o se copia sigue pasando por Android.», junto a «Sin auditoría independiente».
  - La sección «Seguridad de los datos» se queda en «No recoge ni comparte datos»: la `.so` no envía nada (R-1).
  - Cumplir las páginas de 16 KB (§8) es un requisito de Google Play para las apps con código nativo. La fecha y el alcance exactos de ese requisito quedan **pendientes de verificar a fecha de hoy**. El diseño ya lo resuelve.

**R-5. El campo propio y la accesibilidad: no prometer nada y avisar si empeora.**
- **Punto del diseño:** §6 (`:172`) y la parte 3 bis (`:271`).
- **Motivo:** la Directiva (UE) 2019/882 y la Ley 11/2023 no se aplican (no hay operador económico, y un gestor de contraseñas no está entre sus productos ni servicios). Aun así, si el campo nuevo funciona peor con TalkBack o con algún teclado, los usuarios que dependen de ellos pierden algo que hoy tienen.
- **Recomendación:** ningún texto dice que el campo o la app son «accesibles» (es la regla O-C6 de la 2.0). Si el prototipo muestra que algo empeora y el dueño sigue adelante, las notas lo dicen en una línea.

**R-6. `x86`: el texto de la ABI y la página de *Releases*.**
- **Punto del diseño:** §8 (`:240`, `:259`).
- **Recomendación:** la página de *Releases* de GitHub, donde se descarga el APK suelto, lleva la misma línea de procesadores que las notas (O-6). Así quien instala a mano no se encuentra con el error al abrir sin saber por qué.

## 4. La 2.1.3: la línea de las notas

**Veredicto: se puede seguir, con cambios (O-10).** No cambia ningún formato, permiso, dependencia ni conexión, y no hay datos nuevos, así que la política no cambia y su fecha tampoco, como dice el diseño. Ningún texto publicado describe hoy el foco automático de la búsqueda como una función (`README.md`, `docs/ficha-google-play.md` y `docs/privacidad.html`, buscado hoy), así que quitarlo no vuelve falso nada.

**O-10. La línea de las notas describe el cambio, no la causa ni un resultado absoluto.**
- **Punto del diseño:** `2.1.3-design.md`, «Qué cambia (A)» («Al abrir la bóveda ya no sale el teclado: la búsqueda se activa al tocarla.»).
- **Motivo:** la causa es una hipótesis sin reproducir («Hoy», segundo punto). «Ya no sale el teclado» es un resultado absoluto que depende de cada teclado y de cada fabricante, y que el diseño solo comprueba en el móvil del dueño. Lo que el código sí garantiza es que la búsqueda no recibe el foco sola.
- **Texto propuesto** (README, «Novedades», notas de GitHub y «Novedades» de Play, por debajo de 500 caracteres):
  > «Al abrir la bóveda, la búsqueda ya no se activa sola: se activa al tocarla.»
- Es lo que garantiza el código, y no promete nada de cada teclado. Se publica cuando sale bien el test del diseño, y la prueba en el móvil del dueño (con la huella, con la maestra, al volver de otra app, al girar y con TalkBack) confirma que la búsqueda no se activa sola. Que el teclado deje de salir es la consecuencia esperada, pero no se afirma en las notas.
- Las notas de GitHub pueden añadir la línea de siempre: «No cambia ningún formato, permiso, componente, conexión ni dependencia.»

## 5. Mapa normativo (sin cambios respecto a la 2.1.2, salvo lo dicho)

| Norma | ¿Se aplica? | Motivo y efecto de la 3.0 |
|---|---|---|
| RGPD (Reglamento (UE) 2016/679) y LOPDGDD | No, al desarrollador | No es responsable de ningún tratamiento (art. 4.7 RGPD). Lo que hace el usuario en su móvil está en la excepción doméstica (art. 2.2.c). La 3.0 no cambia ningún flujo de datos. Los arts. 5.1.c, 25 y 32 sirven como criterio (O-8, R-1). |
| Art. 22.2 LSSI y art. 5.3 Directiva 2002/58/CE | No | La `.so` no guarda nada en el equipo que no sea necesario para lo que pide el usuario. |
| Reglamento (UE) 2024/2847 (CRA) | No, mientras no haya actividad comercial | Solo afecta a los productos que se comercializan en el curso de una actividad comercial. El software libre no monetizado de un particular queda fuera (considerandos sobre el software libre y de código abierto; cita exacta **por confirmar**). Según la Comisión, la notificación del art. 14 se aplica desde el 11-9-2026 y el resto desde el 11-12-2027. Los gestores de contraseñas figurarían como «productos importantes» de la clase I del Anexo III, lo que **queda pendiente de verificar** en el DOUE (en esta sesión no se ha podido abrir). Si algún día hubiera actividad comercial, eso agravaría la evaluación de la conformidad. El cambio a Rust no altera esta calificación. |
| Directiva (UE) 2024/2853 (responsabilidad por productos defectuosos) | No | Excluye el software libre que se desarrolla o suministra fuera de una actividad comercial. El plazo de transposición (diciembre de 2026) y la ley española que la incorpore quedan **pendientes de verificar a fecha de hoy**. |
| Reglamento (UE) 2021/821 (doble uso) | Sin cambios | Los algoritmos son los mismos que hoy, en código fuente público. La 3.0 no cambia la situación (la referencia a la nota de software de dominio público queda **por confirmar**). |
| TRLGDCU, Directivas (UE) 2019/770 y 2005/29/CE, DSA, Directiva (UE) 2019/882 y Ley 11/2023, Data Act, AI Act | No | No hay comerciante, actividad económica ni objeto. Los arts. 5 y 7 LCD sirven solo como criterio de veracidad (O-5, O-6). La app no usa IA. |
| Licencias (TRLPI, arts. 95-104, y las licencias de los crates) | Sí | MIT, BSD-3-Clause, Apache-2.0 y Unicode-3.0 son compatibles con la Apache-2.0 de Clavero. MPL-2.0 queda excluida por la regla del proyecto (O-1). Las obligaciones de atribución en binario están en O-2 y O-4. |
| Marcas (Ley 17/2001; RMUE) | Sí, para «Rust» y «Unicode» | Solo uso descriptivo (R-2, O-2.3). |
| Políticas de Google Play | Como contrato de distribución | Metadatos veraces, sin nombres de otras apps, «Novedades» de menos de 500 caracteres, 64 bits y páginas de 16 KB (R-4). |

Límites de este dictamen:
- Las fechas y las citas marcadas «pendiente de verificar» o «por confirmar» no las he comprobado en la fuente oficial en esta sesión. No cambian la conclusión mientras no haya actividad comercial.
- Las licencias de las dependencias indirectas y de la biblioteca estándar de Rust se comprueban en la parte 0 (O-4.5).
- Es un borrador profesional para el proyecto y no sustituye el criterio de un abogado colegiado si llega una reclamación.

Fuente consultada para las fechas de la CRA: Comisión Europea, «Safer and more secure digital products» (11-9-2026), https://commission.europa.eu/news-and-media/news/safer-and-more-secure-digital-products-2026-09-11_en.

## Textos para el Abogado Digital (revisión final)

Llegan a mí antes de fusionar la parte 0, en el caso de la lista de licencias, y en la revisión final, contra el código, en todo lo demás:
1. **Parte 0:** la lista cerrada de crates (con las dependencias indirectas, la biblioteca estándar y las piezas del NDK), con la licencia y la elección de cada uno, y el `NOTICE` y la pantalla de licencias resultantes (O-4.5).
2. El texto nuevo de la regla de licencias y de la regla de primitivas en `CLAUDE.md` y en el README (O-2.1, O-3).
3. `assets/licenses/unicode-3.0.txt` y su línea en `NOTICE` (O-2.2).
4. La sección «Seguridad» de `docs/privacidad.html` y su fecha, con el resultado del canario (O-5).
5. Las líneas del README sobre la memoria, los riesgos R-4 y R-5, `:103`, `:188-198` y `:386` (O-5, O-9).
6. Las notas de GitHub y las «Novedades» de Play de la 3.0, con su recuento (O-6), y la línea de procesadores de *Releases* (R-6).
7. Los textos de `INTERNO` y de la ABI sin `.so`, y los de cada pantalla con varios pasos (O-7).
8. La ficha de Google Play, si se toca (R-4).
9. Los textos del campo propio que vea el usuario o TalkBack (el nombre, «Mostrar», «Vaciar» y el número de caracteres) y, si empeora algo, su línea en las notas (§6, R-5).
10. La línea de la 2.1.3 (O-10), con la prueba en el móvil.
11. Cualquier otro texto nuevo o cambiado que salga del plan de la 3.0.

— el Abogado Digital, 8-12-2026
