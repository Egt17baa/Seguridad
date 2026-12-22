# El director: el cierre de la parte 1

22-12-2026. Solo lectura: he leído los seis puntos en el repositorio y no he ejecutado nada.

**Aprobado.** La parte 1 queda cerrada en `cff93244`, en la rama y sin PR.

## Lo comprobado

- **El código es el de `708b55e4`.** `git diff --stat 708b55e4..cff93244` solo trae `CLAUDE.md` y documentos.
- **La ronda:** el informe ya tiene las cifras (app 3 134, `jvm-check` 2 999, núcleo 87; 0 fallos).
- **Los tres repasos, aprobados.** El de la zona 2 trae la matriz de R14-31 entera y el test que impide otra escritura del archivo.
- **Z2R-1 va bien a la parte 3.** Pide tres escrituras fallidas y un bloqueo a mitad, y no pierde datos: no cumple R14-35 para reabrir. Está en su lista del plan general (`:367`).
- **El Abogado:** visto bueno al delta. Sus literales están en el código, también el del diálogo del paso a v4 (`ui/screens/VaultUpgrade.kt:79`, `:204`).
- **`security-review` corrió como skill,** sobre `0df4ac9f..dd966724`, sin hallazgos. La referencia `origin/HEAD` ya no está.
- **La CI #175,** en verde sobre `cff93244`, según el registro. El 429 de Maven Central del primer intento es de la red, no del código.

## Dos límites que acepto

- En `security-review`, la refutación la hizo el mismo revisor y no leyó los tests cambiados. Basta para la parte: la skill vuelve a correr sobre todo el diff en el PR final (R6-12).
- En el árbol hay cambios sin confirmar de la tarea S (`build-apk.yml`, `scripts/emulador/`). No son del cierre y no entran en él.

## Las dos dudas de los planes

- **a) Vale, y es mejor.** El SHA-256 del APK sin firmar sale en el resumen de `build`, y el dueño lo compara con el de la ejecución que probó antes de aprobar `firma`. Si coincide, el firmado es el mismo, porque el ensayo comprueba que firmar dos veces da el mismo archivo. El SHA-256 del firmado sigue saliendo en `comprobar-firma`.
- **b) Vale.** `arrancar.sh` es del 0 bis desde S, y `fa0-08.sh` de P, solo para P.2.

## Revisión experto-seguridad-cripto

Ninguna primitiva ni formato cambia tras `708b55e4`. La copia de antes de la 3.0 sale de la misma foto que sus adjuntos (`vault/VaultStore.kt:1092-1110`), salvo en Z2R-1.

## Revisión Ingeniero Móvil Senior

La suite y la CI corrieron sobre el código final. Sigue sin medirse nada en un móvil ni en arm64 real: es puerta de la etiqueta (R6-12).

## Revisión Doctor Rust PhD

`nucleo`, con el paso nuevo de Miri, está en verde en la #175. CS-1 queda sin medir en ART, como límite con nombre.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Para su revisión final quedan la lista del §8 de su dictamen y la adenda.

## Para `progress.md`

- Ruling (director, 22-12-2026): **la parte 1 de la 3.0 queda cerrada** en la rama, sin PR, en `cff93244` (el código es el de `708b55e4`), con la CI #175 en verde. Hechos: la revisión de la rama, `code-review`, `security-review` (como skill, sin hallazgos), la auditoría en tres zonas con su ronda y sus tres repasos aprobados, el Abogado sobre los textos de la parte y su delta, y la pasada de documentos. Sin Críticos, Altos ni Importantes abiertos.
- Pasan con nombre a las listas del plan general, que son puerta de cada cierre: Z2R-1, lo que ven las pantallas al guardar sin memoria, el `renameTo` de `keepAside`, `NUCLEO_INTERNO` y el borrado de la pila (parte 3). Siguen como límites con nombre: FA0-10 sin medir en arm64, armv7 y Android 8 a 15; CS-1 sin medir en ART; la refutación de `security-review` por un solo revisor.
- Sigue (R6-13 y R15-7): la tarea común S, y después la parte P en su árbol y la 0 bis en la línea principal.
- Planes: a) el SHA-256 del APK sin firmar, en el resumen de `build`, para comparar antes de aprobar `firma`; el del firmado, en `comprobar-firma`. b) `arrancar.sh` es del 0 bis desde S; `fa0-08.sh`, de P para P.2.
