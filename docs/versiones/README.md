# Las notas de cada versión

Cada versión lleva aquí sus notas, en `vX.Y.Z.md`, con el nombre exacto de su etiqueta. Son el texto que se publica en GitHub: el flujo les añade detrás `scripts/publicar/bloque-notas.md`, con la licencia, el código fuente, la huella del certificado y las sumas. No hay que escribir nada de eso en las notas.

**Antes de la etiqueta.** Las notas van dentro de ella, así que después ya no se pueden corregir en el repositorio:

1. Escribe `docs/versiones/vX.Y.Z.md` en la rama de la versión.
2. Que lo revise el Abogado Digital.
3. `NotasDeVersionTest` lo comprueba en la CI, ya con el bloque detrás. Sin ese archivo, `puerta` no deja pasar la etiqueta y no se pide la firma.

**Qué dicen:**

- lo que cambia para quien usa la app, en frases cortas, y lo que tiene que hacer antes de actualizar, si hay algo;
- solo cosas que el código hace. Nada de «seguro», «garantiza» ni las demás palabras que rechaza el test;
- ninguna otra app, salvo para decir qué formato se lee, y entonces con la línea «Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.»;
- ningún hueco entre llaves ni nada por terminar.

No hay que poner el título: es «Clavero X.Y.Z» y lo escribe el flujo.

## Textos listos

Se copian tal cual. Los revisó el Abogado Digital el 22-12-2026.

**Lo reproducible y la atestación,** solo si se quiere:

> La CI compila dos veces el APK sin firmar, la segunda desde el archivo de fuentes y en otra carpeta, y no sigue si no salen idénticos. El APK publicado es ese, con la firma añadida. Para repetirlo, compila el archivo de fuentes y compáralo con `scripts/publicar/comprobar-firma.py`.
>
> GitHub genera una atestación de cada *release* inmutable, con su etiqueta, su commit y sus archivos. Dice qué se publicó y que no ha cambiado; no dice que la app no tenga fallos.

**La consulta a Have I Been Pwned,** siempre que las notas la nombren:

> La app solo se conecta a internet si pulsas «¿Filtrada?» o «Comprobar filtraciones de los accesos». Envía a Have I Been Pwned (api.pwnedpasswords.com) los 5 primeros caracteres de la huella SHA-1 de cada contraseña, nunca la contraseña. Ese servicio ve además tu dirección IP y el nombre y la versión de la app.
