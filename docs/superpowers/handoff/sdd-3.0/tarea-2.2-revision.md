# Revisión de la tarea 2.2

**Veredicto: aprobada con cambios.** No hay hallazgos Críticos ni Altos. La base es buena, pero deja huecos justo donde un traslado a Rust cambia las cosas sin querer.

**Lo que he ejecutado** (copia de `aa04e06a`, con las clases ya compiladas y sin Gradle):
- **Base:** `CaracterizacionTest` (10) y `DatosFijosTest` (7), en verde.
- **37 alteraciones mías, distintas de las 54:**
  - los tests nuevos cazan 3: carriles que bajan, JSON permisivo y clave mala en `.sgsig`;
  - otras 10 solo las cazan tests anteriores;
  - **a 24 no las caza ninguno** de los tests que pasé. Para estas, los anteriores fueron solo los de su zona (cripto, clave pública o bóveda y copias), no la suite entera.
- **Las 54 no son representativas.** Cubren bien orden, topes y azar. No cubren UTF-8 inválido, Base64 no canónico, enteros de 64 bits, números de JSON ni efectos sobre los flujos.
- **Sonda sobre los dos lados** (hoy y la 2.1.2): dan lo mismo en todas las entradas probadas. Los valores de abajo salen de ella y sirven para los casos nuevos.

## Hallazgos

Las rutas son de `app/src/test/java/app/seguridad/nucleo/formatos/` y `app/src/main/java/app/seguridad/`.

**M-1 (Medio). El claro que no es UTF-8 no está fijado.** Tareas 2.4 y 2.5; el JSON de la bóveda, parte 3.
- **Dónde:** `Crypto.kt:499`, `FileCrypto.kt:140`. El único caso, `CaracterizacionTest.kt:250`, usa `61 FF C0`, que Java y Rust tratan igual.
- **Escenario:** `ED A0 80` da hoy **un** U+FFFD; `from_utf8_lossy` da tres.
- **Evidencia:** sobreviven `sg1-utf8-rust`, `sg1-utf8-estricto`, `sgenc-nombre-utf8-rust` y `boveda-json-utf8-estricto`.
- **Arreglo:** sellar a mano `eda080`, `edb080`, `e0a0`, `f0808080`, `f4908080`, `c0af`, `f09f98` y `fc8080808080`. Comparar los puntos de código en `SG1:`, en el nombre de `.sgenc` y en el JSON de la bóveda. `bovedaAMano` tiene que aceptar bytes, porque hoy recibe un `String`.

**M-2 (Medio). El Base64 no canónico de la bóveda.** Tarea 2.6 (sal, `wrappedKey` y `data`).
- **Dónde:** `Vault.kt:214,217`; `CaracterizacionTest.kt:290,381`.
- **Escenario:** hoy abre una bóveda con la sal, `wrappedKey` y `data` sin relleno, y con la sal con bits sobrantes (`…Bx==`). La AAD lleva el **texto** de la sal tal cual. El motor `STANDARD` de Rust rechaza las dos formas, y recodificar la sal cambia la AAD.
- **Evidencia:** sobreviven `boveda-b64-canonico` y `boveda-sal-recodificada`.
- **Arreglo:** casos sellados a mano con la sal en las tres formas y con los otros dos campos sin relleno y con bits sobrantes.

**M-3 (Medio). La AAD solo se prueba con números pequeños.** Tarea 2.6.
- **Dónde:** `Vault.kt:258`.
- **Evidencia:** sobrevive `boveda-revision-de-32-bits` (`f.revision.toInt()`). Hoy abren las revisiones `2^32+5`, `Long.MAX_VALUE` y `-7`.
- **Arreglo:** esos tres valores, y lo mismo en `masterCheckedAt`.

**M-4 (Medio). Cambiar la maestra de una bóveda v3 no está fijado.** Tarea 2.6.
- **Dónde:** `Vault.kt:655`; el caso de `CaracterizacionTest.kt:325` solo parte de una v4.
- **Evidencia:** sobrevive quitar `upgraded(random).fitted()`. Se perderían la subida y la etiqueta sin aviso.
- **No comprobado:** si la app llega hoy a ese camino, porque desbloquear con la maestra ya sube la bóveda a v4.
- **Arreglo:** partir de una v2 y de una v3, y fijar el azar pedido y su orden.

**M-5 (Medio). Los efectos sobre los flujos no están fijados.** Tareas 2.5 y 2.12.
- **Dónde:** `Lado.kt:27,40` y `CaracterizacionTest.kt:191` solo usan flujos que nunca fallan. Código: `FileCrypto.kt:109,159,161`, `FileMessage.kt:312`.
- **Escenario:** en `.sgenc`, `IOException` y la cancelación salen tal cual. Una `EOFException` al abrir se vuelve «Contraseña incorrecta o datos dañados», pero al cifrar sale tal cual.
- **Evidencia:** sobreviven quitar `flush()`, cerrar la entrada y la salida, y quitar la captura de `EOFException`. Convertir `IOException` en error de cifrado sí lo cazan `StreamingMemoryTest` y `PkActionsTest`.
- **Arreglo:** una entrada y una salida que apunten `flush` y `close` y fallen en el byte N. Comparar clase y texto de la excepción, y lo escrito, en los dos lados.

**M-6 (Medio). Los números del JSON.** Tarea 2.6 si `VaultFile` se lee en Rust; si no, parte 3.
- **Evidencia:** sobreviven `boveda-numeros-de-serde` y `boveda-datos-numeros-y-sustitutos-de-serde`.
- **Lo que hace hoy:**

| Entrada | Hoy |
|---|---|
| `"version":"4"`, `4e0`, `04`; `"revision":50e-1` | abre |
| `4.0`, `0.5e1`, `+4`, desbordes de 32 y 64 bits | «No es una bóveda compatible» |
| `createdAt` `"1"` o `1e3`; `favorite` `"true"` | se lee |
| `createdAt` `1.5` | error genérico |
| `name` repetido | vale el último |
| `"entries":null`, `notesFormat` desconocido | valor por defecto |
| salto de línea crudo en una cadena | se acepta |
| BOM o coma final | error genérico |

- **Arreglo:** pasar la tabla a casos. El `null` con valor por defecto sí lo caza ya `RedTeam20CopyTest`.

**M-7 (Medio). Archivo para un contacto cuyo remitente trae una clave Ed25519 que no es un punto.** Tarea 2.12.
- **Dónde:** `FileMessage.kt:268`.
- **Escenario:** hoy dice «La clave pública no es válida» antes de escribir datos. `archivoAMano` siempre lleva una clave buena.
- **Evidencia:** sobrevive cambiarlo por el error de firma. El caso equivalente del mensaje solo lo caza `MessageTest`.
- **Arreglo:** añadir el caso al archivo (con la salida vacía) y al mensaje (tarea 2.11).

**B-1 (Bajo). La unidad de los topes.** Tareas 2.9 y 2.11.
- `Message.kt:179` y `Signatures.kt:119` cuentan unidades UTF-16. Contar bytes sobrevive, porque `CaracterizacionTest.kt:802,957` solo usa ASCII.
- También sobrevive cambiar el orden en `textoFirmar`: con sustituto suelto **y** texto largo, hoy sale «El texto no es válido».
- **Arreglo:** `"ñ".repeat(700_000)`, y el caso de sustituto y largo a la vez.
- El nombre de la tarjeta, el mensaje y el texto que se firma ya los fijan `CardTest`, `MessageTest` y `SignaturesTest`.

**B-2 (Bajo). Leer datos con otro `format` o una versión no admitida.** Tarea 2.6.
- **Dónde:** `Vault.kt:251,258`; la lista de `CaracterizacionTest.kt:377` no incluye `format`.
- `read` no comprueba `supported`: abre una versión 5 bien sellada, y con el `format` cambiado da el error genérico. Sobreviven `boveda-formato-fijo` y `boveda-leer-exige-version-conocida`.
- `unlock` lo filtra antes. Hay que fijarlo o apuntarlo como diferencia admitida.

**B-3 (Bajo). `.sgenc` con contraseña y memoria fuera de rango.** Tareas 2.3 y 2.5. `Crypto.kt:382`; `CaracterizacionTest.kt:105-107` solo lo prueba con `SG1:`. Sobrevive dar otro error en los archivos.

**B-4 (Bajo). El secreto de quien llama.** Tareas 2.4 a 2.6. `LadoHoy` copia la contraseña y la clave, así que sobrevive borrar el array del llamante al abrir `SG1:`. **Arreglo:** comprobar que sigue igual después de cada llamada.

**B-5 (Bajo). Lo escrito antes de un fallo.** `CaracterizacionTest.kt:187` acepta también que no se escriba nada. Es la diferencia admitida, pero conviene un caso con varios lotes que exija los lotes anteriores completos (tareas 2.5 y 2.12).

**B-6 (Bajo). `resources/formatos/` no tiene lista fija.** Un archivo que falta sí falla; uno añadido y sin lector, no. **Arreglo:** una comprobación como la de `DatosAnterioresPorRustTest`.

## Lo que está bien
- **`Lado`, `LadoHoy` y `LadoDeLa212` sirven.** Los dos lados solo difieren en los `import` y en su nombre, y el oráculo no depende de `app/src/main`. Los errores se comparan por clase **y** texto.
- **Límite de hoy:** los dos lados usan el mismo Bouncy Castle, así que la comparación solo será independiente cuando `LadoHoy` pase a Rust. No hay que cambiar nada.
- **Datos fijos:** rehechos aquí. El JSON sale idéntico byte a byte. El `.sgbak` difiere desde el byte 11 (la hora del ZIP) y el test lo da por bueno. No he visto datos personales ni secretos reales.
- **`resources/seguridad/`:** su test de lista exacta no ha cambiado, así que el traslado no lo debilita.

## Cuándo hace falta cada arreglo
Lo mejor es una sola ronda en la 2.2, antes de la 2.4. Si se reparte, cada caso tiene que estar antes de su tarea:

| Tarea | Hallazgos |
|---|---|
| 2.3 | B-3 |
| 2.4 | M-1, B-4 |
| 2.5 | M-1, M-5, B-3, B-4, B-5 |
| 2.6 | M-2, M-3, M-4, M-6, B-2, B-4 |
| 2.9 | B-1 |
| 2.11 | M-7 (mensaje), B-1 |
| 2.12 | M-5, M-7, B-5 |
| Parte 3 | M-1 (JSON), M-6 |

B-6 va en la propia 2.2.

## No comprobado
- La suite completa, `jvm-check` y Gradle: estaban ocupados por otros agentes.
- Nada contra Rust: las alteraciones imitan en Kotlin lo que haría. Las diferencias de `from_utf8_lossy`, `STANDARD` y `serde_json` son conocimiento de esas bibliotecas, no una medida.
- Firmas Ed25519 con `S` fuera de rango (tarea 2.8).
- Las `references/` de las skills, `doctor-rust`, `auditoria-seguridad-movil` y `desarrollo-movil-senior`: no las leí.

El árbol tiene ahora cambios de otro agente (el puente, `fdaff873` y sin confirmar). No son míos ni los he revisado. No he cambiado nada en el repositorio y he borrado mi directorio.

## Revisión experto-seguridad-cripto
Ningún hueco es una vulnerabilidad de hoy. El riesgo es de compatibilidad: una bóveda o un archivo que deje de abrirse (M-2, M-3, M-6), o que cambie el mensaje de una firma (M-7). La AAD (`Vault.kt:217-258`) es lo primero que hay que fijar.

## Revisión Ingeniero Móvil Senior
M-5 es lo más importante: la cancelación y los errores de disco llegan por el flujo, y con lotes por JNI es fácil envolverlos o perder el `flush`. B-4 evita que el puente borre un array que no es suyo.

## Revisión Doctor Rust PhD
- **UTF-8:** no usar `from_utf8_lossy` sin adaptar. Lo más sencillo es devolver bytes y decodificar en Kotlin.
- **Base64:** motor con relleno indiferente y bits sobrantes permitidos, y la AAD con el texto original de la sal.
- **Enteros:** `i64` en `revision` y `masterCheckedAt`.
- **JSON:** `serde_json` es más estricto que el lector de hoy. Si `VaultFile` pasa a Rust, hace falta M-6 antes.

## Textos para el Abogado Digital (revisión final)
Ninguno: la tarea no añade ni cambia textos visibles. M-7 y B-3 solo piden conservar los actuales.
