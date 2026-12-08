# SDD ledger — plan: docs/superpowers/plans/2026-12-08-clavero-3.0.md

Registro de la parte 0 de la 3.0 (ejecución en línea, superpowers:executing-plans). Rama `ccr-ad702c64-hbv0n0`, avanzada a `main` en `8cf53f0` (8-12-2026, después de fusionar la 2.1.3, PR #30).

Ruling: el registro vive aquí (en el repositorio, como los de la 2.0 a la 2.1.2) y no en `.superpowers/sdd/` — el contenedor es efímero y el registro tiene que sobrevivir — si fuera un error, solo cambia de sitio.
Ruling: los menores se arreglan todos (regla de `CLAUDE.md`, «Detalles menores»), por encima de «Minor → ledger» de executing-plans — manda el proyecto — sin coste.

## Pre-flight (interfaces compartidas)

| Tareas | Produce / consume | Resultado |
|---|---|---|
| 0.2 → 0.3 | `buffer_al_crecer_borra_el_viejo` usa el asignador de prueba de la 0.3 | `#[ignore]` en la 0.2; la 0.3 lo activa (lo dice el plan). |
| 0.2 → 0.4 | `Codigo`, `Secreto`, `BufferUtf16` → entradas de prueba | Coinciden. |
| 0.4 ↔ 0.5 | `NucleoNativo` / `cargoHost` / `java.library.path` | Se hacen juntas, un commit (lo dice el plan). |
| 0.5 → 0.6 | `Nucleo.cargar()` → `SeguridadApp`/`MainActivity` | Coinciden. |
| 0.6 → 0.7 | `cargoAndroid`, NDK ≥ 28 → la CI instala el NDK | Coinciden. |
| 0.2/0.4 → 0.8 | crates de la `.so` (`jni`, `zeroize` y dependencias) → `NOTICE` | La lista sale de `cargo metadata` después de la 0.4. |
