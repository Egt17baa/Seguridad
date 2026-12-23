# El director: D-1 y D-2 de la 2.2

22-12-2026. Solo lectura. He leído los dos puntos en el informe y en la revisión, y los cuatro sitios de la app que usan los flujos de archivos.

## R18-1. D-1: conforme, se deja lo de hoy

- **Mi dictamen citó mal el texto.** `contactCard()` solo da «La tarjeta guardada del contacto no se puede leer» si la entrada no es un contacto o no es Base64. Si la rechaza `parseCard`, sale el texto de `parseCard` (`vault/Contacts.kt:120-128`).
- **La ficha ya dice lo que hace falta:** «La tarjeta guardada de este contacto ya no se puede leer. Puedes borrarlo y volver a añadirlo.» (`ui/screens/ContactDetailScreen.kt:115`).
- **El test fija lo de hoy.** Sigue obligado a comprobar lo que pedía R16-1: la lista y la bóveda siguen bien, y la entrada no se borra ni cambia.
- **Coste si es un error:** ninguno, porque no cambia nada.

## R18-2. D-2: la diferencia 2 se amplía, con cuatro condiciones

**Qué hace la app con el archivo a medias.** Los cuatro sitios lo borran ante cualquier fallo, cancelación o `Error`:

| Operación | Salida | Qué hace si falla |
|---|---|---|
| Cifrar archivo | El documento elegido | `discardDocumentNow` y «No se pudo cifrar el archivo.» (`ui/screens/SecurityToolsScreen.kt:683-691`) |
| Descifrar archivo | Un temporal en la caché | `deleteNow(tmp)` y su error (`:726-737`). Al arrancar se borran los que queden (`Arranque.kt:25`) |
| Cifrar para un contacto | El documento elegido | `discardDocumentNow` y su error (`ui/screens/PkActionsScreen.kt:316-323`) |
| Abrir lo recibido | Una subcarpeta temporal | Se borra entera (`vault/PkActions.kt:573-576`), y también al arrancar y al bloquear |

Nadie llega a ver ese archivo. Lo único que cambia es cuántos bytes tuvo antes de borrarse.

**La diferencia 2 queda así:** «Si una operación con un archivo falla (un registro dañado, la entrada cortada o que falla, un error al escribir, una cancelación), en `.sgenc` y en los archivos para un contacto, al cifrar y al abrir, la salida a medias lleva los lotes enteros anteriores y nada del lote en curso. Quien llama la borra, como hoy. El error es el mismo.»

**Condiciones:**
1. **Nunca más que hoy.** La salida a medias nunca tiene más bytes que con la 2.1.2. Al abrir, nunca lleva un byte de un registro sin autenticar.
2. **Los lotes anteriores, exactos.** Un caso con varios lotes los exige completos (B-5 de la revisión), en la 2.5 y en la 2.12.
3. **El éxito no cambia.** Una salida que falla al escribir en cada límite de lote, en el `flush` o al cerrar da lo mismo que el oráculo. «Archivo cifrado y guardado.» no puede salir con un archivo incompleto (M-5 de la revisión).
4. **Ningún llamador nuevo sin borrar.** Las revisiones de la 2.5 y de la 2.12 citan con `archivo:línea` que los cuatro sitios siguen borrando la salida.

**Límite con nombre, igual que hoy:** si Android mata la app a mitad de cifrar, el documento elegido queda cortado. Con lotes queda con menos bytes, nunca con más.

**Coste si es un error:** ninguno para los datos, porque el archivo a medias se borra en los cuatro casos. Lo vigila la condición 3.

## Para `progress.md`

- Ruling (director, 22-12-2026, R18-1): D-1 de la 2.2, conforme. El texto de una tarjeta guardada que no se lee se queda como hoy: el de `parseCard`, o «La tarjeta guardada del contacto no se puede leer» si no es Base64. La ficha ya ofrece borrar el contacto y volver a añadirlo. El dictamen del plan citó mal ese texto. Coste si es un error: ninguno.
- Ruling (director, 22-12-2026, R18-2): la diferencia admitida 2 se amplía a todo fallo (registro dañado, entrada cortada o que falla, error al escribir, cancelación), en `.sgenc` y en los archivos para un contacto, al cifrar y al abrir. La salida a medias lleva los lotes enteros anteriores y nada del lote en curso. Condiciones: nunca más bytes que la 2.1.2 ni uno sin autenticar; un caso con varios lotes que los exija completos; los fallos de escritura, `flush` y cierre dan lo mismo que el oráculo; y las revisiones de la 2.5 y la 2.12 citan que los cuatro llamadores siguen borrando la salida. Coste si es un error: ninguno para los datos.
