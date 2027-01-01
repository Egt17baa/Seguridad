# Clavero 3.0, parte 3: lo que queda en la pila (tarea 3.5, pasos 1 y 2)

Son las cifras de `nucleo/tests/pila.rs`, el método de AU1-2 (`final-audit-parte-1-1.md`). De aquí sale la `ZONA` de `borrar_pila` (tarea 3.12), y lo que hoy se encuentra es su control.

## Con qué

- **Fecha y base:** 24-12-2026, sobre `3593ccfc` (el repaso de `tarea-3.5-revision.md`), con el `pila.rs` del *commit* que trae este archivo.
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

1. **La `ZONA` sigue en 104 KiB, provisional (R69-2, R71).** Lo más hondo son 68 199 bytes; por 1,5 y a 4 KiB, 100 KiB, con 101 bytes de margen. No se baja: en otra versión de este test, con el mismo núcleo, abrir un mensaje firmado dio 69 659 en armv7, y eso pide 104. El test falla si alguna profundidad por 1,5 pasa de 104 KiB.
2. **El puente no suma sus 16 KiB a lo más hondo** (H-1; «A través del puente»): baja 70 640 bytes como mucho, y la regla da justo 104 KiB. Se fija en la 3.12, con ART y la bóveda medidos (R74).
3. **Lo más hondo es empezar a abrir un archivo para un contacto,** en las cuatro. Después, abrir un mensaje firmado, con unos 62 KB. Las dos pasan por el mismo X-Wing.
4. **La clave derivada de la maestra queda en la pila** al abrir la bóveda, al fallar y al envolver. Con instrucciones de AES, 3 o 4 veces entera, hasta a 19 431 bytes de quien llama. Sin ellas (por software y armv7), a trozos: de 1 a 3 de 4. La clave de los datos no se ha visto.
5. **La copia más honda de todas** está a 46 556 bytes de quien llama, en arm64: la privada de X-Wing, al abrir una identidad. En x86_64 son 45 223 y en armv7 45 711, al abrir una clave de X-Wing.
6. **Los archivos para un contacto** dejan su clave entera al crearlos y al empezar a abrirlos. Al pasar un lote quedan trozos, salvo en armv7. Firmar un archivo no deja ninguna de las privadas que se buscan.
7. **scrypt y PBKDF2:** la clave que sale de scrypt, entera en armv7. De PBKDF2-SHA256, 2 de 5 trozos de la contraseña con el relleno de HMAC, salvo en armv7. De PBKDF2-SHA512, nada.
8. **Lo que cambia frente a la tabla de AU1-2:**
   - ChaCha20-Poly1305, al sellar y al abrir: en x86_64, 2 de 4 trozos de la clave; en arm64 y armv7, nada de ella y 3 de 4 de la de un solo uso de Poly1305. Entera queda al preparar la clave para un archivo.
   - Cascada, la clave de la capa de Serpent: al sellar y al preparar, sí; al abrir, solo en arm64.
   - SHA-1 de HIBP, en x86_64: 2 de 5 trozos (40 %), no el 80 %. En arm64 y armv7, entera.
   - Argon2id, en x86_64: de la contraseña quedan 3 de 5 trozos (60 %), no el 20 %. En arm64 y armv7, nada.
   - Camellia: la mitad, con los bytes del revés, en las cuatro configuraciones y las tres operaciones.
9. **Lo que AU1-2 no miraba y deja el núcleo:** el texto en claro de un mensaje al abrirlo, dos veces entero; la semilla de ML-KEM y las privadas de X-Wing y de Ed25519 al abrirlas; el secreto acordado de ML-KEM y de X-Wing; la privada ajustada de X25519, y la clave que sale de HKDF.

**Lo que es de la prueba y no del núcleo** va aparte, con «prueba»: el marco de la función del test que llama, con los argumentos que se pasan por valor y lo que el núcleo devuelve por valor. Al núcleo se le llama por una función que no se pone en línea (`fn nucleo`). La versión anterior no lo hacía, y escondía ahí copias del núcleo: el texto de un mensaje salía como de la prueba.

Solo en el marco de la prueba se han visto el secreto acordado de X25519, el punto de Montgomery y el escalar de Edwards. También la semilla de Ed25519 en el caso suelto del crate, pero no en el núcleo: al abrir una identidad, esa misma semilla (la privada de Ed25519) queda entera en su pila.

**Para la 3.12:** en la `.so`, ese sitio lo ocupa el marco de la entrada, y tampoco lo borra un `borrar_pila` llamado desde ella. Una privada recién abierta pasa por ahí. Para que el borrado la alcance, el trabajo tiene que ir en una función que el compilador no ponga en línea con la que borra.

**Qué copias quedan depende de detalles del compilador.** En esta ronda, H0 dejó de verse en x86_64 en una versión intermedia del test y volvió al añadir otro caso, con el mismo núcleo. Por eso un «—» quiere decir «no se ha visto en este binario», nunca «no queda».

## El control de la 3.12

Es por operación (R69-3): cada una que tenga un secreto de las trece filas de `FILAS` tiene que dejar una señal suya, que son 2 trozos de 8 bytes o más, del derecho o del revés. Además, cada fila tiene que verse en alguna. Se exige en *release*, con tres excepciones: AES donde va por software (y en armv7), H0 fuera de x86_64, y la clave de la maestra al envolver por software, donde solo se ha visto un trozo de cuatro.

**Desde el 27-12-2026 (R77), la fila de HIBP no se exige en x86_64.** Lo que queda de la contraseña depende de la glibc de la máquina, no solo del binario: el mismo ejecutable deja 2 trozos de 5 con la 2.39 (este contenedor) y ninguno con la 2.43 (la CI #216, que por eso falló). No se ha mirado qué función de la glibc lo deja o lo pisa. Se sigue midiendo y escribiendo, y en la 3.12 necesita una copia puesta adrede: en x86_64 las operaciones así pasan de 18 a 19, y por software, de 26 a 27. En arm64 y armv7 queda entera con las dos, y se sigue exigiendo.

Lo exigido sale con las dos glibc y el mismo binario en las cuatro formas (27-12-2026; la 2.43, la de Ubuntu 26.04, sin instalarla; ARM con `qemu`). Además de HIBP, entre las dos glibc solo cambian dos señales, y ninguna se exige: la contraseña en UTF-8 de «Argon2id» en x86_64 y por software, que se pierde con la 2.43, y la `d` de ML-KEM de «ml-kem, la clave de su semilla» en arm64, que aparece con ella. El test escribe la glibc encima de la tabla, y también lo exigido que se ve con lo justo, 2 trozos:

| Exigido con lo justo | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|
| Camellia-256-GCM, sellar, abrir y preparar | sí | sí | sí | sí |
| ChaCha20-Poly1305, sellar y abrir | sí | no | no | no |
| Serpent-256-GCM, sellar | no | no | sí | no |
| bóveda, envolver su clave | no | no se exige | no | sí |

Los pares de operación y secreto sin señal los imprime el test, uno por línea («sin control»): 109 en x86_64, 116 por software, 119 en arm64 y 131 en armv7. **Un 0 tras borrar no dice nada de ellos.** Las operaciones en las que no la tiene ningún secreto necesitan en la 3.12 una copia puesta adrede (R69-5):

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
| Argon2id | la tiene | la tiene | sin señal | sin señal |
| argon2, el crate | la tiene | la tiene | sin señal | sin señal |
| SHA3-256 | la tiene | la tiene | la tiene | sin señal |
| SHA-1 de HIBP | según la glibc | según la glibc | la tiene | la tiene |
| HMAC-SHA256 | sin señal | sin señal | sin señal | sin señal |
| ml-kem, la clave de su semilla | sin señal | sin señal | sin señal | sin señal |
| ed25519-dalek, la clave de su semilla | sin señal | sin señal | sin señal | sin señal |
| ed25519-dalek, firmar | la tiene | la tiene | la tiene | sin señal |
| curve25519-dalek, Edwards por la base | sin señal | sin señal | sin señal | sin señal |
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
| AES-256-GCM, sellar | 19119 | 13503 | 19676 | 12067 |
| AES-256-GCM, abrir | 18879 | 13279 | 19452 | 11891 |
| AES-256-GCM, preparar | 21087 | 19839 | 25756 | 19795 |
| ChaCha20-Poly1305, sellar | 15287 | 11139 | 17676 | 11135 |
| ChaCha20-Poly1305, abrir | 15287 | 11139 | 17676 | 11095 |
| ChaCha20-Poly1305, preparar | 20303 | 18767 | 24700 | 18767 |
| Twofish-256-GCM, sellar | 25455 | 19079 | 17516 | 18979 |
| Twofish-256-GCM, abrir | 25455 | 19079 | 17324 | 18947 |
| Twofish-256-GCM, preparar | 33727 | 27591 | 25116 | 27571 |
| Serpent-256-GCM, sellar | 14575 | 12591 | 17516 | 12511 |
| Serpent-256-GCM, abrir | 14575 | 12591 | 17500 | 12479 |
| Serpent-256-GCM, preparar | 22847 | 21103 | 25836 | 21103 |
| Camellia-256-GCM, sellar | 13295 | 11103 | 17516 | 11015 |
| Camellia-256-GCM, abrir | 13295 | 10895 | 17324 | 10855 |
| Camellia-256-GCM, preparar | 21567 | 19343 | 25180 | 19299 |
| Cascada, sellar | 25455 | 19079 | 19676 | 18979 |
| Cascada, abrir | 25455 | 19079 | 19452 | 18947 |
| Cascada, preparar | 33727 | 27591 | 25836 | 27571 |
| aes-gcm, el crate | 8559 | 3695 | 4812 | 2419 |
| chacha20poly1305, el crate | 3351 | 1887 | 2012 | 1483 |
| twofish en GCM, el crate | 10127 | 9407 | 9820 | 9479 |
| serpent en GCM, el crate | 2767 | 2447 | 2556 | 2431 |
| camellia en GCM, el crate | 2271 | 1887 | 2012 | 1483 |
| SHA-1 de HIBP | 1887 | 1887 | 2012 | 1483 |
| Argon2id | 9791 | 9791 | 7180 | 7167 |
| argon2, el crate | 9471 | 9471 | 6924 | 6975 |
| SHA-1 | 3559 | 3663 | 3700 | 3559 |
| SHA-256 | 3479 | 3595 | 3532 | 3343 |
| SHA-512 | 4271 | 3759 | 3964 | 3599 |
| SHA3-256 | 3447 | 3447 | 3532 | 3459 |
| BLAKE2b-512 | 3431 | 3431 | 3532 | 3431 |
| BLAKE3-256 | 4191 | 4191 | 3948 | 3847 |
| HMAC-SHA256 | 1887 | 1887 | 2012 | 1483 |
| HMAC-SHA512 | 2271 | 1887 | 2444 | 1751 |
| HKDF-SHA256 | 2135 | 2251 | 2100 | 1839 |
| ml-kem, la clave de su semilla | 34807 | 34807 | 34876 | 35355 |
| ml-kem, encapsular | 34007 | 34007 | 34364 | 34315 |
| ml-kem, desencapsular | 42855 | 42855 | 42540 | 43163 |
| x-wing, la clave de sus bytes | 54967 | 54967 | 55020 | 55563 |
| x-wing, encapsular | 40919 | 40919 | 41180 | 41195 |
| x-wing, desencapsular | 59911 | 59911 | 59308 | 60547 |
| hpke, enviar, sellar y exportar | 43607 | 43607 | 43884 | 43851 |
| hpke, recibir, abrir y exportar | 61031 | 61031 | 60476 | 61595 |
| ed25519-dalek, la clave de su semilla | 2447 | 2447 | 2380 | 2747 |
| ed25519-dalek, firmar | 2639 | 2639 | 2668 | 2979 |
| x25519-dalek, acordar | 2303 | 2303 | 2204 | 2931 |
| curve25519-dalek, Montgomery | 2271 | 2271 | 2172 | 2899 |
| curve25519-dalek, Edwards por la base | 1951 | 1951 | 2012 | 2131 |
| identidad, de su semilla | 55751 | 55751 | 55788 | 56451 |
| mensaje firmado, cifrar | 44951 | 44951 | 46460 | 45035 |
| mensaje firmado, abrir | 62295 | 62295 | 61740 | 62899 |
| bóveda, abrir su clave | 19023 | 13423 | 19484 | 11839 |
| bóveda, abrir su clave con otra maestra | 13231 | 11519 | 17628 | 11347 |
| bóveda, envolver su clave | 19439 | 13823 | 19948 | 12047 |
| scrypt | 1887 | 1887 | 2012 | 1483 |
| PBKDF2-SHA256 | 2407 | 2523 | 2500 | 2375 |
| PBKDF2-SHA512 | 3327 | 2815 | 3084 | 2791 |
| archivo con AES-256-GCM, cifrar el nombre y un lote | 7423 | 3471 | 3660 | 2051 |
| archivo con AES-256-GCM, abrir el nombre y un lote | 7183 | 3247 | 3436 | 1907 |
| archivo con ChaCha20-Poly1305, cifrar el nombre y un lote | 3575 | 1887 | 2284 | 1483 |
| archivo con ChaCha20-Poly1305, abrir el nombre y un lote | 3575 | 1887 | 2284 | 1483 |
| archivo con Twofish-256-GCM, cifrar el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Twofish-256-GCM, abrir el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Serpent-256-GCM, cifrar el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Serpent-256-GCM, abrir el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Camellia-256-GCM, cifrar el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Camellia-256-GCM, abrir el nombre y un lote | 1887 | 1887 | 2012 | 1483 |
| archivo con Cascada, cifrar el nombre y un lote | 7423 | 3471 | 3660 | 2051 |
| archivo con Cascada, abrir el nombre y un lote | 7183 | 3247 | 3436 | 1907 |
| archivo para un contacto, crearlo | 48327 | 48327 | 48684 | 48107 |
| archivo para un contacto, cifrar el nombre y un lote | 4311 | 1939 | 2460 | 1863 |
| archivo para un contacto, firmar y cerrar | 4503 | 3391 | 3484 | 3923 |
| archivo para un contacto, empezar a abrirlo | 68199 | 68199 | 67676 | 67211 |
| archivo para un contacto, abrir el nombre y un lote | 4311 | 2895 | 2908 | 2923 |
| archivo para un contacto, comprobar su firma | 7559 | 7839 | 7740 | 8075 |
| archivo firmado, firmar | 3695 | 3695 | 3772 | 4251 |
| archivo firmado, comprobar | 7719 | 7999 | 7884 | 8595 |
| **La más honda** | **68199** | **68199** | **67676** | **67211** |
| **Por 1,5, a 4 KiB** | **100 KiB** | **100 KiB** | **100 KiB** | **100 KiB** |

## A través del puente (paso 2)

Lo que baja cada entrada de la `.so` publicada, desde quien la llama hasta la palabra más honda que ha escrito. Están todas, y `CryptoInventarioTest` falla si una no se mide. **ART no está medido:** lo hace la CI con `scripts/emulador/pila.sh`, en Android 13 y 16, con CheckJNI y sin él.

- **Fecha y base:** 27-12-2026, con la 3.8 (etapa 1) unida, después de los cuatro Bajos de `tarea-3.5-revision.md` (P-1 a P-4). La misma máquina y el mismo compilador que arriba, en *release*, con la *feature* `canario`. Con el núcleo unido, lo más hondo de `pila.rs` sigue en 68 199 bytes en x86_64 y son 67 211 en armv7; las tablas del paso 1 no se han rehecho.
- **Cómo:** `nucleo/src/canario/medida_pila.rs` pinta 512 KiB de pila y busca lo que se ha escrito, 5 veces por entrada después de 3 sin contar. Se da la que más baja.
- **x86_64, arm64 y armv7** son de `scripts/nucleo/pila-puente.sh`, a mano: las entradas de verdad con un `JNIEnv` de mentira; arm64 y armv7, con qemu. Son **sin filtro**: cuenta cualquier palabra escrita.
- **La JVM** (x86_64) es de `PilaDelPuente.kt`, la única con llamadas de JNI de verdad. Ahí hace falta un filtro, que pide 16 palabras escritas entre 128, porque HotSpot escribe por su cuenta más abajo; un marco hondo que escriba poco se mide de menos. Con CheckJNI, como mucho 80 bytes más.
- **Los controles** bajan 64 KiB (65 536 bytes) a propósito: uno los escribe todos y el otro, solo una palabra al final, que con filtro no se ve (4 096). La altura se toma unas palabras por debajo de quien llama: 8 bytes de menos en arm64 con el disperso. Por debajo de 4 096 bytes no se distingue nada.

| Entrada | x86_64 | arm64 | armv7 | JVM, con filtro |
|---|---|---|---|---|
| Control de 64 KiB | 65560 | 65544 | 65540 | 65768 |
| Control disperso | 65536 | 65528 | 65532 | 4096 |
| Entrada vacía | 8744 | 8752 | 8516 | 8952 |
| GetByteArrayRegion | — | — | — | 9600 |
| SetByteArrayRegion | — | — | — | 9584 |
| NewByteArray | — | — | — | 9784 |
| Versión | 4096 | 4096 | 4096 | 4096 |
| Autoprueba, que no borra | 76480 | 75360 | 76392 | 76688 |
| Resumen 1 | 17720 | 17792 | 17108 | 18272 |
| Resumen 2 | 17720 | 17792 | 17108 | 18272 |
| Resumen 3 | 17720 | 17792 | 17108 | 18272 |
| Resumen 4 | 17720 | 17792 | 17108 | 18272 |
| Resumen 5 | 17720 | 17792 | 17108 | 18272 |
| Resumen 6 | 17720 | 17792 | 17108 | 18272 |
| SHA-1 de una contraseña | 4096 | 4096 | 4096 | 4096 |
| Cifrado 1, cifrar | 18328 | 17952 | 17208 | 18632 |
| Cifrado 1, abrir | 18344 | 17952 | 17208 | 18680 |
| Cifrado 2, cifrar | 17864 | 17952 | 17208 | 18496 |
| Cifrado 2, abrir | 17864 | 17952 | 17208 | 18496 |
| Cifrado 3, cifrar | 24952 | 24864 | 23472 | 25288 |
| Cifrado 3, abrir | 24968 | 24848 | 23472 | 25304 |
| Cifrado 4, cifrar | 17864 | 17952 | 17208 | 18496 |
| Cifrado 4, abrir | 17864 | 17952 | 17208 | 18496 |
| Cifrado 5, cifrar | 17864 | 17952 | 17208 | 18496 |
| Cifrado 5, abrir | 17864 | 17952 | 17208 | 18496 |
| Cifrado 6, cifrar | 24952 | 24864 | 23472 | 25288 |
| Cifrado 6, abrir | 24968 | 24848 | 23472 | 25304 |
| Argon2id | 10200 | 7424 | 7444 | 10584 |
| Argon2id en crudo | 17912 | 17968 | 17216 | 18544 |
| scrypt | 17800 | 17856 | 17144 | 18432 |
| PBKDF2 con SHA-256 | 17784 | 17840 | 17136 | 18384 |
| PBKDF2 con SHA-512 | 17784 | 17840 | 17136 | 18384 |
| Bóveda, envolver su clave | 18728 | 18304 | 17560 | 19112 |
| Bóveda, abrir su clave | 18376 | 18432 | 17592 | 19008 |
| Bóveda, sellar sus datos | 18440 | 18608 | 17624 | 19056 |
| Bóveda, abrir sus datos | 18360 | 18304 | 17488 | 18848 |
| Texto con el cifrado 1, cifrar | 18360 | 18160 | 17344 | 18744 |
| Texto con el cifrado 1, abrir | 18328 | 14320 | 12224 | 17664 |
| Texto con el cifrado 2, cifrar | 18024 | 18160 | 17344 | 18704 |
| Texto con el cifrado 2, abrir | 14728 | 12752 | 11500 | 15064 |
| Texto con el cifrado 3, cifrar | 24984 | 24944 | 23544 | 25368 |
| Texto con el cifrado 3, abrir | 24952 | 24832 | 23512 | 25288 |
| Texto con el cifrado 4, cifrar | 18024 | 18160 | 17344 | 18704 |
| Texto con el cifrado 4, abrir | 14536 | 14592 | 13804 | 14872 |
| Texto con el cifrado 5, cifrar | 18024 | 18160 | 17344 | 18704 |
| Texto con el cifrado 5, abrir | 12824 | 12672 | 11592 | 13160 |
| Texto con el cifrado 6, cifrar | 24984 | 24944 | 23544 | 25368 |
| Texto con el cifrado 6, abrir | 24952 | 24832 | 23512 | 25288 |
| Texto con contraseña, cifrar | 18360 | 18160 | 17344 | 18744 |
| Texto con contraseña, abrir | 18328 | 14320 | 12224 | 17664 |
| Archivo con el cifrado 1, nuevo | 23384 | 23344 | 20896 | 23736 |
| Archivo con el cifrado 1, empezar a abrir | 23384 | 23344 | 20896 | 23736 |
| Archivo con el cifrado 1, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 1, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 1, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 1, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 1, soltar | 4096 | 4096 | 4096 | 4096 |
| Archivo con el cifrado 2, nuevo | 21064 | 21168 | 19804 | 11008 |
| Archivo con el cifrado 2, empezar a abrir | 21064 | 21168 | 19804 | 11000 |
| Archivo con el cifrado 2, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 2, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 2, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 2, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 2, soltar | 4096 | 4096 | 4096 | 4096 |
| Archivo con el cifrado 3, nuevo | 34600 | 34592 | 32952 | 34952 |
| Archivo con el cifrado 3, empezar a abrir | 34600 | 34592 | 32952 | 34952 |
| Archivo con el cifrado 3, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 3, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 3, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 3, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 3, soltar | 4096 | 4096 | 4096 | 4096 |
| Archivo con el cifrado 4, nuevo | 24184 | 24352 | 23244 | 24536 |
| Archivo con el cifrado 4, empezar a abrir | 24184 | 24352 | 23244 | 24536 |
| Archivo con el cifrado 4, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 4, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 4, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 4, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 4, soltar | 4096 | 4096 | 4096 | 4096 |
| Archivo con el cifrado 5, nuevo | 22472 | 22432 | 21032 | 22824 |
| Archivo con el cifrado 5, empezar a abrir | 22472 | 22432 | 21032 | 22824 |
| Archivo con el cifrado 5, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 5, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 5, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 5, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 5, soltar | 4096 | 4096 | 4096 | 4096 |
| Archivo con el cifrado 6, nuevo | 34600 | 34592 | 32952 | 34888 |
| Archivo con el cifrado 6, empezar a abrir | 34600 | 34592 | 32952 | 34952 |
| Archivo con el cifrado 6, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 6, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con el cifrado 6, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 6, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con el cifrado 6, soltar | 4096 | 4096 | 4096 | 6672 |
| Archivo con contraseña, nuevo | 23384 | 23344 | 20896 | 23672 |
| Archivo con contraseña, empezar a abrir | 23384 | 23344 | 20896 | 23736 |
| Archivo con contraseña, cifrar el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con contraseña, abrir el nombre | 17736 | 17824 | 17112 | 18320 |
| Archivo con contraseña, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con contraseña, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo con contraseña, soltar | 4096 | 4096 | 4096 | 4096 |
| Identidad nueva | 60800 | 61008 | 60776 | 61088 |
| Identidad, soltar | 4096 | 4096 | 4096 | 4096 |
| Identidad, firmar | 17960 | 18064 | 17392 | 18576 |
| Comprobar una firma | 17640 | 17712 | 17060 | 18256 |
| Tarjeta, escribir | 17784 | 17920 | 17240 | 18368 |
| Tarjeta, leer | 18920 | 18992 | 18316 | 19520 |
| Tarjeta, su nombre | 17816 | 17904 | 17248 | 18368 |
| Huella | 5304 | 5296 | 4644 | 5600 |
| Texto, firmar | 4096 | 4096 | 4096 | 4096 |
| Texto, comprobar su firma | 12528 | 8640 | 8544 | 12816 |
| Archivo firmado, nuevo | 4096 | 4096 | 4096 | 4096 |
| Archivo firmado, empezar a comprobar | 4096 | 4096 | 4096 | 4096 |
| Archivo firmado, sus datos | 17464 | 17520 | 16964 | 18064 |
| Archivo firmado, firmar | 4096 | 4096 | 4096 | 4312 |
| Archivo firmado, comprobar | 11952 | 8000 | 8024 | 12224 |
| Archivo firmado, soltar | 4096 | 4096 | 4096 | 4096 |
| Mensaje, cifrar | 52656 | 53296 | 52200 | 53024 |
| Mensaje, abrir | 66944 | 65792 | 66896 | 67264 |
| Archivo para un contacto, nuevo | 54096 | 54816 | 54304 | 54448 |
| Archivo para un contacto, empezar a abrir | 70336 | 69184 | 70576 | 70640 |
| Archivo para un contacto, cifrar el nombre | 18408 | 18496 | 17784 | 18992 |
| Archivo para un contacto, abrir el nombre | 18408 | 18496 | 17784 | 18992 |
| Archivo para un contacto, cifrar un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo para un contacto, abrir un lote | 34056 | 34128 | 17052 | 34704 |
| Archivo para un contacto, cerrarlo | 18408 | 18416 | 18092 | 18728 |
| Archivo para un contacto, comprobar el final | 19016 | 19072 | 18444 | 19632 |
| Archivo para un contacto, soltar | 4096 | 4096 | 4096 | 4096 |

**Lo que dice:**

1. **H-1 no se confirma en lo más hondo.** Empezar a abrir un archivo para un contacto baja 70 336 bytes en x86_64, 69 184 en arm64 y 70 576 en armv7; en la JVM, 70 640. Son unos 2 KB más que sin el puente, no 16. En las tres `.so` de *release*, `copiar_bytes` llama a `anadir_tramo`, que es una función aparte: su búfer ya se ha devuelto cuando empieza el trabajo hondo.
2. **El filtro sí escondía marcos (P-1), pero ninguno de los más hondos.** Al empezar un archivo con ChaCha20-Poly1305 daba 10 648 bytes en x86_64, y son 21 064; en arm64 y armv7 pasa lo mismo. En x86_64 también cambian, en 1 KB o menos, algunas de AES. Las que pasan de 50 KB dan lo mismo con filtro y sin él.
3. **En los lotes el búfer sí cuenta,** y en x86_64 y arm64, dos veces. `escribir_tramo` está en línea dentro de `flujo_lote`, que por eso ocupa 16 792 y 16 832 bytes, y debajo va `anadir_tramo`, con 16 632 y 16 480. En armv7 las dos son aparte: `flujo_lote` ocupa 192 bytes y un lote baja 17 052. Aun así, un lote es la mitad de lo más hondo.
4. **Hoy lo decide el compilador.** En `nucleo/src` no hay ningún `#[inline(never)]`: se pone en la 3.12, con `borrar_pila` (R75).
5. **La `ZONA` sigue en 104 KiB, provisional hasta la 3.12 (R74).** 70 640 por 1,5 son 105 960 bytes, y 104 KiB son 106 496. La regla pasa a pedir 108 KiB con 70 998 bytes: faltan 358.
6. **La autoprueba, que baja 76 688 bytes en la JVM, queda fuera de la regla (R74):** solo usa vectores públicos y no borra.
7. **Las llamadas de JNI** añaden menos de 1 KB en la JVM (las tres filas de `…Region` y `NewByteArray`, menos la vacía). Lo que añade Android, sin medir.

## Con la bóveda y el borrado (tarea 3.12, primera mitad)

1-1-2027, la misma máquina, compilador y glibc (2.39), sobre `7adda31f` más el borrado. `pila.rs` tiene ahora 84 casos: los 77 de antes, con las cifras de arriba, y siete de la sesión (3.11). Lo más hondo sigue siendo empezar a abrir un archivo para un contacto: la bóveda no mueve la `ZONA`.

| Operación | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|
| sesión, abrir con la maestra | 22815 | 17215 | 23548 | 14867 |
| sesión, abrir con la clave | 23855 | 18255 | 24556 | 15603 |
| sesión, importar | 23071 | 17471 | 23724 | 14867 |
| sesión, crear | 22207 | 16591 | 22748 | 13891 |
| sesión, guardar una entrada | 22511 | 16895 | 23148 | 14131 |
| sesión, cambiar la maestra | 22031 | 16415 | 22700 | 13859 |
| sesión, comprobar la maestra y bloquear | 22655 | 17055 | 23356 | 14835 |

A través del puente, con `borrar_pila`. Se mide justo antes de borrar. La JVM, con filtro y con CheckJNI o sin él, igual:

| Entrada | x86_64 | arm64 | armv7 | JVM |
|---|---|---|---|---|
| Archivo para un contacto, empezar a abrir (la más honda de las que borran) | 70432 | 69264 | 70608 | 70736 |
| Mensaje, abrir | 67072 | 65888 | 66928 | 67392 |
| Identidad nueva | 60928 | 61120 | 60808 | 61216 |
| Bóveda, abrir su clave | 18584 | 18576 | 17656 | 19216 |
| Autoprueba, que no borra | 76480 | 75360 | 76392 | 76688 |

Las 23 entradas de la sesión (segunda mitad de la 3.12), medidas igual; `sesionBloquear` no borra, porque corre en el hilo principal. Ninguna mueve lo más hondo:

| Entrada | x86_64 | arm64 | armv7 | JVM |
|---|---|---|---|---|
| Sesión, cabecera de un archivo | 18088 | 18192 | 17348 | 18640 |
| Sesión, reservar | 4096 | 4096 | 4096 | 4096 |
| Sesión, crear | 21208 | 20560 | 19008 | 21960 |
| Sesión, abrir con la maestra | 22328 | 20832 | 19548 | 22760 |
| Sesión, copiar la clave | 18840 | 18976 | 18272 | 19424 |
| Sesión, abrir con la clave | 21384 | 20752 | 19420 | 21768 |
| Sesión, importar | 22744 | 21056 | 19148 | 23160 |
| Sesión, dar el borrador | 18088 | 18176 | 17356 | 18688 |
| Sesión, confirmar | 4096 | 4096 | 4096 | 4096 |
| Sesión, descartar | 4096 | 4096 | 4096 | 4096 |
| Sesión, bloquear | 4096 | 4096 | 4096 | 4096 |
| Sesión, soltar | 4096 | 4096 | 4096 | 4096 |
| Sesión, su estado | 9528 | 9584 | 8972 | 9912 |
| Sesión, sus textos | 19128 | 19280 | 18436 | 19712 |
| Sesión, comprobar la maestra | 17728 | 14768 | 12528 | 18064 |
| Sesión, nombre con la maestra | 19016 | 18352 | 17460 | 19336 |
| Sesión, cambiar la maestra | 21656 | 21776 | 19564 | 22712 |
| Sesión, es lo guardado | 18200 | 18272 | 17420 | 18800 |
| Sesión, sellar | 18168 | 18304 | 17468 | 19128 |
| Sesión, sus adjuntos | 18728 | 18816 | 18132 | 19312 |
| Sesión, cambiar | 21592 | 21680 | 19476 | 22616 |
| Sesión, la lista temporal | 19896 | 19968 | 19188 | 20496 |
| Sesión, reemplazar los datos | 21656 | 21776 | 19540 | 22696 |

**La `ZONA` que sale es 104 KiB** (70 736 por 1,5 son 106 104; 104 KiB son 106 496). El umbral es 70 997: **sobran 261 bytes.** **En ART** (CI #228, Android 13 y 16, con CheckJNI y sin él), la más honda de las que borran es la misma, con 70 768: cabe, y sobran 229. Son cifras de antes de las entradas de la sesión: la CI siguiente las repite. Si alguna pasa, se sube a 108 KiB con la cifra en el *commit* (R74).

**Tras borrar,** en las cuatro configuraciones: 0 trozos de cualquier secreto en toda la pila, también en el marco de la prueba; la zona a cero salvo los marcos del borrado y de la espera (31 bytes en x86_64, 60 en arm64 y 27 en armv7), y «no cabe», 0 veces.

**La clave de los datos sí queda en la pila** al abrir y al importar con la sesión, entera en las cuatro configuraciones y hasta a 23 847 bytes de quien llama (x86_64); antes de la 3.11 no se había visto. El borrado la quita.

**Lo que cuesta borrar** (`cargo bench --bench medidas -- pila`, x86_64, con la máquina cargada): 2,63 µs por llamada (2,07 a 2,66), y 27 µs (17 a 41) la primera de cada hilo, que además mira dónde acaba su pila y toca páginas nuevas.

**En arm64** (trabajo `medidas-arm64`, a mano; puerta 1, límite de 20 µs por llamada). Se repite si cambian `ZONA` o `poner_a_cero`, y tras la segunda mitad de la 3.12. Si la primera de un hilo pasa de 20 µs, se le dice al director.

| *Commit* | `ZONA` | Por llamada | La primera de cada hilo |
|---|---|---|---|
| `8f8f6962` (CI #228) | 104 KiB | 3,98 µs (3,97 a 4,00) | 5,10 µs (4,56 a 7,95) |

**Límites con nombre (R-13),** que el borrado no alcanza: los registros, y lo que una señal guarde de ellos por debajo de la zona (se ha visto en el test de la señal, en x86_64); los marcos por encima de la entrada; las pilas de otros hilos que tocaron el `CharArray`; las copias del Keystore; y una pila en la que la zona no quepa, que se cuenta y el canario exige que sean cero.

## Las copias

Cada celda: **enteras · trozos de 8 bytes que están / los que hay · a cuántos bytes de quien llama está la más honda.** «rev.» son los trozos con los bytes del revés en cada palabra de 4 u 8. «prueba n/m», los trozos que están en el marco de la prueba, que no cuentan en lo demás. «—», nada.

| Operación | Secreto | x86_64 | x86_64, por software | arm64 | armv7 |
|---|---|---|---|---|---|
| AES-256-GCM, sellar | la clave | 3 · 4/4 · 19111 | — | 3 · 4/4 · 11916 | — |
| AES-256-GCM, abrir | la clave | 3 · 4/4 · 18871 | — | 4 · 4/4 · 17420 | — |
| AES-256-GCM, preparar | la clave | 5 · 4/4 · 19160 | — | 7 · 4/4 · 25756 | — |
| ChaCha20-Poly1305, sellar | la clave | 0 · 2/4 · 15287 | 0 · 2/4 · 11099 | — | — |
| ChaCha20-Poly1305, sellar | la de un solo uso de Poly1305 | — | 0 · 3/4 · 10663 | 0 · 3/4 · 16852 | 0 · 3/4 · 10507 |
| ChaCha20-Poly1305, abrir | la clave | 0 · 2/4 · 15287 | 0 · 2/4 · 11099 | — | — |
| ChaCha20-Poly1305, abrir | la de un solo uso de Poly1305 | — | 0 · 3/4 · 10663 | 0 · 3/4 · 16852 | 0 · 3/4 · 10475 |
| ChaCha20-Poly1305, preparar | la clave | 3 · 4/4 · 19175 | 3 · 4/4 · 17575 | 3 · 4/4 · 24700 | 3 · 4/4 · 18763 |
| ChaCha20-Poly1305, preparar | la de un solo uso de Poly1305 | — | — | — | — |
| Twofish-256-GCM, sellar | la clave | — | — | — | — |
| Twofish-256-GCM, abrir | la clave | — | — | — | — |
| Twofish-256-GCM, preparar | la clave | — | — | — | — |
| Serpent-256-GCM, sellar | la clave | 1 · 4/4 · 14567 | 1 · 4/4 · 12583 | 0 · 2/4 · 17500 | 1 · 4/4 · 12499 |
| Serpent-256-GCM, abrir | la clave | 1 · 4/4 · 14567 | 1 · 4/4 · 12583 | 1 · 4/4 · 17500 | 1 · 4/4 · 12467 |
| Serpent-256-GCM, preparar | la clave | 1 · 4/4 · 22839 | 1 · 4/4 · 21095 | 1 · 4/4 · 25836 | 1 · 4/4 · 21091 |
| Camellia-256-GCM, sellar | la clave | 0 · 0/4 · rev. 2/4 · 7575 | 0 · 0/4 · rev. 2/4 · 5591 | 0 · 0/4 · rev. 2/4 · 6140 | 0 · 0/4 · rev. 2/4 · 587 |
| Camellia-256-GCM, abrir | la clave | 0 · 0/4 · rev. 2/4 · 7575 | 0 · 0/4 · rev. 2/4 · 5591 | 0 · 0/4 · rev. 2/4 · 6140 | 0 · 0/4 · rev. 2/4 · 555 |
| Camellia-256-GCM, preparar | la clave | 0 · 0/4 · rev. 2/4 · 21175 | 0 · 0/4 · rev. 2/4 · 19055 | 0 · 0/4 · rev. 2/4 · 24685 | 0 · 0/4 · rev. 2/4 · 19115 |
| Cascada, sellar | la clave de entrada | 1 · 4/4 · 543 | 1 · 4/4 · 543 | — | 0 · 1/4 · 635 |
| Cascada, sellar | la de la capa de AES | 3 · 4/4 · 7143 | — | 2 · 4/4 · 11916 | — |
| Cascada, sellar | la de la capa de Twofish | — | — | — | — |
| Cascada, sellar | la de la capa de Serpent | 3 · 4/4 · 14567 | 3 · 4/4 · 12583 | 2 · 4/4 · 17500 | 3 · 4/4 · rev. 3/4 · 12499 |
| Cascada, abrir | la clave de entrada | 1 · 4/4 · 543 | 1 · 4/4 · 543 | 1 · 4/4 · 820 | 1 · 4/4 · 635 |
| Cascada, abrir | la de la capa de AES | 5 · 4/4 · 18871 | 2 · 4/4 · 1639 | 6 · 4/4 · 17420 | 2 · 4/4 · rev. 3/4 · 1839 |
| Cascada, abrir | la de la capa de Twofish | — | — | — | — |
| Cascada, abrir | la de la capa de Serpent | — | — | 1 · 4/4 · 17500 | — |
| Cascada, preparar | la clave de entrada | 1 · 4/4 · 9311 | 1 · 4/4 · 9087 | — | — |
| Cascada, preparar | la de la capa de AES | 2 · 4/4 · 14727 | — | 1 · 4/4 · 20236 | — |
| Cascada, preparar | la de la capa de Twofish | — | — | — | — |
| Cascada, preparar | la de la capa de Serpent | 3 · 4/4 · 22839 | 3 · 4/4 · 21095 | 3 · 4/4 · 25836 | 3 · 4/4 · rev. 3/4 · 21091 |
| aes-gcm, el crate | la clave | 0 · 4/4 · 8551 | — | 1 · 4/4 · 2812 | — |
| chacha20poly1305, el crate | la clave | 0 · 2/4 · 3351 | 0 · 2/4 · 939 | — | — |
| twofish en GCM, el crate | la clave | — | — | — | — |
| serpent en GCM, el crate | la clave | 1 · 4/4 · 2759 | 1 · 4/4 · 2439 | 1 · 4/4 · 2556 | 1 · 4/4 · 2419 |
| camellia en GCM, el crate | la clave | 0 · 0/4 · rev. 2/4 · 807 | 0 · 0/4 · rev. 2/4 · 399 | 0 · 0/4 · rev. 2/4 · 428 | 0 · 0/4 · rev. 2/4 · 371 |
| SHA-1 de HIBP | la contraseña en UTF-8 | 0 · 2/5 · 367 | 0 · 2/5 · 367 | 1 · 5/5 · 604 | 1 · 5/5 · 483 |
| SHA-1 de HIBP | la contraseña en UTF-16 | — | — | — | — |
| Argon2id | H0 | 2 · 8/8 · 6155 | 2 · 8/8 · 6155 | — | — |
| Argon2id | la contraseña en UTF-8 | 0 · 3/5 · 747 | 0 · 3/5 · 747 | — | — |
| Argon2id | la contraseña en UTF-16 | — | — | — | — |
| Argon2id | la clave derivada | — | — | — | — |
| argon2, el crate | H0 | 2 · 8/8 · 5835 | 2 · 8/8 · 5835 | — | — |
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
| HMAC-SHA512 | la clave ⊕ opad | 0 · 2/4 · 615 | 0 · 2/4 · 615 | 1 · 4/4 · 572 | 0 · 2/4 · 779 |
| HKDF-SHA256 | el material | 1 · 4/4 · 303 | 1 · 4/4 · 303 | 1 · 4/4 · 612 | 1 · 4/4 · 459 |
| HKDF-SHA256 | el PRK | 0 · 1/4 · 1319 | — | — | 0 · 1/4 · 723 |
| HKDF-SHA256 | el PRK ⊕ ipad | — | — | — | — |
| HKDF-SHA256 | el PRK ⊕ opad | 1 · 4/4 · 1615 | 1 · 4/4 · 1615 | — | — |
| HKDF-SHA256 | la clave derivada | 2 · 4/4 · 1399 | 2 · 4/4 · 1399 | 2 · 4/4 · 1612 | 2 · 4/4 · rev. 3/4 · 1663 |
| ml-kem, la clave de su semilla | d (de la semilla) | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| ml-kem, la clave de su semilla | z (de la semilla) | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| ml-kem, encapsular | m | 0 · 1/4 · 1255 | 0 · 1/4 · 1255 | 2 · 4/4 · 1804 | 1 · 4/4 · 1571 |
| ml-kem, encapsular | el secreto acordado | 2 · 4/4 · 1383 · prueba 4/4 | 2 · 4/4 · 1383 · prueba 4/4 | 1 · 4/4 · 1564 · prueba 4/4 | 2 · 4/4 · 1539 · prueba 4/4 |
| ml-kem, desencapsular | z (de la semilla) | — | — | — | — |
| ml-kem, desencapsular | m | 1 · 4/4 · 10391 | 1 · 4/4 · 10391 | 2 · 4/4 · 9948 | 1 · 4/4 · 115 |
| ml-kem, desencapsular | el secreto acordado | 1 · 4/4 · 10439 · prueba 4/4 | 1 · 4/4 · 10439 · prueba 4/4 | 0 · 4/4 · 10060 · prueba 4/4 | prueba 4/4 |
| x-wing, la clave de sus bytes | la privada | 1 · 4/4 · 13159 · prueba 4/4 | 1 · 4/4 · 13159 · prueba 4/4 | 2 · 4/4 · 45788 · prueba 4/4 | 1 · 4/4 · 14803 · prueba 4/4 |
| x-wing, la clave de sus bytes | d de ML-KEM | 3 · 4/4 · 45127 | 3 · 4/4 · 45127 | 4 · 4/4 · 40604 | 3 · 4/4 · 45243 |
| x-wing, la clave de sus bytes | z de ML-KEM | 5 · 4/4 · 45223 | 5 · 4/4 · 45223 | 4 · 4/4 · 40636 | 5 · 4/4 · 45211 |
| x-wing, la clave de sus bytes | la privada de X25519 | 1 · 4/4 · 36839 | 1 · 4/4 · 36839 | 2 · 4/4 · 26588 | 2 · 4/4 · 45711 |
| x-wing, encapsular | el azar para ML-KEM | — | — | 1 · 4/4 · 7468 | — |
| x-wing, encapsular | el azar para X25519 | 0 · 2/4 · 9263 | 0 · 2/4 · 9263 | 0 · 2/4 · 9684 | 0 · 2/4 · 9507 |
| x-wing, encapsular | el secreto acordado | 2 · 4/4 · 8775 · prueba 4/4 | 2 · 4/4 · 8775 · prueba 4/4 | 4 · 4/4 · 8940 · prueba 4/4 | 2 · 4/4 · 8451 · prueba 4/4 |
| x-wing, desencapsular | la privada | — | — | — | — |
| x-wing, desencapsular | d de ML-KEM | 1 · 4/4 · 1840 | 1 · 4/4 · 1840 | 1 · 4/4 · 11677 | 1 · 4/4 · 12066 |
| x-wing, desencapsular | z de ML-KEM | 1 · 4/4 · 1873 | 1 · 4/4 · 1873 | 1 · 4/4 · 11710 | 1 · 4/4 · 12099 |
| x-wing, desencapsular | la privada de X25519 | 0 · 2/4 · 20527 | 0 · 2/4 · 20527 | 0 · 2/4 · 20292 | 0 · 2/4 · 20827 |
| x-wing, desencapsular | el secreto acordado | 0 · 3/4 · 20039 · prueba 4/4 | 0 · 3/4 · 20039 · prueba 4/4 | 2 · 4/4 · 19548 · prueba 4/4 | 0 · 2/4 · 19682 · prueba 4/4 |
| hpke, enviar, sellar y exportar | el secreto acordado | 1 · 4/4 · 11463 | 1 · 4/4 · 11463 | 5 · 4/4 · 11644 | 3 · 4/4 · 11107 |
| hpke, enviar, sellar y exportar | la clave de cifrar | 3 · 4/4 · 8311 | 3 · 4/4 · 3895 | 3 · 4/4 · 4012 | 3 · 4/4 · 3875 |
| hpke, enviar, sellar y exportar | la clave exportada | — | — | — | 0 · 0/4 · rev. 3/4 · 5679 |
| hpke, enviar, sellar y exportar | el texto | — | — | — | — |
| hpke, enviar, sellar y exportar | el azar para ML-KEM | — | — | 1 · 4/4 · 10172 | — |
| hpke, enviar, sellar y exportar | el azar para X25519 | 0 · 2/4 · 11951 | 0 · 2/4 · 11951 | 0 · 2/4 · 12388 | 0 · 2/4 · 12163 |
| hpke, recibir, abrir y exportar | el secreto acordado | 0 · 3/4 · 21159 | 0 · 3/4 · 21159 | 3 · 4/4 · 20716 | 1 · 4/4 · 20730 |
| hpke, recibir, abrir y exportar | la clave de cifrar | 0 · 2/4 · 3607 | 0 · 1/4 · 239 | 0 · 1/4 · 308 | 0 · 2/4 · 195 |
| hpke, recibir, abrir y exportar | la clave exportada | — | — | — | 0 · 0/4 · rev. 3/4 · 983 |
| hpke, recibir, abrir y exportar | el texto | — | — | — | — |
| hpke, recibir, abrir y exportar | la privada | — | — | — | — |
| hpke, recibir, abrir y exportar | d de ML-KEM | — | 1 · 4/4 · 2960 | 1 · 4/4 · 12845 | 1 · 4/4 · 13114 |
| hpke, recibir, abrir y exportar | z de ML-KEM | — | 1 · 4/4 · 2993 | 1 · 4/4 · 12878 | 1 · 4/4 · 13147 |
| hpke, recibir, abrir y exportar | la privada de X25519 | 0 · 2/4 · 21647 | 0 · 2/4 · 21647 | 0 · 2/4 · 21460 | 0 · 2/4 · 21875 |
| ed25519-dalek, la clave de su semilla | la semilla | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| ed25519-dalek, la clave de su semilla | el escalar | — | — | — | — |
| ed25519-dalek, la clave de su semilla | el prefijo de los nonces | — | — | — | — |
| ed25519-dalek, firmar | la semilla | — | — | — | — |
| ed25519-dalek, firmar | el escalar | — | — | — | — |
| ed25519-dalek, firmar | el prefijo de los nonces | 1 · 4/4 · 367 | 1 · 4/4 · 367 | 1 · 4/4 · 332 | — |
| x25519-dalek, acordar | la privada | 0 · 2/4 · 927 | 0 · 2/4 · 927 | 0 · 2/4 · 1252 | 0 · 2/4 · 1203 |
| x25519-dalek, acordar | la privada ajustada | 1 · 4/4 · 935 | 1 · 4/4 · 935 | 2 · 4/4 · 1260 | 2 · 4/4 · 1211 |
| x25519-dalek, acordar | el secreto acordado | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| curve25519-dalek, Montgomery | el escalar | 0 · 2/4 · 895 · prueba 4/4 | 0 · 2/4 · 895 · prueba 4/4 | 0 · 2/4 · 1220 · prueba 4/4 | 0 · 2/4 · 1171 · prueba 4/4 |
| curve25519-dalek, Montgomery | el escalar ajustado | 1 · 4/4 · 903 · prueba 2/4 | 1 · 4/4 · 903 · prueba 2/4 | 2 · 4/4 · 1228 · prueba 2/4 | 2 · 4/4 · 1179 · prueba 2/4 |
| curve25519-dalek, Montgomery | el punto | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| curve25519-dalek, Edwards por la base | el escalar | prueba 4/4 | prueba 4/4 | prueba 4/4 | prueba 4/4 |
| identidad, de su semilla | la semilla | — | — | — | — |
| identidad, de su semilla | la privada de Ed25519 | 1 · 4/4 · 15287 · prueba 4/4 | 1 · 4/4 · 15287 · prueba 4/4 | 1 · 4/4 · 15484 · prueba 4/4 | 1 · 4/4 · 15459 · prueba 4/4 |
| identidad, de su semilla | la privada de X-Wing | 0 · 3/4 · 10405 · prueba 4/4 | 0 · 3/4 · 10405 · prueba 4/4 | 1 · 4/4 · 46556 · prueba 4/4 | 0 · 3/4 · 15249 · prueba 4/4 |
| mensaje firmado, cifrar | la semilla | — | — | — | — |
| mensaje firmado, cifrar | la privada de Ed25519 | — | — | — | — |
| mensaje firmado, cifrar | la privada de X-Wing | — | — | — | — |
| mensaje firmado, cifrar | el texto | — | — | — | 0 · 3/6 · 5530 |
| mensaje firmado, cifrar | el azar para ML-KEM | — | — | 1 · 4/4 · 12748 | — |
| mensaje firmado, cifrar | el azar para X25519 | 0 · 2/4 · 13295 | 0 · 2/4 · 13295 | 0 · 2/4 · 14964 | 0 · 2/4 · 13347 |
| mensaje firmado, abrir | la semilla | — | — | — | — |
| mensaje firmado, abrir | la privada de Ed25519 | — | — | — | — |
| mensaje firmado, abrir | la privada de X-Wing | — | — | — | — |
| mensaje firmado, abrir | el texto | 2 · 6/6 · 2829 | 2 · 6/6 · 2829 | 2 · 6/6 · 2770 | 2 · 6/6 · 2809 |
| bóveda, abrir su clave | H0 | 1 · 8/8 · 6411 | 1 · 8/8 · 6411 | — | — |
| bóveda, abrir su clave | la clave derivada de la maestra | 3 · 4/4 · 19015 | 0 · 3/4 · 246 | 4 · 4/4 · 17580 | 0 · 3/4 · 186 |
| bóveda, abrir su clave | la clave de los datos | — | — | — | — |
| bóveda, abrir su clave con otra maestra | H0 | 1 · 8/8 · 6475 | 1 · 8/8 · 6475 | — | — |
| bóveda, abrir su clave con otra maestra | la clave derivada de la maestra | 3 · 4/4 · 7335 | 0 · 3/4 · 294 | 4 · 4/4 · 17628 | 0 · 3/4 · 202 |
| bóveda, abrir su clave con otra maestra | la clave de los datos | — | — | — | — |
| bóveda, envolver su clave | H0 | 1 · 8/8 · 6603 | 1 · 8/8 · 6603 | — | — |
| bóveda, envolver su clave | la clave derivada de la maestra | 3 · 4/4 · 19431 | 0 · 1/4 · 374 | 3 · 4/4 · 12316 | 0 · 2/4 · 258 |
| bóveda, envolver su clave | la clave de los datos | — | — | — | — |
| scrypt | la contraseña | — | — | — | — |
| scrypt | la contraseña ⊕ ipad | — | — | — | — |
| scrypt | la contraseña ⊕ opad | — | — | — | — |
| scrypt | la clave derivada | — | — | — | 1 · 4/4 · rev. 3/4 · 811 |
| PBKDF2-SHA256 | la contraseña | — | — | — | — |
| PBKDF2-SHA256 | la contraseña ⊕ ipad | — | — | — | — |
| PBKDF2-SHA256 | la contraseña ⊕ opad | 0 · 2/5 · 735 | 0 · 2/5 · 735 | 0 · 2/5 · 1940 | — |
| PBKDF2-SHA256 | la clave derivada | — | — | — | — |
| PBKDF2-SHA512 | la contraseña | — | — | — | — |
| PBKDF2-SHA512 | la contraseña ⊕ ipad | — | — | — | — |
| PBKDF2-SHA512 | la contraseña ⊕ opad | — | — | — | — |
| PBKDF2-SHA512 | la clave derivada | — | — | — | — |
| archivo con AES-256-GCM, cifrar el nombre y un lote | la clave | 0 · 4/4 · 7399 | — | — | — |
| archivo con AES-256-GCM, abrir el nombre y un lote | la clave | 0 · 4/4 · 7159 | — | — | — |
| archivo con ChaCha20-Poly1305, cifrar el nombre y un lote | la clave | 0 · 2/4 · 3575 | 0 · 2/4 · 1163 | 0 · 4/4 · 2156 | — |
| archivo con ChaCha20-Poly1305, abrir el nombre y un lote | la clave | 0 · 2/4 · 3575 | 0 · 2/4 · 1163 | 0 · 4/4 · 2156 | — |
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
| archivo para un contacto, cifrar el nombre y un lote | la clave del archivo | 0 · 2/4 · 4311 | 0 · 2/4 · 1899 | 0 · 4/4 · 2156 | — |
| archivo para un contacto, firmar y cerrar | la semilla | — | — | — | — |
| archivo para un contacto, firmar y cerrar | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, firmar y cerrar | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, firmar y cerrar | el secreto acordado | — | — | — | — |
| archivo para un contacto, firmar y cerrar | la clave del archivo | 0 · 2/4 · 4503 | 0 · 2/4 · 2091 | — | — |
| archivo para un contacto, empezar a abrirlo | la semilla | — | — | — | — |
| archivo para un contacto, empezar a abrirlo | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, empezar a abrirlo | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, empezar a abrirlo | el secreto acordado | 0 · 3/4 · 28327 | 0 · 3/4 · 28327 | 3 · 4/4 · 27916 | 0 · 2/4 · 26346 |
| archivo para un contacto, empezar a abrirlo | la clave del archivo | 3 · 4/4 · 26679 | 3 · 4/4 · 25079 | 3 · 4/4 · 32236 | 2 · 4/4 · 24635 |
| archivo para un contacto, abrir el nombre y un lote | la semilla | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | la privada de Ed25519 | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | la privada de X-Wing | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | el secreto acordado | — | — | — | — |
| archivo para un contacto, abrir el nombre y un lote | la clave del archivo | 0 · 2/4 · 4311 | 0 · 2/4 · 1163 | 0 · 4/4 · 2156 | — |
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

- **La `.so` no es este binario.** El test compila los archivos de `src/` dentro de sí, con `--cfg test` y otras funciones en línea. La medida a través del puente sí es de una `.so`, pero de la variante `canario`, que lleva además su gancho en la bóveda.
- **Ni ART ni Android.** Faltan los marcos de Android dentro de las llamadas de JNI, y arm64 y armv7 son glibc con `qemu`, con las instrucciones que da `-cpu max` y no las de un móvil.
- **Otras formas del secreto:** claves expandidas, tablas, la clave de AES por software (con los bits repartidos), escalares en otra base y polinomios de ML-KEM. No verlas aquí no dice nada de ellas.
- **Los registros**, y la pila que se reserva sin escribir en ella.
- **Los textos firmados, las tarjetas y los datos de la bóveda** (`abrir_datos` y `sellar_datos`), que no tienen caso. Los datos usan el mismo AES-256-GCM que su clave.
- **La clave de una firma de archivo por dentro** (el escalar y el prefijo de Ed25519) no se busca en esa fila; sí en «ed25519-dalek, firmar».
- **El azar y el nombre de los archivos**, que no se buscan en sus casos.
- En **debug** el test corre, pero no exige nada: ese perfil deja otras copias (ahí no se ven la clave de entrada de la Cascada ni H0).
