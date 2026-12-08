// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/crypto/Generator.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.crypto

import java.security.SecureRandom
import kotlin.math.ln

const val LOWER = "abcdefghijklmnopqrstuvwxyz"
const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
const val DIGITS = "0123456789"
const val SYMBOLS = "!@#\$%^&*()-_=+[]{};:,.<>?/~"
/** Easy to misread: 0/O, 1/l/I, and similar symbols. */
const val AMBIGUOUS = "0O1lI|`'\""

data class PasswordOptions(
    val length: Int = 20,
    val lower: Boolean = true,
    val upper: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val excludeAmbiguous: Boolean = false,
)

private fun log2(x: Double) = ln(x) / ln(2.0)

private fun PasswordOptions.sets(): List<String> =
    listOfNotNull(LOWER.takeIf { lower }, UPPER.takeIf { upper }, DIGITS.takeIf { digits }, SYMBOLS.takeIf { symbols })
        .map { set -> if (excludeAmbiguous) set.filterNot { it in AMBIGUOUS } else set }

/** Random password with at least one character of every chosen set; null if no set is chosen. */
fun generatePassword(o: PasswordOptions, random: SecureRandom = secureRandom): String? {
    val sets = o.sets()
    if (sets.isEmpty()) return null
    val length = o.length.coerceIn(maxOf(8, sets.size), 128)
    val pool = sets.joinToString("")
    val chars = CharArray(length) { pool[random.nextInt(pool.length)] }
    // Put one from each set at distinct random positions, so every chosen type is present.
    val positions = (0 until length).shuffled(random).take(sets.size)
    sets.forEachIndexed { i, set -> chars[positions[i]] = set[random.nextInt(set.length)] }
    return String(chars)
}

/**
 * Bits of entropy of a password drawn uniformly from the pool: length × log2(pool size). An upper bound, not the exact
 * value: the one-of-each rule of [generatePassword] makes some strings impossible (those that miss a chosen set) and
 * makes likelier those with more characters of each chosen set (a string's probability grows with the product of
 * how many characters of each set it has; one with a single character of a set is less likely). With the four sets,
 * the real Shannon entropy is about 1.1 bits lower at 8 characters, 0.5 at 12 and 0.2 at the default 20 (2.1.2, R-31:
 * estimated from the exact probability of each string). The strength shown ([strength]) can then be one step too
 * high only right at a threshold (50, 80 or 100 bits).
 */
fun passwordEntropy(o: PasswordOptions): Double {
    val pool = o.sets().sumOf { it.length }
    if (pool == 0) return 0.0
    return o.length.coerceIn(8, 128) * log2(pool.toDouble())
}

data class PassphraseOptions(val words: Int = 6, val separator: String = "-", val capitalize: Boolean = false, val addNumber: Boolean = false)

fun generatePassphrase(list: List<String>, o: PassphraseOptions, random: SecureRandom = secureRandom): String {
    val words = List(o.words.coerceIn(4, 12)) {
        val w = list[random.nextInt(list.size)]
        if (o.capitalize) w.replaceFirstChar { c -> c.uppercase() } else w
    }
    val base = words.joinToString(o.separator)
    return if (o.addNumber) base + o.separator + random.nextInt(100) else base
}

/**
 * Bits of entropy of a phrase of [generatePassphrase]: words × log2([listSize]), plus log2(100) with the number. Exact for
 * the EFF list (7 776 words, each drawn uniformly and independently). 2.1.2, R-31: four of its words carry a «-» of their
 * own («drop-down», «felt-tip», «t-shirt» and «yo-yo»), so with the «-» separator a phrase can look as if it had more
 * words than it has; the bits are those of the words drawn, never of the pieces between «-». Two different draws never
 * give the same phrase: «drop», «felt», «tip», «t» and «yo» are not words of the list, so each of those pieces only goes
 * with its pair. The list is not changed: the rule of a new master password (CRY-A01) reads the same file.
 */
fun passphraseEntropy(listSize: Int, o: PassphraseOptions): Double =
    o.words.coerceIn(4, 12) * log2(listSize.toDouble()) + if (o.addNumber) log2(100.0) else 0.0

enum class Strength(val label: String) { WEAK("Débil"), FAIR("Aceptable"), STRONG("Fuerte"), VERY_STRONG("Muy fuerte") }

fun strength(bits: Double): Strength = when {
    bits < 50 -> Strength.WEAK
    bits < 80 -> Strength.FAIR
    bits < 100 -> Strength.STRONG
    else -> Strength.VERY_STRONG
}
