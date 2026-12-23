// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 3.0, task P.8: the two ends of the publishing, run on invented repositories and files and with the local stand-in for GitHub
 * (scripts/publicar/github_de_mentira.py). puerta.sh refuses, before the owner is asked to approve, what could not be published;
 * comprobar-publicada.sh looks at what was published. Each check, taken out of a copy, lets something through.
 */
class PuertaTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val servers = mutableListOf<Process>()

    @After fun stopTheServers() = servers.forEach { it.destroy(); it.waitFor(10, TimeUnit.SECONDS) }

    private fun bash(dir: File, env: Map<String, String>, vararg command: String): Pair<Int, String> {
        val log = File.createTempFile("log", null, tmp.root)
        val p = ProcessBuilder(*command).directory(dir).redirectErrorStream(true).redirectOutput(log).apply {
            environment().keys.removeAll { it.startsWith("GITHUB_") || it.startsWith("GIT_") || it == "GH_TOKEN" }
            environment() += env + mapOf("GIT_CONFIG_GLOBAL" to "/dev/null", "GIT_CONFIG_NOSYSTEM" to "1")
        }.start()
        assertTrue("it does not end: ${command.toList()}", p.waitFor(120, TimeUnit.SECONDS))
        return p.exitValue() to log.readText()
    }

    private fun git(dir: File, vararg args: String): String {
        val (code, text) = bash(dir, emptyMap(), "git", "-c", "user.name=x", "-c", "user.email=x@example.invalid", "-c", "init.defaultBranch=main", *args)
        assertEquals(text, 0, code)
        return text.trim()
    }

    /** The address of a server with the releases of [folders] (tag to folder with its files; a «+» before the tag is a draft). */
    private fun server(vararg folders: Pair<String, File?>, without: String = ""): String {
        val script = """
            import sys
            from pathlib import Path
            sys.dont_write_bytecode = True
            sys.path.insert(0, sys.argv[1])
            from github_de_mentira import GitHubDeMentira
            s = GitHubDeMentira()
            for tag, folder in zip(sys.argv[2::2], sys.argv[3::2]):
                s.pon_release(tag.lstrip("+"), tag.startswith("+"), [(f.name, f.read_bytes()) for f in sorted(Path(folder).iterdir())] if folder else [])
                if not tag.startswith("+"):
                    s.etiqueta(tag, "a" * 40)
            $without
            print(s.raiz, flush=True)
            sys.stdin.read()
        """.trimIndent()
        val args = folders.flatMap { (tag, folder) -> listOf(tag, folder?.path.orEmpty()) }
        val p = ProcessBuilder(listOf("python3", "-I", "-c", script, File(repo, "scripts/publicar").path) + args).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        servers += p
        return p.inputStream.bufferedReader().readLine()
    }

    private val puerta = File(repo, "scripts/publicar/puerta.sh").let { if (it.isFile) it.readText() else "exit 0" }

    /** A repository with v2.1.2 and v2.1.3, its remote and the scripts; HEAD of `main` is 3.0.0 with its notes. */
    private inner class Clone(name: String, script: String = puerta) {
        val remote = File(tmp.root, "$name.git")
        val dir = File(tmp.root, name).apply { mkdirs() }

        init {
            git(tmp.root, "init", "-q", "--bare", remote.path)
            git(dir, "init", "-q")
            git(dir, "remote", "add", "origin", remote.path)
            for (f in listOf("scripts/check-tag-order.sh", "scripts/publicar/publicar.py")) File(dir, f).apply { parentFile!!.mkdirs(); writeBytes(File(repo, f).readBytes()) }
            File(dir, "scripts/publicar/puerta.sh").writeText(script)
            for (v in listOf("2.1.2", "2.1.3")) {
                version(v)
                tag("v$v")
            }
            version("3.0.0", notes = "v3.0.0")
        }

        fun version(v: String, notes: String? = null, text: String = "Notas.\n") {
            File(dir, "app").mkdirs()
            File(dir, "app/build.gradle.kts").writeText("android {\n    defaultConfig {\n        versionName = \"$v\"\n    }\n}\n")
            notes?.let { File(dir, "docs/versiones/$it.md").apply { parentFile!!.mkdirs(); writeText(text) } }
            commit()
            git(dir, "push", "-q", "origin", "HEAD:main")
        }

        fun commit() { git(dir, "add", "-A"); git(dir, "commit", "-q", "--allow-empty", "-m", "x") }

        fun tag(tag: String) { git(dir, "tag", tag); git(dir, "push", "-q", "origin", tag) }

        /** AP-1 of the audit of part P: git reads the short name origin/main as this tag before the branch of the remote. */
        fun tagNamedAsMain(commit: String) { git(dir, "tag", "origin/main", commit); git(dir, "push", "-q", "origin", "refs/tags/origin/main") }

        fun run(ref: String, api: String, sha: String = git(dir, "rev-parse", "HEAD"), token: String? = "testigo-de-mentira-que-solo-lee", vararg args: String): Pair<Int, String> = bash(
            tmp.root,
            listOfNotNull(
                "GITHUB_STEP_SUMMARY" to summary.path,
                "GITHUB_REF" to ref, "GITHUB_REF_NAME" to ref.removePrefix("refs/tags/").removePrefix("refs/heads/"), "GITHUB_SHA" to sha,
                "GITHUB_API_URL" to api, "GITHUB_REPOSITORY" to "duenno/repositorio", token?.let { "GITHUB_TOKEN" to it },
            ).toMap(),
            "bash", File(dir, "scripts/publicar/puerta.sh").path, *args,
        )

        val summary = File(tmp.root, "$name.md").apply { writeText("") }
    }

    private var count = 0

    /** What is refused: its name, why, and how to get there from a clone that would pass (the ref and the server's address). */
    private val refused: List<Triple<String, String, (Clone) -> Pair<String, String>>> = listOf(
        // m-2 of the review of P.4: a v3.0.0 with the 2.1.3 in app/build.gradle.kts.
        Triple("another version", "no es el versionName") { c -> c.version("2.1.3"); c.tag("v3.0.0"); "refs/tags/v3.0.0" to server() },
        Triple("an old one", "no es mayor que v2.1.3") { c -> c.version("2.1.0", notes = "v2.1.0"); c.tag("v2.1.0"); "refs/tags/v2.1.0" to server() },
        Triple("not vX.Y.Z", "no es de la forma vX.Y.Z") { c -> c.version("3.0.0-rc1", notes = "v3.0.0-rc1"); c.tag("v3.0.0-rc1"); "refs/tags/v3.0.0-rc1" to server() },
        Triple("out of main", "no está en main") { c -> c.commit(); c.tag("v3.0.0"); "refs/tags/v3.0.0" to server() },
        Triple("out of main, with a tag named origin/main on it", "no está en main") { c ->
            c.commit(); c.tag("v3.0.0"); c.tagNamedAsMain("HEAD"); "refs/tags/v3.0.0" to server()
        },
        Triple("without notes", "falta docs/versiones/v3.0.0.md") { c ->
            File(c.dir, "docs/versiones/v3.0.0.md").delete(); c.version("3.0.0"); c.tag("v3.0.0"); "refs/tags/v3.0.0" to server()
        },
        Triple("with empty notes", "está vacío") { c -> c.version("3.0.0", notes = "v3.0.0", text = ""); c.tag("v3.0.0"); "refs/tags/v3.0.0" to server() },
        Triple("with notes that are a link", "falta docs/versiones/v3.0.0.md") { c ->
            val notes = File(c.dir, "docs/versiones/v3.0.0.md").apply { delete() }
            Files.createSymbolicLink(notes.toPath(), File("../../app/build.gradle.kts").toPath())
            c.version("3.0.0"); c.tag("v3.0.0"); "refs/tags/v3.0.0" to server()
        },
        Triple("another version, and the right one only in the folder", "no es el versionName") { c ->
            c.version("2.1.3"); c.tag("v3.0.0")
            File(c.dir, "app/build.gradle.kts").apply { writeText(readText().replace("2.1.3", "3.0.0")) }
            "refs/tags/v3.0.0" to server()
        },
        // P8-1 of the review of P.8: it was good when it asked for the approval, and a newer one came out before the owner gave it.
        Triple("left behind by a newer one", "no es mayor que v3.0.1") { c ->
            c.tag("v3.0.0"); c.version("3.0.1", notes = "v3.0.1"); c.tag("v3.0.1")
            git(c.dir, "checkout", "-q", "v3.0.0")
            "refs/tags/v3.0.0" to server("v3.0.1" to null)
        },
        // What happened to v2.1.3.
        Triple("with an empty release", "ya hay una release publicada") { c -> c.tag("v3.0.0"); "refs/tags/v3.0.0" to server("v3.0.0" to null) },
        Triple("moved in GitHub", "ya no es") { c ->
            c.tag("v3.0.0")
            val other = git(c.dir, "rev-parse", "v2.1.3^{commit}")
            git(c.remote, "update-ref", "refs/tags/v3.0.0", other)
            "refs/tags/v3.0.0" to server()
        },
        Triple("a branch that is not main", "ni main ni una etiqueta") { _ -> "refs/heads/otra" to server() },
        // H-1 of the review of P.10: GitHub makes an environment when it is first used, with no protection, and nobody would be asked.
        Triple("without the environment publicacion", "el entorno publicacion no existe") { c -> c.tag("v3.0.0"); "refs/tags/v3.0.0" to server(without = "del s.entornos['publicacion']") },
        Triple("without the environment firma", "el entorno firma no existe") { c -> c.tag("v3.0.0"); "refs/tags/v3.0.0" to server(without = "del s.entornos['firma']") },
        Triple("without anyone who approves it", "el entorno publicacion no pide ningún revisor") { c -> c.tag("v3.0.0"); "refs/tags/v3.0.0" to server(without = "s.entornos['publicacion']['protection_rules'] = []") },
        Triple("open to any branch", "el entorno firma no limita sus ramas y etiquetas") { c -> c.tag("v3.0.0"); "refs/tags/v3.0.0" to server(without = "s.entornos['firma']['deployment_branch_policy'] = None") },
        // By hand from main too: it is where this is seen before the day of the tag.
        Triple("by hand, without the environment publicacion", "el entorno publicacion no existe") { _ -> "refs/heads/main" to server(without = "del s.entornos['publicacion']") },
        Triple("by hand, and GitHub does not answer", "no se ha podido leer el entorno firma") { _ -> "refs/heads/main" to "http://127.0.0.1:1" },
        Triple("GitHub does not answer", "error") { c -> c.tag("v3.0.0"); "refs/tags/v3.0.0" to "http://127.0.0.1:1" },
    )

    @Test fun aGoodTagAndARunByHandFromMainPass() {
        val c = Clone("good")
        c.tag("v3.0.0")
        for (ref in listOf("refs/tags/v3.0.0", "refs/heads/main")) {
            val (code, text) = c.run(ref, server("v2.1.3" to null))
            assertEquals(text, 0, code)
            assertTrue(text, "::error::" !in text && "testigo-de-mentira" !in text)
        }
        // By hand there is no version to publish yet: neither notes nor a tag.
        val byHand = Clone("by-hand")
        File(byHand.dir, "docs").deleteRecursively()
        byHand.version("2.1.3")
        val (code, text) = byHand.run("refs/heads/main", server())
        assertEquals(text, 0, code)
    }

    /** AP-1: a tag named origin/main on an old commit does not stop a good version, and gives no warning. */
    @Test fun aTagNamedAsMainDoesNotStopAGoodVersion() {
        val c = Clone("hostile")
        c.tag("v3.0.0")
        c.tagNamedAsMain("refs/tags/v2.1.3")
        for (ref in listOf("refs/tags/v3.0.0", "refs/heads/main")) {
            val (code, text) = c.run(ref, server())
            assertEquals(text, 0, code)
            assertTrue(text, "::warning::" !in text)
        }
    }

    /**
     * R24-2 of the director: the page with the button says what each approval does. Only for what passes the gate, and only in the
     * job puerta: firma and publicar run it too.
     */
    @Test fun theSummarySaysWhatEachApprovalDoes() {
        val c = Clone("summary")
        c.tag("v3.0.0")
        val sha = git(c.dir, "rev-parse", "HEAD")
        assertEquals(0, c.run("refs/tags/v3.0.0", server()).first)
        assertEquals("", c.summary.readText())
        assertEquals(0, c.run("refs/tags/v3.0.0", server(), args = arrayOf("--resumen")).first)
        val tag = c.summary.readText()
        for (says in listOf(sha, "**firma**: firma el APK de Clavero 3.0.0. No publica nada.", "**publicacion**: publica Clavero 3.0.0 en *Releases*. No tiene vuelta atrás.", "Aprueba solo lo que hayas lanzado tú", "en el resumen de **build**")) assertTrue(tag, says in tag)
        c.summary.writeText("")
        assertEquals(0, c.run("refs/heads/main", server(), args = arrayOf("--resumen")).first)
        assertTrue(c.summary.readText(), sha in c.summary.readText() && "Se firma y no se publica nada." in c.summary.readText() && "publicacion" !in c.summary.readText())
        c.summary.writeText("")
        assertTrue(c.run("refs/tags/v3.0.0", server("v3.0.0" to null), args = arrayOf("--resumen")).first != 0)
        assertEquals("", c.summary.readText())
        assertTrue(c.run("refs/tags/v3.0.0", server(), args = arrayOf("--otra")).first != 0)
    }

    @Test fun anAnnotatedTagPassesToo() {
        val c = Clone("annotated")
        git(c.dir, "tag", "-a", "-m", "x", "v3.0.0")
        git(c.dir, "push", "-q", "origin", "v3.0.0")
        val (code, text) = c.run("refs/tags/v3.0.0", server())
        assertEquals(text, 0, code)
    }

    @Test fun whatCouldNotBePublishedIsRefusedBeforeTheApproval() {
        for ((name, why, prepare) in refused) {
            val c = Clone("refused-${count++}")
            val (ref, api) = prepare(c)
            val (code, text) = c.run(ref, api)
            assertTrue("$name: $text", code != 0)
            assertTrue("$name: $text", "::error::" in text && why in text)
        }
        val c = Clone("another-checkout")
        val (code, text) = c.run("refs/heads/main", server(), sha = git(c.dir, "rev-parse", "HEAD~1"))
        assertTrue(text, code != 0 && "no es el commit" in text)
    }

    /** I-3 of the review of P.5: each check of puerta.sh taken out of a copy, and what then passes. */
    @Test fun eachCheckOfTheGateIsNeeded() {
        for ((name, from, to) in listOf(
            Triple("another version", "[ \"\$version\" = \"\${tag#v}\" ]", "true"),
            Triple("an old one", "bash scripts/check-tag-order.sh", "true"),
            Triple("left behind by a newer one", "bash scripts/check-tag-order.sh", "true"),
            Triple("with notes that are a link", "[[ \"\$(git ls-tree \"\$sha\" -- \"\$notas\")\" == 100644\\ blob\\ * ]]", "true"),
            Triple("another version, and the right one only in the folder", "git cat-file blob \"\$sha:app/build.gradle.kts\"", "cat app/build.gradle.kts"),
            Triple("out of main", "git merge-base --is-ancestor \"\$sha\" refs/remotes/origin/main", "true"),
            Triple("out of main, with a tag named origin/main on it", "\"\$sha\" refs/remotes/origin/main ||", "\"\$sha\" origin/main ||"),
            Triple("with an empty release", "python3 -I scripts/publicar/publicar.py --solo-mirar", "echo"),
            Triple("without the environment publicacion", "for entorno in firma publicacion", "for entorno in firma"),
            Triple("by hand, without the environment publicacion", "for entorno in firma publicacion", "for entorno in firma"),
            Triple("without the environment firma", "for entorno in firma publicacion", "for entorno in publicacion"),
            Triple("without anyone who approves it", "publicar.py --mirar-entorno", "publicar.py --help"),
            Triple("open to any branch", "publicar.py --mirar-entorno", "publicar.py --help"),
            Triple("moved in GitHub", "[ \"\$(git rev-parse --verify --quiet \"refs/tags/\$tag^{commit}\")\" = \"\$sha\" ]", "true"),
            Triple("a branch that is not main", "    *) falla", "    *) exit 0; falla"),
            Triple("with empty notes", "[ \"\$(git cat-file -s \"\$sha:\$notas\")\" -gt 0 ]", "true"),
        )) {
            assertTrue(from, from in puerta)
            val c = Clone("altered-${count++}", puerta.replaceFirst(from, to))
            val (ref, api) = refused.first { it.first == name }.third(c)
            val (code, text) = c.run(ref, api)
            assertEquals("$name: $text", 0, code)
        }
    }

    /**
     * The token of the run cannot make a release if the commit changes .github/workflows against main (docs of the API): it is
     * said before the approval, but nothing is refused, because GitHub does not say it for sure.
     */
    @Test fun mainMovingOnWithAnotherWorkflowIsSaid() {
        val (code, text) = movedOn(Clone("moved-on"))
        assertEquals(text, 0, code)
        assertTrue(text, "::warning::" in text)
        // AP-1: nor does a tag named origin/main, on the commit of the version, hide it.
        val hostile = movedOn(Clone("moved-on-hostile"), hostile = true)
        assertTrue(hostile.second, hostile.first == 0 && "::warning::" in hostile.second)
        val short = movedOn(Clone("moved-on-altered", puerta.replaceFirst("\"\$sha\" refs/remotes/origin/main -- .github", "\"\$sha\" origin/main -- .github")), hostile = true)
        assertTrue(short.second, short.first == 0 && "::warning::" !in short.second)
    }

    private fun movedOn(c: Clone, hostile: Boolean = false): Pair<Int, String> {
        c.tag("v3.0.0")
        if (hostile) c.tagNamedAsMain("HEAD")
        val sha = git(c.dir, "rev-parse", "HEAD")
        File(c.dir, ".github/workflows/x.yml").apply { parentFile!!.mkdirs(); writeText("x") }
        c.commit()
        git(c.dir, "push", "-q", "origin", "HEAD:main")
        git(c.dir, "checkout", "-q", "v3.0.0")
        return c.run("refs/tags/v3.0.0", server(), sha)
    }

    // ---- comprobar-publicada.sh ----

    private val publicada = File(repo, "scripts/publicar/comprobar-publicada.sh").let { if (it.isFile) it.readText() else "exit 0" }
    private fun sum(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val apk = "Clavero-v3.0.0.apk"
    private val sources = "Clavero-3.0.0-source.tar.gz"

    /** Runs a copy of [script] against a release changed by [change]. [gh] is what the false gh does. The code, the output and the calls to gh. */
    private fun published(script: String = publicada, gh: String = "exit 0", signature: String = "", draft: Boolean = false, host: String = "127.0.0.1", api: String? = null, sha: String = "a".repeat(40), change: (File) -> Unit = {}): Triple<Int, String, List<String>> {
        val dir = File(tmp.root, "published-${count++}")
        val folder = File(dir, "release").apply { mkdirs() }
        for ((n, text) in listOf(apk to "signed", sources to "source", "LICENSE.txt" to "licence", "NOTICE.txt" to "notices")) File(folder, n).writeText(text)
        for (n in listOf(apk, sources)) File(folder, "$n.sha256").writeText("${sum(File(folder, n).readBytes())}  $n\n")
        change(folder)
        val code = File(dir, "repo")
        File(code, "scripts/publicar").mkdirs()
        File(code, "LICENSE").writeText("licence")
        File(code, "NOTICE").writeText("notices")
        File(code, "scripts/publicar/comprobar-publicada.sh").writeText(script)
        File(repo, "scripts/publicar/publicar.py").copyTo(File(code, "scripts/publicar/publicar.py"))
        File(code, "scripts/publicar/comprobar-firma.py").writeText("import sys\nprint('firma', *sys.argv[1:])\n$signature\n")
        val calls = File(dir, "calls").apply { writeText("") }
        File(dir, "bin/gh").apply {
            parentFile!!.mkdirs()
            writeText("#!/usr/bin/env bash\necho \"\$*\" >> '${calls.path}'\n[ \"\$GH_TOKEN\" = testigo-de-mentira-que-solo-lee ] || exit 9\n$gh\n")
            setExecutable(true)
        }
        val unsigned = File(dir, "unsigned.apk").apply { writeText("unsigned") }
        val address = server((if (draft) "+v3.0.0" else "v3.0.0") to folder)
        val (exit, text) = bash(
            tmp.root,
            mapOf(
                "GITHUB_SERVER_URL" to address.replace("127.0.0.1", host), "GITHUB_API_URL" to (api ?: address), "GITHUB_SHA" to sha, "GITHUB_REPOSITORY" to "duenno/repositorio", "GITHUB_REF_NAME" to "v3.0.0",
                "FIRMADO" to sum("signed".toByteArray()), "FUENTES" to sum("source".toByteArray()), "GH_TOKEN" to "testigo-de-mentira-que-solo-lee", "ESPERA" to "0",
                "PATH" to "${File(dir, "bin").path}:${System.getenv("PATH")}", "no_proxy" to "127.0.0.1,localhost", "NO_PROXY" to "127.0.0.1,localhost",
            ),
            "bash", File(code, "scripts/publicar/comprobar-publicada.sh").path, unsigned.path, "ab".repeat(32), File(dir, "out").path,
        )
        assertTrue(text, "testigo-de-mentira-que-solo-lee" !in text)
        return Triple(exit, text, calls.readLines())
    }

    @Test fun whatWasPublishedIsDownloadedAndCompared() {
        val (code, text, calls) = published()
        assertEquals(text, 0, code)
        assertTrue(text, Regex("firma --sin-firmar \\S+/unsigned.apk --firmado \\S+/$apk --huella ${"ab".repeat(32)}").containsMatchIn(text))
        assertEquals("release verify v3.0.0 -R duenno/repositorio", calls.first())
        assertEquals(
            setOf(apk, "$apk.sha256", sources, "$sources.sha256", "LICENSE.txt", "NOTICE.txt"),
            calls.drop(1).map { Regex("release verify-asset v3\\.0\\.0 \\S+/(\\S+) -R duenno/repositorio").matchEntire(it)!!.groupValues[1] }.toSet(),
        )
        assertEquals(7, calls.size)
        // GitHub may take a moment to give the attestation.
        val wait = "n=\$(cat \"\$0.n\" 2>/dev/null || echo 0); echo \$((n + 1)) > \"\$0.n\"; [ \"\$n\" -ge 3 ]"
        assertEquals(0, published(gh = wait).first)
    }

    private val wrong: Map<String, () -> Triple<Int, String, List<String>>> get() = bad(publicada)

    private fun bad(script: String): Map<String, () -> Triple<Int, String, List<String>>> = mapOf(
        "another APK, with its sum" to { published(script) { File(it, apk).writeText("x"); File(it, "$apk.sha256").writeText("${sum("x".toByteArray())}  $apk\n") } },
        "another source, with its sum" to { published(script) { File(it, sources).writeText("x"); File(it, "$sources.sha256").writeText("${sum("x".toByteArray())}  $sources\n") } },
        "another .sha256" to { published(script) { File(it, "$apk.sha256").writeText("${sum("x".toByteArray())}  $apk\n") } },
        "another licence" to { published(script) { File(it, "LICENSE.txt").writeText("x") } },
        "other notices" to { published(script) { File(it, "NOTICE.txt").writeText("x") } },
        "a file missing" to { published(script) { File(it, "$sources.sha256").delete() } },
        // P8-4 of the review of P.8.
        "a file more" to { published(script) { File(it, "Clavero-v3.0.0-otro.apk").writeText("x") } },
        "the tag in another commit" to { published(script, sha = "b".repeat(40)) },
        // Only https, whatever the address: the one of the rehearsal is 127.0.0.1 and nothing else.
        "without https" to { published(script, host = "localhost") },
        "the signature" to { published(script, signature = "sys.exit(1)") },
        "no attestation of the release" to { published(script, gh = "[ \"\$2\" != verify ]") },
        "no attestation of a file" to { published(script, gh = "[[ \"\$*\" != *NOTICE.txt* ]]") },
    )

    @Test fun anythingWrongInWhatWasPublishedIsSaid() {
        for ((name, run) in wrong) {
            val (code, text, _) = run()
            assertEquals("$name: $text", 1, code)
            assertTrue("$name: $text", "::error::" in text && "ya está publicada" in text)
        }
    }

    /** P8-3 of the review of P.8: publicar failed, so what it says cannot be that it is published if it is not, or if nobody knows. */
    @Test fun whatIsNotPublishedIsNotSaidToBe() {
        for ((why, run) in listOf(
            "v3.0.0 no está publicada: no hay nada que comprobar" to published(draft = true),
            "no se sabe si v3.0.0 está publicada" to published(api = "http://127.0.0.1:1"),
        )) {
            val (code, text, _) = run
            assertEquals(text, 1, code)
            assertTrue(text, why in text && "ya está publicada" !in text)
        }
        assertEquals("nothing else is asked about a release that is not there", emptyList<String>(), published(draft = true).third)
    }

    @Test fun eachCheckOfWhatWasPublishedIsNeeded() {
        for ((name, from, to) in listOf(
            Triple("another APK, with its sum", "compara \"\$FIRMADO\" \"\$apk\"", "true"),
            Triple("another source, with its sum", "compara \"\$FUENTES\" \"\$fuentes\"", "true"),
            Triple("another licence", "cmp -s LICENSE \"\$carpeta/LICENSE.txt\"", "true"),
            Triple("the signature", "python3 -I scripts/publicar/comprobar-firma.py", "echo"),
            Triple("a file more", "    4) mal ", "    4) echo "),
            Triple("the tag in another commit", "    4) mal ", "    4) echo "),
            Triple("without https", "protocolo=\"=https\"", "protocolo=\"=http\""),
            Triple("no attestation of the release", "intenta gh release verify ", "true "),
            Triple("no attestation of a file", "intenta gh release verify-asset ", "true "),
        )) {
            assertTrue(from, from in publicada)
            val (code, text, _) = bad(publicada.replaceFirst(from, to)).getValue(name)()
            assertEquals("$name: $text", 0, code)
        }
    }
}
