# Repaso final de RZ2-1 (zona 2)

**Commit:** `0c36231b`. Trabajé en una copia, ya borrada, y no escribí en el árbol.

## Veredicto

**RZ2-1, cerrado.** Los cuatro casos avisan ahora. No he visto avisos falsos, y ninguna otra rama cambia. En ART, sin medir.

**Los dos casos que deja el autor son Bajos** y no bloquean el cierre. Recomiendo arreglarlos igual, porque basta con cambiar una línea. Ese cambio tapa además un tercer caso que he encontrado.

## 1. Los cuatro casos y las demás ramas

- **Los cuatro casos** dan `UnreadableNamesake`, también si la tarjeta que llega lleva un U+200D entre las marcas.
- **Al azar:** unas 6 000 comparaciones contra la 2.1.2, con contactos que no se leen, mi identidad y algún contacto legible.

| La 2.1.2 daba | La 3.0 da | Veces |
|---|---|---|
| `New` | `UnreadableNamesake`, por el título tal cual | 3 238 |
| `New` | `UnreadableNamesake`, por el NFC del núcleo | 598 |
| `New` | `New` | 2 127 |
| `NameIsMine` | `NameIsMine` | 12 |

- En los 598, los dos nombres son equivalentes para Unicode: ningún aviso falso.
- **Ramas de contacto legible:** el azar no sacó ningún `KeysChanged`. Los cubren los tests del autor, `ContactsTest` y mis casos fijos. Por lectura, el cambio solo toca el paso 6, después de los demás `return`.

## 2. `tarjetaNombre`

- **Tope:** 4096 bytes, mirado antes de copiar (`nucleo/src/jni/pk.rs:260-273`). `Nombre::de` corta al pasar de 64 bytes.
- **Firma JNI:** `([B)[B`, igual en Rust y en Kotlin. Pasa por `entrada`, y un array nulo da `INTERNO`, sin caída.
- **Códigos:** en el orden documentado. `cardNameOrNull` los convierte en `null` y se compara como antes. Solo dejaría pasar un fallo interno o la falta de memoria, como el resto del puente.
- **Títulos hostiles:** vacío, sustituto suelto, carácter nulo, U+10FFFF, 4096 y 4097 letras, y 1365 veces U+FDFA. Ninguno lanza.

**Coste**, en esta máquina y fuera del hilo principal (`ContactAddScreen.kt:166`):

| Contactos que no se leen | Todo | De ello, `tarjetaNombre` |
|---|---|---|
| 2000, nombre normal | 649 ms | 22 ms |
| 2000, título de 4 KB de marcas | 1,5 s | 0,3 a 0,5 s |
| 2000, título de 1024 letras | 0,5 a 0,7 s | unos 80 ms |
| 1, título de 4 millones de marcas | 0,6 a 0,8 s | nada apreciable: supera el tope |

Con nombres normales, casi todo el tiempo es leer las tarjetas, que ya estaba.

## 3. Lo que queda para el director

Medido con tarjetas firmadas, en los cuatro nombres, con el mismo resultado:

| Caso | La tarjeta trae las marcas… | 2.1.2 | 3.0 |
|---|---|---|---|
| `NameIsMine` | en mi orden | avisaba | no se lee, no se puede guardar |
| `NameIsMine` | en el orden del núcleo | **`New`, no avisaba** | `New`, no avisa |
| Contacto legible, título cambiado a mano | en el orden del título | avisaba | no se lee, no se puede guardar |
| Contacto legible, título cambiado a mano | en el orden del núcleo | **`New`, no avisaba** | `New`, no avisa |
| **Nuevo:** contacto legible normal | con un U+200D entre las marcas | **`New`, no avisaba** | `New`, no avisa |

**¿Avisaba la 2.1.2?** Depende del orden. Avisaba si las marcas llegaban igual que las escribí yo. Con la misma tarjeta en el orden del núcleo, tampoco avisaba.

**¿Es una regresión?** No para una misma tarjeta: ninguna que la 3.0 acepte pierde un aviso que daba la 2.1.2. En la práctica sí se pierde algo. Las tarjetas hechas con la 3.0 llevan siempre el orden del núcleo, que es justo el que no avisa.

**Gravedad: Bajo los tres.**
- Solo afecta a nombres con marcas posteriores al Unicode del móvil, que son rarísimas. Quien ataca no puede provocarlo en un nombre corriente.
- Se pierde un aviso, no una comprobación de claves. El contacto sale «sin verificar» si se pega, y la huella se enseña siempre.
- `NameIsMine` es el más probable de los tres, porque basta con haber escrito así mi propio nombre. El del título pide además cambiarlo a mano.

**Recomendación: arreglarlos antes de cerrar la parte 2, en la clave común y no paso a paso.** En `vault/Contacts.kt:279`:

```kotlin
internal fun contactNameKey(name: String): String =
    compareKey(name).let { cardNameOrNull(it) ?: it }.lowercase(Locale.ROOT)
```

- `titleIs` se queda en `contactNameKey(title) == name`.
- El NFC del núcleo va después de quitar los invisibles, y por eso cubre también el U+200D. Repetir `titleIs` en los pasos 4 y 5 no lo cubriría.
- Lo que ya coincidía sigue coincidiendo, porque los dos lados pasan por la misma función.
- **Probado en mi copia:**
  - los tres casos dan `NameIsMine`, `KeysChanged` y `KeysChanged`;
  - pasan 110 tests, con `ContactsTest`, `ContactsViewTest`, `TarjetaDiferencialTest`, `CryptoInventarioTest` y los míos;
  - el coste es parecido.
- Faltaría un test por caso, con tarjetas firmadas, y pasar `jvm-check`.

Si no se arregla, pide un Ruling que lo nombre como límite, con los tres casos.

## Ejecutado

- **JUnit directo, sin Gradle.** Usé las clases ya compiladas de la rama del autor y su `.so`, que incluyen `0c36231b` y commits posteriores.
- **153 tests, 1 fallo mío:** `NucleoFuenteTest` comparaba tests más nuevos con las fuentes de `0c36231b`. Con las fuentes de la punta de esa rama pasa entero, 31 de 31.

## No comprobado

- ART, un emulador o un móvil. Qué marcas afectan depende del Unicode de cada Android.
- `jvm-check` y las suites enteras.

## Revisión experto-seguridad-cripto

Ningún formato ni primitiva cambia. `tarjetaNombre` no toca claves y su resultado solo sirve para comparar (`vault/Contacts.kt:265-270`).

## Revisión Ingeniero Móvil Senior

La comparación va fuera del hilo principal, y un título hostil no la rompe. El arreglo propuesto no añade permisos, pantallas ni textos.

## Revisión Doctor Rust PhD

La entrada nueva sigue el patrón de las demás: `entrada`, tope antes de copiar y un `unsafe` de registro con su comentario. `Nombre::bytes` pasa a `pub(crate)` y no expone nada sensible.

## Textos para el Abogado Digital (revisión final)

Ninguno. El arreglo propuesto usa avisos que ya existen.

## Para `progress.md`

- **RZ2-1, cerrado** (`0c36231b`): los cuatro casos avisan, unas 6 000 comparaciones al azar sin avisos falsos, y las demás ramas, iguales. `tarjetaNombre`, sin hallazgos. En ART, sin medir.
- **Para el director, tres casos Bajos con las mismas marcas:** `NameIsMine`, el contacto legible con el título cambiado a mano y, nuevo, un U+200D entre las marcas contra un contacto legible. Con la misma tarjeta, la 2.1.2 tampoco avisaba en ninguno.
- **Recomendado:** pasar `contactNameKey` por el NFC del núcleo (una línea; los tres casos avisan y 110 tests pasan en una copia), con un test por caso. Si no, un Ruling con nombre.
