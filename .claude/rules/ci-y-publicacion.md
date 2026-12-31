---
paths:
  - ".github/**"
  - "scripts/**"
  - "*.gradle.kts"
  - "app/build.gradle.kts"
  - "jvm-check/**"
  - "gradle/**"
  - "docs/PUBLICAR*.md"
  - "app/*.pro"
---

# La CI, la compilación, la firma y la publicación

**Skills:** `experto-seguridad-cripto` (`references/auditoria.md`): cadena de suministro, secretos y permisos de los flujos. `desarrollo-movil-senior` si cambia Gradle.

- `main` está protegida: todo cambio entra por un PR, con `build`, `jvm-check` y `nucleo` en verde.

## La firma y las versiones

- **Firma en CI (opción A):** desde la 3.0 (parte P), solo el trabajo `firma` ve la clave, en el entorno `firma` y sin compilar nada, con una etiqueta `v*` empujada o a mano desde `main` (hasta la 2.1.3, `build-firma` y `play-bundle`). `publicar` publica la *release*, solo con una etiqueta, en el entorno `publicacion`, sin secretos y sin vuelta atrás. Nadie crea una *release* en la web. Un push a `main` solo compila con la clave de prueba. La huella del certificado de subida se comprueba siempre (desde la 3.0, `45621da9…7989d8`, `docs/PUBLICAR.md` §1; hasta la 2.1.3, `746398ea…9df9e`).
- **Publicación:** «No recoge ni comparte datos» en Google Play; desarrollador «Egt17baa»; nunca donaciones; fuera de Francia (con ultramar), Rusia y Bielorrusia.
- **Prueba del APK firmado:** se fusiona en `main` sin etiqueta; el dueño lanza Actions → Build APK → Run workflow desde `main`, aprueba `firma` y descarga el artefacto `Clavero-apk`. Los arreglos van de la rama a `main`. La etiqueta de la versión (`v1.3.0`, `v1.3.1`) solo cuando la prueba esté bien.
- **Protección de `main`:** el dueño la pone justo después de la fusión y antes de la etiqueta, con la lista «Entorno de firma» del README.
- **Fusiones con el botón de GitHub:** firman con el correo de la cuenta del dueño. Las de los PR #9 a #14 llevan su correo personal; desde el 3-11-2026 la cuenta lo tiene privado, así que las siguientes usan la dirección `noreply` de GitHub. El 10-11-2026, con su permiso, el historial se reescribió y esas seis fusiones llevan ya su dirección `noreply` (regla «Privacidad del dueño», en `CLAUDE.md`).

## La compilación

- **Cada subida de `targetSdk`:** se repite en el móvil «¿Filtrada?» y «Comprobar filtraciones» con red. La segunda validación TLS de CRY-B01 no recibe el OCSP grapado ni las SCT de la extensión TLS, y podría rechazar de más si Android llega a exigir Certificate Transparency (N-04).
- **AGP 9.5.0 (R28):** se queda en 9.5.0 aunque haya salido la 9.5.1. EPL-2.0 (JUnit Platform) y las partes GPL-CE/LGPL de R8 son solo de compilación y no van en el APK.
- **jvm-check (R29):** siempre con el wrapper, `./gradlew -p jvm-check test` (Gradle 9.9); un Gradle 8 instalado falla la verificación de dependencias, y las sumas `-gradle813` no se vuelven a añadir.
- **Los avisos de R8 sobre los metadatos de Kotlin:** resueltos en la 1.4.0 con AGP 9.5.0 y su R8 9.5.28 (tarea 11: de 78 avisos a 0). En la 1.3.1 se había probado a fijar el R8 9.1.31 y el dueño lo quitó (`94ddb7f`).
- **B-2 (dueño, 21-11-2026):** `android:taskAffinity=""` solo en `MainActivity`; es la única diferencia aceptada del manifiesto frente a la 1.4.3 (además de `versionName` y, en el APK firmado, el `versionCode` de la CI); `check-manifest.sh` la exige.

## Riesgos con nombre y pendientes del dueño

- **Riesgos con nombre aceptados:** C-2 (dos asuntos de commits nombran un modelo; arreglarlo exige *force push*, dueño 20-11-2026), **C-3**, cerrado (los cuatro `SEGURIDAD_*` del repositorio, los de la clave antigua, se borraron el 23-12-2026, `docs/PUBLICAR.md` §1; los de la nueva van solo al entorno `firma`, justo antes de la primera firma, y el dueño no aprueba ninguna firma que no haya lanzado él), C-6 (sin `networkSecurityConfig` propio) y las filas 51, 54, 57, 58, 62, 67, 69, 83 y 104 de `pendientes.md` (la tabla de la §6 de la auditoría de la 2.0).
- Los pendientes del dueño: `docs/PUBLICAR.md` §5 y §9 y README, «Entorno de firma»; la lista entera, en la copia de la que habla `docs/agents/CURRENT.md`.
