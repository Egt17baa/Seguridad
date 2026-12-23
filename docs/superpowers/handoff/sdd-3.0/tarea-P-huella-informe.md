# 3.0, parte P: la huella de la clave nueva (R27-3, informe)

Encargo: `director-clave-nueva.md`, R27-3, y O-4 de `abogado-clave-nueva.md`. La huella nueva la dio el dueño el 23-12-2026: `45621da96189d23d3e6b25d16a24854f562ec99bd1a001255f21187cd77989d8`.

## Qué cambia

| Dónde | Qué |
|---|---|
| `UPLOAD_CERT_SHA256` (`build-apk.yml`), `scripts/publicar/bloque-notas.md`, las órdenes de `PUBLICAR.md` y del README | La nueva |
| `scripts/emulador/apk-2.1.2.sh` | La antigua, como `HUELLA_ANTIGUA_DE_SUBIDA`, con su comentario corregido. Nada más cambia en ese guion |
| `PUBLICAR.md` §1, README («Firma») y `SECURITY.md` | Las dos, cada una con sus versiones. `SECURITY.md`, con el texto de O-4 |
| `PublicarTest`, `WorkflowHardeningTest` | `OLD_UPLOAD_CERT`, y la CI no puede volver a pedir la antigua. Entera, la antigua solo puede estar en `apk-2.1.2.sh` de lo que hay en `scripts/` y `.github/` |

El paso de abrir la copia antes de cada versión (`PUBLICAR.md` §5) y los de cambiar la clave (§7, antes §4) están en el commit de P.10. `CLAUDE.md` no lleva la huella nueva: la pone el coordinador al unir la parte P.

## Pruebas

- **Rojo antes:** con los tests nuevos y la huella antigua en todas partes, 6 fallos de 39 en `WorkflowHardeningTest` y `PublicarTest`.
- **`app.seguridad.tools.*`:** 714 en verde, 0 fallos. La suite entera se pasó justo antes, con P.10 (`tarea-P.10-informe.md`): este commit solo cambia documentos, dos guiones o flujos, el bloque de las notas y sus tests.
- **Un APK firmado con la clave antigua de verdad:** `comprobar-firma.py` rechaza el `Clavero-v2.1.2.apk` publicado (suma `3ab35808…3dd4c`): «no es la clave de subida: la huella es 746398ea…, y se esperaba 45621da9…». Con la huella antigua, ese motivo desaparece y queda solo el del bloque de Google que llevaba la 2.1.2.
- **`ensayo-firma.sh`:** 15 casos, bien, con una clave de usar y tirar. La clave de usar y tirar y la de prueba se rechazan contra la huella nueva.

## Sin comprobar

- Que los secretos del entorno `firma` sean de esta clave: se ve en la primera firma. Si no lo son, `comprobar-firma` falla y no se publica nada.
- Que se hayan borrado los secretos antiguos y la prueba que da `VACIO`: son del dueño.

## Lo que queda

- La web y el manual enseñan la huella antigua (O-1 y O-4 del Abogado).
- El porqué del cambio (O-3) no está escrito en ningún documento: antes hay que borrar los secretos y revisar las ejecuciones que firmaron.

## Revisión experto-seguridad-cripto

- Una constante sin cambiar hace fallar la firma, nunca la deja pasar. La comparación es de las 64 cifras (`scripts/publicar/comprobar-firma.py`).
- La huella de prueba, la antigua y la nueva son tres constantes distintas, cada una con su nombre.

## Revisión Ingeniero Móvil Senior

- Un APK con la clave nueva y el mismo identificador no se instala encima de la 2.1.2. Con R28 se instala al lado; el identificador no se toca aquí.

## Revisión Doctor Rust PhD

Nada de Rust.

## Textos para el Abogado Digital (revisión final)

- README, «Huellas SHA-256 del certificado de firma», y `PUBLICAR.md` §1. `SECURITY.md` es O-4 literal, con la huella puesta.
