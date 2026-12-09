package app.seguridad.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.seguridad.ui.theme.BackScaffold
import app.seguridad.ui.theme.SectionCard

private class Component(val name: String, val license: String, val url: String, val asset: String, val note: String = "")

private val components = listOf(
    Component("Kotlin, kotlinx.serialization y kotlinx.coroutines", "Apache-2.0", "https://kotlinlang.org", "apache-2.0.txt"),
    Component("AndroidX (Core, Activity, Fragment, Lifecycle, Navigation, Biometric y otras bibliotecas de AndroidX)", "Apache-2.0", "https://developer.android.com/jetpack/androidx", "apache-2.0.txt"),
    // R-8 (final review of the Abogado Digital): in the release runtime classpath, through AndroidX and Kotlin.
    Component("Guava ListenableFuture, JetBrains Annotations y JSpecify", "Apache-2.0", "https://github.com/google/guava, https://github.com/JetBrains/java-annotations y https://jspecify.dev", "apache-2.0.txt"),
    Component("Jetpack Compose y Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose", "apache-2.0.txt"),
    Component("OkHttp y Okio", "Apache-2.0", "https://square.github.io/okhttp/", "apache-2.0.txt"),
    Component("ZXing y ZXing Android Embedded", "Apache-2.0", "https://github.com/journeyapps/zxing-android-embedded", "apache-2.0.txt", "Lectura de códigos QR con la cámara. Incluye código de Barcode4J: Copyright 2002-2010 Jeremias Märki, Copyright 2005-2006 Dietmar Bürkle. Portions of this software were contributed under section 5 of the Apache License."),
    Component("Bouncy Castle", "MIT", "https://www.bouncycastle.org/", "bouncycastle.txt", "Algoritmos criptográficos: Argon2id, scrypt, ChaCha20-Poly1305, Twofish, Serpent, Camellia, SHA-3, BLAKE2b, BLAKE3, Ed25519, HPKE y el cifrado híbrido X-Wing."),
    // 3.0, part 0 (O-4): the Rust core's .so, attributed in the same PR it enters (NOTICE, «--- crates ---»).
    Component("Biblioteca estándar de Rust 1.100.1", "Apache-2.0", "https://www.rust-lang.org", "apache-2.0.txt", "En el núcleo de Clavero (libclavero_nucleo.so), con los crates de los que se compila: addr2line, adler2, cfg-if, gimli, hashbrown, libc, miniz_oxide, object, rustc-demangle y std_detect, que se ofrecen también con otras licencias y que Clavero usa con la Apache-2.0, y memchr y compiler_builtins, cuyos avisos MIT están en «Código de Rust del núcleo con la licencia MIT». La biblioteca se ofrece también con la licencia MIT; Clavero usa la Apache-2.0. Sus tablas de Unicode tienen su propia entrada."),
    // O-2 of the licence gate: the Unicode tables of the standard library (library/core/src/unicode/unicode_data.rs).
    Component("Datos de Unicode (tablas de la biblioteca estándar de Rust)", "Unicode-3.0", "https://www.unicode.org/license.txt", "unicode-3.0.txt", "Tablas de caracteres de Unicode que usa la biblioteca estándar de Rust en el núcleo de Clavero. Copyright © 1991-2024 Unicode, Inc."),
    Component("Crates de Rust del núcleo: cfg-if, jni, jni-sys, log, simd_cesu8, simdutf8, thiserror y zeroize", "Apache-2.0", "https://crates.io", "apache-2.0.txt", "Se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0."),
    // 3.0, part 1 (task 1.1, O-4): the RustCrypto crates of the primitives, with what they use. cargo tree, the three ABIs.
    Component("Crates de Rust del núcleo para las primitivas criptográficas (RustCrypto y otros): aead, aes, aes-gcm, argon2, arrayvec, base64ct, blake2, blake3, block-buffer, camellia, chacha20, chacha20poly1305, cipher, cmov, constant_time_eq, cpubits, cpufeatures, crypto-common, ctr, ctutils, digest, ghash, hkdf, hmac, hybrid-array, inout, keccak, libc, pbkdf2, poly1305, polyval, salsa20, scrypt, serpent, sha1, sha2, sha3, sponge-cursor, twofish, typenum y universal-hash", "Apache-2.0", "https://github.com/RustCrypto", "apache-2.0.txt", "Cifrados, derivación de claves y resúmenes del núcleo de Clavero (AES-GCM, ChaCha20-Poly1305, Twofish, Serpent, Camellia, Argon2id, scrypt, PBKDF2, HKDF, HMAC, SHA-1, SHA-2, SHA-3, BLAKE2 y BLAKE3). Salvo blake3 y constant_time_eq, se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0. blake3 se ofrece con CC0-1.0, Apache-2.0 y Apache-2.0 WITH LLVM-exception, y constant_time_eq con CC0-1.0, MIT-0 y Apache-2.0: Clavero usa la Apache-2.0 en los dos."),
    Component("subtle (comparaciones en tiempo constante, crate de Rust del núcleo)", "BSD-3-Clause", "https://github.com/dalek-cryptography/subtle", "bsd-3-clause-subtle.txt", "Copyright (c) 2016-2017 Isis Agora Lovecruft, Henry de Valence. Copyright (c) 2016-2024 Isis Agora Lovecruft. All rights reserved."),
    Component("Código de Rust del núcleo con la licencia MIT: los crates bytes, combine y memchr, y compiler_builtins y libm de la biblioteca estándar, y el código de polyval adaptado de BearSSL y de HPCrypt", "MIT", "https://crates.io", "mit-rust.txt", "memchr se ofrece también con la Unlicense; Clavero usa la MIT. compiler_builtins se distribuye con la MIT y con la Apache-2.0 WITH LLVM-exception a la vez. El crate polyval (que usan ghash y AES-GCM) se usa con la Apache-2.0 y lleva código adaptado de BearSSL (Copyright (c) 2016 Thomas Pornin, MIT) y de la biblioteca HPCrypt (Copyright (c) 2024 HPCrypt Contributors, Apache-2.0 y MIT)."),
    Component("libunwind y builtins de LLVM (del NDK de Android)", "Apache-2.0 WITH LLVM-exception, y NCSA o MIT en sus partes antiguas", "https://llvm.org", "llvm-ndk.txt", "Enlazados en el núcleo de Clavero: el desenrollador de la pila y las funciones auxiliares del compilador. La excepción de LLVM permite distribuir dentro de un programa compilado lo que está bajo la Apache-2.0 sin acompañar su licencia; el código que sigue bajo las licencias antiguas de LLVM lleva sus avisos, que están en este texto."),
    Component("Lista de palabras BIP-39", "MIT", "https://github.com/bitcoin/bips/blob/master/bip-0039/bip-0039-wordlists.md", "bip39.txt", "Las 2.048 palabras en inglés y las 2.048 en español, sin cambios."),
    // Task 4 of 1.4.0: data only (the list in the app, the vectors in the tests), never code. MIT asks for the notice.
    Component("Lista de palabras SLIP-0039", "MIT", "https://github.com/trezor/python-shamir-mnemonic", "slip39.txt", "Las 1.024 palabras en inglés de SLIP-0039, sin cambios, de python-shamir-mnemonic (Copyright 2019 SatoshiLabs). «Repartir un secreto» las usa para las partes. Solo se usan los datos, no el código."),
    Component("Lista de palabras larga de la EFF", "CC BY 3.0 US", "https://www.eff.org/dice", "cc-by-3.0.txt", "De la Electronic Frontier Foundation, con las mismas palabras y en el mismo orden; solo se ha quitado la columna de los números de dado. El Generador la usa para las frases y, al crear la bóveda o cambiar la contraseña maestra, la app no acepta como maestra una sola de sus palabras. Licencia: https://creativecommons.org/licenses/by/3.0/us/"),
)

/** One entry per component, each with its license text that can be unfolded. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    fun asset(name: String) =
        runCatching { context.assets.open("licenses/$name").bufferedReader().use { it.readText() } }.getOrDefault("")
    BackScaffold("Licencias", onBack) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Clavero solo usa componentes de código abierto con licencia libre y gratuita.", style = MaterialTheme.typography.bodyMedium)
            components.forEach { c ->
                var open by rememberSaveable(c.name) { mutableStateOf(false) }
                val text = remember(c.asset) { asset(c.asset) }
                SectionCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                        Text("Licencia: ${c.license}", style = MaterialTheme.typography.labelLarge)
                        if (c.note.isNotBlank()) Text(c.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(c.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { open = !open }, enabled = text.isNotBlank()) { Text(if (open) "Ocultar el texto de la licencia" else "Ver el texto de la licencia") }
                        if (open) Text(text.trim(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}
