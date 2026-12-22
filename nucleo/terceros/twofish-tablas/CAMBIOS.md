# Cambios de esta copia

Este directorio es una **copia modificada** del crate `twofish` 0.8.0 de RustCrypto, hecha para el núcleo de Clavero. RustCrypto no la ha publicado, revisado ni avalado.

- **Origen:** https://crates.io/crates/twofish/0.8.0, del repositorio https://github.com/RustCrypto/block-ciphers (directorio `twofish`, commit `c69a235c1289b8743aa66db6e6ed1bdfcf1e956d`).
- **SHA-256 del archivo `.crate`:** `0218ef702a91e18ba84dd516edf8df33a9f9fb4431d6ada13e6f9502c3bcb6fc`.
- **Autores del original:** Copyright (c) 2017-2024 The RustCrypto Project Developers; Copyright (c) 2017 Alexander Krotov.
- **Autor de los cambios:** Copyright (C) 2026 Egt17baa.
- **Licencia, del original y de los cambios:** MIT o Apache-2.0, a elección de quien la use (`LICENSE-MIT` y `LICENSE-APACHE`). Clavero la usa con la Apache-2.0. Los términos adicionales de la sección 7 de la GPL que lleva Clavero no se aplican a este directorio.

## Qué cambia (2026-12-22)

- `src/lib.rs`: los valores de la función `g` se calculan una vez por clave, con las funciones del propio crate, y se guardan en tablas. Al soltar la clave se borran esas tablas (con `zeroize`), pero no las copias que quedan en la pila al mover el cifrado, como ya pasaba con las subclaves del original. Antes se calculaban en cada bloque. El algoritmo y el resultado son los mismos. El cambio exacto está en `../twofish-tablas.patch`.
- `Cargo.toml`: escrito de nuevo, con otro nombre de paquete y sin publicar.
- No se han copiado `benches/`, `Cargo.lock`, `Cargo.toml.orig` ni `.cargo_vcs_info.json`.
- Este archivo es nuevo. Los demás son iguales a los del original, y `scripts/nucleo/comprobar-twofish.sh` lo comprueba en la CI.

`README.md` y `CHANGELOG.md` son los del original y hablan de él, no de esta copia.

## Cuándo se retira

Cuando RustCrypto publique una versión de `twofish` igual de rápida para Clavero (objetivos O1 y O2 de `docs/superpowers/handoff/sdd-3.0/director-1.9-cascada.md`): se borran este directorio y el parche, y se vuelve al crate publicado. Si RustCrypto publica antes un arreglo de seguridad, esta copia se actualiza o se retira antes de la siguiente versión de Clavero.
