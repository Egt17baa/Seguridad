# R73. Las nueve dudas de la 3.8 y la `.so` de x86_64

**Resumen:**
- Cambia el contrato de `leer_archivo` (1 y 6).
- El plan se corrige donde no seguía al oráculo (2).
- Entra una diferencia nueva en la §2.2 (3).
- La 4 no existe: la 2.1.2 ya hace lo mismo.
- **La 5 es más seria de lo que dice el informe,** y se arregla en la 3.9.
- La etapa 1 se puede unir cuando su revisión acabe. Lo de la 1, la 2 y la 6 va en la etapa 2, antes de la 3.11.

He mirado el código de `7dd1fa41`, la etiqueta `v2.1.2` y el oráculo. No he ejecutado nada del repositorio. Las cifras de la 5 son cálculos míos, no medidas.

## 1. El Base64 malo: manda el orden de hoy

`leer_archivo` deja de mirar el Base64. Con `Danado` primero, cambiarían cuatro cosas:

| Caso | Hoy | Con el contrato actual |
|---|---|---|
| Otra versión, con un Base64 que esta no entiende | «No es una bóveda compatible» | «Contraseña incorrecta» |
| Coste fuera de rango y Base64 malo | «Parámetros de cifrado no válidos» | «Contraseña incorrecta» |
| Clave envuelta mala, con la huella | **Abre:** la clave envuelta no va en los datos asociados (`Vault.kt:224-228`) | No abre |
| `data` malo, con la huella | `StaleBiometricKey` (plan, `:379`) | `FINGERPRINT_DATA_UNREADABLE` |

- La primera fila es la grave. `masterUnlockErrorText` (`Vault.kt:307`) convierte todo lo que no conoce en «Contraseña incorrecta». Quien lo lea puede ir a «He olvidado la contraseña maestra», que borra la bóveda.
- Además, decodificar `data` antes de Argon2id suma sus 24 MiB al pico de la derivación. Hoy se decodifica después.
- **Los tres Base64 malos dan `Autenticacion`,** como el `open` de la 2.1.2: «no abre».
- Una sal con Base64 bueno que no mide 16 bytes sigue como hoy: sale un error que no es `CryptoFailure`, y se ve «No se pudo abrir la bóveda».

**Texto para el plan, 3.8** (sustituye a la firma y al punto de `Archivo`):

```rust
pub(crate) fn leer_archivo(archivo: &[u8]) -> Result<Archivo<'_>, Codigo>;  // solo el JSON exterior: FormatoNoCompatible o SinMemoria. No mira el Base64
impl Archivo<'_> {                       // cada uno se decodifica al pedirlo; Base64 malo, Autenticacion
    pub(crate) fn sal(&self) -> Result<Vec<u8>, Codigo>;
    pub(crate) fn envuelta(&self) -> Result<Zeroizing<Vec<u8>>, Codigo>;
    pub(crate) fn datos(&self) -> Result<Zeroizing<Vec<u8>>, Codigo>;
}
```

> `Archivo`: los campos de `VaultFile`. La sal y la clave envuelta se guardan con el **texto** que traen (`sal_texto`, `envuelta_texto`); `data`, prestado del archivo. `probarJsonArchivo` da cada Base64 con su propio resultado.

**Para la 3.11** (tras «El orden de abrir es el de hoy…»):

> Cada Base64 se decodifica en su sitio. Con la clave envuelta mala se deriva igual, y después da `AUTENTICACION`. Con `data` malo, `maestra_buena` ya está puesta. Con la huella, la clave envuelta no se mira: si está mal, la bóveda abre. `Sobre` lleva los textos de la sal y de la clave envuelta, y al guardar se escriben tal como vinieron, salvo que se envuelva de nuevo. Test `losTresBase64MalosComoHoy`: cada Base64 malo, con otra versión, con un coste malo, con la maestra buena y con la huella, contra el oráculo; y con la clave envuelta mala, abrir con la huella, guardar y volver a abrir.

## 2. Clave repetida: manda el oráculo

El código está bien y el plan, mal. **Texto para el plan, 3.8:**

> - **enumerados:** uno con valor por defecto (`notesFormat`, `sort`), ante uno desconocido o `null`, no toca el campo: queda el valor por defecto o, con la clave repetida, el anterior. Uno sin él se rechaza;
> - **otros:** `null` en un campo con valor por defecto no lo toca, igual que arriba; en un campo que admite `null`, vale `null`. Clave repetida, la última que ponga un valor.

## 3. Número cortado: sí, diferencia 11

**Texto para la §2.2:**

> 11. Unos datos que se acaban dentro de un número entre comillas (`"lastUnlockAt":"1`) se rechazan como los demás datos dañados. La 2.1.2 lanza una `StringIndexOutOfBoundsException`. Ninguna de las dos abre; solo cambia el texto.

- Hoy la pantalla la captura como `Exception` y dice «No se pudo abrir la bóveda». La app no se cierra.
- En el diferencial, solo **esa** excepción cuenta como rechazo. Cualquier otra es un fallo.
- En el archivo exterior no hay diferencia: `decodeFile` captura `Exception`.
- El UTF-8 de `ED A0..BF` no entra en la §2.2 si el paso 6 de la 3.5 confirma en ART lo leído: sería una diferencia de la JVM, no del móvil.

## 4. Los 16 niveles: no hay diferencia

El informe se equivoca. En la 2.1.2, `VaultCrypto.read` mira la profundidad **siempre**, una línea antes del `if (copy)` (`Vault.kt:461-462` en `v2.1.2`). Lo que solo mira en las copias es `checkCopyShape`. Una bóveda real llega a 8 niveles, según su comentario de `JSON_MAX_DEPTH`. Una de 17 hoy tampoco abre.

El plan ya lo dice bien. Se corrige el informe y no entra nada en la §2.2.

## 5. Memoria: sí, la 3.9 cuenta lo que se reserva, y hay que cambiar cómo crecen dos listas

**La frase del plan «como el árbol de Rust es menor» no se cumple.** Una `Entrada` vacía ocupa 592 bytes en Rust; la medida de Kotlin le pone 160 y sus textos. Con 24 MiB de datos (tope: 262 MiB, 274,7 MB):

| Datos | Medida de hoy | Rust, listas justas | Rust, como crecen ahora |
|---|---|---|---|
| Unas 399 000 entradas mínimas | 153 MB: pasa | 236 MB | 466 MB, al doblar la lista |
| Unas 157 000, con una versión cada una | 169 MB: pasa | 180 MB | 440 MB o más: `poner` reserva sitio para 4 versiones aunque haya una (`mod.rs`, `json_leer.rs:1052`) |

- Si se cuenta lo reservado sin cambiar nada, se rechazan copias que hoy pasan, y la diferencia 4 dice «nunca».
- Si no se cuenta, el tope no es un tope. Tampoco basta `SinMemoria`: por lo que sé de Android (no lo he comprobado aquí), una reserva nativa grande se puede conceder, y el sistema cierra la app al usarla.

**Texto para la 3.9** (sustituye al segundo punto de «Reglas»):

> - El tope del árbol, 262 MiB, se mide con lo que **se reserva** en el peor momento: el tamaño real de los tipos, el sitio de sobra de cada lista y la lista vieja mientras se copia a la nueva. Una `Entrada` de Rust es **mayor** que la de la medida de Kotlin (592 bytes frente a 160 y sus textos).
> - Por eso las dos listas de elementos grandes, la de entradas y la de versiones, se cuentan antes con el mismo código que salta valores y se reservan justas, una vez, con un tope por los bytes que quedan. Vale también para la bóveda propia, que sigue sin tope.
> - Ninguna copia que hoy se acepta se rechaza. Se demuestra midiendo, también con 24 MiB de entradas mínimas y con una, tres y diecisiete versiones mínimas cada una. Si alguna pasa de 262 MiB, primero se encoge la `Entrada`; si no basta, vuelve al director con la cifra.

## 6. `sal_texto`: sí

Y `envuelta_texto` con él (punto 1). Los datos asociados llevan el texto de la sal tal como viene.

## 7. Los exponentes: sí, a `comprobarArt`

En el paso 6 de la 3.5: `10.0.pow(n)`, de −18 a 18, contra el literal, comparando los bits, en Android 13 y 16.
- No frena nada: la app nunca escribe exponentes.
- Si ART difiere, la tabla no cambia. Se apunta en la §2.2, porque solo afectaría a un archivo no escrito por Clavero.

## 8. Sustituto suelto: se deja igual que hoy

Cambiarlo sería cambiar lo que se escribe. Queda como límite con nombre, con el oráculo y un caso de dos etiquetas que acaban con el mismo nombre.

## 9. Los 24 MiB: en dos sitios

- **Para cerrar la 3.8** basta `el_json_se_reserva_una_vez`. Cuenta reservas, y eso no depende del móvil.
- **En la puerta 1** (3.13), en ART y en el emulador, con Android 13 y 16: la fila que ya existe, «La bóveda de 24 MiB que hoy abre y guarda en el emulador lo sigue haciendo», y se apunta además el pico nativo al escribir.
- Un móvil de verdad no es puerta. Queda dicho como no medido.

## 10. La `.so` de x86_64: basta, con dos condiciones

No hace falta saber qué paso ordena la GOT. El tamaño y `.rodata` son iguales, las dos de ARM no cambian y cada versión da siempre lo mismo. Condiciones:

1. **La revisión independiente repite la comparación** con sus propias compilaciones: las mismas 535 entradas de la GOT, y las 956 instrucciones con el mismo destino. Si una sola apunta a otra cosa, vuelve a mí.
2. **La condición de la 3.4** (las tres `.so` iguales que las de la #213, R68) no se puede cumplir tal cual después de unir la 3.8. Se parte en dos:
   - las del artefacto de la #213 son `0eb03054…`, `966b4fd2…` y `2cf903e9…`;
   - las de la siguiente CI son las de una compilación local de **ese mismo** *commit*. Las de ARM siguen iguales mientras nadie llame al código nuevo.

Desde la 3.11 el código entra de verdad y esta comparación deja de valer.

## Coste si me equivoco

- **1:** poco, unas funciones más. Al revés, alguien podría borrar una bóveda buena por un «Contraseña incorrecta» falso.
- **5:** una pasada más por el JSON al abrir. La cuentan las filas de tiempo de la §8.2.
- **3, 7 y 8:** solo afectan a datos que Clavero no escribe.
- **10:** una `.so` de x86_64 con un cambio no visto. Lo cubren la revisión y los emuladores, que usan esa ABI.

## Quién

- **Quien hace la 3.8, etapa 2:** 1 (contrato y `probarJsonArchivo`), 2, 3, 6, 8, y la corrección del punto 4 en el informe.
- **3.9:** 5, con sus cuatro formas nuevas en `ningunaCopiaBuenaSeRechaza`.
- **3.5, paso 6:** 7.
- **3.11:** `losTresBase64MalosComoHoy` y los textos en `Sobre`.
- **La revisión independiente en marcha:** 10.1, y saber que el punto 4 del informe es falso.
- **La coordinadora:** los textos del plan, la fila de la puerta 1 y 10.2.

**Revisión experto-seguridad-cripto:** no cambian el formato, los datos asociados ni las primitivas. Un Base64 malo sigue sin distinguirse de «no autentica», y el tope de una copia hostil pasa a contar lo que se reserva.

**Revisión Ingeniero Móvil Senior:** los textos siguen siendo los de hoy (`VaultScreen.kt`, `BackupCheckTexts.kt:136-148`), salvo la diferencia 11. Se evita sumar 24 MiB al pico de Argon2id.

**Revisión Doctor Rust PhD:** `Archivo<'_>` toma `data` prestado. `reservar` ya pide el tamaño exacto; lo que sobra viene del `max(4)` y de doblar en `poner`.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R73 (25-12-2026):** las nueve dudas de la 3.8 y la `.so` de x86_64. (1, 6) Manda el orden de hoy: `leer_archivo` no mira el Base64; la sal, la clave envuelta y `data` se decodifican al pedirlos y, si están mal, dan `Autenticacion`. Si no, una bóveda de otra versión podría decir «Contraseña incorrecta», y una con la clave envuelta mala dejaría de abrir con la huella. `Archivo` y `Sobre` guardan los textos de la sal y de la clave envuelta. (2) Manda el oráculo: un `null` o un enumerado desconocido con la clave repetida deja el anterior; se corrige el plan. (3) El número entre comillas cortado, diferencia 11 de la §2.2. (4) No hay diferencia: la 2.1.2 mira los 16 niveles también en la bóveda propia (`Vault.kt:461`); el informe se corrige. (5) La 3.9 mide lo que se reserva en el peor momento, y las listas de entradas y de versiones se cuentan antes y se reservan justas: como crecen ahora, dos formas de 24 MiB que hoy pasan llegarían a unos 440 y 466 MB (cálculo, sin medir), con el tope en 262 MiB. (7) Los `10^n` de −18 a 18, a `comprobarArt`; no frena. (8) El sustituto suelto, igual que hoy, límite con nombre. (9) Para la 3.8 basta el test del PC; en ART, en la puerta 1; un móvil de verdad no es puerta. (10) La `.so` de x86_64 basta si la revisión independiente repite la comparación de la GOT; la condición de la 3.4 se parte en dos: la #213 contra las sumas de antes, y la siguiente CI contra una compilación local de su mismo *commit*.
