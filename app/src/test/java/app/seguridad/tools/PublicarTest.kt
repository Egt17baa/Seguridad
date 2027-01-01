// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The certificate of everything published up to 2.1.2. Its key does not sign any more (R27); a fact of those versions, never what the CI asks for. */
internal const val OLD_UPLOAD_CERT = "746398EA37065CF0F3B2ACA223FB8CDB79167CB4C53B8D21EFE3C0711793DF9E"

/**
 * 3.0, task P.10: docs/PUBLICAR.md is what the owner follows to publish, so what it must say is fixed here: its sections in
 * order, the texts of the Abogado Digital word for word, where the signing key is and is not, and links and commands
 * that lead to something that exists.
 */
class PublicarTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }

    private fun read(path: String) = File(repo, path).readText()

    /** One line, without the marks of a quote, so a sentence wrapped or quoted still matches. */
    private fun flat(text: String) = text.replace(Regex("(?m)^\\s*> ?"), "").replace(Regex("\\s+"), " ")

    private val publicar = read("docs/PUBLICAR.md")

    private fun section(number: Int): String {
        val start = Regex("(?m)^## $number\\. ").find(publicar)
        assertNotNull("no section $number", start)
        val rest = publicar.substring(start!!.range.first)
        return rest.substring(0, Regex("(?m)^## ").findAll(rest).drop(1).firstOrNull()?.range?.first ?: rest.length)
    }

    private fun says(where: String, text: String, vararg sentences: String) {
        for (s in sentences) assertTrue("$where: $s", s in flat(text))
    }

    @Test
    fun theSectionsAreTheTenOfThePlanInOrder() {
        assertEquals(
            listOf(
                "1. La clave y su huella", "2. Descargar el APK e instalarlo", "3. Publicar en GitHub, paso a paso", "4. Si algo falla",
                "5. Ajustes de GitHub", "6. Comprobar una versión", "7. Cambiar la clave y firmar en local",
                "8. La web, la política y la compilación local", "9. Acciones pendientes del dueño", "10. F-Droid y Google Play",
            ),
            Regex("(?m)^## (.+)$").findAll(publicar).map { it.groupValues[1] }.toList(),
        )
    }

    /** Opinion of the Abogado Digital for part P (O-2, O-4, O-5 and R-2), word for word. */
    @Test
    fun theTextsOfTheAbogadoAreWordForWord() {
        says(
            "section 2", section(2),
            "**Verificación de desarrolladores de Android.** Desde el 30-9-2026, Android la exige en Brasil, Indonesia, Singapur y " +
                "Tailandia a las apps que se instalan desde tiendas participantes. Google anuncia que en 2027 la extenderá a todas " +
                "las apps en los móviles certificados de todo el mundo. Quien publica solo fuera de Google Play se registra en " +
                "Android Developer Console. Antes de 2027, el dueño decide si se registra y mira qué datos personales pide y " +
                "cuáles se ven.",
            "Si algún día Clavero se publica en otra tienda que firme con su propia clave, su APK y el de GitHub no se podrán " +
                "actualizar entre sí: habrá que exportar la bóveda, desinstalar e importarla.",
        )
        says(
            "section 3", section(3),
            "**Países.** GitHub no permite limitar las descargas por país. Las exclusiones de Francia (con ultramar), Rusia y " +
                "Bielorrusia son solo para Google Play, si algún día se publica allí. En Francia, la norma exime a quien importa " +
                "un medio de cifrado para su propio uso (decreto 2007-663, anexo 1, categoría 12.a); no hemos encontrado una " +
                "exención igual para quien lo publica. Es un riesgo conocido, aceptado por el dueño, y no se presenta como resuelto.",
        )
        says(
            "section 6", section(6),
            "La CI compila dos veces el APK sin firmar, la segunda desde el archivo de fuentes y en otra carpeta, y no sigue si no " +
                "salen idénticos. El APK publicado es ese, con la firma añadida. Para repetirlo, compila el archivo de fuentes y " +
                "compáralo con `scripts/publicar/comprobar-firma.py`.",
            "GitHub genera una atestación de cada *release* inmutable, con su etiqueta, su commit y sus archivos. Dice qué se " +
                "publicó y que no ha cambiado; no dice que la app no tenga fallos.",
        )
    }

    /** O-2: what the comparison and the attestation do not give, never said. */
    @Test
    fun nothingSaysMoreThanWhatIsChecked() {
        val never = listOf(
            "compilación verificada", "verificada por github", "verificado por github", "certificada por", "compilación garantizada",
            "por terceros", "auditoría independiente de la compilación", "verificación independiente", "el apk es seguro",
            "está exento en francia", "cumple en francia",
        )
        fun found(text: String) = flat(text).lowercase().let { t -> never.filter { it in t } }
        for (doc in listOf("docs/PUBLICAR.md", "SECURITY.md", "docs/versiones/README.md", "scripts/publicar/bloque-notas.md")) {
            assertEquals(doc, emptyList<String>(), found(read(doc)))
        }
        assertEquals(listOf("compilación verificada", "verificada por github"), found("Una *release* con\n> compilación verificada, Verificada por GitHub."))
    }

    /** Decisions R27-1 and R27-2 of the director: the old secrets go now, and the new ones only to the environment, at the end. */
    @Test
    fun theNewKeyIsOnlyInItsEnvironment() {
        says(
            "section 1", section(1),
            "**La clave cambió el 23-12-2026, para la 3.0**", "- **Los cuatro `SEGURIDAD_*` del repositorio ya están borrados** (23-12-2026). Eran los de la clave antigua: no se recuperan, y no hace falta.",
            "**Los nuevos van solo al entorno `firma`,** nunca al repositorio,", "**La contraseña se apunta antes de crear la clave,**",
        )
        says(
            "section 5", section(5), "**Tu copia de la clave se abre,** al cerrar cada parte de la 3.0 y antes de cada versión:",
            "- [ ] **Nadie más puede escribir en el repositorio:** mira *Settings → Deploy keys* y *Settings → Integrations → GitHub Apps*,",
        )
        val readme = flat(read("README.md"))
        says(
            "README.md", readme,
            "Secretos de firma, solo en el entorno `firma`:",
            // O-2 of the Abogado on the texts of P.10, word for word.
            "Los cuatro `SEGURIDAD_*` del repositorio, que eran los de la clave antigua, ya están borrados.",
            "- [x] 5. **Borrar los secretos del repositorio:** hecho por el dueño (23-12-2026). Eran los de la clave antigua. No se " +
                "vuelve a poner ninguno en *Repository secrets*: cualquier trabajo sin entorno los podría leer, también el de una " +
                "rama con el YAML cambiado. El paso 7 lo comprueba.",
        )
        // The rule that these decisions took back.
        for (doc in listOf(readme, flat(publicar))) assertFalse("haya hecho una firma de verdad" in doc || "no se borran hasta" in doc || "se borran ya" in doc || "El paso 5 no espera" in doc)
        // The new store is a .p12, and no store goes into the repository.
        val ignored = read(".gitignore").lines()
        for (kind in listOf("*.p12", "*.jks", "*.keystore")) assertTrue(kind, kind in ignored)
        // No command carries a password: keytool and firmar.sh would leave it in the history of the shell.
        for (doc in documents) assertFalse(doc, Regex("-(?:store|key)pass\\b|--ks-pass pass:").containsMatchIn(read(doc)))
    }

    /**
     * O-1 and O-3 of the Abogado on the texts of P.10: why the key changed, word for word, said once the runs that signed
     * and who could write were noted down; and what is left to do.
     */
    @Test
    fun whyTheKeyChangedIsSaidAndWhatIsLeftIsInTheList() {
        val clue = "No hay indicios de que alguien la haya copiado o usado"
        says(
            "README.md", read("README.md"),
            "**Por qué cambia la clave de firma.** Se perdió la contraseña de la copia de seguridad de la clave anterior. $clue. No " +
                "habrá más versiones firmadas con ella: si te llega un Clavero más nuevo que la 2.1.2 con la firma antigua, no lo " +
                "instales. Descarga Clavero solo desde la página de *Releases* de este repositorio.",
        )
        says(
            "section 9", section(9),
            "- [x] **Antes de publicar por qué cambia la clave:** apuntar las ejecuciones que firmaron con la antigua, quién las lanzó " +
                "y quién ha tenido permiso de escritura en el repositorio. Sin eso no se escribe «$clue». Hecho el 23-12-2026: " +
                "`docs/superpowers/handoff/sdd-3.0/ejecuciones-firma-antigua.md`.",
            "- [ ] **Las notas de `v2.1.2`:** añadir arriba «**Para pasar a la 3.0 hace falta una copia de cada bóveda.** No " +
                "desinstales esta versión sin leer antes los pasos en las notas de la 3.0.»",
            "- [ ] **La web y el manual, el mismo día que la 3.0:** el aviso encima del botón de descarga, los pasos para pasar a la " +
                "3.0 y las dos huellas, cada una con sus versiones.",
        )
        for (doc in documents) assertEquals(doc, if (doc == "docs/PUBLICAR.md" || doc == "README.md") 2 else 1, flat(read(doc)).split(clue).size)
    }

    /** N-2 and N-5 of the review of P.11: the four secrets, not one, and never inside the script that runs. */
    @Test
    fun theProofThatNoSecretIsLeftLooksAtTheFour() {
        val readme = read("README.md")
        says(
            "README.md", readme,
            "en una rama huérfana `claude/prueba-secretos`",
            "(docs/superpowers/handoff/sdd-3.0/tarea-P.11-informe.md#p11), que mira los cuatro secretos y debe decir `VACIO`",
            "con ese nombre exacto), antes del paso 4.",
        )
        assertTrue("README.md: a secret inside a script", "{{ secrets." !in readme)
        val flow = read("docs/superpowers/handoff/sdd-3.0/tarea-P.11-informe.md").substringAfter("```yaml\n").substringBefore("```")
        for (name in listOf("KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")) assertTrue(name, "secrets.SEGURIDAD_$name != ''" in flow)
        assertTrue("run", "secrets." !in flow.substringAfter("run: "))
    }

    /** R-1 of the Abogado on P.11. It goes away the day the 3.0 is published. */
    @Test
    fun theReadmeSaysThatThe30IsNotOutYet() {
        val line = read("README.md").lines().single { it.startsWith("**Mientras se hace la 3.0:**") }
        assertTrue(line, line.endsWith(" La 3.0 aún no está publicada: los pasos para pasar a ella son para cuando salga."))
    }

    @Test
    fun nothingSaysThatThe30GoesOnTopOfTheOldOne() { // R28-5, point 5: beside it, and the copies are imported.
        says(
            "README.md", read("README.md"),
            "con el APK firmado desde `main`, después del PR de la 3.0, instalado al lado de la 2.1.2 o la 2.1.3, importa una " +
                "copia de cada una de tus bóvedas,",
        )
        val readme = read("README.md")
        val tests = readme.substring(readme.indexOf("**Pruebas de la 3.0, parte 1.**"))
        for (old in listOf("encima de la 2.1", "en ese primer desbloqueo")) assertTrue(old, old !in tests)
    }

    /** Decision R28 and O-2 of the Abogado (variant A): the ways out that lose data are said before any step, and by name. */
    @Test
    fun movingToThe30KeepsTheOldAppUntilTheEnd() {
        val readme = read("README.md")
        val first = readme.lines().first { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(first, first.startsWith("**¿Ya usas Clavero 2.1.2 o anterior?** La 3.0 necesita Android 13 o posterior y no se instala encima. No desinstales nada todavía:"))
        val steps = readme.substringAfter("## Si ya usas Clavero: cómo pasar a la 3.0\n").substringBefore("\n## ")
        says(
            "README.md", steps,
            // H-4 of the review of P.10: whole and in order. Each one keeps something from being lost.
            "La 3.0 se instala como una app aparte y empieza vacía. **No borres la antigua hasta terminar.** " +
                "**Clavero 3.0 necesita Android 13 o posterior.** En un Android anterior no se puede instalar. " +
                "1. Si tu Clavero es anterior a la 2.1.2, actualízalo antes a la 2.1.2. Si es la 1.1.0 o anterior, sigue antes " +
                "[estos pasos](docs/PUBLICAR.md#desde-la-110-o-anterior): la 2.1.2 se instala al lado, vacía. " +
                "2. En la app antigua, abre una bóveda y ve a Ajustes → «Exportar bóveda». Hazlo **con cada bóveda** y apunta qué " +
                "archivo es de cuál. Guarda cada copia con un nombre distinto: la app propone el mismo para todas las que hagas en un día. " +
                "3. Instala la 3.0, en este móvil o en el nuevo, y pulsa «Importar una copia exportada». Si cambias de móvil, pasa antes " +
                "las copias a él. Te pedirá la contraseña maestra de esa bóveda. " +
                "4. Si tienes más bóvedas, ve a «Bóvedas» → «Importar como bóveda nueva» con cada copia. No uses «Importar copia»: " +
                "reemplaza la bóveda abierta. " +
                "5. Mira en la 3.0, **en cada bóveda**, que está todo: contraseñas, códigos 2FA y adjuntos. " +
                "6. Solo entonces, desinstala la antigua. Se borrará lo que quede en ella. Desde que importes,",
            "elige otra carpeta, distinta de la que usa la antigua",
            // R-1 and R-2 of the Abogado on the texts of P.10.
            "Las dos apps tienen el mismo nombre y el mismo icono. Antes de desinstalar, mira la versión en la información de la app, " +
                "en los ajustes de Android: la nueva es la 3.0, y la antigua, la 2.1.2.",
            "Tendrás que volver a poner los ajustes (aspecto, bloqueo, portapapeles, modo sencillo, sugerencias de «Salud» y coste de " +
                "Argon2id), la huella y la copia automática, y dar otra vez el permiso de la cámara.",
        )
        // The names of the buttons are the ones of the app.
        val app = File(repo, "app/src/main/java").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        for (button in listOf("Exportar bóveda", "Importar una copia exportada", "Bóvedas", "Importar como bóveda nueva", "Importar copia")) {
            assertTrue(button, "«$button»" in steps && "\"$button\"" in app)
        }
    }

    /** v2.1.3, and decisions R24-2 and R24-3: nobody touches *Releases*, and each approval says what it does. */
    @Test
    fun theStepsSayWhatEachApprovalDoes() {
        val steps = flat(section(3))
        says(
            "section 3", steps,
            "**No abras *Releases* ni crees nada en la web:**", "**Aprueba `firma`:** firma el APK y no publica nada.",
            "aprueba `publicacion`: publica, y no tiene vuelta atrás.**", "cancela la ejecución de la anterior",
            "no fusiones en `main` nada que cambie `.github/workflows`", "git push origin refs/tags/vX.Y.Z",
        )
        val order = listOf("el SHA-256 del APK **sin firmar** es el que apuntaste", "**Aprueba `firma`:**", "aprueba `publicacion`:", "**Espera a comprobar-publicada,**")
            .map { steps.indexOf(it) }
        assertTrue("$order", order.all { it >= 0 } && order == order.sorted())
        says(
            "section 5", section(5),
            "**Entorno `publicacion`, creado a mano:** tú como revisor, solo las etiquetas `v*`, sin salto de administradores y sin secretos.",
            "*Enable release immutability*", "`apache-2.0-final`", "*push protection*",
        )
        // Both environments of the document are the ones of the workflow.
        val used = Regex("(?m)^ {4}environment: (\\S+)$").findAll(read(".github/workflows/build-apk.yml")).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("firma", "publicacion"), used)
    }

    /** AP-2, AP-4, AP-5, AP-6, AP-7 and AP-8 of the audit of part P. */
    @Test
    fun whatIsInstalledIsWhatWasCheckedAndNothingSaysMoreThanItIs() {
        val steps = flat(section(3))
        val sum = "Antes de instalarlo, calcula el SHA-256 del `Clavero.apk` descargado: tiene que ser el del resumen de **comprobar-firma**. " +
            "El artefacto es `Clavero-apk`, no `Clavero-apk-prueba`."
        says("section 3", steps, sum, "«Laboratorio de hashes»", "`sha256sum`")
        assertTrue("before it is installed", steps.indexOf(sum) < steps.indexOf("Después, instálalo en el móvil y pruébalo."))
        says("README.md, step 4", read("README.md").substringAfter("- [ ] 4. **Probar la firma").substringBefore("\n- ["), sum)
        says("the template", read(".github/pull_request_template.md"), "solo existen en el entorno `firma`, solo los lee el paso que ejecuta `firmar.sh` y nunca un trabajo que compila")
        assertFalse("mientras sigan en el repositorio" in read(".github/pull_request_template.md"))
        val signs = read("scripts/publicar/firmar.sh")
        assertFalse("the alias is in the arguments", "never in the arguments" in signs)
        assertTrue("--ks-key-alias \"\$CLAVE_ALIAS\"" in signs && "the alias, which is not a secret by itself" in signs)
        val image = Regex("(?s)\n  reproducible:\n.*?runs-on: (\\S+)").find(read(".github/workflows/build-apk.yml"))!!.groupValues[1]
        says("README.md", read("README.md"), "Temurin 21.0.13.1+2. La CI lo hace en la imagen `$image` de GitHub.")
        // O-1 of the Abogado on these texts: until 2.1.3 an artifact of that name could have the test key, so nothing says it has the real one.
        says(
            "SECURITY.md", read("SECURITY.md"),
            "no son versiones de Clavero para usar. El artefacto `Clavero-apk` tampoco es para usar: es para probar una versión antes de " +
                "publicarla, y hasta la 2.1.3 podía llevar la clave de prueba. Descarga Clavero solo desde *Releases*.",
        )
        for (doc in documents) assertFalse(doc, "lleva la firma real" in flat(read(doc)))
        says(
            "README.md, step 3 bis", read("README.md").substringAfter("- [ ] 3 bis.").substringBefore("\n- ["),
            "Este entorno protege de los errores del flujo, no de quien ya puede escribir en el repositorio: con su propio flujo podría crear una " +
                "*release* sobre una etiqueta que ya exista, con los archivos que quisiera, y gastar ese nombre. Sin la clave, no puede firmar un APK como los de Clavero.",
        )
        // AP-2: no app that is only for tests is made on main.
        assertFalse("también desde `main`" in read("README.md"))
        val byHand = read("README.md").lines().single { it.startsWith("| A mano desde `main` |") }
        assertFalse(byHand, "prueba-abort" in byHand || "prueba-campo" in byHand || "canario" in byHand)
    }

    /** RA-2 and RA-4 of the re-check: what stops a run from main and is not the gate, and every job is in README.md. */
    @Test
    fun everyJobIsInTheReadmeAndABadTagIsExplained() {
        says(
            "section 3", section(3),
            "Si una ejecución desde `main` no arranca y dice `ambiguous object name: 'refs/remotes/origin/main'`, hay una etiqueta con ese nombre, " +
                "que no debería existir. Si no la has creado tú, mira antes quién puede escribir en el repositorio (apartado 5) y no " +
                "apruebes ninguna firma hasta saberlo. Después, bórrala con `git push origin --delete refs/tags/refs/remotes/origin/main` " +
                "y vuelve a lanzarla.",
        )
        val jobs = Regex("(?ms)^  ([a-z0-9-]+):\n(.*?)(?=^  [a-z0-9-]+:\n|\\z)").findAll(read(".github/workflows/build-apk.yml").substringAfter("\njobs:\n"))
            .associate { it.groupValues[1] to it.groupValues[2] }
        val list = read("README.md").lines().filter { it.startsWith("- **") }.joinToString("\n") { it.replace(":**", "**").substringBefore(":") }
        assertEquals(emptyList<String>(), jobs.keys.filter { "**$it**" !in list })
        // What runs always: without an `if:`, and without waiting for a job that has one. The table names those jobs, and no other.
        val free = jobs.filterValues { "\n    if: " !in "\n$it" }
        val always = free.filterValues { job -> Regex("""(?m)^    needs: \[(.*)]$""").find(job)?.groupValues?.get(1)?.split(", ").orEmpty().all { it in free } }.keys
        val head = read("README.md").lines().single { it.startsWith("| Qué lo lanza |") }
        assertEquals(always, Regex("""\*\*([a-z-]+)\*\*""").findAll(head).map { it.groupValues[1] }.toSet())
        // R90: a required check has the name of the row, and «miri» alone would never arrive.
        val rows = Regex("""(?m)^          - parte: ([a-z]+)$""").findAll(jobs.getValue("miri")).map { "`miri (${it.groupValues[1]})`" }.toList()
        says("the required checks", read("docs/PUBLICAR.md"), "añade a mano a esas comprobaciones ${rows.joinToString(" y ")}, con la misma fuente.")
        says("README.md", read("README.md"), "Va en dos partes a la vez, ${rows.joinToString(" y ")}.")
        // R37-3: with the input fila_18, only the job of that row.
        val only = Regex("""\n    if: github\.event_name == 'workflow_dispatch' && github\.ref != 'refs/heads/main'(?: && inputs\.(?:fila_18 [!=]= ''|copias_2x))?\n""")
        val offMain = jobs.filterValues { only in "\n$it" }.keys
        assertEquals(setOf("medidas-arm64", "prueba-abort", "prueba-campo", "emulador", "emulador-16k", "emulador-subida", "emulador-campo", "emulador-fila-18", "canario", "emulador-canario", "copias-2x"), offMain)
        val row = read("README.md").lines().single { it.startsWith("| A mano desde otra rama o desde una etiqueta |") }
        assertEquals(emptyList<String>(), offMain.filter { "**$it**" !in row })
    }

    /** AP-3: the tag, from a phone. The commands are these because they were run one by one (report of the task, «La etiqueta desde Termux»). */
    @Test
    fun theTagCanBePutFromAPhoneWithoutLeavingTheTokenWritten() {
        val phone = section(3).substringAfter("### La etiqueta, desde el móvil\n")
        says(
            "section 3", section(3),
            "Desde la web no: ahí una etiqueta solo se crea con una *release*, que es lo que dejó vacía la `v2.1.3`.", "[Desde el móvil](#la-etiqueta-desde-el-móvil)",
        )
        says(
            "from the phone", phone,
            "*Only select repositories*", "*Contents*: *Read and write*", "*Expiration*", "**Borra el testigo**", "No lo escribas en una orden ni en la dirección",
        )
        // R-2 of the Abogado: each one at the end of its step.
        says("step 4", phone.substringAfter("\n4. ").substringBefore("\n5. ") + "|", "No añadas `-a`, `-s` ni `-m`: la etiqueta llevaría el nombre y el correo que tenga puestos Git, y serían públicos. |")
        says("step 7", phone.substringAfter("\n7. ").substringBefore("\n\n") + " |", "El testigo puede seguir en el portapapeles: copia otra cosa encima. No lo enseñes en una captura. |")
        // RA-1 of the re-check: after a cut Git ends with the same words whether the tag arrived or not.
        says(
            "step 5", phone.substringAfter("\n5. ").substringBefore("\n6. ") + " |",
            "Si se corta o da otro error, no te fíes de `Everything up-to-date`: mira con la primera orden del paso 6. Si enseña la etiqueta " +
                "con su commit, está puesta. Si no enseña nada, repite solo la orden de este paso. Para dejarlo o empezar de nuevo antes de " +
                "enviarla: `cd ..`, `rm -rf clavero-etiqueta` y borra el testigo (paso 7). |",
        )
        assertTrue("the first command of step 6", phone.substringAfter("\n6. ").substringAfter("```bash\n").trim().startsWith("git ls-remote origin refs/tags/vX.Y.Z\n"))
        val orders = Regex("(?s)```bash\n(.*?)```").findAll(phone).flatMap { it.groupValues[1].lines() }.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        assertEquals(
            listOf(
                "pkg install git",
                "git clone --no-checkout https://github.com/Egt17baa/Seguridad.git clavero-etiqueta",
                "cd clavero-etiqueta",
                "git --no-pager log -1 --format='%H %s' <commit>",
                "git merge-base --is-ancestor <commit> refs/remotes/origin/main && echo \"está en main\"",
                "git tag vX.Y.Z <commit>",
                "git rev-parse 'refs/tags/vX.Y.Z^{commit}'",
                "git -c credential.helper= push origin refs/tags/vX.Y.Z",
                "git ls-remote origin refs/tags/vX.Y.Z",
                "cd ..",
                "rm -rf clavero-etiqueta",
            ),
            orders,
        )
    }

    /** O-4 of the Abogado on the new key, and decision R27-3: the new fingerprint is the one the CI asks for, and the old one is named as such. */
    @Test
    fun theTwoFingerprintsAreSaidAndTheCiAsksForTheNewOne() {
        fun colons(sum: String) = sum.uppercase().chunked(2).joinToString(":")
        assertFalse("the CI asks for the old key", OLD_UPLOAD_CERT.equals(upload(), ignoreCase = true))
        says(
            "SECURITY.md", read("SECURITY.md"),
            "## Claves de firma Desde la 3.0, los APK de Clavero publicados en *Releases* están firmados con un certificado cuya huella " +
                "SHA-256 es: `${colons(upload())}` Las versiones de la 1.1.1 a la 2.1.2 llevan la anterior, que ya no se usa: " +
                "`${colons(OLD_UPLOAD_CERT)}` Para comprobarla: `apksigner verify --print-certs Clavero-vX.Y.Z.apk`. Si no sale la que " +
                "le toca a esa versión, no lo instales. Los APK de prueba de *Actions* llevan una clave de prueba pública: no son " +
                "versiones de Clavero para usar.",
            "Si se supiera que la clave está comprometida, se avisaría en el README y en los avisos de seguridad de este repositorio " +
                "en GitHub, con lo que hay que hacer. No se promete un plazo.",
        )
        for (doc in listOf("SECURITY.md", "docs/PUBLICAR.md", "README.md")) {
            val found = Regex("(?:[0-9A-F]{2}:){31}[0-9A-F]{2}").findAll(read(doc)).map { it.value.replace(":", "").lowercase() }.toList()
            assertEquals(doc, listOf(upload(), OLD_UPLOAD_CERT.lowercase()), found)
        }
        // I-1 of the review of P.10: the old key signed from 1.1.1, looked at in the published APKs.
        says("README.md", read("README.md"), "- de la 1.1.1 a la 2.1.2: `${colons(OLD_UPLOAD_CERT)}`")
        says("section 6", section(6), "la nueva desde la 3.0 y la antigua de la 1.1.1 a la 2.1.2")
        // I-3: every fingerprint in a command is the one the CI asks for.
        val inCommands = documents.flatMap { doc -> Regex("--huella ([0-9A-Fa-f]{64})\\b").findAll(read(doc)).map { it.groupValues[1].lowercase() } }
        assertEquals(List(3) { upload() }, inCommands)
        // What a reader copies to check a version of now has the new one; the old one, whole, is only where the old versions are named.
        val old = OLD_UPLOAD_CERT.lowercase()
        for (doc in listOf("README.md", "docs/PUBLICAR.md", "scripts/publicar/bloque-notas.md", "docs/versiones/README.md")) assertFalse(doc, old in read(doc))
        val trees = listOf("scripts", ".github").flatMap { File(repo, it).walkTopDown().filter { f -> f.isFile && f.extension in setOf("sh", "py", "yml", "md") }.toList() }
        // The two scripts that download a 2.x: the update of case D and, by hand, the copies of task 3.6 of part 3.
        assertEquals(listOf("apk-2.1.2.sh", "copias-2x.sh"), trees.filter { it.readText().contains(old, ignoreCase = true) }.map { it.name }.sorted())
    }

    private fun upload() = Regex("(?m)^\\s*UPLOAD_CERT_SHA256:\\s*([0-9A-Fa-f]{64})\\s*$").find(read(".github/workflows/build-apk.yml"))!!.groupValues[1].lowercase()

    private val documents = listOf("README.md", "SECURITY.md", "docs/PUBLICAR.md", "docs/PUBLICAR-PLAY.md", "docs/ficha-google-play.md", "docs/versiones/README.md")

    /** The anchor GitHub gives to a heading: lower case, only letters, digits, hyphens and spaces, and each space a hyphen. */
    private fun anchor(heading: String) = heading.trim().lowercase()
        .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == ' ' }.replace(' ', '-')

    private fun anchors(text: String) = Regex("(?m)^#{1,6} (.+)$").findAll(text.replace(Regex("(?ms)^\\s*```.*?^\\s*```"), ""))
        .map { anchor(it.groupValues[1]) }.toSet()

    private fun brokenLinks(doc: String, text: String): List<String> {
        val from = File(repo, doc)
        return Regex("]\\(([^)\\s]+)\\)").findAll(text).map { it.groupValues[1] }.filter { !Regex("^(https?|mailto):").containsMatchIn(it) }
            .filter { link ->
                val (path, hash) = link.split('#', limit = 2).let { it[0] to it.getOrNull(1) }
                val target = if (path.isEmpty()) from else File(from.parentFile, path)
                !target.exists() || (hash != null && hash !in anchors(if (target.canonicalFile == from.canonicalFile) text else target.readText()))
            }.toList()
    }

    /** R-3: README.md linked to a heading of PUBLICAR.md that would have gone. */
    @Test
    fun everyLinkLeadsToAFileAndAHeadingThatExist() {
        for (doc in documents) assertEquals(doc, emptyList<String>(), brokenLinks(doc, read(doc)))
        val old = "[a](docs/PUBLICAR.md#2-descargar-el-apk-instalación-directa) [b](docs/NO.md) [c](#firma)\n## Firma\n"
        assertEquals(listOf("docs/PUBLICAR.md#2-descargar-el-apk-instalación-directa", "docs/NO.md"), brokenLinks("README.md", old))
    }

    @Test
    fun everyScriptNamedExists() {
        for (doc in documents) {
            val gone = Regex("\\bscripts/[\\w./-]+\\.(?:sh|py|md)\\b").findAll(read(doc)).map { it.value }.toSet().filterNot { File(repo, it).isFile }
            assertEquals(doc, emptyList<String>(), gone)
        }
    }

    /** «apartado 3.7» of PUBLICAR.md does not exist any more, and a wrong number sends the owner to another section. */
    @Test
    fun theSectionsNamedInTheReadmeExist() {
        val named = Regex("PUBLICAR\\.md\\)?[^.;\\n]{0,4}apartados? ([\\d.]+\\d|\\d)").findAll(read("README.md")).map { it.groupValues[1] }.toList()
        assertTrue("$named", named.isNotEmpty())
        assertEquals(emptyList<String>(), named.filter { it.contains('.') || it.toInt() !in 1..10 })
    }

    /** P.4 and P.5 took these out; what is left of them is history or a warning. */
    @Test
    fun whatTheFlowNoLongerHasIsNotGivenAsCurrent() {
        val old = Regex("build-firma|play-bundle|release-apk|PversionCode|número de ejecución|dos secretos|JDK 17")
        val left = publicar.lines().filter { old.containsMatchIn(it) }
        assertEquals("$left", 1, left.size)
        assertTrue(left.single(), left.single().endsWith("es el flujo de antes de la 3.0: recházalo."))
        val play = read("docs/PUBLICAR-PLAY.md")
        says("PUBLICAR-PLAY.md", play.substringBefore("### 3.1"), "ya no existen", "sin reescribirlos", "se rehacen desde el historial")
        // R-6 of the Abogado at the start of part 2, which is here now: X-Wing is a published draft, not a standard.
        says(
            "PUBLICAR-PLAY.md", play,
            "solo con algoritmos publicados: estándar (AES, ChaCha20-Poly1305, Twofish, Serpent, Camellia, Argon2id y, desde la 1.2.0, " +
                "Ed25519, HPKE y HKDF) y el KEM híbrido X-Wing, publicado como borrador en el IETF, para proteger",
            "y esta app usa únicamente criptografía publicada (",
        )
        // I-5 of the review of P.10: a cancelled run does not look at what it published.
        says("section 4", section(4), "Puede estar publicada, y **comprobar-publicada** no corre | Mira *Releases* antes de repetir nada |")
        says("section 4", section(4), "El APK firmado no es el que se comprobó, o la huella no es la de la clave nueva (apartado 1) |")
        assertFalse("docs/PUBLICAR.md still has the steps of Google Play", "Play App Signing" in publicar)
    }

    /** The two compilations of one version have the same versionCode: Android does not warn of the older one. */
    @Test
    fun theRiskOfAnOlderBuildOfTheSameVersionIsSaid() = says(
        "section 2", section(2),
        "dos compilaciones de la misma versión llevan el mismo, y entonces instala la más vieja encima de la nueva sin avisar si la clave es la misma",
    )
}
