# El Abogado Digital: las copias dañadas en Android 13

**Veredicto.** Ninguna ley obliga expresamente a avisar. Aun así, **recomiendo mucho poner el aviso (b) ya**: el daño es previsible y grave, y avisar no cuesta nada. Ponerlo en **v2.1.2 y v2.1.3**, sin PR, y con un PR corto en la web. El texto (a) sí es **obligatorio** en la 3.0 por la regla de veracidad del proyecto: sin él, los pasos fallan. Decide y publica el dueño. Su decisión del 24-12 era sobre el soporte de la 2.x; esto es otra cosa, y el aviso no habla de soporte.

## 1. ¿Es obligatorio el aviso (b)?

| Norma | ¿Aplica? | Por qué |
|---|---|---|
| Directiva (UE) 2024/2853, productos defectuosos | No | Excluye el software libre suministrado fuera de una actividad comercial (art. 2.2). Publicarlo en un repositorio abierto no lo comercializa (considerando 14). Además, solo cubre productos introducidos después del **8-12-2026** (art. 2.1, corregido en el DOUE del 7-5-2026). Se transponía hasta el 9-12-2026 (art. 22); **no he podido confirmar si España lo ha hecho** |
| Reglamento (UE) 2024/2847, Ciberresiliencia | No | Exige «comercialización», es decir, una actividad comercial (art. 3). El administrador de software libre es una **persona jurídica** (art. 3), y el dueño es un particular. El art. 14 (avisos) se aplica desde el 11-9-2026 y el resto, en general, desde el 11-12-2027 (art. 71) |
| RGPD | No obliga a notificar | Clavero no recibe ni trata los datos de la bóveda: no hay responsable ni encargado que notifique |
| Código Civil, art. 1902 (daño por culpa o negligencia) | **Es el riesgo que queda** | No exige un aviso concreto. Pero quien conoce un defecto que puede hacer perder datos y calla lo tiene peor para defender su diligencia. Con una app gratuita el riesgo es bajo, no nulo |

**La exclusión de garantía ayuda, pero no resuelve el silencio.**
- La 2.x lleva Apache-2.0. Sus secciones 7 y 8 valen «salvo que lo exija la ley aplicable», y la 8 pone de ejemplo los actos deliberados y la negligencia grave.
- La GPL-3.0, secciones 15 a 17, tiene el mismo límite.
- En España no se puede renunciar por adelantado a reclamar por dolo (Código Civil, art. 1102).

**Regla de veracidad.** Las notas publicadas dicen «la 2.1.1 abre lo que escribe la 2.1.2» y «la 2.1.2 abre lo que escribe la 2.1.3». En Android 13 con adjuntos no es cierto. El aviso, puesto arriba, lo corrige.

## 2. Texto de (b), listo para pegar

Arriba del todo en las notas de `v2.1.2`:

> **⚠️ 27-12-2026. Si usas Android 13 y guardas adjuntos, comprueba tus copias**
>
> En las pruebas, hechas en emuladores, las copias `.sgbak` creadas en Android 13 de una bóveda con adjuntos salen dañadas. Clavero no avisa al crearlas y, al importarlas, las rechaza enteras. El código que lo causa está en las versiones de la 1.1.1 a la 2.1.3 y lo usan también las copias automáticas y las de antes de importar. **El fallo está en la copia: la bóveda del móvil sigue bien.** En Android 14, 15 y 16 no ha pasado. Android 8 a 12 no se ha probado.
>
> Qué hacer:
>
> 1. **No desinstales Clavero ni borres sus datos** hasta tener una copia comprobada.
> 2. Comprueba cada copia en Ajustes → «Comprobar una copia» (desde la 1.4.0). Sirve si dice «No se ha encontrado ningún problema». Hazlo también en Android 8 a 12.
> 3. Si sale dañada, guarda aparte los adjuntos: en cada entrada, «Guardar descifrado». **Quedan sin cifrar** donde los guardes, y también en la nube si esa carpeta se sincroniza. Bórralos cuando ya no los necesites.
> 4. Si tu móvil puede pasar a Android 14 o posterior, actualízalo, haz otra copia y compruébala.
> 5. Guarda en otra carpeta las copias antiguas que estén bien: la copia automática borra las más viejas. Si cambias la contraseña maestra, no pidas borrar las copias anteriores.
>
> El arreglo irá en la 3.0, que aún no ha salido.

**Qué cambia frente al Ruling:**
- Dice que se midió en emuladores y qué no se ha probado.
- Pone los adjuntos a salvo **antes** de actualizar Android.
- No promete el rescate, que aún no está hecho.

## 3. Dónde más

- **`v2.1.3`: sí, el mismo día.** Es la que GitHub marca como «Latest», así que es lo primero que se ve. Aunque es inmutable, GitHub deja editar sus notas (comprobado en su documentación). Arriba del todo:
  > **⚠️ Si usas Android 13 y guardas adjuntos, comprueba tus copias:** pueden salir dañadas. No desinstales Clavero antes de leer el aviso de las [notas de la 2.1.2](https://github.com/Egt17baa/Seguridad/releases/tag/v2.1.2).
- **La web: recomendable, con un PR corto a `gh-pages`.** Está publicada y en «¿Y si pierdo el móvil?» aconseja hacer copias (`docs/index.html`). Tras esa respuesta:
  > Si usas Android 13 y guardas adjuntos, comprueba cada copia: puede salir dañada. [Qué hacer](https://github.com/Egt17baa/Seguridad/releases/tag/v2.1.2).
- **El manual en PDF:** puede esperar a la 3.0. Hay que corregir «Con ella recuperas la bóveda» (`fuentes/manual/manual.html`, capítulo 6).
- **El README de `main`:** prescindible ahora; llega con el PR de la 3.0.
- **Google Play:** no me consta que la 2.x esté allí. Si lo está, hace falta otro aviso.

## 4. Texto de (a): los pasos para pasar a la 3.0

En el README y en las notas de `v3.0.0`, como paso 3 nuevo, entre los pasos 2 y 3 de hoy (`README.md:34-35`); los demás se renumeran:

> 3. **Comprueba cada copia en la app antigua**, en Ajustes → «Comprobar una copia». Si dice «No se ha encontrado ningún problema», sigue. En las pruebas, las copias hechas en **Android 13** de una bóveda **con adjuntos** salen dañadas, por un fallo de las versiones 1.1.1 a 2.1.3. La bóveda del móvil sigue bien. Si te pasa:
>    - Guarda antes los adjuntos desde la app antigua: en cada entrada, «Guardar descifrado». **Quedan sin cifrar** donde los guardes. Los de la papelera, restaurando antes su entrada.
>    - Si ese móvil puede pasar a Android 14 o posterior, actualízalo, haz otra copia y compruébala.
>    - Si no, importa esa copia en la 3.0. Te dirá qué adjuntos faltan y podrás importar lo demás. Después, vuelve a añadir los adjuntos.
>    - Cuando todo esté en la 3.0, borra los archivos sin cifrar.

**Condición:** el tercer punto solo se publica si la 3.23 bis está hecha y ha rescatado una copia real de la 2.1.2 de Android 13. Si no, se quita.

**Obligatorio también en `README.md:5`**, que dice «abre las copias y los archivos de antes». Añadir detrás:
> Excepción: las copias dañadas en Android 13 (paso 3 de [cómo pasar a la 3.0](#si-ya-usas-clavero-cómo-pasar-a-la-30)).

## 5. Política y ficha

- **`docs/privacidad.html`: nada que cambiar por esto.** Las líneas 45 a 47 y 49 dicen qué copias se hacen, dónde y que van cifradas. No prometen que se puedan restaurar. Siguen pendientes, por otros motivos, las líneas 45 y 46.
- **`docs/ficha-google-play.md`: nada obligatorio.** Las líneas 32, 56, 81, 83 y 118 describen funciones o aconsejan exportar. Describirá la 3.0, que lleva el arreglo.
- **`README.md:60`** («exportar e importar la bóveda con sus adjuntos») será cierto en la 3.0. En el de `main` (línea 31) hoy falla en Android 13.

## Qué no he podido verificar

- **Leído en la fuente oficial:** la Directiva, su corrección, el Reglamento de Ciberresiliencia y el RGPD. También las dos licencias, en el repositorio.
- **Código Civil:** el BOE no me sirvió el texto completo. Los arts. 1902 y 1102 los confirmo solo por una búsqueda en boe.es y de memoria.
- **El fallo:** no lo he reproducido. Uso los hechos del Ruling. Los nombres de los botones y los mensajes sí los he comprobado en `v2.1.2`.

## Para el dueño

1. ¿Pone el aviso (b) en las notas de `v2.1.2` y la línea en `v2.1.3`? Lo recomiendo, hoy mismo.
2. ¿Autoriza el PR corto de la web?

Además, puede avisar directamente a quien sepa que usa la app: es lo más eficaz y no deja nada escrito en público.

## Para `progress.md`

> **El Abogado, las copias dañadas en Android 13 (27-12-2026, R81 §5).** Ninguna norma obliga expresamente a avisar: la Directiva (UE) 2024/2853 excluye el software libre no comercial (art. 2.2), el Reglamento (UE) 2024/2847 exige actividad comercial y su administrador es una persona jurídica, y el RGPD no obliga a notificar. Queda el riesgo general de negligencia (Código Civil, art. 1902), que la exclusión de garantía no quita si se conoce el fallo y se calla. **(b) Muy recomendable y ya**, en `v2.1.2` y, con una línea, en `v2.1.3` (es «Latest» y sus notas se pueden editar), más un PR corto en la web; el manual, con la 3.0. **(a) Obligatorio en la 3.0** por veracidad: paso 3 nuevo del README y de las notas, y la excepción de `README.md:5`. La frase del rescate, solo con la 3.23 bis hecha y probada. Política y ficha, sin cambios por esto. Decide y publica el dueño. Sin verificar: la transposición española y el texto completo del Código Civil.
