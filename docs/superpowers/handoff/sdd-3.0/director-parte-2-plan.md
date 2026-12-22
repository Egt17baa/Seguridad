# El director: el plan de la parte 2

22-12-2026. Solo lectura. He leído el borrador entero, el diseño (§9, DC-3, M-12, M-14), los pendientes del plan general y el código de la clave pública. No he ejecutado nada del repositorio. He consultado hoy crates.io y el registro de cambios de `ml-kem`.

**Aprobado con cambios.** La parte 2 puede empezar ya por la 2.0 y la 2.2.

## R16-1. El alcance: basta, con tres añadidos y cinco recortes

**Añadidos**, porque protegen datos:
1. **Los contactos guardados.** La tarjeta de un contacto se vuelve a leer con `parseCard` cada vez (`vault/Contacts.kt:120-128`), así que DD-1 y el NFC también tocan lo ya guardado. Hace falta un test: una tarjeta guardada que deja de leerse da «La tarjeta guardada del contacto no se puede leer», la lista y la bóveda siguen bien (`Contacts.kt:271-278`) y la entrada no se borra ni cambia. Va en la lista de diferencias de la §2.
2. **`DatosFijosTest` (2.2)** abre también una bóveda v4 con una identidad y un contacto. Si los datos fijos no los traen, se generan con el oráculo, con datos inventados.
3. **La lista de espacios (2.4 y 2.9)** sale de la JVM de los tests, pero en el móvil manda Android. Una aserción en el test del emulador compara las 65 536 unidades. Si no cabe ahí, queda como límite con nombre.

**Recortes:**
1. **La 2.7 sale de la parte 2 y va a la 3.** Copia a Rust una estimación del árbol de Kotlin que deja de tener sentido cuando Rust decodifique. Portarla ahora arriesga rechazar una copia buena por un número distinto, sin ganar nada que dure. Se van con ella el parámetro `forma`, el código 28 y el objetivo `forma_copia` del *fuzzing*. Coste si es un error: una tarea más en la 3.
2. **S6 sale del *spike*.** No cambia ninguna decisión, y la velocidad se mide en la 2.14.
3. **La 2.13, sin trabajo en la CI.** Se queda en el guion a mano y las semillas en `cargo test`, y no toca `build-apk.yml` ni `WorkflowHardeningTest`, que son de la P. Los 30 minutos por objetivo son puerta del cierre de la parte y del PR final.
4. **El paso 3 de la 2.14** (las copias en la pila) va a la lista de la parte 3, solo con los nombres de los crates.
5. **En la 2.15,** la revisión de la rama se hace dentro de las dos zonas de la auditoría, como en la P. `code-review` y `security-review` siguen aparte.

**El *spike* fija sus criterios antes de medir.** S4 se amplía:
- 10 000 firmas hechas por el oráculo desde semillas al azar, puras y *ph*: `verify_strict` las acepta todas.
- Cada línea de `ed25519-frontera.txt` lleva su categoría. Toda línea que Bouncy Castle acepta y Rust rechaza tiene A o R de orden pequeño o mixto. Otra categoría, o una firma del oráculo rechazada, para el *spike* y vuelve a mí.
- Confirma que `ed25519-dalek` 3.0.0 trae la verificación estricta de *ph*. Si no, vuelve a mí.

**En la 2.1:**
- La lista de crates sale de `cargo tree` para las tres ABI, no a mano. Son 17, como dice el Abogado.
- El informe enseña que `rand_core` entra sin el aleatorio del sistema y que `getrandom` no está en el grafo de la `.so`. `hpke` lo trae como opcional.

## Las decisiones, una por una

| Ruling | Decisión | Porqué | Coste si es un error |
|---|---|---|---|
| **R16-2, DD-1** | **(a), `verify_strict` y clave canónica.** Sin aviso en la app | Abajo | Abajo |
| **R16-3, DD-2** | **`ml-kem` 0.3.7**, fijada con `=0.3.7` en `Cargo.toml` y su motivo | Comprobado hoy: la 0.3.8 solo añade AVX2 y NEON, y arregla parámetros que Clavero no usa. La 0.3.7 ya trae los dos arreglos de seguridad de diciembre. NEON es justo lo que correría en los móviles, con diez días de vida | ML-KEM algo más lento, una vez por mensaje. Un aviso de seguridad la sube el mismo día. Se revisa en la parte 7, con todas las versiones |
| **R16-4, DD-3** | **El ZIP se queda en `java.util.zip` toda la 3.0** | Abajo | Abajo |
| **R16-5, DD-4** | **Sí,** R14-8 se hace ya | El flujo se reescribe igual | Si cuatro no es el número, se cambia una constante |
| **R16-6, DD-5** | **Sí,** el aleatorio sigue en Kotlin; M-14 pasa a la 3 | Los diferenciales byte a byte corren sobre lo que va en el APK. Rust nunca tiene aleatorio propio al que caer | Ninguno nuevo: `ikmE` y los *nonces* cruzan el puente como hoy |
| **R16-7, DD-6** | **Sí,** sin trabajo en la CI | R16-1 | Que nadie lo lance: por eso es puerta de dos cierres |
| **R16-8, DD-7** | **Sí,** solo para flujos e identidades | Sin la tabla, la clave del archivo y las de la identidad seguirían en la JVM | Un manejador sin soltar deja una clave viva y, al número 64, no se puede cifrar hasta reiniciar. Por eso un test de fuente exige el `soltar` en un `finally` tras cada `…Nuevo…` |
| **R16-9, DD-8** | **Sí,** y algo más: R16-12 | | |

### R16-2. DD-1: ninguna firma legítima se rechaza

- **Las firmas de Clavero son las de la RFC 8032.** La clave pública es un múltiplo del punto base, y R también. Ninguno es de orden pequeño ni mixto, y la ecuación sin cofactor se cumple exacta. `verify_strict` solo rechaza de más cuando A o R llevan un componente de torsión, y eso hay que fabricarlo.
- **Es un argumento, no una medida.** S4 lo mide con las 10 000 firmas.
- **La (b) queda descartada,** también por el Abogado: sería código de curvas propio.
- **Sin aviso en la app.** Sí va una línea en el README (2.12) y en las notas de la 3.0, como pide el Abogado.
- **Coste si es un error:** una firma real daría «no válida». Se vería en S4 y en los diferenciales antes de publicar.

### R16-10. El NFC: aceptable, no se evita

- **Cuándo pasa.** El bloque firmado lleva el texto ya normalizado por quien firmó (`crypto/pk/Signatures.kt:68-88`), y quien comprueba lo normaliza otra vez. Unicode garantiza que el NFC de los caracteres ya asignados no cambia entre versiones. Solo falla un texto con caracteres que el móvil firmante no conocía y que además se componen o se reordenan: marcas de escrituras añadidas en los últimos años. El español y los emojis no entran.
- **Ya pasa hoy** entre dos móviles con distinto Android, y al actualizar Android. Con el crate deja de depender del móvil.
- **Falla hacia el lado seguro** («firma no válida») y tiene arreglo: firmar otra vez.
- **Lo mismo vale para el nombre de una tarjeta** (`crypto/pk/Card.kt:120`), que el Abogado no tenía: la tarjeta guardada sale como no legible y se pide de nuevo.
- **No acepto un segundo intento de verificación sin NFC.** Sería otro camino de aceptación por un caso que casi nadie verá.
- **Coste si es un error:** alguien tiene que volver a firmar o pedir una tarjeta. `nfcComoLaJvm` cuenta los caracteres. Si entre ellos hay una escritura de uso corriente, vuelve a mí.

### R16-4. DD-3: el ZIP

- **Dentro solo va lo ya cifrado.** Son la marca, el archivo de la bóveda y los adjuntos, sin comprimir (`vault/Backup.kt:161-178`).
- **Un lector de ZIP en Rust** añade crates y otro analizador, y no quita ningún secreto de la JVM.
- **No va en ninguna parte de la 3.0.** El plan de la parte 3 solo lo reabre si al dar Rust los bytes de la copia aparece un secreto en claro pasando por Kotlin.
- **El diseño lleva su nota de corrección** (§9, fila 2; `…-design.md:276`): el ZIP se queda, y «Comprobar una copia» va con la 3.
- **Coste si es un error:** ninguno frente a hoy.

### R16-11. El borrador de HPKE (R-3 del Abogado)

- **El criterio no cambia:** los mismos bytes que la 2.1.2. No importa qué versión del borrador esté vigente.
- **El *spike* apunta dos cosas:** qué versión reproduce esos bytes, y si la 05 cambia algo para esta *suite*.
- **Si la 05 cambia los bytes,** la *suite* 1 de Clavero queda congelada en la 04, como riesgo con nombre. Un `hpke` futuro que siga la 05 no entra sin volver a mí (DC-3).
- **Los textos dicen el borrador y su versión,** nunca «el estándar».

## R16-12. El orden

- **Ya:** la 2.0 y la 2.2. El dictamen del Abogado ya está.
- **La 2.3 no espera a la 2.1 ni al cierre de la 0 bis.** Espera solo a la 0b.3 cerrada con su revisión. Después de ella, la 0 bis no toca `nucleo/` ni el puente (plan 0 bis, tareas 0b.4 a 0b.10).
- **Los carriles A y B** salen de la 2.3 y no necesitan ningún crate nuevo.
- **El carril C** espera a mi Ruling sobre el *spike* y a la 2.1.
- **La parte 2 puede llegar hasta su cierre sin la 0 bis,** que solo bloquea la 4. Su cierre sí espera a P.1 (R6-8).
- **No se adelanta más:** partir la 2.3 ahorraría horas, no días.
- **Dónde:** en su propio árbol. Cada tarea revisada se une a la línea principal, cuya CI la cubre, sin rama nueva en GitHub.
- **Turnos:** como mucho dos carriles de la parte 2 a la vez mientras sigan abiertas la P o la 0 bis.
- **Coste si es un error:** un conflicto en `jni.rs` o en `NucleoNativo.kt`, de minutos.

## R16-13. Las revisiones

Vale la tabla de la §7, con dos cambios:
- **La 2.6, completa y sola,** porque la 2.7 se va.
- **La 2.8, completa y sola,** como ya dice: todo el carril C se apoya en ella.

## R16-14. Para el dueño

**Nada que decidir.** Para su conocimiento, en una frase: «Con la 3.0, una firma hecha con trampa dejará de darse por buena, y un texto firmado con caracteres muy nuevos podría tener que firmarse otra vez; se dirá en el README y en las notas. El ZIP de las copias no cambia.»

## Sin comprobar por mí

- Los 222 casos de Ed25519 y el ensayo de X-Wing: los doy como los cuenta el plan.
- El contenido de la versión 05 del borrador.
- Que `=0.3.7` resuelva con `hpke` 0.15.3. `x-wing` pide `^0.3`, así que debería. Si no resuelve, vuelve a mí.

## Revisión experto-seguridad-cripto

- La verificación de hoy es la de Bouncy Castle, con cofactor (`crypto/pk/Identity.kt:107-115`). La estricta solo estrecha lo aceptado.
- `XWingRejectNonContrib` es obligatorio. `XWing` aceptaría lo que la 2.1.2 rechaza (`Card.kt:128-134`).
- Las claves derivadas y la KEK dejan de volver a Kotlin. La DEK sigue allí hasta la 3.
- Ningún texto dice en esta parte que algo se borre de la memoria.

## Revisión Ingeniero Móvil Senior

- Nada nativo en el hilo principal, y `KdfLock` solo al derivar: bien como está.
- La regla `-keep` de R8 tiene que nombrar las tres clases nuevas. La 2.3 lo prueba con `minifyReleaseWithR8`.
- Sin medir: arm64 real, armv7 y Android 8 a 15. Siguen como puerta de la etiqueta.

## Revisión Doctor Rust PhD

- `ml-kem` sacó cuatro versiones en cinco días, de la 0.3.5 a la 0.3.8. Por eso va fijada con `=` y se revisa en la 7.
- La tabla de manejadores, con Miri y con los tests de dos hilos y de *panic* que ya pide la 2.3.
- `hpke` reserva sin poder fallar en `seal` y `open`. El plan acierta al usar las variantes sobre un búfer propio.

## Textos para el Abogado Digital (revisión final)

Dos propuestas para el README (2.12) y las notas de la 3.0:
- «Desde la 3.0, Clavero rechaza una firma construida a propósito con puntos especiales de la curva, que antes daba por buena. Ninguna firma hecha con Clavero es así.»
- «Un texto firmado, o el nombre de una tarjeta, con caracteres que el móvil que lo firmó aún no conocía puede dar "firma no válida" o dejar la tarjeta sin leer. Ya podía pasar entre dos móviles con distinto Android. Se arregla firmando otra vez el texto o pidiendo de nuevo la tarjeta.»

El caso del nombre de la tarjeta es nuevo para él. También le quedan la nota de Bouncy Castle (2.12) y las entradas de Licencias (2.1).

## Para `progress.md`

- Ruling (director, 22-12-2026, R16-1 a R16-14): **el plan de la parte 2, aprobado con cambios.** Empiezan ya la 2.0 y la 2.2. La 2.3 espera solo a la 0b.3 cerrada, y no a la 2.1. Los carriles A y B salen de la 2.3. El C espera al Ruling del *spike* y a la 2.1.
- Cambios al plan:
  - la 2.7 («la forma de una copia») pasa a la parte 3, con el código 28 y su objetivo de *fuzzing*;
  - S6 sale del *spike*, y S4 se amplía: 10 000 firmas del oráculo aceptadas, una categoría por caso frontera y la API estricta de *ph*;
  - la 2.13, sin trabajo en la CI: los 30 minutos por objetivo son puerta del cierre de la parte y del PR final;
  - el paso 3 de la 2.14 va a la lista de la parte 3;
  - en la 2.15, la revisión de la rama va dentro de las dos zonas de la auditoría;
  - añadidos: el test de la tarjeta guardada que deja de leerse; una bóveda v4 con identidad y contacto en `DatosFijosTest`; la lista de espacios comprobada en el emulador, o como límite con nombre; un test de fuente para el `soltar` de cada manejador; la lista de crates desde `cargo tree` (17) y `getrandom` fuera del grafo.
- Decisiones:
  - DD-1, (a): `verify_strict` y clave canónica, sin aviso en la app y con una línea en el README y en las notas;
  - DD-2: `ml-kem` `=0.3.7`, a revisar en la parte 7;
  - DD-3: el ZIP se queda en `java.util.zip` toda la 3.0, con nota de corrección en la §9 del diseño;
  - DD-4 a DD-8: sí. M-14 pasa a la parte 3.
- El NFC (R16-10): aceptable y no se evita. Alcanza también al nombre de una tarjeta guardada. Se dice en el README y en las notas. Si `nfcComoLaJvm` cuenta una escritura de uso corriente, vuelve al director.
- R-3 del Abogado (R16-11): el criterio son los bytes de la 2.1.2. El *spike* apunta qué versión del borrador los reproduce y si la 05 los cambia. Los textos nombran el borrador y su versión.
- Para el dueño: nada que decidir. Una frase para su conocimiento (R16-14).
- Vuelve al director: el informe del *spike*; un `=0.3.7` que no resuelva; una firma del oráculo rechazada por `verify_strict`.
