// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/tools/ImageLimits.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.tools

import app.seguridad.oraculo.tools.photo.PhotoFailure

/** Largest image file read by «Limpiar fotos» and «Tachar»; checked before reading (untrusted input). */
const val MAX_IMAGE_BYTES = 50 * 1024 * 1024

/** Largest image «Tachar» decodes (24 MP), and the cap for the HEIC → JPEG conversion. */
const val MAX_REDACT_PIXELS = 24_000_000

/**
 * Largest size an image may declare in its header, checked before any pixel is decoded: a small file can declare a
 * huge image (a PNG compresses about 1000 to 1), and inflating it all takes minutes even when the decode is scaled down.
 * Leaves room for full-resolution 200 MP phone photos (16320×12240, as some phones shoot), which
 * are then decoded scaled down to [MAX_REDACT_PIXELS].
 */
const val MAX_DECLARED_PIXELS = 260_000_000L
const val MAX_DECLARED_SIDE = 32_768

/**
 * 2.1.2, R-21: most pieces «Limpiar foto» reads in one image, checked as each is read (decision (a) of 1.4.0): JPEG
 * markers after SOI (EOI included) and PNG chunks (IHDR and IEND included). A real photo has a few dozen; a PNG cut in
 * IDAT chunks of 8 KiB at [MAX_IMAGE_BYTES] has about 6 400. Past it the image is [app.seguridad.oraculo.tools.photo.PHOTO_DAMAGED].
 */
const val MAX_IMAGE_PIECES = 65_536

/** The declared size is over [MAX_DECLARED_PIXELS] or [MAX_DECLARED_SIDE]; each screen shows its own fixed text. */
class ImageTooLarge : Exception()

/** The picked file is over [MAX_IMAGE_BYTES], by the size its provider reports or by what was read. */
class ImageTooBig : Exception()

/**
 * The phone ran out of memory reading or decoding the image (a decoder turns its OutOfMemoryError into this, so it is
 * never told apart as a damaged file).
 */
class ImageOutOfMemory : Exception()

/**
 * What a screen says when opening a picked image failed with [t]: its own texts for a file too big ([tooBig]) or an
 * image too large ([tooLarge]), [IMAGE_NO_MEMORY] when memory ran out (M-7: never «el archivo está dañado»), and
 * [other] for anything else.
 */
fun imageOpenFailureText(t: Throwable, tooBig: String, tooLarge: String, other: (Throwable) -> String): String = when (t) {
    is ImageTooBig -> tooBig
    is ImageTooLarge -> tooLarge
    is ImageOutOfMemory, is OutOfMemoryError -> IMAGE_NO_MEMORY
    else -> other(t)
}

/**
 * What a screen says when making a copy of an image already open failed with [t] (CR-5): [IMAGE_NO_MEMORY] when memory
 * ran out (allocating the copy's bitmap, encoding it, cleaning it; M-7: never «no se ha podido crear la copia»),
 * [copyFailed] for a copy that could not be made ([PhotoFailure]), and [other] for anything else (writing or sharing it).
 */
fun imageCopyFailureText(t: Throwable, copyFailed: String, other: String): String = when (t) {
    is ImageOutOfMemory, is OutOfMemoryError -> IMAGE_NO_MEMORY
    is PhotoFailure -> copyFailed
    else -> other
}
