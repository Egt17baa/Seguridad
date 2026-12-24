# Clavero 3.0, parte 3: lo que queda en la pila (tarea 3.5, paso 1)

Son las cifras de `nucleo/tests/pila.rs`, el método de AU1-2 (`final-audit-parte-1-1.md`). De aquí sale la `ZONA` de `borrar_pila` (tarea 3.12), y lo que hoy se encuentra es su control.

## Con qué

- **Fecha y base:** 24-12-2026, sobre `9a1f0f3d` (la ronda de `tarea-3.5-revision.md`), con el `pila.rs` del *commit* que trae este archivo.
- **Máquina:** el contenedor de la nube, linux-x86_64, 4 CPU Intel Xeon a 2,30 GHz con AES-NI. **No es un móvil.**
- **Compilador:** `rustc 1.100.1 (20ddd0171 2026-11-25)`, LLVM 23.1.5, en *release* (LTO completa, una unidad de código). `cargo` añade `--cfg test`.
- **Veces:** 5 por caso, cada una en un hilo nuevo con la pila pintada. En las cuatro configuraciones, las 5 dieron lo mismo en los 77 casos: no hay ningún intervalo.
- **Las cuatro configuraciones:**
  - **x86_64**, directamente en la máquina;
  - **x86_64, por software**, con los `--cfg …_backend` de la CI;
  - **arm64** (`aarch64-unknown-linux-gnu`) y **armv7** (`armv7-unknown-linux-gnueabihf`), con `qemu-user` 8.2.2 y `-cpu max`. Son glibc, no Android.

```text
cd nucleo && cargo test --locked --release --test pila     # las otras tres, con las variables del trabajo `nucleo` de build-apk.yml
```

## Lo que dice

1. **La `ZONA` sigue en 104 KiB, provisional (R69-2).** Con los casos de R69-1, lo más hondo son 68 235 bytes; por 1,5 y a 4 KiB, 100 KiB. No la bajo:
   - cabe por 47 bytes: 68 235 × 1,5 son 102 353, y 100 KiB son 102 400;
   - la misma operación, abrir un mensaje firmado, daba 69 659 en armv7 antes de esta ronda, con el mismo núcleo y menos casos en el test. Eso pide 104 KiB.
2. **No se puede fijar hasta el paso 2.** `anadir_tramo` y `escribir_tramo` tienen cada uno un búfer de 16 KiB en la pila (`nucleo/src/jni/mod.rs:120`), que este test no compila. `copiar_bytes` pasa por el primero, y la llaman también las entradas más hondas (`jni/pk.rs:358` y `:412`). Si el compilador los pone en línea en la entrada, se suman a los 68 KB: unos 85 KB, que por 1,5 son 124 KiB. Es una cuenta, no una medida.
3. **Lo más hondo es empezar a abrir un archivo para un contacto** en las tres de 64 bits, y abrir un mensaje firmado en armv7. Las dos pasan por el mismo X-Wing.
4. **La clave derivada de la maestra queda en la pila** al abrir la bóveda, al fallar y al envolver. Con instrucciones de AES, 3 o 4 veces entera, hasta a 19 399 bytes de quien llama. Sin ellas (por software y armv7), a trozos: de 1 a 3 de 4. La clave de los datos no se ha visto.
5. **La copia más honda de todas** está a 46 556 bytes de quien llama, en arm64: la privada de X-Wing, al abrir una identidad. En x86_64 son 45 223 y en armv7 45 711, al abrir una clave de X-Wing.
6. **Los archivos para un contacto** dejan su clave entera al crearlos y al empezar a abrirlos. Al pasar un lote quedan trozos, salvo en armv7. Firmar un archivo no deja ninguna de las privadas que se buscan.
7. **scrypt y PBKDF2:** la clave que sale de scrypt, entera en armv7. De PBKDF2-SHA256, 2 de 5 trozos de la contraseña con el relleno de HMAC, salvo en armv7. De PBKDF2-SHA512, nada.
8. **Lo que cambia frente a la tabla de AU1-2:**
   - ChaCha20-Poly1305, al sellar y al abrir: en x86_64, 2 de 4 trozos de la clave; en arm64 y armv7, nada de ella y 3 de 4 de la de un solo uso de Poly1305. Entera queda al preparar la clave para un archivo.
   - Cascada, la clave de la capa de Serpent: al sellar y al preparar, sí; al abrir, solo en arm64.
   - SHA-1 de HIBP, en x86_64: 2 de 5 trozos (40 %), no el 80 %.
   - Argon2id, en x86_64: de la contraseña quedan 4 de 5 trozos (80 %), no el 20 %. En arm64, nada.
   - Camellia: la mitad, con los bytes del revés, en las cuatro configuraciones y las tres operaciones.
9. **Lo que AU1-2 no miraba y deja el núcleo:** la semilla de ML-KEM y las privadas de X-Wing y de Ed25519 al abrirlas, el secreto acordado de ML-KEM y de X-Wing, la privada ajustada de X25519 y la clave que sale de HKDF.

**Lo que es de la prueba y no del núcleo** va aparte, con «prueba»: el marco de la función del test que llama, donde están los argumentos y lo que el núcleo devuelve por valor. Solo ahí se han visto la semilla de Ed25519, el secreto acordado y el punto de X25519, el escalar de Edwards y el texto de un mensaje al abrirlo. La primera versión de este documento los daba como restos del núcleo.

**Para la 3.12:** en la `.so`, ese sitio lo ocupa el marco de la entrada, y tampoco lo borra un `borrar_pila` llamado desde ella. Una privada recién abierta pasa por ahí. Para que el borrado la alcance, el trabajo tiene que ir en una función que el compilador no ponga en línea con la que borra.

**Qué copias quedan depende de detalles del compilador.** En esta ronda, H0 dejó de verse en x86_64 en una versión intermedia del test y volvió al añadir otro caso, con el mismo núcleo. Por eso un «—» quiere decir «no se ha visto en este binario», nunca «no queda».

## El control de la 3.12

Es por operación (R69-3): cada una que tenga un secreto de las doce filas de `FILAS` tiene que dejar una señal suya, que son 2 trozos de 8 bytes o más, del derecho o del revés. Además, cada fila tiene que verse en alguna. Se exige en *release*, salvo AES donde va por software (y en armv7) y H0 fuera de x86_64.

Los pares de operación y secreto sin señal los imprime el test, uno por línea («sin control»): 111 en x86_64, 119 por software, 123 en arm64 y 136 en armv7. **Un 0 tras borrar no dice nada de ellos.** Las operaciones en las que no la tiene ningún secreto necesitan en la 3.12 una copia puesta adrede (R69-5):

| Operación sin ninguna señal | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|
| AES-256-GCM, sellar | la tiene | sin señal | la tiene | sin señal |
| AES-256-GCM, abrir | la tiene | sin señal | la tiene | sin señal |
| AES-256-GCM, preparar | la tiene | sin señal | la tiene | sin señal |
| Twofish-256-GCM, sellar | sin señal | sin señal | sin señal | sin señal |
| Twofish-256-GCM, abrir | sin señal | sin señal | sin señal | sin señal |
| Twofish-256-GCM, preparar | sin señal | sin señal | sin señal | sin señal |
| aes-gcm, el crate | la tiene | sin señal | la tiene | sin señal |
| chacha20poly1305, el crate | la tiene | la tiene | sin señal | sin señal |
| twofish en GCM, el crate | sin señal | sin señal | sin señal | sin señal |
| camellia en GCM, el crate | sin señal | sin señal | sin señal | sin señal |
| Argon2id | la tiene | la tiene | sin señal | sin señal |
| argon2, el crate | la tiene | la tiene | sin señal | sin señal |
| SHA3-256 | la tiene | la tiene | la tiene | sin señal |
| HMAC-SHA256 | sin señal | sin señal | sin señal | sin señal |
| HMAC-SHA512 | sin señal | sin señal | sin señal | sin señal |
| ml-kem, la clave de su semilla | sin señal | sin señal | sin señal | sin señal |
| ed25519-dalek, la clave de su semilla | sin señal | sin señal | sin señal | sin señal |
| ed25519-dalek, firmar | la tiene | la tiene | la tiene | sin señal |
| curve25519-dalek, Edwards por la base | sin señal | sin señal | sin señal | sin señal |
| mensaje firmado, abrir | sin señal | sin señal | sin señal | sin señal |
| scrypt | sin señal | sin señal | sin señal | la tiene |
| PBKDF2-SHA256 | la tiene | la tiene | la tiene | sin señal |
| PBKDF2-SHA512 | sin señal | sin señal | sin señal | sin señal |
| archivo con AES-256-GCM, cifrar el nombre y un lote | la tiene | sin señal | sin señal | sin señal |
| archivo con AES-256-GCM, abrir el nombre y un lote | la tiene | sin señal | sin señal | sin señal |
| archivo con ChaCha20-Poly1305, cifrar el nombre y un lote | la tiene | la tiene | la tiene | sin señal |
| archivo con ChaCha20-Poly1305, abrir el nombre y un lote | la tiene | la tiene | la tiene | sin señal |
| archivo con Twofish-256-GCM, cifrar el nombre y un lote | sin señal | sin señal | sin señal | sin señal |
| archivo con Twofish-256-GCM, abrir el nombre y un lote | sin señal | sin señal | sin señal | sin señal |
| archivo con Serpent-256-GCM, cifrar el nombre y un lote | sin señal | sin señal | sin señal | sin señal |
| archivo con Serpent-256-GCM, abrir el nombre y un lote | sin señal | sin señal | sin señal | sin señal |
| archivo con Camellia-256-GCM, cifrar el nombre y un lote | sin señal | sin señal | sin señal | sin señal |
| archivo con Camellia-256-GCM, abrir el nombre y un lote | sin señal | sin señal | sin señal | sin señal |
| archivo con Cascada, cifrar el nombre y un lote | la tiene | sin señal | sin señal | sin señal |
| archivo con Cascada, abrir el nombre y un lote | la tiene | sin señal | sin señal | sin señal |
| archivo para un contacto, cifrar el nombre y un lote | la tiene | la tiene | la tiene | sin señal |
| archivo para un contacto, firmar y cerrar | la tiene | la tiene | sin señal | sin señal |
| archivo para un contacto, abrir el nombre y un lote | la tiene | la tiene | la tiene | sin señal |
| archivo para un contacto, comprobar su firma | sin señal | sin señal | sin señal | sin señal |
| archivo firmado, firmar | sin señal | sin señal | sin señal | sin señal |

## La profundidad

En bytes, desde quien llama hasta el más hondo que se ha escrito. **Hay un suelo:** una operación vacía ya da 1 887 en x86_64, 2 012 en arm64 y 1 483 en armv7. Por debajo no se distingue nada, y las filas que dan esa cifra solo dicen que no pasan de ahí. «Preparar» es expandir la clave para un archivo; «el crate» es el cifrado sin el resto del núcleo.

| Operación | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|
| AES-256-GCM, sellar | 19103 | 13487 | 19676 | 12035 |
| AES-256-GCM, abrir | 18863 | 13263 | 19452 | 11875 |
| AES-256-GCM, preparar | 21087 | 19839 | 25756 | 19795 |
| ChaCha20-Poly1305, sellar | 15255 | 11123 | 17676 | 11103 |
| ChaCha20-Poly1305, abrir | 15255 | 11123 | 17676 | 11079 |
| ChaCha20-Poly1305, preparar | 20303 | 18767 | 24700 | 18767 |
| Twofish-256-GCM, sellar | 25439 | 19063 | 17516 | 18947 |
| Twofish-256-GCM, abrir | 25439 | 19063 | 17324 | 18931 |
| Twofish-256-GCM, preparar | 33727 | 27591 | 25116 | 27571 |
| Serpent-256-GCM, sellar | 14559 | 12575 | 17516 | 12479 |
| Serpent-256-GCM, abrir | 14559 | 12575 | 17500 | 12463 |
| Serpent-256-GCM, preparar | 22847 | 21103 | 25836 | 21103 |
| Camellia-256-GCM, sellar | 13279 | 11087 | 17516 | 10983 |
| Camellia-256-GCM, abrir | 13279 | 10879 | 17324 | 10839 |
| Camellia-256-GCM, preparar | 21567 | 19343 | 25180 | 19299 |
| Cascada, sellar | 25439 | 19063 | 19676 | 18947 |
| Cascada, abrir | 25439 | 19063 | 19452 | 18931 |
| Cascada, preparar | 33727 | 27591 | 25836 | 27571 |
| aes-gcm, el crate | 8495 | 3631 | 4732 | 2387 |
| chacha20poly1305, el crate | 3287 | 1887 | 2012 | 1483 |
| twofish en GCM, el crate | 14207 | 9359 | 9740 | 9463 |
| serpent en GCM, el crate | 2703 | 2383 | 2476 | 2399 |
| camellia en GCM, el crate | 2223 | 1887 | 2012 | 1483 |
| SHA-1 de HIBP | 1887 | 1887 | 2012 | 1483 |
| Argon2id | 9791 | 9791 | 7180 | 7103 |
| argon2, el crate | 9407 | 9407 | 6796 | 6911 |
| SHA-1 | 3559 | 3663 | 3700 | 3559 |
| SHA-256 | 3479 | 3595 | 3532 | 3343 |
| SHA-512 | 4271 | 3759 | 3964 | 3599 |
| SHA3-256 | 3447 | 3447 | 3532 | 3459 |
| BLAKE2b-512 | 3431 | 3431 | 3532 | 3431 |
| BLAKE3-256 | 4191 | 4191 | 3948 | 3847 |
| HMAC-SHA256 | 1887 | 1887 | 2012 | 1483 |
| HMAC-SHA512 | 2111 | 1887 | 2284 | 1607 |
| HKDF-SHA256 | 2087 | 2203 | 2052 | 1815 |
| ml-kem, la clave de su semilla | 34807 | 34807 | 34860 | 35363 |
| ml-kem, encapsular | 35111 | 35111 | 35452 | 35419 |
| ml-kem, desencapsular | 42855 | 42855 | 42540 | 43163 |
| x-wing, la clave de sus bytes | 54967 | 54967 | 55020 | 55563 |
| x-wing, encapsular | 40903 | 40903 | 41148 | 41179 |
| x-wing, desencapsular | 59911 | 59911 | 59308 | 60547 |
| hpke, enviar, sellar y exportar | 43575 | 43575 | 43852 | 43819 |
| hpke, recibir, abrir y exportar | 60919 | 60919 | 60348 | 61547 |
| ed25519-dalek, la clave de su semilla | 2239 | 2239 | 2156 | 2547 |
| ed25519-dalek, firmar | 2623 | 2623 | 2636 | 2971 |
| x25519-dalek, acordar | 2255 | 2255 | 2156 | 2883 |
| curve25519-dalek, Montgomery | 2223 | 2223 | 2124 | 2851 |
| curve25519-dalek, Edwards por la base | 1951 | 1951 | 2012 | 2131 |
| identidad, de su semilla | 55751 | 55751 | 55788 | 56451 |
| mensaje firmado, cifrar | 44903 | 44903 | 46412 | 44987 |
| mensaje firmado, abrir | 66455 | 66455 | 66044 | 68235 |
| bóveda, abrir su clave | 19023 | 13423 | 19484 | 11823 |
| bóveda, abrir su clave con otra maestra | 13199 | 11487 | 17596 | 11315 |
| bóveda, envolver su clave | 19407 | 13791 | 19916 | 12015 |
| scrypt | 1887 | 1887 | 2012 | 1483 |
| PBKDF2-SHA256 | 2359 | 2475 | 2468 | 2327 |
| PBKDF2-SHA512 | 3279 | 2767 | 3052 | 2743 |
| archivo con AES-256-GCM, cifrar el nombre y un lote | 7423 | 3471 | 3644 | 2043 |
| archivo con AES-256-GCM, abrir el nombre y un lote | 7183 | 3247 | 3420 | 1899 |
| archivo con ChaCha20-Poly1305, cifrar el nombre y un lote | 3575 | 1887 | 2268 | 1483 |
| archivo con ChaCha20-Poly1305, abrir el nombre y un lote | 3575 | 1887 | 2268 | 1483 |
| archivo con Twofish-256-GCM, cifrar el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Twofish-256-GCM, abrir el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Serpent-256-GCM, cifrar el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Serpent-256-GCM, abrir el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Camellia-256-GCM, cifrar el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Camellia-256-GCM, abrir el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Cascada, cifrar el nombre y un lote | 7423 | 3471 | 3644 | 2043 |
| archivo con Cascada, abrir el nombre y un lote | 7183 | 3247 | 3420 | 1899 |
| archivo para un contacto, crearlo | 48327 | 48327 | 48684 | 48107 |
| archivo para un contacto, cifrar el nombre y un lote | 4311 | 1955 | 2460 | 1871 |
| archivo para un contacto, firmar y cerrar | 4439 | 3327 | 3420 | 3891 |
| archivo para un contacto, empezar a abrirlo | 68199 | 68199 | 67676 | 67211 |
| archivo para un contacto, abrir el nombre y un lote | 4311 | 2895 | 2892 | 2931 |
| archivo para un contacto, comprobar su firma | 7559 | 7823 | 7692 | 8059 |
| archivo firmado, firmar | 3599 | 3599 | 3708 | 4203 |
| archivo firmado, comprobar | 7687 | 7951 | 7804 | 8547 |
| **La más honda** | **68199** | **68199** | **67676** | **68235** |
| **Por 1,5, a 4 KiB** | **100 KiB** | **100 KiB** | **100 KiB** | **100 KiB** |

## Las copias

Cada celda: **enteras · trozos de 8 bytes que están / los que hay · a cuántos bytes de quien llama está la más honda.** «rev.» son los trozos con los bytes del revés en cada palabra de 4 u 8. «prueba n/m», los trozos que están en el marco de la prueba, que no cuentan en lo demás. «—», nada.

| Operación | Secreto | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|---|
| AES-256-GCM, sellar | la clave | 3 · 4/4 · 19095 | — | 3 · 4/4 · 11916 | — |
| AES-256-GCM, abrir | la clave | 3 · 4/4 · 18855 | — | 4 · 4/4 · 17420 | — |
| AES-256-GCM, preparar | la clave | 5 · 4/4 · 19160 | — | 7 · 4/4 · 25756 | — |
| ChaCha20-Poly1305, sellar | la clave | 0 · 2/4 · 15255 | 0 · 2/4 · 11083 | — | — |
| ChaCha20-Poly1305, sellar | la de un solo uso de Poly1305 | — | 0 · 3/4 · 10647 | 0 · 3/4 · 16852 | 0 · 3/4 · 10475 |
| ChaCha20-Poly1305, abrir | la clave | 0 · 2/4 · 15255 | 0 · 2/4 · 11083 | — | — |
| ChaCha20-Poly1305, abrir | la de un solo uso de Poly1305 | — | 0 · 3/4 · 10647 | 0 · 3/4 · 16852 | 0 · 3/4 · 10459 |
| ChaCha20-Poly1305, preparar | la clave | 3 · 4/4 · 19175 | 3 · 4/4 · 17575 | 3 · 4/4 · 24700 | 3 · 4/4 · 18763 |
| ChaCha20-Poly1305, preparar | la de un solo uso de Poly1305 | — | — | — | — |
| Twofish-256-GCM, sellar | la clave | — | — | — | — |
| Twofish-256-GCM, abrir | la clave | — | — | — | — |
| Twofish-256-GCM, preparar | la clave | — | — | — | — |
| Serpent-256-GCM, sellar | la clave | 1 · 4/4 · 14551 | 1 · 4/4 · 12567 | 0 · 2/4 · 17500 | 1 · 4/4 · 12467 |
| Serpent-256-GCM, abrir | la clave | 1 · 4/4 · 14551 | 1 · 4/4 · 12567 | 1 · 4/4 · 17500 | 1 · 4/4 · 12451 |
| Serpent-256-GCM, preparar | la clave | 1 · 4/4 · 22839 | 1 · 4/4 · 21095 | 1 · 4/4 · 25836 | 1 · 4/4 · 21091 |
| Camellia-256-GCM, sellar | la clave | 0 · 0/4 · rev. 2/4 · 7559 | 0 · 0/4 · rev. 2/4 · 5575 | 0 · 0/4 · rev. 2/4 · 6140 | 0 · 0/4 · rev. 2/4 · 555 |
| Camellia-256-GCM, abrir | la clave | 0 · 0/4 · rev. 2/4 · 7559 | 0 · 0/4 · rev. 2/4 · 5575 | 0 · 0/4 · rev. 2/4 · 6140 | 0 · 0/4 · rev. 2/4 · 539 |
| Camellia-256-GCM, preparar | la clave | 0 · 0/4 · rev. 2/4 · 21175 | 0 · 0/4 · rev. 2/4 · 19055 | 0 · 0/4 · rev. 2/4 · 24685 | 0 · 0/4 · rev. 2/4 · 19115 |
| Cascada, sellar | la clave de entrada | 1 · 4/4 · 527 | 1 · 4/4 · 527 | — | — |
| Cascada, sellar | la de la capa de AES | 3 · 4/4 · 7127 | — | 2 · 4/4 · 11916 | — |
| Cascada, sellar | la de la capa de Twofish | — | — | — | — |
| Cascada, sellar | la de la capa de Serpent | 3 · 4/4 · 14551 | 3 · 4/4 · 12567 | 2 · 4/4 · 17500 | 3 · 4/4 · rev. 3/4 · 12467 |
| Cascada, abrir | la clave de entrada | 1 · 4/4 · 527 | 1 · 4/4 · 527 | 1 · 4/4 · 820 | 1 · 4/4 · 611 |
| Cascada, abrir | la de la capa de AES | 5 · 4/4 · 18855 | 2 · 4/4 · 1623 | 6 · 4/4 · 17420 | 2 · 4/4 · rev. 3/4 · 1815 |
| Cascada, abrir | la de la capa de Twofish | — | — | — | — |
| Cascada, abrir | la de la capa de Serpent | — | — | 1 · 4/4 · 17500 | — |
| Cascada, preparar | la clave de entrada | 1 · 4/4 · 9311 | 1 · 4/4 · 9087 | — | — |
| Cascada, preparar | la de la capa de AES | 2 · 4/4 · 14727 | — | 1 · 4/4 · 20236 | — |
| Cascada, preparar | la de la capa de Twofish | — | — | — | — |
| Cascada, preparar | la de la capa de Serpent | 3 · 4/4 · 22839 | 3 · 4/4 · 21095 | 3 · 4/4 · 25836 | 3 · 4/4 · rev. 3/4 · 21091 |
| aes-gcm, el crate | la clave | 0 · 2/4 · 8487 · prueba 3/4 | — | 1 · 4/4 · 2732 · prueba 3/4 | — |
| chacha20poly1305, el crate | la clave | 0 · 2/4 · 3287 | 0 · 2/4 · 891 | — | — |
| twofish en GCM, el crate | la clave | — | — | — | — |
| serpent en GCM, el crate | la clave | 1 · 4/4 · 2695 | 1 · 4/4 · 2375 | 1 · 4/4 · 2476 | 1 · 4/4 · 2387 |
| camellia en GCM, el crate | la clave | — | — | — | — |
| SHA-1 de HIBP | la contraseña en UTF-8 | 0 · 2/5 · 319 | 0 · 2/5 · 319 | 1 · 5/5 · 540 | 1 · 5/5 · 427 |
| SHA-1 de HIBP | la contraseña en UTF-16 | — | — | — | — |
| Argon2id | H0 | 2 · 8/8 · 6155 | 2 · 8/8 · 6155 | — | — |
| Argon2id | la contraseña en UTF-8 | 0 · 4/5 · 723 | 0 · 4/5 · 723 | — | — |
| Argon2id | la contraseña en UTF-16 | — | — | — | — |
| Argon2id | la clave derivada | — | — | — | — |
| argon2, el crate | H0 | 2 · 8/8 · 5771 | 2 · 8/8 · 5771 | — | — |
| SHA-1 | los datos | 1 · 6/6 · 3263 | 1 · 6/6 · 3263 | 1 · 6/6 · 3564 | 1 · 6/6 · 3387 |
| SHA-1 | el resumen | 0 · 0/2 · rev. 2/2 · 3287 | 0 · 0/2 · rev. 2/2 · 3287 | 0 · 0/2 · rev. 2/2 · 3372 | 0 · 0/2 · rev. 2/2 · 3195 |
| SHA-256 | los datos | 1 · 6/6 · 3255 | 1 · 6/6 · 3255 | 1 · 6/6 · 3340 | 1 · 6/6 · 3171 |
| SHA-256 | el resumen | — | — | — | — |
| SHA-512 | los datos | 1 · 6/6 · 3319 | 1 · 6/6 · rev. 2/6 · 3599 | 1 · 6/6 · 3420 | 1 · 6/6 · 3235 |
| SHA-512 | el resumen | — | 0 · 0/8 · rev. 2/8 · 3591 | — | 0 · 0/8 · rev. 2/8 · 3523 |
| SHA3-256 | los datos | — | — | 1 · 6/6 · 2828 | — |
| SHA3-256 | el resumen | 0 · 3/4 · 3431 | 0 · 3/4 · 3431 | — | — |
| BLAKE2b-512 | los datos | 2 · 6/6 · 3343 | 2 · 6/6 · 3343 | 2 · 6/6 · 3364 | 2 · 6/6 · 2547 |
| BLAKE2b-512 | el resumen | — | — | — | — |
| BLAKE3-256 | los datos | 0 · 6/6 · 3447 | 0 · 6/6 · 3447 | — | — |
| BLAKE3-256 | el resumen | 1 · 4/4 · 3247 | 1 · 4/4 · 3247 | 1 · 4/4 · 3372 | 1 · 4/4 · 3171 |
| HMAC-SHA256 | la clave | — | — | — | — |
| HMAC-SHA256 | la clave ⊕ ipad | — | — | — | — |
| HMAC-SHA256 | la clave ⊕ opad | — | — | — | — |
| HMAC-SHA512 | la clave | — | — | — | — |
| HMAC-SHA512 | la clave ⊕ ipad | — | — | — | — |
| HMAC-SHA512 | la clave ⊕ opad | — | — | prueba 4/4 | — |
| HKDF-SHA256 | el material | 1 · 4/4 · 255 | 1 · 4/4 · 255 | 1 · 4/4 · 564 | 1 · 4/4 · 435 |
| HKDF-SHA256 | el PRK | 0 · 1/4 · 1271 | — | — | 0 · 1/4 · 699 |
| HKDF-SHA256 | el PRK ⊕ ipad | — | — | — | — |
| HKDF-SHA256 | el PRK ⊕ opad | 1 · 4/4 · 1567 | 1 · 4/4 · 1567 | — | — |
| HKDF-SHA256 | la clave derivada | 2 · 4/4 · 1351 | 2 · 4/4 · 1351 | 2 · 4/4 · 1564 | 2 · 4/4 · rev. 3/4 · 1639 |
| ml-kem, la clave de su semilla | d (de la semilla) | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| ml-kem, la clave de su semilla | z (de la semilla) | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| ml-kem, encapsular | m | 0 · 3/4 · 2359 | 0 · 3/4 · 2359 | 2 · 4/4 · 2892 | 1 · 4/4 · 2675 |
| ml-kem, encapsular | el secreto acordado | 1 · 4/4 · 2487 · prueba 4/4 | 1 · 4/4 · 2487 · prueba 4/4 | 1 · 4/4 · 2652 · prueba 4/4 | 2 · 4/4 · 2643 · prueba 4/4 |
| ml-kem, desencapsular | z (de la semilla) | — | — | — | — |
| ml-kem, desencapsular | m | 1 · 4/4 · 10391 | 1 · 4/4 · 10391 | 2 · 4/4 · 9948 | 1 · 4/4 · 115 |
| ml-kem, desencapsular | el secreto acordado | 1 · 4/4 · 10439 · prueba 4/4 | 1 · 4/4 · 10439 · prueba 4/4 | 0 · 4/4 · 10060 · prueba 4/4 | prueba 4/4 |
| x-wing, la clave de sus bytes | la privada | 1 · 4/4 · 13159 · prueba 4/4 | 1 · 4/4 · 13159 · prueba 4/4 | 2 · 4/4 · 45788 · prueba 4/4 | 1 · 4/4 · 14803 · prueba 4/4 |
| x-wing, la clave de sus bytes | d de ML-KEM | 3 · 4/4 · 45127 | 3 · 4/4 · 45127 | 4 · 4/4 · 40604 | 3 · 4/4 · 45243 |
| x-wing, la clave de sus bytes | z de ML-KEM | 5 · 4/4 · 45223 | 5 · 4/4 · 45223 | 4 · 4/4 · 40636 | 5 · 4/4 · 45211 |
| x-wing, la clave de sus bytes | la privada de X25519 | 1 · 4/4 · 36839 | 1 · 4/4 · 36839 | 2 · 4/4 · 26588 | 2 · 4/4 · 45711 |
| x-wing, encapsular | el azar para ML-KEM | — | — | 1 · 4/4 · 7436 | — |
| x-wing, encapsular | el azar para X25519 | 0 · 2/4 · 9247 | 0 · 2/4 · 9247 | 0 · 2/4 · 9652 | 0 · 2/4 · 9491 |
| x-wing, encapsular | el secreto acordado | 2 · 4/4 · 8759 · prueba 4/4 | 2 · 4/4 · 8759 · prueba 4/4 | 4 · 4/4 · 8908 · prueba 4/4 | 2 · 4/4 · 8435 · prueba 4/4 |
| x-wing, desencapsular | la privada | — | — | — | — |
| x-wing, desencapsular | d de ML-KEM | 1 · 4/4 · 1840 | 1 · 4/4 · 1840 | 1 · 4/4 · 11677 | 1 · 4/4 · 12066 |
| x-wing, desencapsular | z de ML-KEM | 1 · 4/4 · 1873 | 1 · 4/4 · 1873 | 1 · 4/4 · 11710 | 1 · 4/4 · 12099 |
| x-wing, desencapsular | la privada de X25519 | 0 · 2/4 · 20527 | 0 · 2/4 · 20527 | 0 · 2/4 · 20292 | 0 · 2/4 · 20827 |
| x-wing, desencapsular | el secreto acordado | 0 · 3/4 · 20039 · prueba 4/4 | 0 · 3/4 · 20039 · prueba 4/4 | 2 · 4/4 · 19548 · prueba 4/4 | 0 · 2/4 · 19682 · prueba 4/4 |
| hpke, enviar, sellar y exportar | el secreto acordado | 1 · 4/4 · 11431 · prueba 1/4 | 1 · 4/4 · 11431 · prueba 1/4 | 5 · 4/4 · 11612 · prueba 1/4 | 3 · 4/4 · 11075 · prueba 2/4 |
| hpke, enviar, sellar y exportar | la clave de cifrar | 0 · 2/4 · 8279 · prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| hpke, enviar, sellar y exportar | la clave exportada | — | — | — | 0 · 0/4 · rev. 3/4 · 5647 |
| hpke, enviar, sellar y exportar | el texto | — | — | — | — |
| hpke, enviar, sellar y exportar | el azar para ML-KEM | — | — | 1 · 4/4 · 10140 | — |
| hpke, enviar, sellar y exportar | el azar para X25519 | 0 · 2/4 · 11919 | 0 · 2/4 · 11919 | 0 · 2/4 · 12356 | 0 · 2/4 · 12131 |
| hpke, recibir, abrir y exportar | el secreto acordado | 0 · 3/4 · 21047 | 0 · 3/4 · 21047 | 3 · 4/4 · 20588 | 1 · 4/4 · 20682 |
| hpke, recibir, abrir y exportar | la clave de cifrar | 0 · 2/4 · 3511 | — | — | prueba 1/4 |
| hpke, recibir, abrir y exportar | la clave exportada | — | — | — | 0 · 0/4 · rev. 3/4 · 935 |
| hpke, recibir, abrir y exportar | el texto | — | — | — | — |
| hpke, recibir, abrir y exportar | la privada | — | — | — | — |
| hpke, recibir, abrir y exportar | d de ML-KEM | — | 1 · 4/4 · 2848 | 1 · 4/4 · 12717 | 1 · 4/4 · 13066 |
| hpke, recibir, abrir y exportar | z de ML-KEM | — | 1 · 4/4 · 2881 | 1 · 4/4 · 12750 | 1 · 4/4 · 13099 |
| hpke, recibir, abrir y exportar | la privada de X25519 | 0 · 2/4 · 21535 | 0 · 2/4 · 21535 | 0 · 2/4 · 21332 | 0 · 2/4 · 21827 |
| ed25519-dalek, la clave de su semilla | la semilla | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| ed25519-dalek, la clave de su semilla | el escalar | — | — | — | — |
| ed25519-dalek, la clave de su semilla | el prefijo de los nonces | — | — | — | — |
| ed25519-dalek, firmar | la semilla | — | — | — | — |
| ed25519-dalek, firmar | el escalar | — | — | — | — |
| ed25519-dalek, firmar | el prefijo de los nonces | 1 · 4/4 · 351 | 1 · 4/4 · 351 | 1 · 4/4 · 300 | — |
| x25519-dalek, acordar | la privada | 0 · 2/4 · 879 | 0 · 2/4 · 879 | 0 · 2/4 · 1204 | 0 · 2/4 · 1155 |
| x25519-dalek, acordar | la privada ajustada | 1 · 4/4 · 887 | 1 · 4/4 · 887 | 1 · 4/4 · 1212 | 1 · 4/4 · 1163 |
| x25519-dalek, acordar | el secreto acordado | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| curve25519-dalek, Montgomery | el escalar | 0 · 2/4 · 847 · prueba 2/4 | 0 · 2/4 · 847 · prueba 2/4 | 0 · 2/4 · 1172 · prueba 2/4 | 0 · 2/4 · 1123 · prueba 2/4 |
| curve25519-dalek, Montgomery | el escalar ajustado | 1 · 4/4 · 855 · prueba 4/4 | 1 · 4/4 · 855 · prueba 4/4 | 1 · 4/4 · 1180 · prueba 4/4 | 1 · 4/4 · 1131 · prueba 4/4 |
| curve25519-dalek, Montgomery | el punto | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| curve25519-dalek, Edwards por la base | el escalar | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| identidad, de su semilla | la semilla | — | — | — | — |
| identidad, de su semilla | la privada de Ed25519 | 1 · 4/4 · 15287 · prueba 4/4 | 1 · 4/4 · 15287 · prueba 4/4 | 1 · 4/4 · 15484 · prueba 4/4 | 1 · 4/4 · 15459 · prueba 4/4 |
| identidad, de su semilla | la privada de X-Wing | 0 · 3/4 · 10405 · prueba 4/4 | 0 · 3/4 · 10405 · prueba 4/4 | 1 · 4/4 · 46556 · prueba 4/4 | 0 · 3/4 · 15249 · prueba 4/4 |
| mensaje firmado, cifrar | la semilla | — | — | — | — |
| mensaje firmado, cifrar | la privada de Ed25519 | — | — | — | — |
| mensaje firmado, cifrar | la privada de X-Wing | — | — | — | — |
| mensaje firmado, cifrar | el texto | — | — | — | 0 · 3/6 · 5482 |
| mensaje firmado, cifrar | el azar para ML-KEM | — | — | 1 · 4/4 · 12700 | — |
| mensaje firmado, cifrar | el azar para X25519 | 0 · 2/4 · 13247 | 0 · 2/4 · 13247 | 0 · 2/4 · 14916 | 0 · 2/4 · 13299 |
| mensaje firmado, abrir | la semilla | — | — | — | — |
| mensaje firmado, abrir | la privada de Ed25519 | — | — | — | — |
| mensaje firmado, abrir | la privada de X-Wing | — | — | — | — |
| mensaje firmado, abrir | el texto | prueba 6/6 | prueba 6/6 | prueba 6/6 | prueba 6/6 |
| bóveda, abrir su clave | H0 | 1 · 8/8 · 6411 | 1 · 8/8 · 6411 | — | — |
| bóveda, abrir su clave | la clave derivada de la maestra | 3 · 4/4 · 19015 | 0 · 3/4 · 246 | 4 · 4/4 · 17580 | 0 · 3/4 · 162 |
| bóveda, abrir su clave | la clave de los datos | — | — | — | — |
| bóveda, abrir su clave con otra maestra | H0 | 1 · 8/8 · 6411 | 1 · 8/8 · 6411 | — | — |
| bóveda, abrir su clave con otra maestra | la clave derivada de la maestra | 3 · 4/4 · 7303 | 0 · 3/4 · 262 | 4 · 4/4 · 17596 | 0 · 3/4 · 162 |
| bóveda, abrir su clave con otra maestra | la clave de los datos | — | — | — | — |
| bóveda, envolver su clave | H0 | 1 · 8/8 · 6539 | 1 · 8/8 · 6539 | — | — |
| bóveda, envolver su clave | la clave derivada de la maestra | 3 · 4/4 · 19399 | 0 · 1/4 · 342 | 3 · 4/4 · 12284 | 0 · 2/4 · 218 |
| bóveda, envolver su clave | la clave de los datos | — | — | — | — |
| scrypt | la contraseña | — | — | — | — |
| scrypt | la contraseña ⊕ ipad | — | — | — | — |
| scrypt | la contraseña ⊕ opad | — | — | — | — |
| scrypt | la clave derivada | — | — | — | 1 · 4/4 · rev. 3/4 · 763 |
| PBKDF2-SHA256 | la contraseña | — | — | — | — |
| PBKDF2-SHA256 | la contraseña ⊕ ipad | — | — | — | — |
| PBKDF2-SHA256 | la contraseña ⊕ opad | 0 · 2/5 · 687 | 0 · 2/5 · 687 | 0 · 2/5 · 1908 | — |
| PBKDF2-SHA256 | la clave derivada | — | — | — | — |
| PBKDF2-SHA512 | la contraseña | — | — | — | — |
| PBKDF2-SHA512 | la contraseña ⊕ ipad | — | — | — | — |
| PBKDF2-SHA512 | la contraseña ⊕ opad | — | — | — | — |
| PBKDF2-SHA512 | la clave derivada | — | — | — | — |
| archivo con AES-256-GCM, cifrar el nombre y un lote | la clave | 0 · 4/4 · 7399 | — | — | — |
| archivo con AES-256-GCM, abrir el nombre y un lote | la clave | 0 · 4/4 · 7159 | — | — | — |
| archivo con ChaCha20-Poly1305, cifrar el nombre y un lote | la clave | 0 · 2/4 · 3575 | 0 · 2/4 · 1163 | 0 · 4/4 · 2140 | — |
| archivo con ChaCha20-Poly1305, abrir el nombre y un lote | la clave | 0 · 2/4 · 3575 | 0 · 2/4 · 1163 | 0 · 4/4 · 2140 | — |
| archivo con Twofish-256-GCM, cifrar el nombre y un lote | la clave | — | — | — | — |
| archivo con Twofish-256-GCM, abrir el nombre y un lote | la clave | — | — | — | — |
| archivo con Serpent-256-GCM, cifrar el nombre y un lote | la clave | — | — | — | — |
| archivo con Serpent-256-GCM, abrir el nombre y un lote | la clave | — | — | — | — |
| archivo con Camellia-256-GCM, cifrar el nombre y un lote | la clave | — | — | — | — |
| archivo con Camellia-256-GCM, abrir el nombre y un lote | la clave | — | — | — | — |
| archivo con Cascada, cifrar el nombre y un lote | la clave | — | — | — | — |
| archivo con Cascada, cifrar el nombre y un lote | la de la capa de AES | 0 · 4/4 · 7399 | — | — | — |
| archivo con Cascada, cifrar el nombre y un lote | la de la capa de Twofish | — | — | — | — |
| archivo con Cascada, cifrar el nombre y un lote | la de la capa de Serpent | — | — | — | — |
| archivo con Cascada, abrir el nombre y un lote | la clave | — | — | — | — |
| archivo con Cascada, abrir el nombre y un lote | la de la capa de AES | 0 · 4/4 · 7159 | — | — | — |
| archivo con Cascada, abrir el nombre y un lote | la de la capa de Twofish | — | — | — | — |
| archivo con Cascada, abrir el nombre y un lote | la de la capa de Serpent | — | — | — | — |
| archivo para un contacto, crearlo | la semilla | — | — | — | — |
| archivo para un contacto, crearlo | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, crearlo | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, crearlo | el secreto acordado | — | — | — | — |
| archivo para un contacto, crearlo | la clave del archivo | 3 · 4/4 · 27575 | 3 · 4/4 · 25975 | 3 · 4/4 · 33100 | 3 · 4/4 · 26683 |
| archivo para un contacto, cifrar el nombre y un lote | la semilla | — | — | — | — |
| archivo para un contacto, cifrar el nombre y un lote | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, cifrar el nombre y un lote | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, cifrar el nombre y un lote | el secreto acordado | — | — | — | — |
| archivo para un contacto, cifrar el nombre y un lote | la clave del archivo | 0 · 2/4 · 4311 | 0 · 2/4 · 1915 | 0 · 4/4 · 2156 | — |
| archivo para un contacto, firmar y cerrar | la semilla | — | — | — | — |
| archivo para un contacto, firmar y cerrar | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, firmar y cerrar | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, firmar y cerrar | el secreto acordado | — | — | — | — |
| archivo para un contacto, firmar y cerrar | la clave del archivo | 0 · 2/4 · 4439 | 0 · 2/4 · 2027 | — | — |
| archivo para un contacto, empezar a abrirlo | la semilla | — | — | — | — |
| archivo para un contacto, empezar a abrirlo | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, empezar a abrirlo | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, empezar a abrirlo | el secreto acordado | 0 · 3/4 · 28327 | 0 · 3/4 · 28327 | 3 · 4/4 · 27916 | 0 · 2/4 · 26346 |
| archivo para un contacto, empezar a abrirlo | la clave del archivo | 3 · 4/4 · 26679 | 3 · 4/4 · 25079 | 3 · 4/4 · 32236 | 2 · 4/4 · 24635 |
| archivo para un contacto, abrir el nombre y un lote | la semilla | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | el secreto acordado | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | la clave del archivo | 0 · 2/4 · 4311 | 0 · 2/4 · 1163 | 0 · 4/4 · 2140 | — |
| archivo para un contacto, comprobar su firma | la semilla | — | — | — | — |
| archivo para un contacto, comprobar su firma | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, comprobar su firma | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, comprobar su firma | el secreto acordado | — | — | — | — |
| archivo para un contacto, comprobar su firma | la clave del archivo | — | — | — | — |
| archivo firmado, firmar | la semilla | — | — | — | — |
| archivo firmado, firmar | la privada de Ed25519 | — | — | — | — |
| archivo firmado, firmar | la privada de X-Wing | — | — | — | — |

Los datos y las salidas de los resúmenes no son secretos por sí mismos: se miden porque el núcleo resume secretos.

## Lo que no dice

- **La `.so` no es este binario.** El test compila los archivos de `src/` dentro de sí, con `--cfg test` y otras funciones en línea. A través del puente se mide en la variante canario (paso 2 de la 3.5).
- **Ni ART ni Android.** Faltan los marcos de JNI, y arm64 y armv7 son glibc con `qemu`, con las instrucciones que da `-cpu max` y no las de un móvil.
- **Otras formas del secreto:** claves expandidas, tablas, la clave de AES por software (con los bits repartidos), escalares en otra base y polinomios de ML-KEM. No verlas aquí no dice nada de ellas.
- **Los registros**, y la pila que se reserva sin escribir en ella.
- **Los textos firmados, las tarjetas y los datos de la bóveda** (`abrir_datos` y `sellar_datos`), que no tienen caso. Los datos usan el mismo AES-256-GCM que su clave.
- **La clave de una firma de archivo por dentro** (el escalar y el prefijo de Ed25519) no se busca en esa fila; sí en «ed25519-dalek, firmar».
- **El azar y el nombre de los archivos**, que no se buscan en sus casos.
- En **debug** el test corre, pero no exige nada: ese perfil deja otras copias (ahí no se ven la clave de entrada de la Cascada ni H0).
