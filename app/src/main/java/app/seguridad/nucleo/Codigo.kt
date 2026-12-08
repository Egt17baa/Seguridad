package app.seguridad.nucleo

/**
 * The error codes of the Rust core (`nucleo/src/error.rs`). Their values never change: 0 is «fine» and is not a
 * code; an unknown value is [INTERNO].
 */
enum class Codigo(val valor: Int) {
    INTERNO(1),
    SIN_MEMORIA(2),
    BLOQUEADA(3),
    ARGUMENTO_INVALIDO(4);

    companion object {
        fun de(valor: Int): Codigo = entries.firstOrNull { it.valor == valor } ?: INTERNO
    }
}

/**
 * Thrown by the bridge when the core fails. The message is only the code's name: Rust never sends text, so no
 * secret and no panic message can reach a log through it. The `(int)` constructor is the one JNI calls.
 */
class NucleoException(val codigo: Codigo) : RuntimeException(codigo.name) {
    constructor(valor: Int) : this(Codigo.de(valor))
}
