# El director: el NFC y las marcas nuevas

**R16-10 sigue valiendo y el código no cambia.** Sí cambian el texto, en dos puntos (uno es un error mío de R16-10), y el test, con una línea y una etiqueta.

## Lo que he mirado

- **Leído, sin ejecutar:** `nucleo/src/pk/texto_firmado.rs:36-42` y el test `nfcComoLaJvm` (`FirmasDiferencialTest.kt:279-303`, con sus listas en `:343-367`), en `/home/user/clavero-pk`. El 79 y las 20 letras que el test no cuenta son cifras del autor.
- **Unicode de cada Android:** está en la tabla pública de Android (developer.android.com, «internationalization»), que llega hasta Android 14. Android 15 (15.1) y 16 (16.0) los pongo de memoria.
- **Marcas entre Unicode 9.0 y 15.0:** las he contado yo con los datos de Unicode 15.0 que trae Perl 5.38.2 en esta máquina. Son los puntos de código añadidos después de la 9.0 con clase de combinación distinta de 0, descomposición canónica o `NFC_QC` distinto de `Y`. Salen **110**: 12 en la 10.0, 23 en la 11.0, 13 en la 12.0, 12 en la 13.0, 40 en la 14.0 y 10 en la 15.0.
- **La CI no usa Java 21 para este test.** El trabajo `build` corre `:app:testDebugUnitTest` con Java 17 (`.github/workflows/build-apk.yml:93` y `:112`), que es Unicode 13.0 (de memoria). Allí el test dará más de 79. Las listas ya cubren los rangos de la 14.0 y la 15.0, así que debería pasar igual, pero no lo he ejecutado.

| Android del móvil que firmó | Su Unicode | Puntos de código que no conocía y pueden cambiar |
|---|---|---|
| 8.0 y 8.1 | 9.0 | unos 189 (110 + 79) |
| 9 | 10.0 | unos 177 |
| 10 | 11.0 | unos 154 |
| 11 y 12 | 13.0 | unos 129 |
| 13 | 14.0 | unos 89 |
| 14 | 15.0 | 79 (medido por el autor) |
| 15 y 16 | 15.1 y 16.0 | menos de 79, sin medir |

Las sumas son aproximadas: mi cuenta sale de las propiedades de Unicode y la del autor, de cuatro cadenas de prueba por carácter.

En escrituras de uso corriente, un Android viejo añade estas marcas a las tres del autor:
- **Malayalam:** U+0D3B y U+0D3C.
- **Bengalí:** U+09FE.
- **Árabe:** U+08D3, 17 marcas coránicas (U+0898 a U+089F y U+08CA a U+08D2) y U+10EFD a U+10EFF.
- **Lao:** U+0EBA.
- **Telugu:** U+0C3C.
- **NKo:** U+07FD.

Todas son marcas de anotación, de transcripción o de ortografía histórica. Ninguna hace falta para escribir la lengua de cada día.

## Rulings

**R25-1. R16-10 se queda: el NFC es el del crate y no hay segundo intento sin NFC.**
- **Porqué:** lo nuevo cambia la cuenta, no el mecanismo. La política de estabilidad de Unicode cubre todo carácter que el móvil que firmó ya conocía, en cualquier Android. Para que falle hacen falta tres cosas a la vez:
  1. una marca que ese Android no conocía, y que normalmente tampoco sabe dibujar;
  2. que esté pegada a otra marca en un orden que el NFC de hoy cambia;
  3. que se compruebe en un móvil más nuevo o con la 3.0.
- Falla hacia el lado seguro, y el texto firmado va en claro y se lee igual. Ya pasa hoy entre dos móviles con la 2.1.x.
- **Coste si es un error:** alguien ve «firma no válida» en un texto legítimo, o un contacto queda con la tarjeta sin leer, hasta que quien firmó actualice. No hay falsificación ni pérdida de datos. Si el dueño recibe un caso real, el segundo intento se puede añadir después sin tocar el formato.

**R25-2. El remedio que escribí en R16-10 era falso a medias, y se corrige.**
- **Porqué:** «Se arregla firmando otra vez» no vale si se firma con el mismo móvil y la 2.1.x: su NFC da lo mismo y vuelve a fallar. Lo mismo pasa con la tarjeta. El arreglo real es que quien firmó actualice a la 3.0 y vuelva a firmar o a enviar su tarjeta, o que quite la marca.
- El texto tampoco debe decir «escrituras raras»: debe decir que depende del Android del móvil que firmó.
- **Coste si es un error:** ninguno técnico. Sin la corrección, el README afirmaría algo falso sobre el código.

**R25-3. El test no se amplía a los Android viejos, pero gana dos cosas.**
- **Porqué:** la JVM no tiene tablas de Unicode 9, y montar un emulador con Android 8 para esto no compensa. La prueba con el móvil del dueño ya está en la parte 3 (M-12).
- **(a) La cifra lleva su Java.** La línea que imprime el test y `medidas-parte-2.md` dicen con qué Java salió: el 79 es con Java 21, y el de la CI es con Java 17. La tabla de arriba se copia a `medidas-parte-2.md`, con su método y como cuenta sacada de las propiedades de Unicode, no medida en Android.
- **(b) Una aserción más, en el otro sentido.** Lo que emite el núcleo no cambia al pasarlo por el `Normalizer` de la JVM, en los caracteres conocidos y en los nuevos. Eso prueba que un texto firmado con la 3.0 lo verifica una 2.1.x con tablas más viejas. Lo tengo razonado, no ejecutado; si falla, vuelve a mí.
- El comentario «pendientes del director» de `FirmasDiferencialTest.kt:281` pasa a citar R25.
- **Coste si es un error:** la cifra de los Android viejos queda como cuenta, no como medida. Un fallo de (b) sería una incompatibilidad nueva de la 3.0, y por eso se prueba.

**R25-4. Subir `unicode-normalization` a otra versión de Unicode es el mismo caso hacia el futuro.**
- **Porqué:** un texto firmado con la 3.0 que lleve marcas nuevas de esa versión podría dejar de verificarse. Esa subida pide tocar las listas del test y una línea en las notas de esa versión. `Cargo.lock` la fija mientras tanto.
- **Coste si es un error:** el mismo de R25-1.

## Qué vuelve a mí

- Una diferencia en un carácter que la JVM conoce: sería un fallo del crate, y el test ya lo para.
- Un fallo de la aserción de R25-3 (b).
- Un caso real de un usuario.
- Un punto de código fuera de las listas.

## Textos para el Abogado Digital (revisión final)

Esta frase sustituye a la de R16-10 en el README (2.12) y en las notas de la 3.0. Sigue sin aviso en la app.

> «Un texto firmado, o el nombre de una tarjeta, hecho con una versión anterior a la 3.0 puede dar "firma no válida", o dejar la tarjeta sin leer, si lleva marcas que el Android de ese móvil aún no conocía; cuanto más antiguo el Android, más son. Son signos poco frecuentes, como algunas marcas de anotación del árabe o del hebreo; el español no cambia. Ya podía pasar entre dos móviles con distinto Android. Se arregla cuando quien firmó actualiza Clavero y vuelve a firmar el texto o a enviar su tarjeta.»

He dejado fuera los emoji a propósito: con los datos de hoy no cambian, pero no hace falta prometerlo.

## Revisión experto-seguridad-cripto

Sin hallazgos. Un texto normalizado de otra manera no verifica nunca, así que el fallo solo puede ser un rechazo (`texto_firmado.rs:36-42`). El segundo intento no añadiría riesgo criptográfico en los textos, pero sí en los nombres de tarjeta, donde permitiría dos nombres iguales a la vista con bytes distintos (`crypto/pk/Card.kt:120`). Es otra razón para no abrirlo.

## Revisión Ingeniero Móvil Senior

El `Normalizer` de Android usa el ICU del sistema, que es el de la tabla y no se actualiza con las apps. El test corre en la CI con Java 17 (`build-apk.yml:93`, `:112`) y en local con Java 21. Por eso la cifra debe llevar su Java (R25-3).

## Revisión Doctor Rust PhD

`unicode-normalization` 0.1.26 trae `UNICODE_VERSION = (18, 0, 0)` en sus tablas (`nucleo/Cargo.toml:59`; suma en `Cargo.lock:947-950`). No hay nada que cambiar en `texto_firmado.rs`; su comentario de `:40-42` ya dice el límite. No he ejecutado `cargo` ni el test.

## Para `progress.md`

- **R25-1 (director):** R16-10 sigue. El NFC es el del crate (Unicode 18.0), sin segundo intento, y el código de la 2.9 no cambia. Las marcas nuevas del hebreo, del árabe y, en los Android viejos, del malayalam, bengalí, lao, telugu y NKo son de anotación o de transcripción. Falla hacia el lado seguro.
- **R25-2:** se corrige la frase de R16-10 para el README (2.12) y las notas de la 3.0. El arreglo es que quien firmó actualice Clavero y vuelva a firmar o a enviar su tarjeta; firmar otra vez con la 2.1.x en el mismo móvil no arregla nada. El texto dice que depende del Android del móvil que firmó. Pasa al Abogado final.
- **R25-3:** `nfcComoLaJvm` no se amplía a los Android viejos. (a) La cifra se apunta con su Java (79 con Java 21; la CI usa Java 17) y `medidas-parte-2.md` lleva la tabla por Android (de unos 189 con Android 8 a 79 con Android 14), como cuenta sacada de las propiedades de Unicode. (b) Se añade la aserción de que lo que emite el núcleo no cambia con el `Normalizer` de la JVM. Si falla, vuelve al director.
- **R25-4:** subir `unicode-normalization` a otra versión de Unicode pide tocar las listas del test y una línea en las notas de esa versión.
- **Sin comprobar:** el test no lo ha ejecutado el director; el 79 y las 20 letras son del autor; el Unicode de Android 15 y 16, de memoria; nada medido en un Android.
