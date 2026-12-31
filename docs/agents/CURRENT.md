# Clavero: dónde estamos

Actualizado el 31-12-2026. Es el punto de entrada para retomar el trabajo, no el historial: el detalle y el porqué están en el registro, `docs/superpowers/handoff/sdd-3.0/progress.md`. Si no coinciden, manda el registro. Lo actualiza quien orquesta, al cerrar cada tarea.

## Estado

- **Publicada:** la 2.1.2. La 2.1.3 está fusionada y etiquetada, pero su *release* no lleva APK. La 2.x se queda sin soporte al publicar la 3.0, y de eso no se dice nada en los textos públicos.
- **En curso:** la 3.0, el núcleo nuevo en Rust. No se publica nada hasta que esté entera. **Puerta P-3.2 (R88):** entre la 3.2 y la 3.13, ningún APK para usarlo con datos de verdad.
- **Rama:** `ccr-ad702c64-hbv0n0`. El último *commit*, con `git log`. Un solo PR a `main`, con la 3.0 terminada; lo fusiona el dueño. En `main` solo está la parte 0.
- **Partes cerradas:** 0, 1, P, 2, 0 bis y el bloque previo a la 3. **En curso, la 3.** Después: 4, 4 bis, E, 5, 6, 7 y 7.W (la web, tras publicar).

## La parte 3: la bóveda abierta, en Rust

Unidas y subidas: 3.1, 3.4, 3.5, 3.7, 3.8 y 3.9. En la pausa del 27-12-2026 quedaron así, cada una con su copia en GitHub:

| Tarea | Árbol y rama aquí | Copia | Qué falta |
|---|---|---|---|
| 3.2 (sin memoria, un texto y no un cierre) | `local/parte-3-k` (`6510853c`) | `pausa/3.2` | Cerrada y revisada. Unida en la línea principal |
| 3.3 (qué se sabe cuando falla el núcleo) | `clavero-parte-3`, `local/parte-3-k33` | no | Cerrada y revisada (R89). Unida en la línea principal. La 3.3 bis, hecha en `local/parte-3-k33bis`, revisada y arreglada (R91), unida en `local/bloque-4` |
| 3.6 (copias reales de las 2.x) | `clavero-parte-3b`, `local/parte-3-b` (`9bb8794f`, y cuatro archivos) | `pausa/3.6` | Las cuatro copias en Android 16, la rota con tres adjuntos, el paso 2 bis y las medidas; luego 3.6 bis (R82, R83, R85) |
| 3.10 (límites, historial y papelera) | `local/parte-3-r` (`0c7babb4`) | `pausa/3.10` | Acabada y revisada, con R87. Unida en la línea principal |
| 3.11 (la sesión) | `clavero-parte-3r`, `local/parte-3-s` | no | Hecha, revisada y comprobada ejecutando (R90). En `local/bloque-4`, junto a la 3.3 bis, con la batería en marcha. La 3.11 bis, empezada en `clavero-parte-3`, `local/parte-3-s11b` |

El orden completo está en `docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`: tras la 3.13, la puerta 1, la 3.13 bis y de la 3.14 a la 3.26. La 3.12 y la 3.13 van solas, y las que tocan `VaultStore.kt`, nunca a la vez.

## Riesgos y dudas abiertas

- **El canario en Android 13, en rojo (CI #218 y #219):** Android rehace la pantalla al arrancar y el recorrido pintaba en la antigua. Arreglado en `f63c0f64`, confirmado en la CI #220, toda en verde.
- **Importar copias v2 y v3 (R87, `director-r87-importar.md`):** se recorta con `pasar_a_version_4` y nunca se rechaza por un límite; `ajustar`, solo al guardar un cambio. El orden por título (`sortedForShow`), en la 3.14, la 3.15 y la 3.17 (R88).
- **R79 y R81, unidos el 31-12-2026:** en verde en los emuladores de la CI #219. La prueba `java`, obligatoria con 5 de 5 en las dos API antes de la 3.13.
- **R72:** el JDK, fijado en 21.0.13.1+2. Antes de la etiqueta, el informe final de Adoptium, la firma GPG y el APK idéntico con otro JDK.
- Los riesgos con nombre, en el plan general, «Pendientes para la parte …», y en el registro.

## Decisiones del dueño que mandan ahora

- La 3.0 pide Android 13. En el emulador se prueban 13, 14 y 15; en móvil de verdad, 16 y 17 (27-12-2026).
- Todo lo que se escribe para volver a leerse tiene su prueba de ida y vuelta en ART (R82).
- El campo propio de contraseña, en todos los secretos de una línea; TalkBack la lee solo con «Ver».
- Datos nuevos: AES-256, ChaCha20-Poly1305, Camellia-256 y Cascada. Twofish y Serpent, solo para leer; la Cascada no se quita.
- La clave de firma es nueva y la 3.0 se instala al lado de la 2.x. No se firma nada hasta la parte 7.
- GitHub va primero; F-Droid es una opción y Google Play, una muy lejana. El aspecto, más ameno y juvenil, en la parte E y con el dueño.
- EgtKorin, solo lectura. Hay que avisar al dueño cuando haya un APK firmado de la 3.0.
- Lo que sale bien se sube a la rama de la 3.0 sin volver a preguntar (31-12-2026). El PR, la fusión, la firma y la publicación siguen siendo solo suyos.
- Después de la 3.0: Clavero para Windows 11 y, opcional, la extensión del navegador.
- A GitHub solo se suben `ccr-ad702c64-hbv0n0` y, si hace falta una copia, `pausa/*`; ninguna otra rama local y nunca `--all`. Las `pausa/*` las borra el dueño cuando su trabajo esté unido.

## Cómo se trabaja en la 3.0

- Nada se une sin `./gradlew -p jvm-check test` entero en verde sobre el árbol unido (R42-5) y, si toca Rust, las comprobaciones de `nucleo-rust.md`.
- La CI se lanza a mano y cada número se apunta en el registro (la última, #221).
- Un arreglo urgente sale de la etiqueta `v2.1.3`; ese nombre no admite otra *release*. Si `main` lo recibe, se fusiona `main` en la rama el mismo día.
- «Pendientes para la parte …», del plan general, es puerta del cierre de cada parte.
- Los hashes de documentos anteriores al 10-11-2026 son del historial previo a la reescritura.
- Gradle, uno a la vez. El fuzzer y Miri, nunca juntos.
- El registro lo escribe solo quien orquesta. Los informes van a `docs/superpowers/handoff/sdd-3.0/`.

## Siguientes pasos

1. CI #221, en verde. La #222, al unir la 3.3 bis y la 3.11.
2. Unir la 3.11: revisión de los tests añadidos y batería entera en `local/bloque-4`.
3. Acabar la 3.3 y hacer la 3.3 bis; acabar la 3.6 y la 3.6 bis.

## Dónde está cada cosa

| Qué | Dónde |
|---|---|
| Diseño de la 3.0 | `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md` |
| Plan general | `docs/superpowers/plans/2026-12-08-clavero-3.0.md` |
| Plan de la parte 3 | `docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md` |
| Registro, informes, revisiones y Rulings | `docs/superpowers/handoff/sdd-3.0/` (Rulings: `director-*.md`) |
| Publicar | `docs/PUBLICAR.md` |
| `CLAUDE.md` como estaba, con la historia de la 1.3 a la 2.1 y los pendientes del dueño | `docs/superpowers/handoff/2026-12-31-claude-md-anterior.md` |
