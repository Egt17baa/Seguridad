# Clavero 3.0, parte 3: lo que queda en la pila (tarea 3.5, paso 1)

Son las cifras de `nucleo/tests/pila.rs`, el método de AU1-2 (`final-audit-parte-1-1.md`). De aquí sale la `ZONA` de `borrar_pila` (tarea 3.12), y lo que hoy se encuentra es su control.

## Con qué

- **Fecha y base:** 24-12-2026, sobre `e09ed02f`, con el `pila.rs` del *commit* que trae este archivo.
- **Máquina:** el contenedor de la nube, linux-x86_64, 4 CPU Intel Xeon a 2,30 GHz con AES-NI. **No es un móvil.**
- **Compilador:** `rustc 1.100.1 (20ddd0171 2026-11-25)`, LLVM 23.1.5, en *release* (LTO completa, una unidad de código). `cargo` añade `--cfg test`.
- **Veces:** 5 por caso, cada una en un hilo nuevo con la pila pintada. En las cuatro configuraciones, las 5 dieron lo mismo en los 50 casos: no hay ningún intervalo.
- **Las cuatro configuraciones:**
  - **x86_64**, directamente en la máquina;
  - **x86_64, por software**, con los `--cfg …_backend` de la CI;
  - **arm64** (`aarch64-unknown-linux-gnu`) y **armv7** (`armv7-unknown-linux-gnueabihf`), con `qemu-user` 8.2.2 y `-cpu max`. Son glibc, no Android.

```text
cd nucleo && cargo test --locked --release --test pila     # las otras tres, con las variables del trabajo `nucleo` de build-apk.yml
```

## Lo que dice

1. **La más honda es abrir un mensaje firmado:** unos 68 KB en las tres de 64 bits y 70 KB en armv7. Por 1,5 y a 4 KiB, la `ZONA` de hoy sería de **104 KiB en x86_64 y armv7 y 100 KiB en arm64**. Lo que manda es X-Wing: sin la clave pública, lo más hondo son 33 719 bytes (preparar Twofish o la Cascada para un archivo).
2. **La copia más honda está bastante más arriba que el fondo:** 45 231 bytes en x86_64, 46 556 en arm64 y 45 711 en armv7, siempre al abrir una clave de X-Wing o una identidad.
3. **Se encuentran las ocho filas de AU1-2 en las que quedaba algo, todas en x86_64.** En arm64 falta H0, que AU1-2 tampoco vio ahí.
4. **Lo que cambia frente a la tabla de AU1-2:**
   - ChaCha20-Poly1305: al sellar y al abrir, en x86_64 quedan 2 de 4 trozos y no la clave entera; en arm64, ninguno. Entera queda al preparar la clave para un archivo.
   - Cascada, la clave de la capa de Serpent: al sellar y al preparar, sí; al abrir, solo en arm64.
   - Cascada, la clave de entrada, en arm64: solo al abrir.
   - SHA-1 de HIBP, en x86_64: 2 de 5 trozos (40 %), no el 80 %.
   - Argon2id, en x86_64: de la contraseña quedan 4 de 5 trozos (80 %), no el 20 %. En arm64, nada.
5. **Lo que AU1-2 no miraba y también queda:** la semilla de ML-KEM y las privadas de X-Wing y de Ed25519 (enteras, al abrirlas), los secretos acordados, la clave de cifrar de HPKE, la semilla de Ed25519, los escalares de X25519, la clave que sale de HKDF y el texto de un mensaje al abrirlo.
6. **Twofish no deja la clave tal cual en ninguna.** Camellia deja la mitad, con los bytes del revés: AU1-2 no buscaba eso y la dio por no vista.

**Qué copias quedan depende de detalles del compilador.** Mientras se escribía el test, añadir casos que no tocaban Serpent bastó para que su clave pasara de no verse a verse entera, con el mismo código del núcleo. Por eso un «—» quiere decir «no se ha visto en este binario», nunca «no queda», y el control exige cada fila en alguna de sus operaciones, no un número de copias.

## La profundidad

En bytes, desde quien llama hasta el más hondo que se ha escrito. «Preparar» es expandir la clave para un archivo; «el crate» es el cifrado sin el resto del núcleo.

| Operación | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|
| AES-256-GCM, sellar | 18807 | 13271 | 19436 | 11899 |
| AES-256-GCM, abrir | 18599 | 13063 | 19228 | 11779 |
| AES-256-GCM, preparar | 21079 | 19831 | 25740 | 19763 |
| ChaCha20-Poly1305, sellar | 15151 | 11099 | 17580 | 11087 |
| ChaCha20-Poly1305, abrir | 15151 | 11099 | 17596 | 11095 |
| ChaCha20-Poly1305, preparar | 20295 | 18759 | 24684 | 18735 |
| Twofish-256-GCM, sellar | 25431 | 19151 | 17276 | 19027 |
| Twofish-256-GCM, abrir | 25431 | 19151 | 17116 | 19043 |
| Twofish-256-GCM, preparar | 33719 | 27583 | 25100 | 27539 |
| Serpent-256-GCM, sellar | 14551 | 12663 | 17516 | 12559 |
| Serpent-256-GCM, abrir | 14551 | 12663 | 17532 | 12575 |
| Serpent-256-GCM, preparar | 22839 | 21095 | 25820 | 21071 |
| Camellia-256-GCM, sellar | 13271 | 10903 | 17276 | 10903 |
| Camellia-256-GCM, abrir | 13271 | 10903 | 17116 | 10791 |
| Camellia-256-GCM, preparar | 21559 | 19335 | 25164 | 19267 |
| Cascada, sellar | 25431 | 19151 | 19436 | 19027 |
| Cascada, abrir | 25431 | 19151 | 19228 | 19043 |
| Cascada, preparar | 33719 | 27583 | 25820 | 27539 |
| aes-gcm, el crate | 8471 | 3623 | 4732 | 2379 |
| chacha20poly1305, el crate | 3311 | 1879 | 2012 | 1483 |
| twofish en GCM, el crate | 14183 | 9335 | 9724 | 9479 |
| serpent en GCM, el crate | 2711 | 2391 | 2476 | 2399 |
| camellia en GCM, el crate | 2183 | 1879 | 2012 | 1483 |
| SHA-1 de HIBP | 1879 | 1879 | 2012 | 1483 |
| Argon2id | 9847 | 9847 | 7180 | 7167 |
| SHA-1 | 3551 | 3655 | 3636 | 3559 |
| SHA-256 | 3471 | 3587 | 3468 | 3343 |
| SHA-512 | 4263 | 3751 | 3900 | 3599 |
| SHA3-256 | 3439 | 3439 | 3468 | 3459 |
| BLAKE2b-512 | 3423 | 3423 | 3468 | 3431 |
| BLAKE3-256 | 4183 | 4183 | 3884 | 3847 |
| HMAC-SHA256 | 1879 | 1879 | 2012 | 1483 |
| HMAC-SHA512 | 1991 | 1879 | 2012 | 1483 |
| HKDF-SHA256 | 2111 | 2227 | 2052 | 1807 |
| ml-kem, la clave de su semilla | 34815 | 34815 | 34860 | 35363 |
| ml-kem, encapsular | 35119 | 35119 | 35452 | 35419 |
| ml-kem, desencapsular | 42863 | 42863 | 42540 | 43163 |
| x-wing, la clave de sus bytes | 54975 | 54975 | 55020 | 55563 |
| x-wing, encapsular | 40911 | 40911 | 41148 | 41187 |
| x-wing, desencapsular | 59903 | 59903 | 59292 | 60515 |
| hpke, enviar, sellar y exportar | 43583 | 43583 | 43852 | 43811 |
| hpke, recibir, abrir y exportar | 60927 | 60927 | 60348 | 61547 |
| ed25519-dalek, la clave de su semilla | 2247 | 2247 | 2156 | 2547 |
| ed25519-dalek, firmar | 2647 | 2647 | 2652 | 2971 |
| x25519-dalek, acordar | 2263 | 2263 | 2156 | 2883 |
| curve25519-dalek, Montgomery | 2231 | 2231 | 2124 | 2851 |
| curve25519-dalek, Edwards por la base | 1959 | 1959 | 2012 | 2131 |
| identidad, de su semilla | 55759 | 55759 | 55788 | 56451 |
| mensaje firmado, cifrar | 47807 | 47807 | 49804 | 47411 |
| mensaje firmado, abrir | 68303 | 68319 | 67900 | 69659 |
| **La más honda** | **68303** | **68319** | **67900** | **69659** |
| **Por 1,5, a 4 KiB** | **104 KiB** | **104 KiB** | **100 KiB** | **104 KiB** |

## Las copias

Cada celda: **enteras · trozos de 8 bytes que están / los que hay · a cuántos bytes de quien llama está la más honda.** «rev.» son los trozos con los bytes del revés en cada palabra de 4 u 8. «—», nada.

| Operación | Secreto | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|---|
| AES-256-GCM, sellar | la clave | 1 · 4/4 · 18799 | — | 2 · 4/4 · 17436 | — |
| AES-256-GCM, abrir | la clave | 1 · 4/4 · 18591 | — | 3 · 4/4 · 17452 | — |
| AES-256-GCM, preparar | la clave | 5 · 4/4 · 19152 | — | 7 · 4/4 · 25740 | — |
| ChaCha20-Poly1305, sellar | la clave | 0 · 2/4 · 15151 | 0 · 2/4 · 11059 | — | — |
| ChaCha20-Poly1305, sellar | la de un solo uso de Poly1305 | — | 0 · 3/4 · 10623 | 0 · 3/4 · 16756 | 0 · 3/4 · 10459 |
| ChaCha20-Poly1305, abrir | la clave | 0 · 2/4 · 15151 | 0 · 2/4 · 11059 | — | — |
| ChaCha20-Poly1305, abrir | la de un solo uso de Poly1305 | — | 0 · 3/4 · 10623 | 0 · 3/4 · 16772 | 0 · 3/4 · 10475 |
| ChaCha20-Poly1305, preparar | la clave | 3 · 4/4 · 19167 | 3 · 4/4 · 17567 | 3 · 4/4 · 24684 | 3 · 4/4 · 18731 |
| ChaCha20-Poly1305, preparar | la de un solo uso de Poly1305 | — | — | — | — |
| Twofish-256-GCM, sellar | la clave | — | — | — | — |
| Twofish-256-GCM, abrir | la clave | — | — | — | — |
| Twofish-256-GCM, preparar | la clave | — | — | — | — |
| Serpent-256-GCM, sellar | la clave | 1 · 4/4 · 14543 | 1 · 4/4 · 12655 | 1 · 4/4 · 17516 | 1 · 4/4 · 12547 |
| Serpent-256-GCM, abrir | la clave | 1 · 4/4 · 14543 | 1 · 4/4 · 12655 | 1 · 4/4 · 17532 | 1 · 4/4 · 12563 |
| Serpent-256-GCM, preparar | la clave | 1 · 4/4 · 22831 | 1 · 4/4 · 21087 | 1 · 4/4 · 25820 | 1 · 4/4 · 21059 |
| Camellia-256-GCM, sellar | la clave | 0 · 0/4 · rev. 2/4 · 6447 | 0 · 0/4 · rev. 2/4 · 5439 | 0 · 0/4 · rev. 2/4 · 6124 | 0 · 0/4 · rev. 2/4 · 603 |
| Camellia-256-GCM, abrir | la clave | 0 · 0/4 · rev. 2/4 · 12879 | 0 · 0/4 · rev. 2/4 · 5439 | 0 · 0/4 · rev. 2/4 · 6140 | 0 · 0/4 · rev. 2/4 · 619 |
| Camellia-256-GCM, preparar | la clave | 0 · 0/4 · rev. 2/4 · 21167 | 0 · 0/4 · rev. 2/4 · 19047 | 0 · 0/4 · rev. 2/4 · 24669 | 0 · 0/4 · rev. 2/4 · 19083 |
| Cascada, sellar | la clave de entrada | 1 · 4/4 · 391 | 1 · 4/4 · 391 | — | 1 · 4/4 · 539 |
| Cascada, sellar | la de la capa de AES | 1 · 4/4 · 11863 | — | 1 · 4/4 · 11900 | — |
| Cascada, sellar | la de la capa de Twofish | — | — | — | — |
| Cascada, sellar | la de la capa de Serpent | 3 · 4/4 · 14543 | 3 · 4/4 · 12655 | 3 · 4/4 · 17516 | 2 · 4/4 · rev. 3/4 · 12547 |
| Cascada, abrir | la clave de entrada | 1 · 4/4 · 391 | 1 · 4/4 · 391 | 1 · 4/4 · 708 | 1 · 4/4 · 555 |
| Cascada, abrir | la de la capa de AES | 3 · 4/4 · 18591 | 2 · 4/4 · 1503 | 5 · 4/4 · 17452 | 2 · 4/4 · rev. 3/4 · 1751 |
| Cascada, abrir | la de la capa de Twofish | — | — | — | — |
| Cascada, abrir | la de la capa de Serpent | — | — | 1 · 4/4 · 17532 | — |
| Cascada, preparar | la clave de entrada | 1 · 4/4 · 9303 | 1 · 4/4 · 9079 | — | — |
| Cascada, preparar | la de la capa de AES | 2 · 4/4 · 14719 | — | 1 · 4/4 · 20220 | — |
| Cascada, preparar | la de la capa de Twofish | — | — | — | — |
| Cascada, preparar | la de la capa de Serpent | 3 · 4/4 · 22831 | 3 · 4/4 · 21087 | 3 · 4/4 · 25820 | 3 · 4/4 · rev. 3/4 · 21059 |
| aes-gcm, el crate | la clave | 0 · 3/4 · 8463 | — | 1 · 4/4 · 2732 | — |
| chacha20poly1305, el crate | la clave | 0 · 2/4 · 3311 | 0 · 2/4 · 899 | — | — |
| twofish en GCM, el crate | la clave | — | — | — | — |
| serpent en GCM, el crate | la clave | 1 · 4/4 · 2703 | 1 · 4/4 · 2383 | 1 · 4/4 · 2476 | 1 · 4/4 · 2387 |
| camellia en GCM, el crate | la clave | 0 · 0/4 · rev. 2/4 · 751 | 0 · 0/4 · rev. 2/4 · 343 | 0 · 0/4 · rev. 2/4 · 380 | 0 · 0/4 · rev. 2/4 · 371 |
| SHA-1 de HIBP | la contraseña en UTF-8 | 0 · 2/5 · 327 | 0 · 2/5 · 327 | 1 · 5/5 · 540 | 1 · 5/5 · 427 |
| SHA-1 de HIBP | la contraseña en UTF-16 | — | — | — | — |
| Argon2id | H0 | 2 · 8/8 · 6211 | 2 · 8/8 · 6211 | — | — |
| Argon2id | la contraseña en UTF-8 | 0 · 4/5 · 779 | 0 · 4/5 · 779 | — | — |
| Argon2id | la contraseña en UTF-16 | — | — | — | — |
| Argon2id | la clave derivada | — | — | — | — |
| SHA-1 | los datos | 1 · 6/6 · 3255 | 1 · 6/6 · 3255 | 1 · 6/6 · 3500 | 1 · 6/6 · 3387 |
| SHA-1 | el resumen | 0 · 0/2 · rev. 2/2 · 3279 | 0 · 0/2 · rev. 2/2 · 3279 | 0 · 0/2 · rev. 2/2 · 3308 | 0 · 0/2 · rev. 2/2 · 3195 |
| SHA-256 | los datos | 1 · 6/6 · 3247 | 1 · 6/6 · 3247 | 1 · 6/6 · 3276 | 1 · 6/6 · 3171 |
| SHA-256 | el resumen | — | — | — | — |
| SHA-512 | los datos | 1 · 6/6 · 3311 | 1 · 6/6 · rev. 2/6 · 3591 | 1 · 6/6 · 3356 | 1 · 6/6 · 3235 |
| SHA-512 | el resumen | — | 0 · 0/8 · rev. 2/8 · 3583 | — | 0 · 0/8 · rev. 2/8 · 3523 |
| SHA3-256 | los datos | — | — | 1 · 6/6 · 2764 | — |
| SHA3-256 | el resumen | 0 · 3/4 · 3423 | 0 · 3/4 · 3423 | — | — |
| BLAKE2b-512 | los datos | 2 · 6/6 · 3335 | 2 · 6/6 · 3335 | 2 · 6/6 · 3300 | 2 · 6/6 · 2547 |
| BLAKE2b-512 | el resumen | — | — | — | — |
| BLAKE3-256 | los datos | 0 · 6/6 · 3439 | 0 · 6/6 · 3439 | — | — |
| BLAKE3-256 | el resumen | 1 · 4/4 · 3239 | 1 · 4/4 · 3239 | 1 · 4/4 · 3308 | 1 · 4/4 · 3171 |
| HMAC-SHA256 | la clave | — | — | — | — |
| HMAC-SHA256 | la clave ⊕ ipad | — | — | — | — |
| HMAC-SHA256 | la clave ⊕ opad | — | — | — | — |
| HMAC-SHA512 | la clave | 0 · 3/4 · 359 | 0 · 3/4 · 359 | — | 0 · 3/4 · 787 |
| HMAC-SHA512 | la clave ⊕ ipad | — | — | — | — |
| HMAC-SHA512 | la clave ⊕ opad | — | — | 1 · 4/4 · 828 | — |
| HKDF-SHA256 | el material | 1 · 4/4 · 263 | 1 · 4/4 · 263 | 1 · 4/4 · 564 | 1 · 4/4 · 435 |
| HKDF-SHA256 | el PRK | — | — | — | 0 · 1/4 · 691 |
| HKDF-SHA256 | el PRK ⊕ ipad | — | — | — | — |
| HKDF-SHA256 | el PRK ⊕ opad | 2 · 4/4 · 1135 | 2 · 4/4 · 1135 | — | — |
| HKDF-SHA256 | la clave derivada | 2 · 4/4 · 1375 | 2 · 4/4 · 1375 | 2 · 4/4 · 1564 | 2 · 4/4 · rev. 3/4 · 1631 |
| ml-kem, la clave de su semilla | d (de la semilla) | 1 · 4/4 · 70 | 1 · 4/4 · 70 | 2 · 4/4 · 131 | 1 · 4/4 · 58 |
| ml-kem, la clave de su semilla | z (de la semilla) | 1 · 4/4 · 103 | 1 · 4/4 · 103 | 1 · 4/4 · 164 | 1 · 4/4 · 91 |
| ml-kem, encapsular | m | 0 · 3/4 · 2367 | 0 · 3/4 · 2367 | 2 · 4/4 · 2892 | 1 · 4/4 · 2675 |
| ml-kem, encapsular | el secreto acordado | 3 · 4/4 · 2495 | 3 · 4/4 · 2495 | 3 · 4/4 · 2652 | 4 · 4/4 · 2643 |
| ml-kem, desencapsular | z (de la semilla) | — | — | — | — |
| ml-kem, desencapsular | m | 1 · 4/4 · 10399 | 1 · 4/4 · 10399 | 2 · 4/4 · 9948 | 1 · 4/4 · 115 |
| ml-kem, desencapsular | el secreto acordado | 2 · 4/4 · 10447 | 2 · 4/4 · 10447 | 1 · 4/4 · 10060 | 1 · 4/4 · 43 |
| x-wing, la clave de sus bytes | la privada | 2 · 4/4 · 13167 | 2 · 4/4 · 13167 | 3 · 4/4 · 45788 | 2 · 4/4 · 14803 |
| x-wing, la clave de sus bytes | d de ML-KEM | 3 · 4/4 · 45135 | 3 · 4/4 · 45135 | 4 · 4/4 · 40604 | 3 · 4/4 · 45243 |
| x-wing, la clave de sus bytes | z de ML-KEM | 5 · 4/4 · 45231 | 5 · 4/4 · 45231 | 4 · 4/4 · 40636 | 5 · 4/4 · 45211 |
| x-wing, la clave de sus bytes | la privada de X25519 | 1 · 4/4 · 36847 | 1 · 4/4 · 36847 | 2 · 4/4 · 26588 | 2 · 4/4 · 45711 |
| x-wing, encapsular | el azar para ML-KEM | — | — | 1 · 4/4 · 7436 | — |
| x-wing, encapsular | el azar para X25519 | 0 · 2/4 · 9255 | 0 · 2/4 · 9255 | 0 · 2/4 · 9652 | 0 · 2/4 · 9499 |
| x-wing, encapsular | el secreto acordado | 4 · 4/4 · 8767 | 4 · 4/4 · 8767 | 6 · 4/4 · 8908 | 4 · 4/4 · 8443 |
| x-wing, desencapsular | la privada | — | — | — | — |
| x-wing, desencapsular | d de ML-KEM | 1 · 4/4 · 1832 | 1 · 4/4 · 1832 | 1 · 4/4 · 11661 | 1 · 4/4 · 12034 |
| x-wing, desencapsular | z de ML-KEM | 1 · 4/4 · 1865 | 1 · 4/4 · 1865 | 1 · 4/4 · 11694 | 1 · 4/4 · 12067 |
| x-wing, desencapsular | la privada de X25519 | 0 · 2/4 · 20519 | 0 · 2/4 · 20519 | 0 · 2/4 · 20276 | 0 · 2/4 · 20795 |
| x-wing, desencapsular | el secreto acordado | 1 · 4/4 · 20031 | 1 · 4/4 · 20031 | 3 · 4/4 · 19532 | 1 · 4/4 · 19650 |
| hpke, enviar, sellar y exportar | el secreto acordado | 1 · 4/4 · 11439 | 1 · 4/4 · 11439 | 5 · 4/4 · 11612 | 3 · 4/4 · 11067 |
| hpke, enviar, sellar y exportar | la clave de cifrar | 3 · 4/4 · 8303 | 3 · 4/4 · 3871 | 3 · 4/4 · 3980 | 3 · 4/4 · 3843 |
| hpke, enviar, sellar y exportar | la clave exportada | — | — | — | 0 · 0/4 · rev. 2/4 · 5635 |
| hpke, enviar, sellar y exportar | el texto | — | — | — | — |
| hpke, enviar, sellar y exportar | el azar para ML-KEM | — | — | 1 · 4/4 · 10140 | — |
| hpke, enviar, sellar y exportar | el azar para X25519 | 0 · 2/4 · 11927 | 0 · 2/4 · 11927 | 0 · 2/4 · 12356 | 0 · 2/4 · 12123 |
| hpke, recibir, abrir y exportar | el secreto acordado | 0 · 3/4 · 21055 | 0 · 3/4 · 21055 | 3 · 4/4 · 20588 | 1 · 4/4 · 20682 |
| hpke, recibir, abrir y exportar | la clave de cifrar | 0 · 2/4 · 3503 | — | — | 0 · 1/4 · 139 |
| hpke, recibir, abrir y exportar | la clave exportada | — | — | — | 0 · 0/4 · rev. 2/4 · 931 |
| hpke, recibir, abrir y exportar | el texto | — | — | — | — |
| hpke, recibir, abrir y exportar | la privada | — | — | — | — |
| hpke, recibir, abrir y exportar | d de ML-KEM | — | 1 · 4/4 · 2856 | 1 · 4/4 · 12717 | 1 · 4/4 · 13066 |
| hpke, recibir, abrir y exportar | z de ML-KEM | — | 1 · 4/4 · 2889 | 1 · 4/4 · 12750 | 1 · 4/4 · 13099 |
| hpke, recibir, abrir y exportar | la privada de X25519 | 0 · 2/4 · 21543 | 0 · 2/4 · 21543 | 0 · 2/4 · 21332 | 0 · 2/4 · 21827 |
| ed25519-dalek, la clave de su semilla | la semilla | 1 · 4/4 · 271 | 1 · 4/4 · 271 | 1 · 4/4 · 332 | 1 · 4/4 · 435 |
| ed25519-dalek, la clave de su semilla | el escalar | — | — | — | — |
| ed25519-dalek, la clave de su semilla | el prefijo de los nonces | — | — | — | — |
| ed25519-dalek, firmar | la semilla | — | — | — | — |
| ed25519-dalek, firmar | el escalar | — | — | — | — |
| ed25519-dalek, firmar | el prefijo de los nonces | 0 · 3/4 · 503 | 0 · 3/4 · 503 | 0 · 3/4 · 332 | — |
| x25519-dalek, acordar | la privada | 0 · 2/4 · 887 | 0 · 2/4 · 887 | 0 · 2/4 · 1204 | 0 · 2/4 · 1155 |
| x25519-dalek, acordar | la privada ajustada | 1 · 4/4 · 895 | 1 · 4/4 · 895 | 1 · 4/4 · 1212 | 1 · 4/4 · 1163 |
| x25519-dalek, acordar | el secreto acordado | 2 · 4/4 · 95 | 2 · 4/4 · 95 | 2 · 4/4 · 140 | 2 · 4/4 · 115 |
| curve25519-dalek, Montgomery | el escalar | 0 · 2/4 · 855 | 0 · 2/4 · 855 | 0 · 2/4 · 1172 | 0 · 2/4 · 1123 |
| curve25519-dalek, Montgomery | el escalar ajustado | 2 · 4/4 · 863 | 2 · 4/4 · 863 | 2 · 4/4 · 1180 | 2 · 4/4 · 1131 |
| curve25519-dalek, Montgomery | el punto | 1 · 4/4 · 63 | 1 · 4/4 · 63 | 1 · 4/4 · 76 | 1 · 4/4 · 51 |
| curve25519-dalek, Edwards por la base | el escalar | 1 · 4/4 · 231 | 1 · 4/4 · 231 | 1 · 4/4 · 236 | 1 · 4/4 · 211 |
| identidad, de su semilla | la semilla | — | — | — | — |
| identidad, de su semilla | la privada de Ed25519 | 3 · 4/4 · 15295 | 3 · 4/4 · 15295 | 3 · 4/4 · 15484 | 3 · 4/4 · 15459 |
| identidad, de su semilla | la privada de X-Wing | 2 · 4/4 · 10413 | 2 · 4/4 · 10413 | 3 · 4/4 · 46556 | 2 · 4/4 · 15249 |
| mensaje firmado, cifrar | la semilla | — | — | — | — |
| mensaje firmado, cifrar | la privada de Ed25519 | — | — | — | — |
| mensaje firmado, cifrar | la privada de X-Wing | — | — | — | — |
| mensaje firmado, cifrar | el texto | — | — | — | 0 · 3/6 · 11554 |
| mensaje firmado, cifrar | el azar para ML-KEM | — | — | 1 · 4/4 · 16092 | — |
| mensaje firmado, cifrar | el azar para X25519 | 0 · 2/4 · 16151 | 0 · 2/4 · 16151 | 0 · 2/4 · 18308 | 0 · 2/4 · 15723 |
| mensaje firmado, abrir | la semilla | — | — | — | — |
| mensaje firmado, abrir | la privada de Ed25519 | — | — | — | — |
| mensaje firmado, abrir | la privada de X-Wing | — | — | — | — |
| mensaje firmado, abrir | el texto | 2 · 6/6 · 6229 | 2 · 6/6 · 4373 | 2 · 6/6 · 2274 | 2 · 6/6 · 3417 |

Los datos y las salidas de los resúmenes no son secretos por sí mismos: se miden porque el núcleo resume secretos.

## Lo que no dice

- **La `.so` no es este binario.** El test compila los archivos de `src/` dentro de sí, con `--cfg test` y otras funciones en línea. A través del puente se mide en la variante canario (paso 2 de la 3.5).
- **Ni ART ni Android.** Faltan los marcos de JNI, y arm64 y armv7 son glibc con `qemu`, con las instrucciones que da `-cpu max` y no las de un móvil.
- **Otras formas del secreto:** claves expandidas, tablas, la clave de AES por software (con los bits repartidos), escalares en otra base y polinomios de ML-KEM. No verlas aquí no dice nada de ellas.
- **Los registros**, y la pila que se reserva sin escribir en ella.
- **scrypt, PBKDF2, los archivos por lotes y las firmas de archivos**, que el plan no nombra.
- En **debug** el test corre, pero no exige nada: ese perfil deja otras copias (ahí no se ven la clave de entrada de la Cascada ni H0).
