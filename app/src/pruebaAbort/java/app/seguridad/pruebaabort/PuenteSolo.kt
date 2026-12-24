// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import android.annotation.SuppressLint
import android.system.Os
import java.io.FileDescriptor

/**
 * [comprobarPuente] and [comprobarEntradas] in a process with ART and nothing else, started by fa0-10.sh with `app_process64` and
 * this same APK (part 2, CI #201): no screen and no messages from Android. In an app, a message that arrives while the heap is full
 * makes Android itself close the process (`FatalError`, «Error thrown during binder transaction»), and that says nothing about the
 * core.
 *
 * It writes its number and whether CheckJNI is on, then each step and the result, one per line. The bytes are made before the heap
 * is full, and `Os.write` asks for no memory.
 */
internal object PuenteSolo {
    @JvmStatic
    fun main(args: Array<String>) {
        val lineas = (PASOS + PUENTE_BIEN).associateWith { "$it\n".toByteArray() }
        fun escribe(linea: String) {
            val bytes = lineas[linea] ?: "$linea\n".toByteArray()
            Os.write(FileDescriptor.out, bytes, 0, bytes.size)
        }
        System.load(args[0])
        escribe("${android.os.Process.myPid()} ${if (conCheckJni()) 1 else 0}")
        // The entries after the last step, and only if the rest went well: the heap has to go first ([comprobarPuente]), and they add
        // no line, so a process that closes in one of them leaves no result and [PASO_FIN] as its last step.
        val puente = comprobarPuente(::escribe)
        escribe(if (puente == PUENTE_BIEN) comprobarEntradas() else puente)
    }

    /** ART's own answer: a run that asked for CheckJNI and did not get it would prove less than it says. */
    @SuppressLint("PrivateApi")
    private fun conCheckJni(): Boolean {
        val vm = Class.forName("dalvik.system.VMRuntime")
        return vm.getMethod("isCheckJniEnabled").invoke(vm.getMethod("getRuntime").invoke(null)) as Boolean
    }
}
