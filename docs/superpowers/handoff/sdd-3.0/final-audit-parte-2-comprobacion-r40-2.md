# Comprobación independiente de `c69a0022` (R40-2)

**He terminado:** no queda ningún proceso mío vivo y mi copia está borrada. Trabajé sobre `536cb7f9`, con JUnit directo y sin Gradle. En la cola sigue una entrada `campo`, que no es mía.

## Veredicto

**No se cumple del todo: hay una regresión, Baja.** Hay tarjetas que la 3.0 lee y con las que pierde un aviso que la 2.1.2 daba. Es I-1, y además existe con nombres cortos, sin pasar de 64 bytes.

**El error viene de mi propuesta.** Dije que lo que ya coincidía seguiría coincidiendo, y es falso si las minúsculas van después del núcleo. Se arregla cambiando el orden de dos llamadas.

## 1. Los tests ven el fallo: sí

Con `TarjetaDiferencialTest`, `ContactsTest` y `ContactsViewTest` (102 tests):

| Variante | Resultado |
|---|---|
| Tal cual | 102 en verde |
| Sin el NFC del núcleo en `contactNameKey` | 3 en rojo: `elAvisoDeMiNombrePorSuNfc`, `elAvisoDelTituloCambiadoPorSuNfc` y `elAvisoConUnInvisibleEntreLasMarcas` |
| Sin la segunda comparación de `titleIs` | 1 en rojo: `unNombreQueCreceDemasiadoAvisaSiElContactoNoSeLee` |

Ninguno ve la regresión de abajo.

## 2. Al azar contra la 2.1.2

Las tarjetas van firmadas de verdad y las dos versiones leen los mismos bytes. Cuento los casos en que la 2.1.2 dio de verdad cada aviso. «Con» y «sin» se refieren a las marcas que el móvil no conoce.

| Nombres | Paso 4, con / sin | Paso 5, con / sin | Avisos perdidos o rebajados |
|---|---|---|---|
| Corrientes | 2500 / 3811 | 3589 / 3827 | 0 |
| Corrientes, con U+200D | 2500 / 3749 | 3151 / 3962 | 0 |
| Letras especiales, sin U+200D | 2500 / 4042 | 3544 / 4039 | 1 |
| Letras especiales, con U+200D | 2500 / 4190 | 3117 / 4375 | 15 |

- «Letras especiales» son ß, ẞ, İ, Ⱥ, h, j, U+FDFA, «ﬁ» y U+3300.
- **De los 16 casos:**
  - 11 acaban en `New`, sin ningún aviso;
  - 2 bajan de `NameIsMine` a `KeysChanged`;
  - 3 conservan `NameIsMine`, pero pierden el contacto de `alsoContact`.
- **Sin marcas nuevas, ninguna diferencia** en las cuatro tandas.
- A veces la 3.0 da `NameIsMine` donde la 2.1.2 daba `KeysChanged`. Es un aviso más fuerte, con el mismo contacto en `alsoContact`: no lo cuento como pérdida.

## 3. I-1: existe, y la 2.1.2 sí avisaba

| Guardado | Llega | 2.1.2 | 3.0 |
|---|---|---|---|
| 20 «ẞ» y `0628 0897 200D 0650`, como título | lo mismo con «ß» | `KeysChanged` | `New` |
| U+FDFA, 10 «ẞ» y esas marcas (43 bytes) | lo mismo con «ß» | `NameIsMine` o `KeysChanged` | `New` |
| **`H 0897 200D 0331`** (9 bytes) | `h 0897 200D 0331` | `NameIsMine` o `KeysChanged` | `New` |
| 20 «ẞ» y `0628 0897 0650`, sin U+200D | lo mismo con «ß» | `New` | `New` |

- **Primera causa, los 64 bytes:** es la que describe el director. Un lado pasa por el NFC del núcleo y el otro no.
- **Segunda causa, nueva y sin nada que ver con el largo:** el núcleo junta `h` y U+0331 en «ẖ» (U+1E96), pero «H̱» no tiene letra propia. Al pasar a minúsculas después, un lado queda junto y el otro separado.
- **Por qué hace falta el U+200D:** sin él, la tarjeta llega ya ordenada por el núcleo, y entonces la 2.1.2 tampoco avisaba. Una letra de ancho completo puede hacer el mismo papel; es el caso único de la tercera tanda.

**Gravedad: Baja.**
- Los dos nombres tienen que diferir en mayúsculas, y el guardado tiene que llevar una marca que el móvil no conozca, fuera del orden del núcleo.
- Quien ataca elige su tarjeta, pero no el nombre guardado.
- Se pierde un aviso, no una comprobación de claves. La huella se enseña siempre.

## Arreglo propuesto

En `vault/Contacts.kt:285-286`, las minúsculas antes del núcleo:

```kotlin
internal fun contactNameKey(name: String): String =
    compareKey(name).lowercase(Locale.ROOT).let { cardNameOrNull(it) ?: it }
```

- **Por qué no puede perder avisos por nombre frente a la 2.1.2:** la clave nueva sale solo de la clave antigua. Dos nombres que coincidían siguen coincidiendo.
- **Probado con las mismas cuatro tandas:** 0 avisos perdidos o rebajados. Las cuatro filas de la tabla de I-1 avisan. Los 102 tests siguen en verde.
- **Efecto añadido:** avisa también en algún caso sin marcas nuevas, como «H̱» frente a «ẖ», que se ven iguales y la 2.1.2 no reconocía.
- `titleIs` se queda como está, con sus dos comparaciones.
- **Tests que faltan:** la segunda y la tercera fila de I-1, en los pasos 4 y 5. La tercera falla hoy en los dos.
- **KDoc de `contactNameKey`:** donde dice «antes de las minúsculas pasa por el NFC del núcleo», tiene que decir «después de las minúsculas».

**Si el director prefiere no tocarlo,** no vale como Info, porque la 2.1.2 avisaba. Frase para el límite del KDoc:

> «**Límite con nombre:** dos nombres iguales salvo las mayúsculas, con marcas que el móvil no ordena, pueden no coincidir en los pasos 4 a 6 si solo uno pasa de 64 bytes (por ejemplo, con «ẞ» y «ß») o si solo uno tiene letra compuesta («H̱» y «ẖ»). La 2.1.2 sí avisaba en algunos de estos casos.»

## No comprobado

- ART, un emulador o un móvil. Medido en Java 21; qué marcas afectan depende del Unicode de cada Android.
- `jvm-check` y las suites enteras.
- El coste con el orden nuevo. Hace las mismas llamadas.

## Revisión experto-seguridad-cripto

Ningún formato, clave ni primitiva cambia. Lo afectado es solo el aviso por nombre (`vault/Contacts.kt:250-262`). La comparación de claves de los pasos 1 a 3 no usa el nombre.

## Revisión Ingeniero Móvil Senior

El arreglo no añade llamadas, pantallas ni permisos, y sigue fuera del hilo principal (`ContactAddScreen.kt`, `Dispatchers.Default`).

## Revisión Doctor Rust PhD

Nada que cambiar en Rust. `Nombre::de` (`nucleo/src/pk/tarjeta.rs:87-106`) corta a 64 bytes, como debe. El fallo está en el orden de las llamadas en Kotlin.

## Textos para el Abogado Digital (revisión final)

Ninguno.

## Para `progress.md`

- **R40-2, comprobación de `c69a0022`:** los tests ven las dos alteraciones (3 y 1 en rojo). Al azar, más de 2 000 casos de cada paso con y sin marcas nuevas, en cuatro tandas: sin diferencias en los nombres sin esas marcas, y 16 avisos perdidos o rebajados con letras especiales.
- **I-1 existe y es Baja, no Info:** la 2.1.2 sí avisaba. También pasa con nombres cortos (`H 0897 200D 0331` frente a `h…`).
- **Arreglo propuesto:** en `contactNameKey`, las minúsculas antes del NFC del núcleo. Probado en una copia: 0 avisos perdidos y 102 tests en verde. Faltan sus dos tests y corregir el KDoc.
