# 3.0, tarea S: lo que se puede probar en el emulador de Google

Ejecución #176 de la CI (`51076978348`, sobre `9e7a8555`, 22-12-2026). Trabajo `emulador-campo`, en verde.

**La máquina:** imagen `system-images;android-36;google_apis;x86_64` r7, Android 16 (API 36), `userdebug`; emulador 37.3.10 y adb 37.0.3. Arrancó en 49 s, con `adb root` y páginas de 4 096 bytes. La sonda tardó 191 s y el trabajo entero, cinco minutos y medio. Disco libre: 87 895 MB al principio y 81 333 MB al final.

## Las siete respuestas

| | Respuesta | Límite |
|---|---|---|
| **S1** | **Sí.** Gboard 15.1.08.726012951-preload-x86_64 y TalkBack 16.0.0.738667889 | Son las versiones de la r7. La imagen se baja en cada ejecución: otra revisión puede traer otras |
| **S2** | **Sí.** Gboard es el teclado puesto. Clavero pide `inputType=0x81` e `imeOptions=0x3000006`: no aprender (`0x1000000`), no pasar a pantalla completa (`0x2000000`) y la acción «Hecho» (`6`) | Es lo que Clavero pide, no lo que Gboard hace con ello |
| **S3** | **Sí.** 140 nodos de Gboard, con la «q»; la tecla de borrar se llama «Delete» | Con el sistema en inglés. Se han visto las teclas; no se ha tocado ninguna |
| **S4** | **No.** En español, ninguna tecla se llama «ñ», y tampoco se ve al mantener la «n» | La causa no se sabe (abajo) |
| **S5** | **Sí.** TalkBack se conecta y se apaga. Al encenderlo sale la pregunta de un permiso | No se sabe qué permiso es ni si, contestado, sale otra pantalla. Visto con `dumpsys`, sin escribir nada |
| **S6** | **Sí.** 10 eventos al abrir Ajustes, 9 de ellos de Ajustes | No dice nada de los eventos de una ventana marcada como sensible, que es la de Clavero |
| **S7** | **Sí.** `com.google.android.documentsui` se abre desde Clavero, se lee (41 nodos) y Atrás vuelve | Es el selector de abrir un archivo. No se ha probado el de guardar, ni elegir una carpeta, ni dar su permiso |

Los controles de S3 y S7 pasaron: antes de tocar no había ningún nodo de Gboard ni del selector.

La sonda que corrió tenía los defectos M-1 a M-4 de `tarea-S-revision.md`. **Ninguno cambia estas respuestas:** M-1 a M-3 afectan a «no» de S3 y S7 y a una coletilla de S5, y aquí S3 y S7 dieron «sí» y S5 vio la pregunta. M-4 necesita que Clavero no llegue a su primera pantalla, y llegó.

## S4: qué se sabe y qué no

**Descartado, por el camino que siguió el guion para dar ese texto:**
- que Android no se reiniciara o no quedara en español (`am get-config`);
- que Gboard no estuviera puesto, o que sus teclas no se leyeran: se encontró la «n».

**Poco probable:** que la pulsación fuera corta. Se mantuvo mientras se intentaban cuatro volcados, con un segundo antes de cada uno.

**No se puede saber con lo que hay en el registro:**
1. que Gboard siga con la disposición inglesa, aunque el sistema esté en español;
2. que la disposición sea la española y la tecla tenga otro nombre, por ejemplo «eñe»;
3. que la ventana de la pulsación larga no salga en el volcado, o que los cuatro volcados fallaran, que ese texto no distinguía.

El guion ya añade a la línea lo que los separa, sin volcar la pantalla:
- cuántas teclas tiene la fila de la «a» y cómo se llama la última: 9 y «l» es la disposición inglesa; 10, la española, y sale el nombre;
- cómo se llama la de borrar, que dice el idioma de los textos de Gboard;
- cuántos nodos había antes y con la «n» mantenida, y en cuántas lecturas.

El idioma que Gboard tiene activo no sale: no he encontrado en `dumpsys input_method` un dato fiable que lo diga.

**No hace falta lanzar la CI solo para esto.** Saldrá en la siguiente ejecución a mano.

## Qué cambia en las tareas

| Tarea | Qué cambia |
|---|---|
| **0b.6** | Nada. La «ñ» y los acentos se prueban ahí, con el teclado de prueba |
| **0b.7** (B5, Gboard) | Se tocan las teclas por su nombre con `tecla`; no hace falta calcular posiciones. La de borrar es «Delete» en inglés: mejor buscarla con `emulador.py borrar`. **La «ñ» con Gboard queda sin probar, con nombre,** como dice la tabla de la tarea S: B5 se mide con letras, cifras, borrar y pegar. Si la siguiente ejecución dice que la tecla está con otro nombre, vuelve a B5 |
| **0b.7** (B2, R-24) | Los valores del campo de hoy ya se ven con Gboard: son la referencia para el propio |
| **0b.8** (B8, TalkBack) | **Hay que quitar la pregunta del permiso antes de medir:** si se queda encima, tiene el foco y el teclado de prueba no escribe en el campo. Propuesta, sin probar: mirar con `dumpsys package` qué permiso le falta a TalkBack y dárselo con `pm grant` antes de encenderlo; después, comprobar con `dumpsys window` que el foco es de la variante. Si no lo es, la medida no vale |
| **0b.8** (eventos) | `uiautomator events` funciona. Falta saber si ve los de una ventana sensible: su control es «Buscar», como ya dice el plan |
| **0b.10** | Nada. Es otra imagen (Android 9) y esta sonda no dice nada de ella |
| **P.1** | Su requisito se cumple: la imagen arranca, `adb root` funciona y el selector se abre y se lee. Falta por ver, ya en P.1, el selector de carpetas (casos A y B), con su permiso, y el de guardar |

El veredicto del 0 bis no cambia por S4. B5 pide la «ñ»: que se dé por bueno sin ella tiene que quedar escrito en `0bis-medidas.md`.
