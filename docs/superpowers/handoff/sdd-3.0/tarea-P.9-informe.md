# 3.0, tarea P.9: los avisos de cada semana (informe)

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, «Tarea P.9».

## Qué hay

| Pieza | Qué hace |
|---|---|
| `scripts/avisos-osv.py` | Pregunta a OSV por cada módulo de los dos `verification-metadata.xml` (411) y por cada acción de los flujos (4), por nombre y versión. Sale 1 con un aviso no aceptado, uno caducado, uno aceptado para más de 180 días o uno que ya no corresponde a nada; 2 si no pudo preguntar o no entendió la respuesta |
| `config/avisos-aceptados.txt` | Los 9 avisos aceptados, con su motivo y caducidad el 21-6-2027 |
| `avisos.yml`, trabajo `osv` | El *checkout* fijado y `python3 -I scripts/avisos-osv.py`. Sin secretos ni permisos de escritura, 15 minutos como mucho |
| `scripts/test_avisos_osv.py` y `AvisosOsvTest` | 69 tests con respuestas grabadas, y la prueba de que sin red sale 2 |

**De dónde sale:** `scripts/gradle-advisories.py` y su test, de EgtKorin, commit `093ad8b6eb1f867de06cebe40409fb6b3ce385061f3e31aecc8863b0b66810d3` (en su rama de trabajo; en su `main` aún no están). Mismo titular y misma licencia; la cabecera es la misma y no traen nada de terceros. Cambian las rutas, que lee dos listas de módulos, el tope de 180 días y su nombre en la petición.

## Lo que ha encontrado

1. **Un aviso que no estaba en la lista: GHSA-cggx-vw4r-j93f** (CVE-2026-12860, alta), `bcprov-jdk18on` 1.80.2, arreglado en la 1.85: al verificar una firma RSA PKCS#1 no mira los dos últimos bytes del *hash*. **Aceptado, y conviene que la revisión lo confirme.** Lo que he mirado:
   - es la copia que trae AGP para compilar; el APK lleva la 1.87;
   - busqué quién usa Bouncy Castle en los 158 `.jar` de la compilación que hay en la caché de esta máquina: solo `KeystoreHelper` de AGP, que crea almacenes de claves, y dos tareas PGP del plugin de Kotlin que aquí no se ejecutan. Ninguno verifica firmas RSA;
   - `apksigner`, que firma y verifica el APK, no lleva Bouncy Castle;
   - Gradle no comprueba firmas de las dependencias (`verify-signatures` es `false`): compara sumas SHA-256.
2. **Las acciones decían solo `# v4`.** Con eso no se puede comparar, y un aviso de `download-artifact` anterior a la 4.1.3 (GHSA-cxww-7g56-2vh6) contaba como nuestro. Sus SHA son los de `v4.3.0` y `v4.6.2` (mirado en las etiquetas de los dos repositorios), así que no nos afecta. He puesto la versión entera en los comentarios de `build-apk.yml`, sin aceptar el aviso, y un test exige que cada acción la lleve. Las cuatro acciones coinciden con su etiqueta.

Los otros 8 son los de `dependencias-parte-1.md` §8 y siguen todos.

## Cambios sobre el plan

- El test de Python, `AvisosOsvTest` y el tope de 180 días en el propio guion no estaban.
- `build-apk.yml` cambia solo en los comentarios de versión.
- La frase de `avisos.yml` del README ya cuenta el trabajo `osv`; la de `PUBLICAR.md` queda para P.10.

## Pruebas

- **Rojo antes:** con los tests nuevos y el código de antes, 5 fallos de 30 en `WorkflowHardeningTest` y `AvisosOsvTest`.
- **Aquí, contra OSV de verdad (23-12-2026):** 9 avisos, todos aceptados, salida 0. Sin la lista, salida 1.
- **`app.seguridad.tools.*`:** 700 en verde, 0 fallos (23-12-2026).
- La suite entera se deja para la ronda de P.8, como pide el encargo.

## Límites

- El trabajo no corre hasta que `avisos.yml` esté en `main`: se lanza a mano el día de la fusión.
- El guion se fía del comentario de versión de cada acción: no comprueba que el SHA sea esa etiqueta.
- Un aviso nuevo pone en rojo el trabajo de la semana, no la CI de cada *push*: no para una versión por sí solo.
- Los mensajes del guion están en inglés, como en EgtKorin.

## Revisión experto-seguridad-cripto

- **Falla cerrado:** sin red, con una respuesta rara o con un archivo ilegible sale 2.
- **Lo que sale de la CI:** nombres y versiones públicos, a `api.osv.dev`. La app no cambia: sigue sin más red que la de siempre.
- **Texto de fuera:** lo que llega de OSV se escribe sin caracteres de control, así que no puede dar órdenes al registro de la CI.
- **Los aceptados** son todos de herramientas de compilación y caducan.

## Revisión Ingeniero Móvil Senior

- Ninguno de los módulos con aviso va en el APK. No cambia ninguna dependencia ni la compilación.

## Revisión Doctor Rust PhD

- No toca `nucleo/`. El trabajo `avisos` (`cargo-deny` y `cargo-audit`) sigue igual.

## Textos para el Abogado Digital (revisión final)

- La frase nueva del README sobre `osv`, y los motivos de `config/avisos-aceptados.txt`.
