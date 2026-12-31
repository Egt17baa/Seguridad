---
paths:
  - "README.md"
  - "SECURITY.md"
  - "NOTICE"
  - "LICENSE*"
  - "LICENSES/**"
  - "docs/*.html"
  - "docs/ficha-google-play.md"
  - "docs/PUBLICAR*.md"
  - "app/src/main/assets/licenses/**"
  - "app/src/main/java/app/seguridad/**/*Texts.kt"
  - "app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt"
  - "nucleo/deny.toml"
---

# Textos, privacidad y licencias

**Quien programa** no llama al Abogado Digital: apunta el texto en «Textos para el Abogado Digital (revisión final)». **Quien orquesta** lo llama al principio y al final, y siempre que una dependencia, una licencia o la política lo pidan.

- **Abogado Digital** no interviene en cada tarea: da su **visto bueno dos veces**, **al principio** (sobre el diseño, antes de programar) y **al final** (con todo terminado y antes de publicar). Si no lo da, el diseño o el trabajo se adaptan a lo que diga (dueño, 12-11-2026; hasta la 1.4.3 solo revisaba al final).
   - Revisa todos los textos de la interfaz y de la documentación, las licencias y, sobre todo, la **política de privacidad y seguridad** (`docs/privacidad.html`) y la ficha de Google Play.
   - Comprueba que cumplen la ley española, la europea y la internacional que aplique. La app no se publica en Francia en Google Play.
   - Usa `despacho-digital`, más `privacidad-proteccion-datos`, `regulacion-digital-ue` y `propiedad-intelectual-ia` según el caso.
   - Sus cambios se aplican siempre que `experto-seguridad-cripto` y el Ingeniero Móvil Senior no vean un problema técnico o de seguridad (por ejemplo, que rompa un formato, que el texto afirme algo falso sobre el código o que cambie el comportamiento). Si lo ven, se busca un texto que satisfaga a todos y la decisión queda apuntada.

## Decisiones vigentes

- **Revisión de la 2.1.1:** la hizo el propio proyecto con la skill pública `security-audit`. Nunca se escribe «auditoría de Cloudflare», «externa», «independiente» ni «auditada» (O-1).
- **Abogado final (dueño, 21-11-2026):** R-7 sí: tras la huella, unos datos que autentican y no se decodifican dicen `FINGERPRINT_DATA_UNREADABLE` en lugar de «Contraseña incorrecta o datos dañados», y la huella se conserva (CRY-A02 solo cambia en ese texto). La descripción completa de la ficha es la corta del anexo A (3 927 de 4 000 caracteres en la 2.0; 3 948 en la 2.1; `PublishedTextsTest.theFullPlayDescriptionFits`); la larga queda en la ficha como «Versión larga (no cabe en Play)».
- **Nombres de otras apps (R2, R7, R8):** solo en literales de `imports/ImportTexts.kt` y en el README, con la línea «Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.»; nunca en la ficha de Play ni en sus «Novedades». Las notas de la versión de GitHub siguen la regla del README: nombres solo para decir qué formato se lee y con la línea de marcas (R31). La línea de la ficha de la 1.1 con «Google Authenticator» se quitó (R30, decidida por la R-1 del Abogado): la ficha no nombra ninguna otra app. Los documentos técnicos (registro, auditoría, traspaso, este archivo) pueden nombrarlas. `ImportTextsTest` lo comprueba, con una lista exacta de literales anteriores permitidos (los «Google Authenticator» de la 1.1, «la copia de Google» y la atribución de Guava). El aviso de SLIP-0039 no nombra marcas y dice «cartera» (R3, R3a).
- **«Sin cifrar» (R33):** la pantalla de importar y la oferta de quitar el archivo dicen que el archivo exportado está sin cifrar solo si se exportó sin contraseña (`IMPORT_NOT_PROTECTED`, `IMPORT_REMOVE_EXPLAIN`, fijados en `ImportTextsTest`); el README, la ficha y las notas dicen lo mismo.
- **Publicación:** «No recoge ni comparte datos» en Google Play; desarrollador «Egt17baa»; nunca donaciones; fuera de Francia (con ultramar), Rusia y Bielorrusia.
- **Prueba de palabras prohibidas:** `SourceTextsTest` revisa todas las cadenas de `app/src/main/java`, no solo `ToolTexts.kt`.
- **Web de Clavero (dueño, 1-12-2026):** una página y un manual en PDF, en la rama `gh-pages` (sin historia común con `main`; rama de trabajo `ccr-0aa27f95-u038cd-web`; el diseño, el plan, el registro y el visto bueno del Abogado, en su carpeta `proceso/`). En `main` solo está la política (`docs/privacidad.html`, con el apartado «Esta web»), que entra por la rama `ccr-0aa27f95-u038cd-politica` (desde `main`, un solo commit; dueño, 2-12-2026); `gh-pages` lleva una copia idéntica, que se copia a mano el mismo día de cada fusión en `main` y antes de la etiqueta (riesgo con nombre: si no se copia, la web sirve la anterior). La fecha de «Última actualización» de la política se pone el día de la fusión (O-1 del Abogado), no antes. Orden de publicación (director): el PR de `main`, copiar la política a `gh-pages`, el PR de la web a `gh-pages` y cambiar *Settings → Pages* a `gh-pages` / `docs`, todo el mismo día, y comprobar lo publicado (paso d del plan de la web); después, el dueño pone un ruleset en `gh-pages`. Con cada versión se repasan la web y el manual (`docs/PUBLICAR.md`, §5), y la web solo se fusiona con la *release* ya publicada.
- **Revisión del Abogado Digital (1-11-2026):** «se puede publicar, con cambios». Con los hechos que da por ciertos (particular sin ánimo de lucro, gratuita, sin anuncios ni donaciones, sin recibir datos), ninguna norma exige cambios. Se aplicaron O-1 (`FINGERPRINT_STALE`, obligatorio por la regla de veracidad de este proyecto), R-1 (la nota de CriptoPanel del README, con la salida por la 1.3.0), R-2 (el ejemplo de User-Agent de la política), R-3 (la nota de la EFF en Licencias) y R-4 (una frase de la auditoría). Las notas de la versión de GitHub y de Play no están en el repositorio: deben decir que la 1.3.1 deja de abrir los formatos de CriptoPanel, no presentar la regla de la maestra como algo que hace fuerte la contraseña y no usar palabras prohibidas (borrador en el traspaso de la 1.3.1).
