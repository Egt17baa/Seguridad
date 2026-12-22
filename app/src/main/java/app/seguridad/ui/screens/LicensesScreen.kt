// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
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
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

private class Component(val name: String, val license: String, val url: String, val asset: String, val note: String = "")

// 3.0, task 1.7 bis (O-6 of the GPLv3 opinion and O-2 of its addendum): Clavero first, with its licence and section 7.
private val components = listOf(
    Component("Clavero", "GPL-3.0-only", "https://github.com/Egt17baa/Seguridad", "gpl-3.0.txt", "© 2026 Egt17baa. Términos adicionales de la sección 7 en NOTICE. Las versiones hasta la 2.1.3 se publicaron con la licencia Apache-2.0."),
    Component("Kotlin, kotlinx.serialization y kotlinx.coroutines", "Apache-2.0", "https://kotlinlang.org", "apache-2.0.txt"),
    Component("AndroidX (Core, Activity, Fragment, Lifecycle, Navigation, Biometric y otras bibliotecas de AndroidX)", "Apache-2.0", "https://developer.android.com/jetpack/androidx", "apache-2.0.txt"),
    // R-8 (final review of the Abogado Digital): in the release runtime classpath, through AndroidX and Kotlin.
    Component("Guava ListenableFuture, JetBrains Annotations y JSpecify", "Apache-2.0", "https://github.com/google/guava, https://github.com/JetBrains/java-annotations y https://jspecify.dev", "apache-2.0.txt"),
    Component("Jetpack Compose y Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose", "apache-2.0.txt"),
    Component("OkHttp y Okio", "Apache-2.0", "https://square.github.io/okhttp/", "apache-2.0.txt"),
    Component("ZXing y ZXing Android Embedded", "Apache-2.0", "https://github.com/journeyapps/zxing-android-embedded", "apache-2.0.txt", "Lectura de códigos QR con la cámara. Incluye código de Barcode4J: Copyright 2002-2010 Jeremias Märki, Copyright 2005-2006 Dietmar Bürkle. Portions of this software were contributed under section 5 of the Apache License."),
    Component("Bouncy Castle", "MIT", "https://www.bouncycastle.org/", "bouncycastle.txt", "Operaciones criptográficas que aún no hace el núcleo en Rust; entre ellas, las firmas Ed25519, HPKE, el cifrado híbrido X-Wing, leer exportaciones cifradas de otras apps, el «Laboratorio de hashes» y «Repartir un secreto»."),
    // 3.0, part 0 (O-4): the Rust core's .so, attributed in the same PR it enters (NOTICE, «--- crates ---»).
    Component("Biblioteca estándar de Rust 1.100.1", "Apache-2.0", "https://www.rust-lang.org", "apache-2.0.txt", "En el núcleo de Clavero (libclavero_nucleo.so), con los crates de los que se compila: addr2line, adler2, cfg-if, gimli, hashbrown, libc, miniz_oxide, object, rustc-demangle y std_detect, que se ofrecen también con otras licencias y que Clavero usa con la Apache-2.0, y memchr y compiler_builtins, cuyos avisos MIT están en «Código de Rust del núcleo con la licencia MIT». La biblioteca se ofrece también con la licencia MIT; Clavero usa la Apache-2.0. Sus tablas de Unicode tienen su propia entrada."),
    // O-2 of the licence gate: the Unicode tables of the standard library (library/core/src/unicode/unicode_data.rs).
    Component("Datos de Unicode (tablas de la biblioteca estándar de Rust)", "Unicode-3.0", "https://www.unicode.org/license.txt", "unicode-3.0.txt", "Tablas de caracteres de Unicode que usa la biblioteca estándar de Rust en el núcleo de Clavero. Copyright © 1991-2024 Unicode, Inc."),
    Component("Crates de Rust del núcleo: cfg-if, jni, jni-sys, log, simd_cesu8, simdutf8, thiserror y zeroize", "Apache-2.0", "https://crates.io", "apache-2.0.txt", "Se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0."),
    // 3.0, part 1 (task 1.1, O-4): the RustCrypto crates of the primitives, with what they use. cargo tree, the three ABIs.
    Component("Crates de Rust del núcleo para las primitivas criptográficas (RustCrypto y otros): aead, aes, aes-gcm, argon2, arrayvec, base64ct, blake2, blake3, block-buffer, camellia, chacha20, chacha20poly1305, cipher, cmov, constant_time_eq, cpubits, cpufeatures, crypto-common, ctr, ctutils, digest, ed25519, ghash, hkdf, hmac, hpke, hybrid-array, inout, keccak, kem, libc, ml-kem, module-lattice, num-traits, pbkdf2, poly1305, polyval, rand_core, salsa20, scrypt, serpent, sha1, sha2, sha3, shake, signature, sponge-cursor, tinyvec, turboshake, typenum, universal-hash y x-wing", "Apache-2.0", "https://github.com/RustCrypto", "apache-2.0.txt", "Cifrados, derivación de claves, resúmenes y piezas de la clave pública del núcleo de Clavero (AES-GCM, ChaCha20-Poly1305, Serpent, Camellia, Argon2id, scrypt, PBKDF2, HKDF, HMAC, SHA-1, SHA-2, SHA-3, BLAKE2, BLAKE3, HPKE, ML-KEM y X-Wing). Salvo blake3 y constant_time_eq, se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0. blake3 se ofrece con CC0-1.0, Apache-2.0 y Apache-2.0 WITH LLVM-exception, y constant_time_eq con CC0-1.0, MIT-0 y Apache-2.0: Clavero usa la Apache-2.0 en los dos."),
    // 3.0, part 2 (task 2.1; O-2 to O-4 of the Abogado): each BSD-3-Clause crate with its own notice, and the Unicode tables of the NFC.
    Component("subtle (crate de Rust del núcleo)", "BSD-3-Clause", "https://github.com/dalek-cryptography/subtle", "bsd-3-clause-subtle.txt", "Copyright (c) 2016-2017 Isis Agora Lovecruft, Henry de Valence. Copyright (c) 2016-2024 Isis Agora Lovecruft. All rights reserved."),
    Component("curve25519-dalek (crate de Rust del núcleo)", "BSD-3-Clause", "https://github.com/dalek-cryptography/curve25519-dalek", "bsd-3-clause-curve25519-dalek.txt", "Copyright (c) 2016-2021 isis agora lovecruft. Copyright (c) 2016-2021 Henry de Valence. Copyright (c) 2025-2026 The Beneficial AI Foundation. Partes derivadas de la implementación de Ed25519 en Go: Copyright (c) 2012 The Go Authors. All rights reserved."),
    Component("ed25519-dalek (crate de Rust del núcleo)", "BSD-3-Clause", "https://github.com/dalek-cryptography/curve25519-dalek", "bsd-3-clause-ed25519-dalek.txt", "Copyright (c) 2017-2019 isis agora lovecruft. All rights reserved."),
    Component("x25519-dalek (crate de Rust del núcleo)", "BSD-3-Clause", "https://github.com/dalek-cryptography/curve25519-dalek", "bsd-3-clause-x25519-dalek.txt", "Copyright (c) 2017-2021 isis agora lovecruft. Copyright (c) 2019-2021 DebugSteven. All rights reserved."),
    Component("unicode-normalization (crate de Rust del núcleo y sus tablas de Unicode)", "Apache-2.0 y Unicode-3.0", "https://github.com/unicode-rs/unicode-normalization", "unicode-3.0-normalization.txt", "Normalización de texto. El código se ofrece también con la licencia MIT; Clavero usa la Apache-2.0. Las tablas de datos van con la Unicode-3.0: Copyright © 1991-2023 Unicode, Inc."),
    // 3.0, part 1 (task 1.9 bis; abogado-1.9bis-twofish.md, O-6): the only component of the .so that Clavero modifies.
    Component("twofish-tablas (copia modificada del crate twofish 0.8.0 de RustCrypto)", "Apache-2.0", "https://github.com/RustCrypto/block-ciphers", "apache-2.0.txt", "Cifrado Twofish del núcleo de Clavero. Copyright (c) 2017-2024 The RustCrypto Project Developers, Copyright (c) 2017 Alexander Krotov; cambios, Copyright (C) 2026 Egt17baa. Clavero ha cambiado el original para que calcule una sola vez por clave lo que repetía en cada bloque; el algoritmo y el resultado son los mismos. RustCrypto no ha publicado, revisado ni avalado esta copia. El original y los cambios se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0. La copia y sus cambios están en el código fuente de Clavero, en nucleo/terceros/."),
    Component("Código de Rust del núcleo con la licencia MIT: los crates bytes, combine y memchr, y compiler_builtins y libm de la biblioteca estándar, y el código de polyval adaptado de BearSSL y de HPCrypt", "MIT", "https://crates.io", "mit-rust.txt", "memchr se ofrece también con la Unlicense; Clavero usa la MIT. compiler_builtins se distribuye con la MIT y con la Apache-2.0 WITH LLVM-exception a la vez. El crate polyval (que usan ghash y AES-GCM) se usa con la Apache-2.0 y lleva código adaptado de BearSSL (Copyright (c) 2016 Thomas Pornin, MIT) y de la biblioteca HPCrypt (Copyright (c) 2024 HPCrypt Contributors, Apache-2.0 y MIT)."),
    Component("libunwind y builtins de LLVM (del NDK de Android)", "Apache-2.0 WITH LLVM-exception, y NCSA o MIT en sus partes antiguas", "https://llvm.org", "llvm-ndk.txt", "Enlazados en el núcleo de Clavero: el desenrollador de la pila y las funciones auxiliares del compilador. La excepción de LLVM permite distribuir dentro de un programa compilado lo que está bajo la Apache-2.0 sin acompañar su licencia; el código que sigue bajo las licencias antiguas de LLVM lleva sus avisos, que están en este texto."),
    Component("Lista de palabras BIP-39", "MIT", "https://github.com/bitcoin/bips/blob/master/bip-0039/bip-0039-wordlists.md", "bip39.txt", "Las 2.048 palabras en inglés y las 2.048 en español, sin cambios."),
    // Task 4 of 1.4.0: data only (the list in the app, the vectors in the tests), never code. MIT asks for the notice.
    Component("Lista de palabras SLIP-0039", "MIT", "https://github.com/trezor/python-shamir-mnemonic", "slip39.txt", "Las 1.024 palabras en inglés de SLIP-0039, sin cambios, de python-shamir-mnemonic (Copyright 2019 SatoshiLabs). «Repartir un secreto» las usa para las partes. Solo se usan los datos, no el código."),
    Component("Lista de palabras larga de la EFF", "CC BY 3.0 US", "https://www.eff.org/dice", "cc-by-3.0.txt", "De la Electronic Frontier Foundation, con las mismas palabras y en el mismo orden; solo se ha quitado la columna de los números de dado. El Generador la usa para las frases y, al crear la bóveda o cambiar la contraseña maestra, la app no acepta como maestra una sola de sus palabras. Licencia: https://creativecommons.org/licenses/by/3.0/us/"),
)

/** The most a text of `assets/licenses/` may have; the longest, the GPL, has 35 149 bytes. */
internal const val LICENSE_TEXT_MAX_BYTES = 256 * 1024

/**
 * [input] as UTF-8 text, read up to [LICENSE_TEXT_MAX_BYTES] and decoded strictly; "" if it is longer or is not valid
 * UTF-8, so a text that does not fit is never shown cut (the director's plan of 1.7, B.3 point 9). It is always shown as
 * plain text: nothing in it becomes a link or is interpreted.
 */
internal fun readLicenseText(input: InputStream): String = input.use { stream ->
    val bytes = ByteArray(LICENSE_TEXT_MAX_BYTES + 1)
    var size = 0
    while (size < bytes.size) {
        val n = stream.read(bytes, size, bytes.size - size)
        if (n < 0) break
        size += n
    }
    if (size > LICENSE_TEXT_MAX_BYTES) return@use ""
    try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, 0, size)).toString()
    } catch (_: CharacterCodingException) {
        ""
    }
}

/**
 * One entry per component, each with its license text that can be unfolded. Above them, the app's licence, the link to
 * its code and its NOTICE (3.0, task 1.7 bis; the texts are provisional for the Abogado Digital).
 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    fun asset(name: String) = runCatching { readLicenseText(context.assets.open("licenses/$name")) }.getOrDefault("")
    BackScaffold("Licencias", onBack) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Clavero es software libre con la Licencia Pública General de GNU, versión 3 (GPL-3.0-only), y se ofrece sin " +
                    "ninguna garantía, en la medida en que lo permita la ley aplicable (secciones 15 y 16 de la licencia). Aquí " +
                    "están su aviso legal (NOTICE), el texto completo de la licencia y las licencias y avisos del código y de " +
                    "los datos de terceros que usa.",
                style = MaterialTheme.typography.bodyMedium,
            )
            // RP-18: the repository; the link to the tag of the installed version comes in part 7, with versionName 3.0.0.
            Text("Código fuente: https://github.com/Egt17baa/Seguridad", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            var noticeOpen by rememberSaveable { mutableStateOf(false) }
            val notice = remember { asset("notice.txt") }
            SectionCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Aviso legal de Clavero (NOTICE)", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = { noticeOpen = !noticeOpen }, enabled = notice.isNotBlank()) { Text(if (noticeOpen) "Ocultar el aviso legal" else "Ver el aviso legal") }
                    if (noticeOpen) Text(notice.trim(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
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
