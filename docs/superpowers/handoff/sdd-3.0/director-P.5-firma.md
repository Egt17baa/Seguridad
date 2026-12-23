# El director: P.5, la firma

23-12-2026. Solo lectura. He leído el flujo tal como queda en `3bb5d543` (los trabajos `build`, `ensayo-firma`, `firma`, `comprobar-firma` y `release-apk`), `firmar.sh` y `comprobar-firma.py` enteros, y la revisión. No he ejecutado nada.

## R20-1. El diseño de P.5: aprobado, con la ronda encargada

**Lo que he visto yo en el flujo:**
- `firma` no compila nada. Solo el paso `Sign` recibe los cuatro secretos, y solo ejecuta `firmar.sh`.
- El APK llega a una carpeta fuera del *checkout*, y se compara con la suma que dio `build` antes de firmar.
- `firmar.sh` no pasa ninguna contraseña por argumentos. Borra el almacén al salir, y el flujo lo borra otra vez.
- `comprobar-firma` no tiene secretos y exige solo v2, un firmante y la huella de siempre.

**Lo que falta para cerrarla:**
1. La ronda (M-1, M-2, B-1, B-2, B-4, B-5, B-6 e I-1), con su repaso por el mismo revisor.
2. Una ejecución a mano de la CI en la rama de P, con `build` y `ensayo-firma` en verde después de la ronda.
3. B-3 e I-3 quedan escritos en P.8, como puerta de su cierre.

**Límite con nombre:** la firma con la clave de verdad no se ha ejecutado nunca con este flujo. La primera vez será la ejecución a mano desde `main`, con P cerrada.

**Coste si es un error:** un fallo del flujo nuevo se vería en esa primera firma, antes de cualquier etiqueta.

## R20-2. C-3: el orden del revisor vale, con una regla y dos cambios

**La regla que manda:** los secretos del repositorio no se borran hasta que una copia en manos del dueño haya hecho una firma de verdad con la huella `746398ea…9df9e`. Los secretos de GitHub no se pueden leer ni copiar, así que pasarlos al entorno `firma` exige tener los valores.

**Cambios al orden:**
1. **Hay dos caminos, según lo que tenga el dueño.**
   - Con ordenador y el SDK: los siete pasos del revisor. C-3 se cierra sin esperar a P.
   - Sin el SDK: recuperar la copia, ponerla en el entorno `firma`, esperar a la primera firma desde `main` (paso 6) y borrar después (paso 5). El secreto del entorno gana al del repositorio, así que esa firma prueba la copia nueva y la vieja queda de reserva. C-3 sigue abierto hasta entonces.
2. **Fuera «cambiar la clave» como paso automático.** Cambiarla obliga a todos los usuarios a desinstalar. Si aparece una ejecución que el dueño no reconoce, es una decisión suya, con ese coste delante. El paso es mirar la lista de ejecuciones de Actions.

**Cuándo se le pide:** ahora, pero solo una pregunta, que puede contestar desde el móvil. Los pasos, cuando esté ante un ordenador. Texto:

> «Una pregunta, sin hacer nada todavía: ¿tienes fuera de GitHub el archivo de la clave de firma (el `.jks`) y sus dos contraseñas? Contesta "sí", "no" o "el archivo sí, la contraseña no". Mientras tanto, no borres ningún secreto ni apruebes ninguna firma.»

**Si contesta que no tiene la contraseña,** vuelve a mí. Los secretos de GitHub serían la única copia que funciona. C-3 seguiría aceptado y habría que decidir aparte, con él, si se saca una copia cifrada para él.

**Coste si es un error:** borrar los secretos sin una copia probada deja Clavero sin su clave, y la siguiente versión no se instalaría encima de la anterior. Por eso manda la regla.

## R20-3. I-2 se queda como límite con nombre

P.5 protege la clave, no el contenido. Un complemento de Gradle hostil puede cambiar el APK antes de firmarlo, y las comprobaciones de `build` corren en su misma máquina.

**Lo que lo reduce:**
- Las sumas SHA-256 de cada complemento y dependencia, que no se pueden apagar tras B-5. Un cambio en ellas se revisa como cambio de seguridad.
- La compilación reproducible de P.6, que ve una alteración que no se repite, aunque no un complemento hostil fijo.
- El SHA-256 del APK sin firmar en el resumen, que el dueño compara con el que probó.
- Que cualquiera puede recompilar y comparar con lo publicado.
- **Nuevo, para P.8:** repetir `check-manifest.sh` en `comprobar-firma`, que no tiene Gradle, sobre el APK firmado. Solo si le bastan las herramientas que ese trabajo ya instala. Si no, se apunta y no se hace.

**Lo que no lo ve nada:** código cambiado dentro del APK por una dependencia ya fijada con su suma. Se dice así en el README, en P.10.

## Revisión experto-seguridad-cripto

- La clave entra en un solo paso (`build-apk.yml`, trabajo `firma`, paso `Sign`) y el almacén vive en una carpeta de `mktemp` con 0600 (`scripts/publicar/firmar.sh:27-31`).
- C-3 es anterior a P.5 y sigue siendo el riesgo mayor.

## Revisión Ingeniero Móvil Senior

- Solo v2, como todo lo publicado, y alineado a 16 KB (`scripts/publicar/comprobar-firma.py:97-110`).
- `release-apk` aún descarga `Clavero-apk` sin compararlo: es B-3, de P.8.

## Revisión Doctor Rust PhD

Nada de Rust en estos commits. `firma` no usa `cargo`.

## Textos para el Abogado Digital (revisión final)

- La pregunta al dueño de R20-2.
- La frase del README sobre lo que I-2 no ve (P.10).
- «Es el APK sin firmar más una firma v2» solo es exacta cuando B-1 esté arreglado.

## Para `progress.md`

- Ruling (director, 23-12-2026, R20-1): **P.5, aprobada con la ronda encargada** (M-1, M-2, B-1, B-2, B-4, B-5, B-6 e I-1). Se cierra con su repaso y con una ejecución a mano de la CI en la rama de P, con `build` y `ensayo-firma` en verde. B-3 e I-3, a P.8, como puerta. Límite con nombre: la firma con la clave de verdad no se ha ejecutado con este flujo hasta la primera ejecución a mano desde `main`.
- Ruling (director, 23-12-2026, R20-2): C-3. Los secretos del repositorio no se borran hasta que una copia del dueño haya hecho una firma de verdad con la huella de siempre. Dos caminos: con el SDK, los siete pasos del revisor, sin esperar a P; sin él, la copia al entorno `firma`, la primera firma desde `main` y después el borrado. «Cambiar la clave» no es un paso automático. Al dueño se le hace ahora una sola pregunta: si tiene fuera de GitHub el `.jks` y sus dos contraseñas. Si no tiene la contraseña, vuelve al director.
- Ruling (director, 23-12-2026, R20-3): I-2 (un complemento hostil puede cambiar el APK antes de firmarlo) queda como límite con nombre. Lo reducen las sumas, la compilación reproducible, el SHA-256 del APK sin firmar y que cualquiera puede recompilar. Para P.8: repetir `check-manifest.sh` en `comprobar-firma` si le bastan sus herramientas. El README dice en P.10 lo que nada ve.
