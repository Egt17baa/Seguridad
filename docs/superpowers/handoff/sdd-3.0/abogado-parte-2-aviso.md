# El Abogado Digital: el aviso de «Añadir contacto» y la frase de R25-2

**Veredicto: las dos cosas, con el texto cambiado.** Los dos cambios son obligatorios por la regla de veracidad. Solo lectura, sobre la línea principal; no he ejecutado nada.

## 1. El aviso de «Añadir contacto» (R35-3)

**El texto propuesto no vale tal cual:**

- **«Ya no puede leer»** da por hecho que antes se leía. Una tarjeta dañada o fabricada, llegada en una copia, puede no haberse leído nunca.
- **«Esta versión de Clavero»** culpa a la versión, y la causa puede ser otra.
- **Faltan posibilidades.** Solo se compara el nombre, así que puede ser otra persona que se llama igual. El aviso «Esta tarjeta lleva tu nombre» ya lo dice.
- **«Por él» y «con él»** suponen el género. «Esa persona» lo evita.

**O-1. Texto del aviso:**

> **Ya tienes un contacto con este nombre**
>
> Clavero no puede leer la tarjeta guardada de tu contacto «X», así que no puede compararla con esta. Esta puede ser de la misma persona, de otra que se llama igual o de alguien que intenta hacerse pasar por ella. Si la guardas, queda como un contacto nuevo. Compara su huella con esa persona.

- El botón, «Guardar como contacto nuevo», y el pie, el de las claves cambiadas (`savedAsNewFooter`), valen sin cambios.
- «X» es el nombre guardado, por `plainReportText`, como en los otros avisos.
- La pantalla solo enseña la huella de la tarjeta que llega. «Compara su huella» es cierto; «las dos huellas» no lo sería.

**R-1 (recomendado).** Al final del texto, para que no queden dos contactos iguales:

> Si es la misma persona, después puedes borrar el contacto antiguo.

Encaja con lo que ya dice la ficha de ese contacto (`ContactDetailScreen.kt:115`), que no cambia.

## 2. La frase de R25-2

Quien se quede con la 2.1.2 también tiene arreglo: quitar esos caracteres. En la 2.1.2 se puede cambiar el nombre de la identidad (`IdentityScreen.kt`), y la tarjeta se hace de nuevo con él. Repetirlo con los mismos caracteres y en el mismo móvil no arregla nada (R25-2).

**O-2. README.** En el párrafo de O-1 de `abogado-2.9-nfc.md`, la última frase, «Este segundo caso se arregla con la 3.0…», pasa a ser:

> Este segundo caso lo arregla quien lo creó. Con la 3.0, que necesita Android 13 o posterior, basta con firmar otra vez el texto o dar de nuevo la tarjeta. Si sigue con la 2.1.2, antes tiene que quitar esos caracteres del texto o de su nombre; si no, volverá a pasar.

**O-3. Notas de la 3.0.** En el primer punto de O-2 del mismo dictamen, la última frase, «Se arregla cuando esa persona…», pasa a ser:

> Lo arregla esa persona: con la 3.0 (Android 13 o posterior), firmando otra vez el texto o dándote de nuevo su tarjeta. Si sigue con la 2.1.2, antes tiene que quitar esos caracteres del texto o de su nombre.

El resto de los dos textos se queda igual. No se escribe «actualiza Clavero»: la 3.0 no se instala encima de la 2.1.2.

## Sin comprobar

- Que quitar los caracteres baste en un móvil antiguo: lo deduzco de R25-2, no está medido.
- El aviso en pantalla: el resultado nuevo aún no está en el código que he leído.

## Para `progress.md`

> **El Abogado, el aviso de R35-3 y la frase de R25-2 (23-12-2026): visto bueno con el texto cambiado.** O-1: el aviso dice que Clavero no puede leer la tarjeta guardada, sin «ya no» ni «esta versión», y nombra tres posibilidades (la misma persona, otra que se llama igual o alguien que se hace pasar por ella), sin suponer el género; mismo botón y mismo pie. R-1, recomendado: que después se puede borrar el contacto antiguo. O-2 y O-3: el caso del NFC lo arregla quien lo creó, con la 3.0 (Android 13 o posterior) o, si sigue con la 2.1.2, quitando esos caracteres del texto o de su nombre; sustituyen a la última frase de cada texto de `abogado-2.9-nfc.md` y entran con el commit de `minSdk = 33`. No se escribe «actualiza Clavero». Los demás textos de la parte 2 llegan con el cierre de las auditorías.
