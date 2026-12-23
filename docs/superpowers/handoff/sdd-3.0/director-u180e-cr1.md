# El director: U+180E y CR-1 (R35)

Solo lectura; no he ejecutado nada del proyecto.

**Comprobado por mí hoy, en AOSP** (`libcore/ojluni/…/Character.java`, etiquetas `android-8.0.0_r1`, `android-13.0.0_r1` y `android-16.0.0_r1`):
- `isWhitespace` e `isSpaceChar` llevan escrito a mano `codePoint == 0x1680 || codePoint == 0x180e`, igual en las tres versiones.
- Por mi lectura, en el plano básico Android da los mismos 28 espacios del núcleo más U+180E, y nada más.
- Vale también para las 2.x que corrían en Android 8 a 12, cuyos datos llegan a la 3.0.
- Sigue sin medir en un Android.

## R35-1. U+180E entra en `es_espacio`

**Se acepta.** El contrato de la 3.0 es abrir lo que abría la 2.1.2 en un móvil, y firmar algo que la 2.1.2 dé por válido.

- No abre nada que la 2.1.2 no abra.
- El carácter no se ve, así que quitarlo de los extremos no cambia lo que la persona cree haber firmado.
- En un `SG1:`, lo que protege es el cifrado autenticado de los bytes ya decodificados.

**Guardas, todas obligatorias:**
1. **Android manda, sin excepciones.** `ComprobarArt` compara la lista del núcleo con ART en las 65 536 unidades y tiene que dar igual en todas, en API 33 y en 36 (R34-4).
2. **Puerta del arreglo:** la CI que ya escribe los caracteres tiene que decir que la diferencia con la JVM es exactamente U+180E. Si sale otro, no se fusiona y vuelve a mí.
3. **La excepción de la JVM, cerrada.** Una sola constante de test con ese único valor, usada por `CaracterizacionTest.sg1` y `TextoDiferencialTest.espaciosDeKotlin`. Para cada unidad:
   - fuera de la lista, el núcleo y el oráculo dan lo mismo;
   - dentro, el núcleo dice «espacio» **y** el oráculo de la JVM dice «no».

   Así la excepción muere sola si cualquiera de los dos cambia. El tamaño de la lista (1) va fijado en el test, con este Ruling citado.
4. **La lista del núcleo, fijada:** un test de Rust con sus 29 unidades.
5. **Los once casos de la tabla** del informe de la 2.4 se quedan como tests.
6. **El oráculo no se toca.**
7. **Se corrige el comentario** de `nucleo/src/formato/texto.rs:17-19`, que hoy dice «la de la JVM y la de Android» y no es cierto.

**Coste si me equivoco:** si Android midiera otra cosa que lo leído, lo para la guarda 2 antes de fusionar. Si no se arreglara, la 3.0 rechazaría textos que la 2.1.2 acepta, y sus firmas con ese carácter en un extremo saldrían como no válidas en la 2.1.2.

## R35-2. La regla general: sí, con límites

**Regla:** el oráculo de verdad es la 2.1.2 en Android. La JVM es su sustituto cómodo. Donde difieran en una función de la plataforma, manda Android.

**Límites:**
- Solo para funciones de la plataforma (espacios, Unicode, mayúsculas, formato, Base64 del sistema…). Nunca para primitivas criptográficas, que tienen sus vectores.
- Cada caso tiene que estar **medido en un emulador** (en el mínimo y en el más alto), no solo leído.
- Si pudo cambiar entre versiones, se lee además en los Android 8 a 12, porque de ahí vienen datos de la 2.x.
- Si las versiones de Android difieren entre sí, no hay «un Android». Se decide caso por caso, como con el NFC (R16-10, R25).
- Las excepciones frente a la JVM van en **una lista cerrada con nombre**, con la forma de la guarda 3. Cada una nueva vuelve a mí.

**Inventario, puerta del cierre de la parte 2:** qué funciones de la plataforma usa el oráculo en lo ya portado. Cada una lleva su comprobación en `ComprobarArt`, o su porqué. Este fallo salió por casualidad en la #198 y no debe repetirse así.

**Coste si me equivoco:** una excepción mal concedida haría pasar por «lo de Android» un fallo del núcleo. Lo evita exigir la medida en Android con cero excepciones.

## R35-3. CR-1: se arregla, en la ronda de la parte 2

**Se arregla.** No se acepta como riesgo con nombre, porque es un aviso de seguridad que se pierde en silencio, y lo causó el NFC de la parte 2.

- **Corrección de la premisa:** el peor caso no son 90 marcas. La bóveda puede venir de una 2.x en Android 8 por una copia, que es el camino que recomendamos (R34-4). El peor caso es la cifra de Android 8 de la tabla de R25. Sigue siendo muy raro.
- **Qué se hace:** en `checkIncomingCard`, un contacto cuya tarjeta no se lee entra solo en la comparación por nombre, con su título.
  - Da un resultado propio, sin huella guardada y con «Guardar como contacto nuevo» como única salida.
  - Si además hay un contacto legible con ese nombre, gana ese, que sí tiene huella.
- **Lo que queda como límite con nombre:** para un contacto ilegible no se comparan las claves. Se pierden «ya lo tienes», «comparte clave de cifrado» y el aviso por la misma Ed25519 con otro nombre. Leer las claves de una tarjeta ilegible pediría un segundo lector, más laxo, en el núcleo, y no compensa.
- **Efecto aceptado:** la tarjeta buena del mismo contacto, vuelta a enviar, también da el aviso. Es lo correcto, porque no se puede saber que es la misma.
- **También en esta ronda:**
  - el comentario de `crypto/pk/Card.kt:212-213`, con la excepción del NFC;
  - CR-6 (el KDoc de `senderOf`);
  - tests del resultado nuevo: el homónimo legible gana, un nombre vacío no coincide, la identidad propia va antes.
- **Abogado:** un visto bueno corto sobre el texto. Puede ir con el dictamen de R34-6.

**Coste si me equivoco:** un aviso de más en un caso rarísimo. Aceptarlo sin arreglar dejaría un «contacto nuevo» sin aviso justo donde la 2.1.2 avisaba.

## Revisión experto-seguridad-cripto

- U+180E no cambia qué bytes se autentican.
- En las firmas, la forma canónica ya quitaba espacios de los extremos; se añade uno invisible.
- CR-1: el aviso vuelve por el nombre. Las comprobaciones por clave de un contacto ilegible quedan como límite (`vault/Contacts.kt:228-250`, `:271-278`).

## Revisión Ingeniero Móvil Senior

- `Character.java` de Android 8.0, 13 y 16: líneas 6873 y 6964; 7047 y 7145; 11716 y 11813.
- La ficha de un contacto ilegible ya dice que se borre y se vuelva a añadir (`ui/screens/ContactDetailScreen.kt:115`).

## Revisión Doctor Rust PhD

- `nucleo/src/formato/texto.rs:20-34`: una unidad más en el `matches!`, y el comentario corregido.
- Sin `unsafe` ni dependencias. La lista, fijada por test.

## Textos para el Abogado Digital (revisión final)

Texto nuevo del aviso (propuesta):

> **Ya tienes un contacto con este nombre**
> Tu contacto «X» tiene guardada una tarjeta que esta versión de Clavero ya no puede leer, así que no se puede comparar con esta. Puede ser la suya, vuelta a enviar, o la de alguien que intenta hacerse pasar por él. Si la guardas, queda como un contacto nuevo. Comprueba la huella con él.

Lleva el mismo pie que el aviso de claves cambiadas.

## Para `progress.md`

- **R35-1 (director):** U+180E entra en `es_espacio`. Guardas: `ComprobarArt` igual que ART en las 65 536 unidades, sin excepciones, en API 33 y 36; la CI tiene que medir que la diferencia con la JVM es solo ese carácter, o vuelve al director; una constante de test con ese único valor, donde el núcleo dice «espacio» y la JVM «no»; la lista del núcleo fijada (29); los once casos como tests; el oráculo no se toca; el comentario de `texto.rs:17-19`, corregido. Leído por el director en AOSP 8.0, 13 y 16: igual en los tres.
- **R35-2:** regla general: el oráculo de verdad es la 2.1.2 en Android; donde la JVM difiera en una función de la plataforma, manda Android. Nunca en primitivas; cada caso medido en emulador (mínimo y más alto); excepciones en una lista cerrada con nombre; cada una nueva, al director. Inventario de las funciones de la plataforma que usa el oráculo, puerta del cierre de la parte 2.
- **R35-3:** CR-1 se arregla en la ronda de la parte 2. Un contacto ilegible entra en `checkIncomingCard` por su título, con un resultado propio sin huella y solo «Guardar como contacto nuevo»; un homónimo legible gana. Límite con nombre: no se comparan las claves de un contacto ilegible. El peor caso es la cifra de Android 8 de R25, no 90. Texto nuevo, al Abogado. De paso, `Card.kt:212-213` y CR-6.
