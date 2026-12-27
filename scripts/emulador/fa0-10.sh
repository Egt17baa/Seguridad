#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part 1 (closing task 1.6), FA0-10: what Android keeps when the core crashes, without and with its guard
# (nucleo/src/cierre.rs, the «cierre sin informe»; R6-4 of director-1.6-cierre.md). One APK, one run:
#
#   bash scripts/emulador/fa0-10.sh Clavero-prueba-abort.apk
#
# 1. The control, three times: the core puts back the handlers there were before its guard and aborts. A new native crash of
#    that very process must be on record (ApplicationExitInfo, reason 5), its tombstone (as root) must hold the invented
#    patterns, the app must count the same, and the two other detectors must see it: the «Fatal signal» line of that process
#    and a new entry in DropBox. «No encontrado», a crash that is not the test's, two counts that differ or a detector
#    that sees nothing fail: without this control, finding nothing afterwards would prove nothing.
# 2. The guard, three times per mode (abort, a write to null, the compiler's trap): the close has the guard's mark and none
#    of the detectors sees anything (sin_informe in comun.sh). The app must say the same.
# 3. ART, with the app compiled ahead of time: null accesses, stack overflows and collections still work under the guard, and what
#    2.1.2 used of the platform answers as the core does (ComprobarPlataforma.kt).
# 4. The bridge on ART (Z2-1 and Z2-2 of the audit of part 2), without and with CheckJNI: the heap full, and an exception
#    pending when the core throws its own. Then its control, without what fixes Z2-1.
# 5. CS-1: with no room in the heap for a result of the core, Kotlin gets SIN_MEMORIA and no other code.
# 6. R81: copies with files, written and read by the app's own code, come back the same; on Android 13 its Deflater broke them.
# 7. For information only: whether the report comes back with debug.ignoreappsignalhandler, for who debugs.
set -euo pipefail
# shellcheck source=scripts/emulador/comun.sh
source "$(dirname "${BASH_SOURCE[0]}")/comun.sh"
apk="${1:?uso: fa0-10.sh <apk de prueba-abort>}"
paquete="io.github.egt17baa.clavero.pruebaabort"
fuente="app/src/pruebaAbort/java/app/seguridad/pruebaabort/InformeDeCierre.kt"
sin_sitio="app/src/pruebaAbort/java/app/seguridad/pruebaabort/ResultadoSinSitio.kt"
las_copias="app/src/pruebaAbort/java/app/seguridad/pruebaabort/CopiaIdaYVuelta.kt"
leer="$(texto_de LEER "$fuente")"
control="$(texto_de PROVOCAR_CONTROL "$fuente")"
sin_pulsar="$(texto_de SIN_PULSAR "$fuente")"

titulo "FA0-10: lo que queda cuando falla el núcleo, sin la guarda y con ella"
py autoprueba
comprobar_apk "$apk" "$paquete"
instala "$apk" "$paquete"

tombstones() { adb_ shell 'ls /data/tombstones/ 2>/dev/null' | tr -d '\r' | grep '\.pb$' | sort || true; }
# When it opened the app, for pulsa.
abierta=0
abre() { abierta=$SECONDS; adb_ shell am start -W -n "$paquete/app.seguridad.pruebaabort.PruebaAbortActivity" > /dev/null 2>&1 || falla "No se abre la app de prueba."; }

# Why there is no result: the texts of that app (InformeDeCierre.kt) are fixed and carry no data.
aviso() {
    local inicio
    for inicio in "Android no " "No " "El informe " "El último cierre" "El núcleo no " "Cierre del " "Esta prueba necesita " "Esta app no tiene "; do
        if py empieza "$trabajo/ui.xml" "$paquete" "$inicio" 2> /dev/null; then return 0; fi
    done
    echo "sin aviso"
}

# que_se_ve <x> <y>: why a tap there may not arrive. The windows' names are Android's and the texts the test app's own, fixed; no data. The
# last four are its counts of the taps that have reached it (class Toques; R65-6 and R67).
que_se_ve() {
    local foco destino
    foco="$(adb_ shell dumpsys window 2> /dev/null | tr -d '\r' | sed -n 's/.*mCurrentFocus=//p' | tail -n 1)" || true
    destino="$(adb_ shell dumpsys input 2> /dev/null | tr -d '\r' | py destino "${1:-0}" "${2:-0}" 2> /dev/null)" || destino="no se sabe"
    echo "con el foco: ${foco:-nada}; el toque lo recibe: $destino; en la pantalla: $(if pantalla; then py textos "$trabajo/ui.xml" "$paquete"; else echo "no se lee, $sin_pantalla"; fi)"
}

# pulsa <what> <button>: taps it, and only comes back when the test app has the tap: its process has ended, or the line it shows until
# the first one is gone. In the run #212 one tap never arrived and nothing said so. It taps again only if a whole reading of the
# screen made after the tap still has that line and the button, in the same process: that tap was lost, and the log says how
# many there were and which window would get it. It must be a new process of the app, with its button on the last reading.
pulsa() {
    local fin=$((SECONDS + ESPERA)) suyo toques=0 xy desde ahora
    suyo="$(pid_de "$paquete")"
    # Without that line before the tap, not seeing it afterwards would prove nothing.
    se_ve "$sin_pulsar" || falla "$1: la app de prueba no está recién abierta, o no enseña «$sin_pulsar»."
    while :; do
        xy="$(py centro "$trabajo/ui.xml" "$2")" || falla "$1: no se sabe dónde está «$2»."
        desde=$SECONDS
        toca "$2" || falla "$1: Android no admite el toque en «$2»."
        toques=$((toques + 1))
        while :; do
            [ "$(pid_de "$paquete")" = "$suyo" ] || break 2
            if pantalla && se_ve "$2"; then
                if se_ve "$sin_pulsar"; then break; fi
                break 2
            fi
            # shellcheck disable=SC2086
            [ "$SECONDS" -lt "$fin" ] || falla "$1: tras $toques toques en «$2», no se sabe si ha llegado ($(que_se_ve $xy))."
            sleep 1
        done
        # On the reading that has just seen it lost; the next lines read the screen again.
        ahora="$(py centro "$trabajo/ui.xml" "$2")" || ahora="no se sabe"
        # shellcheck disable=SC2086
        di "$1: el toque $toques en «$2» no ha pulsado el botón (tocado en $xy, a los $((desde - abierta)) s de abrir la app; el botón está ahora en $ahora; $(motivos_del_toque $((SECONDS - desde + 1))); $(que_se_ve $xy))."
        [ "$SECONDS" -lt "$fin" ] || falla "$1: ninguno de los $toques toques en «$2» ha pulsado el botón."
        espera_texto "$2" || falla "$1: ya no sale el botón «$2»."
    done
    if [ "$toques" -gt 1 ]; then di "$1: «$2» ha necesitado $toques toques."; fi
}

# cierra <what> <button>: presses it in a new process, waits until that process is gone and leaves its pid in $pid.
cierra() {
    local fin
    abre
    espera_texto "$2" || falla "$1: no sale el botón «$2»."
    pid="$(pid_de "$paquete")"
    [[ "$pid" =~ ^[0-9]+$ ]] || falla "$1: la app de prueba no tiene un proceso."
    pulsa "$1" "$2"
    fin=$((SECONDS + ESPERA))
    while [ "$(pid_de "$paquete")" = "$pid" ]; do
        [ "$SECONDS" -lt "$fin" ] || falla "$1: la app de prueba tiene el toque y no se ha cerrado ($(que_se_ve))."
        sleep 1
    done
}

# lee <what> <start of the line>: opens the app again, presses «Leer el informe» and leaves its line in $linea.
lee() {
    local fin
    abre
    espera_texto "$leer" || falla "$1: no sale el botón «$leer»."
    pulsa "$1" "$leer"
    linea=""
    fin=$((SECONDS + ESPERA))
    while [ "$SECONDS" -lt "$fin" ]; do
        if pantalla && linea="$(py empieza "$trabajo/ui.xml" "$paquete" "$2")"; then break; fi
        linea=""
        sleep 1
    done
    [ -n "$linea" ] || falla "$1: la app no da la línea que se espera ($(aviso))."
    di "$1. La app: $linea"
}

for n in 1 2 3; do
    # Only this crash's report: the app of the test is the only one whose reports matter here.
    adb_ shell 'rm -f /data/tombstones/*'
    dropbox="$(en_dropbox)"
    cierra "Control $n" "$control"
    fin=$((SECONDS + ESPERA))

    # The crash on record is this process's: the newest of the package, native, with its pid.
    ultimo=""
    motivo="sin registro"
    while [ "$SECONDS" -lt "$fin" ]; do
        ultimo="$(ultimo_cierre "$paquete")"
        if grep -q "pid=$pid " <<< "$ultimo" && grep -q " reason=5 " <<< "$ultimo"; then break; fi
        if grep -q "pid=$pid " <<< "$ultimo"; then motivo="$(marca_de "$ultimo")"; fi
        ultimo=""
        sleep 1
    done
    [ -n "$ultimo" ] || falla "Control $n: Android no apunta un cierre del núcleo (reason 5) de ese proceso ($motivo)."

    # Its tombstone, as root. The package name in it says it is this app's.
    cuenta=""
    while [ "$SECONDS" -lt "$fin" ]; do
        for t in $(tombstones); do
            adb_ exec-out cat "/data/tombstones/$t" > "$trabajo/informe.pb"
            cuenta="$(py patron "$trabajo/informe.pb" "$paquete")"
            rm -f "$trabajo/informe.pb"
            if [[ "$cuenta" == *"app=1" ]]; then break 2; fi
            cuenta=""
        done
        sleep 1
    done
    [ -n "$cuenta" ] || falla "Control $n: no hay ningún tombstone de la app de prueba."

    # The three detectors must see it too.
    detectores_ven "Control $n" "$paquete" "$pid" "$dropbox"

    lee "Control $n" "Informe del "
    di "Control $n. El tombstone, con adb root: $cuenta; también lo ven el registro y DropBox."

    [[ "$linea" == *", de esta app."* ]] || falla "Control $n: el informe que lee la app no es el de la prueba."
    if ! [[ "$linea" =~ encontrado\ [0-9]+\ (vez|veces)\ \(pila:\ ([0-9]+),\ montón:\ ([0-9]+),\ registro:\ ([0-9]+)\) ]]; then
        falla "Control $n: «no encontrado» sin control positivo. No quiere decir que el informe esté limpio: la prueba no vale."
    fi
    app="pila=${BASH_REMATCH[2]} monton=${BASH_REMATCH[3]} registro=${BASH_REMATCH[4]} app=1"
    [ "$app" != "pila=0 monton=0 registro=0 app=1" ] || falla "Control $n: el recuento de la app es cero: la prueba no vale."
    [ "$app" = "$cuenta" ] || falla "Control $n: la app y el tombstone no cuentan lo mismo."
    adb_ shell am force-stop "$paquete"
done
di "**Control: encontrado las tres veces.** Sin la guarda, el informe de cierre guarda memoria del núcleo."
# Android copies each tombstone to DropBox twice (text and protobuf): the last control's must be there before counting.
sleep 10

# The trap is SIGILL on x86_64, the emulator's processor.
for modo in "PROVOCAR_ABORTO 6" "PROVOCAR_NULO 11" "PROVOCAR_TRAMPA 4"; do
    read -r nombre senal <<< "$modo"
    boton="$(texto_de "$nombre" "$fuente")"
    for n in 1 2 3; do
        que="$boton, $n"
        adb_ shell 'rm -f /data/tombstones/*'
        dropbox="$(en_dropbox)"
        cierra "$que" "$boton"
        sin_informe "$que" "$paquete" "$pid" "$senal" "$dropbox"
        lee "$que" "Cierre del "
        [[ "$linea" == *" por la guarda: señal $senal ("*"), estado $((128 + senal)). Android no da a la app ningún informe de él." ]] \
            || falla "$que: la app no dice lo mismo que el sistema."
        adb_ shell am force-stop "$paquete"
    done
done
di "**Con la guarda: ningún informe, tres veces en cada modo.**"

adb_ shell cmd package compile -m speed -f "$paquete" > "$trabajo/compila.txt" 2>&1 || true
grep -q "^Success" "$trabajo/compila.txt" || falla "ART: no se ha podido compilar la app de prueba."
# Interpreted code checks nulls and the stack without signals, so without this the test could pass and prove nothing.
estado="$(adb_ shell dumpsys package "$paquete" | tr -d '\r' | grep -o 'x86_64: \[status=[^]]*\]' | sort -u)" || true
[ "$estado" = "x86_64: [status=speed]" ] || falla "ART: la app de prueba no está compilada entera (${estado:-Android no da su estado})."
di "La app de prueba, compilada antes: $estado."
art="$(texto_de COMPROBAR_ART "$fuente")"
bien="$(texto_de ART_BIEN "$fuente")"
abre
espera_texto "$art" || falla "ART: no sale el botón «$art»."
pid="$(pid_de "$paquete")"
pulsa "ART" "$art"
espera_texto "$bien" || falla "ART: no sale el resultado bueno ($(py empieza "$trabajo/ui.xml" "$paquete" "ART falla" 2> /dev/null || echo "sin resultado"); $(marca_de "$(ultimo_cierre "$paquete")"))."
[ "$(pid_de "$paquete")" = "$pid" ] || falla "ART: la app de prueba se ha cerrado."
di "$bien"
# The same button checks it (sustitucionDistinta, R69-7): with another answer there would be no good result.
di "ART lee el UTF-8 malo como el núcleo: ED A0 80 da tres U+FFFD, y no uno como la JVM."
adb_ shell am force-stop "$paquete"

bien="$(texto_de PUENTE_BIEN "$fuente")"
lleno="$(texto_de PASO_LLENO "$fuente")"
pasos="$(for n in PASO_ANTES PASO_LLENANDO PASO_LLENO PASO_SUELTO PASO_EXCEPCIONES PASO_FIN; do texto_de "$n" "$fuente"; done)"
instalado="$(adb_ shell pm path "$paquete" | tr -d '\r' | sed -n 's/^package://p')"
[[ "$instalado" =~ ^/data/app/[^\ \']+/base\.apk$ ]] || falla "El puente: no se sabe dónde está el APK de prueba."
memoria="$(adb_ shell getprop dalvik.vm.heapgrowthlimit | tr -d '\r')"
[[ "$memoria" =~ ^[0-9]+m$ ]] || falla "El puente: no se sabe cuánta memoria da Android a una app."

# puente_solo <seconds> <option of ART>: PuenteSolo (pruebaAbort) in a process of its own, with no screen, the memory of an app and
# the core of the APK. It leaves $salida, all it wrote; $pid_y_checkjni; $paso, the last step it knows, and $tardado.
puente_solo() {
    local inicio=$SECONDS
    salida="$(ADB_TOPE=$(($1 + 30)) adb_ shell "CLASSPATH=$instalado timeout -s KILL $1 app_process64 -Xmx$memoria $2 / app.seguridad.pruebaabort.PuenteSolo '$instalado!/lib/x86_64/libclavero_nucleo.so' 2> /dev/null; echo \"salida \$?\"" | tr -d '\r')" || true
    tardado=$((SECONDS - inicio))
    pid_y_checkjni="$(sed -n 1p <<< "$salida")"
    pid="${pid_y_checkjni%% *}"
    [[ "$pid" =~ ^[0-9]+$ ]] || falla "$que: no arranca."
    paso="$(grep -x -F -e "$pasos" <<< "$salida" | tail -n 1)" || paso="ninguno"
}
adb_ shell am force-stop "$paquete"
adb_ shell setprop debug.clavero.sinbusqueda 0
so="$(py posicion "$apk" x86_64)"
[[ "$so" =~ ^[0-9a-f]+$ ]] || falla "El puente: no se sabe dónde está el núcleo en el APK de prueba."
for checkjni in 0 1; do
    que="El puente, con CheckJNI a $checkjni"
    puente_solo "$ESPERA" "$([ "$checkjni" = 0 ] || echo -Xcheck:jni)"
    [ "$pid_y_checkjni" = "$pid $checkjni" ] || falla "$que: ART no lo tiene así."
    [ "$salida" = "$pid $checkjni"$'\n'"$pasos"$'\n'"$bien"$'\nsalida 0' ] || falla "$que: $(grep -x -E 'El puente falla: [[:alpha:] ,]+\.' <<< "$salida" || echo "no acaba bien"). Último paso: $paso. $(grep -x -E 'salida [0-9]+' <<< "$salida" || echo "sin salida"), en $tardado s."
    # R65-1: an error of memory from before the core would also end well.
    marcos="$(marcos_del_nucleo "$pid" "$so")" || exit 1
    mas="${marcos#* }"
    [ "$mas" -ge 1 ] && [ "$mas" -lt 20 ] || falla "$que: acaba bien, pero con $mas marcos del núcleo en la pila como mucho: tenían que ser de 1 a 19. Sin ninguno, la memoria faltó antes de llegar al núcleo."
    di "$que. $bien En $tardado s, con $mas marcos del núcleo en la pila como mucho."
done

# The control: the same with the search of the class turned off (prueba_abort.rs). `jni` calls itself again and again with the
# heap full, so the call never comes back, and the stack that ART writes with each error has five more frames of the core each time;
# without the recursion there are four at most. That holds only with the heap full to the last bytes (Lleno, in ComprobarArt.kt):
# with some crumbs left, Android 13 may come back (CI #211; four times out of five in an emulator without KVM).
que="El puente, sin buscar antes la clase"
adb_ shell setprop debug.clavero.sinbusqueda 1
[ "$(adb_ shell getprop debug.clavero.sinbusqueda | tr -d '\r')" = 1 ] || falla "$que: no se ha podido poner."
puente_solo "$ESPERA" ""
adb_ shell setprop debug.clavero.sinbusqueda 0
marcos="$(marcos_del_nucleo "$pid" "$so")" || exit 1
mas="${marcos#* }"
[ "$paso" = "$lleno" ] || falla "$que: tenía que quedarse en «$lleno» y el último paso es «$paso», con $mas marcos del núcleo en la pila como mucho. Sin este control, que la otra pase no prueba que la búsqueda haga falta."
[ "$mas" -ge 20 ] || falla "$que: no vuelve, pero no se ve la recursión (como mucho, $mas marcos del núcleo en la pila)."
# How it ended is only for information (R65-5): 137 is a SIGKILL, the one of the limit if it took that long; with less time, the process ended by itself.
di "$que: no vuelve; acaba en $tardado s ($(grep -x -E 'salida [0-9]+' <<< "$salida" || echo "sin salida")), y la pila llega a $mas marcos del núcleo. El control vale."

# CS-1: the result does not fit and the exception does, in another process (ResultadoSinSitio, pruebaAbort).
que="El resultado sin sitio"
bien="$(texto_de SIN_SITIO_BIEN "$sin_sitio")"
salida="$(ADB_TOPE=$((ESPERA + 30)) adb_ shell "CLASSPATH=$instalado timeout -s KILL $ESPERA app_process64 -Xmx$memoria / app.seguridad.pruebaabort.ResultadoSinSitio '$instalado!/lib/x86_64/libclavero_nucleo.so' 2> /dev/null; echo \"salida \$?\"" | tr -d '\r')" || true
potencias="$(grep -x -E 'Potencias de diez: [[:alnum:] ,-]+\.' <<< "$salida" || true)"
# R73, 7: `10.0.pow(n)` against its literal. A difference fails nothing; it goes to §2.2 of the plan of part 3. Before CS-1 can fail.
di "Informativo. ${potencias:-Potencias de diez: sin resultado.}"
[ -n "$potencias" ] && [ "$salida" = "$bien"$'\n'"$potencias"$'\nsalida 0' ] || falla "$que: $(grep -x -E 'Sin sitio para el resultado, el núcleo dice otra cosa: [[:alpha:]_ ]+\.' <<< "$salida" || echo "sin resultado"). $(grep -x -E 'salida [0-9]+' <<< "$salida" || echo "sin salida")."
di "$bien"

# R81: another process (CopiaIdaYVuelta, pruebaAbort), without the core.
que="Las copias con adjuntos"
bien="$(texto_de COPIAS_BIEN "$las_copias")"
salida="$(ADB_TOPE=$((ESPERA + 30)) adb_ shell "rm -rf /data/local/tmp/copias && mkdir /data/local/tmp/copias && CLASSPATH=$instalado timeout -s KILL $ESPERA app_process64 -Xmx$memoria / app.seguridad.pruebaabort.CopiaIdaYVuelta /data/local/tmp/copias 2> /dev/null; echo \"salida \$?\"; rm -rf /data/local/tmp/copias" | tr -d '\r')" || true
[ "$salida" = "$bien"$'\nsalida 0' ] || falla "$que: $(grep -x -E 'Las copias con adjuntos no vuelven iguales: [[:alnum:]áéíóúñ ,.]+\.' <<< "$salida" || echo "sin resultado"). $(grep -x -E 'salida [0-9]+' <<< "$salida" || echo "sin salida")."
di "$bien"

# For information only, in a subshell: nothing here fails the run.
adb_ shell setprop debug.ignoreappsignalhandler 1 || true
medido="$(
    GITHUB_STEP_SUMMARY=""
    adb_ shell 'rm -f /data/tombstones/*'
    cierra "Depuración" "$(texto_de PROVOCAR_ABORTO "$fuente")"
    sleep 20
    echo "$(marca_de "$(ultimo_cierre "$paquete")"), $(hay_tombstones) archivos en /data/tombstones"
)" 2> /dev/null || medido="no se ha podido medir"
di "Informativo, abortar con la guarda y debug.ignoreappsignalhandler a 1: $medido."
adb_ shell setprop debug.ignoreappsignalhandler 0 || true
adb_ uninstall "$paquete" > /dev/null
