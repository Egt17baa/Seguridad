# 3.0, parte 2, tarea 2.3: el puente por carriles, los códigos, la cabecera y los manejadores

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.3», con R16 (`director-parte-2-plan.md`) y R17 (`director-2.0-spike.md`). No cambia ningún formato ni ningún mensaje: en `main` nadie llama todavía a nada de esto. `CaracterizacionTest` y `DatosFijosTest` no se han tocado.

## Qué hay

| Dónde | Qué |
|---|---|
| `nucleo/src/jni/mod.rs` | El `jni.rs` de antes, trasladado en su propio commit sin cambiar una línea; en el segundo, `registrar_carriles` |
| `nucleo/src/jni/{formatos,boveda,pk}.rs` | `metodos_<carril>()`, vacías |
| `nucleo/{NucleoFormatos,NucleoBoveda,NucleoPk}.kt` | Las tres clases, vacías, con su `-keep` en `proguard-rules.pro` |
| `error.rs`, `Codigo.kt` | Los códigos 9 a 27. El 28 no se define |
| `formato/cabecera.rs` | `Cabecera`, `Secreta` y `derivar` |
| `manejador.rs` | `Tabla` |
| `Nucleo.kt` | `Contexto.Formato(texto)` |
| `NucleoFuenteTest` | `elPuenteRegistraLasCuatroClases` y `cadaManejadorSeSuelta` (R16-8) |

## Interfaces que quedan

### Comunes a los tres carriles

```rust
// Desde jni/<carril>.rs, con `super::` (son del módulo padre; no hay que hacerlas públicas):
entrada(&mut env, |env| -> Result<R, Codigo> { … }) -> R          // todas las entradas pasan por aquí
copiar_bytes(env, &JByteArray) -> Result<Zeroizing<Vec<u8>>, Codigo>
copiar_utf16(env, &JCharArray) -> Result<Secreto<Vec<u16>>, Codigo>
copiar_fijo::<N>(env, &JByteArray) -> Result<Zeroizing<[u8; N]>, Codigo>
pub(super) fn metodos_<carril>() -> Vec<NativeMethod<'static>>
```

```kotlin
internal object NucleoFormatos / NucleoBoveda / NucleoPk { @JvmStatic external fun … }
Nucleo.llamar(Nucleo.Contexto.Formato(::texto)) { NucleoFormatos.… }   // texto: (Codigo) -> String?
```

- `Contexto.Formato` pregunta primero por el texto, sea cual sea el código, y da `CryptoFailure(texto)`. Sin texto: 2, 5, 6, 7 y 8 como en `OTRA`; 1, 3, 4 y 9 a 27, la propia `NucleoException`.
- El test exige: que lo que declara la clase de Kotlin y lo que registra Rust sean lo mismo, con su firma; `@JvmStatic`; y que cada `extern "system" fn` de un carril pase por `entrada(&mut env`. Tipos que conoce: `Long`, `Int`, `Boolean`, `CharArray`, `ByteArray`, `LongArray`, `IntArray` y `String`.
- **Un manejador se escribe así** (si no, `cadaManejadorSeSuelta` falla). El `try` es la instrucción siguiente, y el `finally` nombra la misma variable en un `…Soltar(id)` o `…Cerrar(id)` del carril:

```kotlin
val id = Nucleo.llamar(contexto) { NucleoFormatos.flujoNuevoCifrar(…) }
try { … } finally { NucleoFormatos.flujoSoltar(id) }
```

### Carril A (2.4 y 2.5)

```rust
// formato/cabecera.rs
pub(crate) const LARGO_MAXIMO: usize = 40;
pub(crate) enum Clase { Texto, Archivo }
pub(crate) enum Nonce { Texto([u8; 12]), Archivo([u8; 7]) }          // Nonce::clase()
pub(crate) enum Derivacion { Argon2id(Coste), Directa }
pub(crate) struct Cabecera { pub(crate) alg: Alg, pub(crate) derivacion: Derivacion, pub(crate) sal: [u8; 16], pub(crate) nonce: Nonce }
impl Cabecera {
    pub(crate) fn leer(bytes: &[u8], clase: Clase, monton_kib: u64) -> Result<(Self, usize), Codigo>;
    pub(crate) fn escribir(&self) -> Result<([u8; LARGO_MAXIMO], usize), Codigo>;
}
pub(crate) enum Secreta<'a> { Contrasena(&'a [u16], Uso), Clave(&'a [u8; 32]) }
pub(crate) fn derivar(c: &Cabecera, s: &Secreta<'_>, monton_kib: u64) -> Result<Zeroizing<[u8; 32]>, Codigo>;
// prim/aead.rs
pub(crate) const fn Alg::id(self) -> u8;                              // el inverso de Alg::de
```

Lo que hay que saber:
1. **Los datos asociados al abrir son los bytes recibidos** (`&bytes[..n]`, con el `n` de `leer`), nunca los de `escribir`: con una clave directa los seis bytes del coste no se miran, y podrían no ser cero.
2. **El código 11 no basta para el texto.** Donde se espera un texto, el tipo 2 dice hoy «Esto es un archivo cifrado», y cualquier otro, «Esto es un texto cifrado». Kotlin tiene que mirar el byte 3 de la cabecera. `CaracterizacionTest.sg1` prueba los 256 valores.
3. **Sin memoria al derivar es 8, no 2.** Hoy eso es `CryptoFailure(kdfOutOfMemoryText(p))`, y sin memoria para los datos es `OutOfMemoryError`; con un solo código no se distinguirían. El texto de `KDF_NO_CABE` tiene que ser `kdfOutOfMemoryText(p)`, con la `p` de la cabecera (bytes 6 a 9), y **no** `KDF_OUT_OF_MEMORY` a secas: con 64 MiB o menos los dos difieren.
4. `leer` no mira si detrás cabe la etiqueta: el «más corto que la etiqueta» (5) de la 2.4 va entre `leer` y `derivar`.
5. El montón llega como `jlong`: uno negativo es 0 (`u64::try_from(m).unwrap_or(0)`, como en `argon2id_del_puente`).
6. Un archivo de menos de 35 bytes dice hoy «No es un archivo cifrado compatible», y lo decide `decryptStream` antes de leer la cabecera.

### Carril B (2.6)

No usa ni la cabecera ni los manejadores. Solo `jni/boveda.rs`, `NucleoBoveda.kt`, `Contexto.Formato` y el punto 3 de arriba, que también le pasa: `bovedaAbrirClave` deriva y reserva. `derivar` no le sirve (pide una `Cabecera`): tiene que hacer el mismo cambio de 2 a 8 sobre `argon2id`.

### Carril C (2.8 a 2.12), y los flujos de la 2.5

```rust
// manejador.rs, para un `static FLUJOS: Tabla<Flujo> = Tabla::nueva();`
pub(crate) const MAXIMO: usize = 64;
impl<T> Tabla<T> {
    pub(crate) const fn nueva() -> Self;
    pub(crate) fn meter(&self, t: T) -> Result<i64, Codigo>;
    pub(crate) fn con<R>(&self, id: i64, f: impl FnOnce(&mut T) -> Result<R, Codigo>) -> Result<R, Codigo>;
    pub(crate) fn soltar(&self, id: i64);
}
```

1. **Un `con` dentro de otro, de la tabla que sea, es `INTERNO`.** Es a propósito: dos turnos a la vez son un bloqueo mutuo en cuanto otro hilo los pida al revés. `firmaArchivoFirmar(id, identidad)` se hace en dos pasos: un `con` del resumen que saque su SHA-512, y después un `con` de la identidad que firme. Con `contactoNuevoAbrir`, igual: la identidad desencapsula y, ya fuera, `meter` del flujo.
2. La identidad se crea con `NucleoPk.identidadNueva(`, solo en `crypto/pk/Identity.kt`, y su `close()` llama a `NucleoPk.identidadSoltar(`. Esos dos nombres los fija el test; el plan no los daba.
3. `identidadSoltar` espera a la firma que esté en curso. La que llegue después recibe `ARGUMENTO_INVALIDO` (4), que `Identity` tiene que convertir en `IllegalStateException("La identidad está cerrada")`.
4. `T` pone a cero lo suyo al soltarse (`Zeroizing`, `Secreto`). La tabla suelta el elemento y el asignador borra su bloque, pero `meter(t)` recibe `t` por valor: como cualquier movimiento, puede dejar una copia en la pila (límite con nombre, R-23 e I-5, de la parte 3). Lo grande, detrás de un `Vec`.

## Desvíos del plan

| # | Qué | Por qué |
|---|---|---|
| 1 | `escribir(&self)` no recibe la `Clase`: la dice el `Nonce` | Con los dos se podía escribir una cabecera de texto con el prefijo de un archivo |
| 2 | `escribir` da `Result` | Un coste de 257 pasadas no cabe en su byte. Recortarlo escribiría un archivo que no abre; es 7, como dice hoy `checkSane` |
| 3 | La tabla tiene un cerrojo y un turno por elemento (`Condvar`), no un cerrojo por elemento | Con un cerrojo por elemento escribí una primera versión y encontré una carrera al repasarla: un `soltar` hecho dentro de un `con` podía dejar el elemento marcado y sin que nadie lo soltara. Lo que pide el plan se cumple igual: dos elementos a la vez no se estorban, y `soltar` espera |
| 4 | El traslado y el resto, con otros asuntos de commit | El del plan («un archivo por carril») no describe un traslado |

## Pruebas

**Rojo antes que verde.** Con los cuerpos vacíos, 21 tests de Rust en rojo; en Kotlin, los dos de fuente y el de los códigos. Un fallo mío salió al repasar, no de un test: `derivar` miraba la contraseña antes que el coste, al revés que `argon2id` de Kotlin. Está corregido y tiene su test, visto en rojo.

**Alteraciones de la tabla**, una a una: no soltar el elemento (`mem::forget`), `soltar` sin esperar, sin la marca del hilo en `soltar` y en `con`, sin turno, repetir números, y un `con` que encuentra uno ya soltado. La última sobrevivió a la primera; se amplió `manejador_soltar_dentro_de_con_el_de_otro_hilo` y ya se caza. Las siete, cazadas.

**Ejecución**, sobre el código del segundo commit:

| Qué | Resultado |
|---|---|
| `cargo test --locked` | 109 tests, 0 fallos (22 nuevos: 8 de la cabecera y 14 de la tabla). Con `test-rng`, 109; `canario`, 110; `prueba-abort`, 112; `prueba-campo`, 134 |
| `cargo fmt --check` y `clippy --all-targets --all-features -- -D warnings`, también con `-W clippy::pedantic` | Bien. Quedan los tres avisos de dependencias sin usar que ya había (`hpke`, `ed25519-dalek`, `unicode-normalization`) |
| Miri, `--lib manejador` | 14 de 14; también con `-Zmiri-tree-borrows` y con 16 semillas de intercalado |
| `:app`, la suite entera con `assembleDebug`, lint y los `check*` | 3171 tests, 0 fallos |
| `jvm-check` | 3036 tests, 0 fallos |
| `CaracterizacionTest` y `DatosFijosTest` | 12 y 8, en verde y sin tocar |
| Las tres `.so` de *release*, con `comprobar-so.sh` | Bien: solo exportan `JNI_OnLoad` |
| `minifyReleaseWithR8` | Las cuatro clases y `NucleoException`, en `seeds.txt` y en el dex con su nombre |
| `check-cabeceras.sh` | Bien |

**No se ha probado:** en un móvil ni en el emulador, y las clases nuevas, vacías todavía, no registran ningún método: el primer registro de verdad lo hará cada carril. No se ha pasado Miri por `formato/`, que no tiene `unsafe`.

## Archivos que chocan si dos carriles trabajan a la vez

| Archivo | Quién | Cuánto |
|---|---|---|
| `CryptoInventarioTest.kt` | A y B | **El que más.** Los dos cambian la lista de derivaciones. El test **no** conoce los tres objetos nuevos: quien añada una llamada que derive tiene que añadir su nombre a los que busca, o una derivación sin `KdfLock` pasaría sin verse (AD-07) |
| `prim/aead.rs` | A (`Preparado`, 2.5) y C (si usa `Preparado`) | A lo escribe, C lo consume: C después |
| `formato/mod.rs`, `lib.rs` | A, B y C | Una línea `mod` cada uno |
| `NucleoFuenteTest.kt` | C (tests de fuente de la 2.8) | Poco |
| `nucleo/README.md`, `build-apk.yml`, `WorkflowHardeningTest.kt` | Todos | Una línea; mejor, solo el controlador |
| `Nucleo.kt`, `Codigo.kt`, `error.rs`, `jni/mod.rs`, `proguard-rules.pro` | Nadie debería | Ya tienen lo de los tres |

El primer carril que use `formato` y el primero que use `manejador` tienen que quitar su `expect(dead_code)` de `lib.rs` cuando ya no quede nada sin usar: lo dice clippy. Mientras quede algo, se queda.

## Para el controlador

- **La CI no pasa Miri por la tabla entera.** El filtro `--lib borra` que ya existe solo coge `manejador_borra_lo_que_suelta`. Falta `--lib manejador` en `build-apk.yml` y en la lista de `WorkflowHardeningTest`. No lo he tocado: no es mío.
- El traslado no ha pedido cambiar nada en `build-apk.yml`, en los guiones ni en Gradle.
- Mientras se hacía esta tarea entró en el árbol la ronda de la 2.2, con R18-2 y la tabla de la §2 del plan. A la 2.3 le toca una fila (un `.sgenc` con el coste fuera de rango es 7, antes de mirar el secreto), y se cumple. Las suites de arriba ya corrieron con sus tests.
- Ningún Ruling choca con lo hecho. El punto 3 del carril A (8 en vez de 2) es una precisión que el plan no trae; el director puede preferir otra.

## Revisión experto-seguridad-cripto

- La cabecera es entrada hostil: tamaño fijo, sin reservas ni índices que dependan de ella, y el coste se comprueba antes de derivar (`formato/cabecera.rs`, `leer`). La memoria se lee con signo, como en Kotlin.
- La derivación 2 sigue rechazada y su número no se reutiliza (`CLAVE_DIRECTA`).
- La clave derivada sale en `Zeroizing`, y la contraseña codificada se borra al terminar (`derivar`).
- Un número de manejador adivinado no lee memoria: se busca en la tabla. Los números no son un secreto ni un permiso; solo los ve el propio proceso.
- Un manejador sin soltar deja una clave viva: lo impide `cadaManejadorSeSuelta`. Es un test de fuente. No ve la reflexión ni un número guardado en un campo a través de una función propia sin «Nuevo» en el nombre.
- Los códigos no llevan datos, y Rust no manda frases.

## Revisión Ingeniero Móvil Senior

- `JNI_OnLoad` busca las cuatro clases: si R8 quitara una, la app diría al arrancar que el núcleo no carga, y no fallaría a mitad de un cifrado. `proguard-rules.pro` las conserva.
- Con la lista vacía no se llama a `RegisterNatives`, porque ART lo avisa en `logcat`. Es de su código fuente, de memoria: no lo he visto en un móvil.
- `soltar` puede esperar lo que dure un lote. Va fuera del hilo principal, como toda llamada nativa (I-2).
- `Contexto.Formato` no cambia ninguna traducción de las de antes (`NucleoCargaTest.traduceCadaCodigo`).

## Revisión Doctor Rust PhD

- Ni `formato/` ni `manejador.rs` tienen `unsafe`. El único nuevo es el `register_native_methods` de `registrar_carriles` (`jni/mod.rs`), con su `SAFETY`.
- `Tabla<T>` solo puede ser un `static` si `T: Send`; lo exige el compilador.
- Con el cerrojo tomado no corre `f` ni ningún `Drop` de `T`, así que recuperar un cerrojo envenenado es correcto.
- El sitio se libera en un `Drop` (`Libera`), después de soltar el elemento: también si `f` entra en *panic*.
- `meter` reserva con `reservar`. `Box::new` abortaría sin memoria.
- `notify_all` despierta a todos los que esperan en la tabla, no solo a los de ese elemento. Con 64 elementos y uno o dos hilos no importa.

## Textos para el Abogado Digital (revisión final)

Ninguno: no hay textos nuevos en la interfaz ni en lo publicado.
