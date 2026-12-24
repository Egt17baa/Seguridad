# Parte 0 bis de la 3.0: `code-review` y `security-review`

**Resultado:** ninguna de las dos bloquea la 0 bis.
- **`code-review`:** un hallazgo Bajo, de la CI.
- **`security-review`:** ninguno.
- **PRIVADO:** nada.

Todo es por lectura del código en `4d3bd9dc`. No he ejecutado Gradle, `cargo`, la CI ni el emulador. Lo único ejecutado es la autoprueba de `emulador.py`, sobre una copia fuera del repositorio: sus cuatro bloques salen bien. No he cambiado nada del repositorio.

## 1. `code-review` (nivel alto)

### CR-1 (Baja, confianza 0,9). El trabajo `prueba-campo` no tiene límite de tiempo, y el test que lo exige lo deja pasar
- **Dónde:** `.github/workflows/build-apk.yml:1429-1433`, sin `timeout-minutes`; y `app/src/test/java/app/seguridad/tools/WorkflowHardeningTest.kt:2343-2346`, que quita `prueba-campo` de la lista.
- **Escenario:** en una ejecución manual fuera de `main`, se cuelga Gradle, Robolectric o la descarga del SDK.
  - El trabajo sigue hasta las 6 horas que GitHub da por defecto.
  - Mientras, ocupa una máquina, y `emulador-campo` y `emulador-fila-18` esperan, porque dependen de él (`:1331`, `:1394`).
  - `everyJobHasATimeLimit` sigue en verde.
- **Ya se sabía a medias:** `tarea-P.8-informe.md:28` lo deja para la 0 bis, y el KDoc del test dice que la 0 bis «adds its own». Nadie lo hizo. No está en la auditoría 0b.10 ni lo he encontrado en las revisiones 0b.
- **Arreglo mínimo:** `timeout-minutes: 60` en el trabajo (el valor de `nucleo`; conviene ajustarlo a lo que tarda en la CI). Además, quitar `- "prueba-campo"` y la segunda frase del KDoc.
- **Destino:** no bloquea. Conviene hacerlo al cerrar la 0 bis, porque la parte 4 no tiene motivo para tocar ese trabajo.

### Mirado y descartado
- **Comentario inexacto, sin efecto:** `OrdenesDePrueba.kt:18` dice que ninguna app instalada puede tener `DUMP`. Con `adb pm grant` sí se le puede conceder. Solo afecta a la app de prueba y exige `adb`.
- **Tecla muerta con una letra que no combina** (`CampoSecretoView.kt:239-241`): se pierde el acento, igual que en el campo de hoy. No es una regresión.
- **«Ver» con texto de derecha a izquierda, banderas o tonos de piel:** ya está en `tarea-0b.4-0b.5-revision.md:84`. No lo cuento, pero esa revisión lo deja como límite: conviene que la parte 4 lo decida.

## 2. `security-review` (confianza de 0,8 o más)

**Ninguno.** Lo que he comprobado:

| Vía | Resultado | Evidencia |
|---|---|---|
| Que la variante acabe en el APK publicado | Sin camino encontrado | Código, `.so` y carpeta de compilación propios por variante. `build` pasa `comprobar-so.sh` (`:58`, `:108`), `comprobar-dex.sh` (`:36`, `:50`) y `check-manifest.sh --release` (`:115`). `firma` compara el SHA-256 con el que da `build` y baja otro artefacto (`Clavero-sin-firmar`) |
| Las diez declaraciones `probarCampo*` del dex publicado | Ya conocido (I-1) | Sin la *feature* no se registran (`nucleo/src/jni/mod.rs:896`) |
| Inyección en la CI | No | `inputs.fila_18` y `matrix.imagen` van por variables de entorno, y el guion rechaza lo que no es un número. Solo los lanza `workflow_dispatch` |
| Permisos y secretos de la CI | No | Lectura del contenido, `persist-credentials: false` y acciones fijadas por SHA. Ni secretos ni entorno en los trabajos de prueba; los de firma, solo en `firma` |
| Otra app contra la de prueba | No | Los receptores de órdenes piden `DUMP` |
| El teclado o la accesibilidad leen el texto | No | `ConexionDelCampo.kt:51-68`; el nodo y los eventos llevan solo puntos (`CampoSecretoView.kt:140-153`, `:432-447`) |
| Una orden tardía escribe en otro campo | No, salvo lo ya apuntado (M-1) | `TurnoDelTeclado.kt:53-98`, `ConexionDelCampo.kt:95` |

## 3. Qué he mirado y qué no

**Leído entero:**
- `app/src/pruebaCampo/`, `NucleoNativo.kt` y `gradle/nucleo.gradle.kts`.
- `campo.rs`, `prueba_campo.rs` y lo que la 0 bis añadió en `secreto.rs`, `jni/mod.rs`, `lib.rs`, `marcadores.rs` y `Cargo.toml`.
- La parte de producción de `manejador.rs` y el diff de `Components.kt`. En `manejador.rs` no he visto nada propio de la 0 bis, y en `Components.kt` solo cambian comentarios y un `import`.
- `app/build.gradle.kts`, `campo*.sh`, `comprobar-dex.sh`, `comprobar-so.sh` y los trabajos `prueba-campo`, `emulador-campo` y `emulador-fila-18`.

**Leído en parte:**
- `emulador.py`: lo del campo y del volcado de memoria.
- `comun.sh`, `check-manifest.sh` y `Nucleo.kt`.
- `testPruebaCampo`: la mayor parte de los tests. Sin leer: `TecladoDePruebaTest`, el final de `LogicaDelCampoTest`, `CampoDePantallaTest` y `TurnoDelTecladoTest`, y el cuerpo de `FocoSinAltoTest` y `NombreParaTalkBackTest`.
- Los demás trabajos del flujo: dependencias, entornos, secretos y expresiones.
- Las `tarea-0b.*-revision.md`: buscando en ellas cada candidato, no enteras. La auditoría 0b.10 y `director-campo-y-bloque-3.md`, enteras.

**Sobre el método:**
- La skill `code-review` corrió en nivel alto sobre el rango entero (446 commits) y no dio nada. Es demasiado amplio para fiarse, así que repetí la revisión a mano, limitada a la 0 bis.
- `security-review` pide subagentes para buscar y para descartar falsos positivos. Aquí no los tengo, así que hice las dos pasadas yo, sin una segunda opinión.
- La ruta `nucleo/src/jni/prueba_campo.rs` del encargo no existe: el archivo es `nucleo/src/prueba_campo.rs`.

**No visto:** nada en un móvil ni con un teclado real. Tampoco el registro de la CI de este commit.

## Revisión experto-seguridad-cripto
- **Memoria:** los arrays de lo que se escribe quedan a cero también si algo falla (`LogicaDelCampo.kt:89-91`, `:144-146`, `:202-204`; `CampoSecretoView.kt:419-426`).
- **Tope antes de reservar:** `ConexionDelCampo.kt:28`, y otra vez en el núcleo.
- **Criptografía:** la 0 bis no añade ninguna primitiva ni formato. `probarCampoResumen` sin sal ya está en la auditoría.

## Revisión Ingeniero Móvil Senior
- **Ciclo de vida:** el texto vive en el ViewModel y se suelta en `onCleared` (`CamposViewModel.kt:51-72`); la vista no guarda estado (`CampoSecretoView.kt:86`).
- **Foco y teclado:** el relevo, el cierre y la retirada olvidan el lote (`TurnoDelTeclado.kt:61`, `:74`, `:87`). Sin fallo nuevo.
- **CI:** CR-1.

## Revisión Doctor Rust PhD
- **Puente:** las firmas de los diez métodos registrados (`prueba_campo.rs:178` y siguientes) coinciden con `NucleoNativo.kt`.
- **Reservas:** al crecer se reserva antes de mover, y el bloque viejo queda a cero (`secreto.rs`, `anadir`).
- **No ejecutado:** `clippy`, los tests ni Miri.

## Textos para el Abogado Digital (revisión final)
Ninguno nuevo.

## Para `progress.md`
> - 0 bis, `code-review` (alto) y `security-review` sobre `6756a1f8~1..4d3bd9dc`, limitados a la 0 bis, por lectura: **no bloquean**. `code-review`: CR-1 (Baja), `prueba-campo` sin `timeout-minutes` y `WorkflowHardeningTest.kt:2346` lo exceptúa; lo dejó la P.8 para la 0 bis. Arreglo: poner el límite y quitar la excepción. `security-review`: ningún hallazgo con confianza de 0,8 o más; sin camino encontrado para que la variante acabe en el APK publicado. Nada para la 2.x. Sin ejecutar tests, CI ni emulador.
