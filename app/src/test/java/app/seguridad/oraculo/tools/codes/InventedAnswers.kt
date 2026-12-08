// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/tools/codes/InventedAnswers.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.tools.codes

import app.seguridad.oraculo.crypto.secureRandom
import app.seguridad.oraculo.tools.answersNoteTitle
import app.seguridad.oraculo.vault.EntryType
import app.seguridad.oraculo.vault.VaultEntry
import java.security.SecureRandom
import java.text.Normalizer

private const val ANSWER_WORDS = 4

/** [word] without accents or diaeresis, and «ñ» as «n»: canonical decomposition, then the combining marks (Mn) dropped. */
fun withoutAccents(word: String): String =
    Normalizer.normalize(word, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

/**
 * An answer of 4 words drawn uniformly (`nextInt(bound)`, no modulo bias) and independently from [words] (the 2.048
 * of the Spanish BIP-39 list: 44 bits), separated by one space; [plain] drops accents and «ñ» from each word. Otherwise
 * each word is composed (NFC), the form a keyboard types: the list file keeps its accents as separate marks (NFD).
 */
fun inventedAnswer(words: List<String>, plain: Boolean = true, random: SecureRandom = secureRandom): String {
    require(words.isNotEmpty())
    return List(ANSWER_WORDS) { words[random.nextInt(words.size)] }.joinToString(" ") {
        if (plain) withoutAccents(it) else Normalizer.normalize(it, Normalizer.Form.NFC)
    }
}

/** Every line break (\R: LF, CR, CRLF, NEL, U+2028, U+2029) as a space, so a question cannot start a line of its own in the note. */
internal fun oneLine(text: String): String = text.replace(Regex("\\R"), " ")

data class InventedQuestion(val question: String, val answer: String)

/** The secure note «Respuestas de seguridad · [site]» with one line `pregunta → respuesta` per question. */
fun inventedAnswersNote(site: String, questions: List<InventedQuestion>, now: Long, id: String): VaultEntry =
    VaultEntry(
        id = id,
        type = EntryType.NOTE,
        title = answersNoteTitle(oneLine(site)),
        notes = questions.joinToString("\n") { "${oneLine(it.question)} → ${it.answer}" },
        createdAt = now,
        updatedAt = now,
    )
