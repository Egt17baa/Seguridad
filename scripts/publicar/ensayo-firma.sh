#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, task P.5 (RP-22): the rehearsal of the signing, with a key made here and thrown away.
#
#   ANDROID_HOME=… bash scripts/publicar/ensayo-firma.sh <unsigned.apk>
#
# The same firmar.sh and comprobar-firma.py as the job firma, with the same variables, and what must be refused, refused for
# its reason. It never sees the real key, only the fingerprint of its certificate, which is public (UPLOAD_CERT_SHA256, or the
# one of build-apk.yml outside the CI). Needs keytool. Exits 0 only if every case is as it must.
set -euo pipefail
raiz="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
sin="${1:?uso: ensayo-firma.sh <sin-firmar.apk>}"
[ -f "$sin" ] || { echo "ensayo-firma: no existe $sin" >&2; exit 1; }
subida="${UPLOAD_CERT_SHA256:-$(sed -n 's/^  UPLOAD_CERT_SHA256: //p' "$raiz/.github/workflows/build-apk.yml")}"
t="$(mktemp -d)"
trap 'rm -rf -- "$t"' EXIT
# firmar.sh works here, so what it leaves behind can be seen.
export RUNNER_TEMP="$t/runner"
mkdir "$RUNNER_TEMP"
version="$(sed -n 's/^buildTools=//p' "$raiz/sdk-versions.properties")"
apksigner="${ANDROID_HOME:?hace falta ANDROID_HOME}/build-tools/$version/apksigner"

casos=0
mal=0
bien() { casos=$((casos + 1)); echo "  $1: bien"; }
falla() { casos=$((casos + 1)); mal=$((mal + 1)); echo "  $1: MAL. $2" >&2; }

# clave <file> <alias> <password>: what firmar.sh reads, exported.
clave() {
    CLAVE_BASE64="$(base64 -w 0 "$1")" CLAVE_ALIAS="$2" CLAVE_ALMACEN="$3" CLAVE_ENTRADA="$3"
    export CLAVE_BASE64 CLAVE_ALIAS CLAVE_ALMACEN CLAVE_ENTRADA
}
firma() { bash "$raiz/scripts/publicar/firmar.sh" "$1" "$2"; }
comprueba() { python3 -I "$raiz/scripts/publicar/comprobar-firma.py" --sin-firmar "$1" --firmado "$2" --huella "$3"; }
# rechaza <case> <reason> <signed> <fingerprint>: comprobar-firma.py says no, and only for that reason.
rechaza() {
    local codigo=0 salida
    salida="$(comprueba "$sin" "$3" "$4" 2>&1)" || codigo=$?
    if [ "$codigo" = 1 ] && [[ "$salida" == *"$2"* ]] && [ "$(wc -l <<< "$salida")" = "${5:-1}" ]; then bien "$1"; else falla "$1" "salida $codigo: $salida"; fi
}

contrasena="$(od -An -N 24 -tx1 /dev/urandom | tr -d ' \n')"
export ENSAYO_CONTRASENA="$contrasena"
keytool -genkeypair -keystore "$t/ensayo.p12" -storetype PKCS12 -alias ensayo -keyalg RSA -keysize 4096 -validity 2 \
    -dname 'CN=Ensayo\, no publicar' -storepass:env ENSAYO_CONTRASENA > /dev/null 2>&1 || { echo "ensayo-firma: keytool no ha podido crear la clave" >&2; exit 1; }
huella="$(keytool -exportcert -keystore "$t/ensayo.p12" -alias ensayo -storepass:env ENSAYO_CONTRASENA 2> /dev/null | sha256sum | cut -d ' ' -f 1)"
clave "$t/ensayo.p12" ensayo "$contrasena"

echo "Ensayo de la firma, con una clave de usar y tirar:"
restos=""
if salida="$(firma "$sin" "$t/firmado.apk" 2>&1 && comprueba "$sin" "$t/firmado.apk" "$huella" 2>&1)"; then bien clave_desechable; else falla clave_desechable "$salida"; fi
restos+="$(ls -A "$RUNNER_TEMP")"

rechaza huella_de_otra_clave "no es la clave de subida" "$t/firmado.apk" "$subida"

(clave "$raiz/app/debug.keystore" androiddebugkey android && firma "$sin" "$t/prueba.apk" > /dev/null)
rechaza clave_de_prueba "no es la clave de subida" "$t/prueba.apk" "$subida"

"$apksigner" sign --ks "$t/ensayo.p12" --ks-pass env:CLAVE_ALMACEN --ks-key-alias ensayo --v1-signing-enabled false --v2-signing-enabled true \
    --v3-signing-enabled true --v4-signing-enabled false --alignment-preserved true --out "$t/v3.apk" "$sin" 2> /dev/null
# Three reasons: its scheme, its block in the signing zone and what its v2 block says of v3. No other.
rechaza con_v3 "solo con v2, y lo está con: v2, v3" "$t/v3.apk" "$huella" 3

# The v2 signature is really checked, whatever the APK's minSdk: with one bit of it changed, only apksigner can tell.
python3 -I - "$t/firmado.apk" "$t/rota.apk" << 'PY'
import struct, sys
d = bytearray(open(sys.argv[1], "rb").read())
en = struct.unpack("<I", d[-6:-2])[0]
i = en - struct.unpack("<Q", d[en - 24:en - 16])[0]
while struct.unpack("<I", d[i + 8:i + 12])[0] != 0x7109871A:
    i += 8 + struct.unpack("<Q", d[i:i + 8])[0]
# Signers, signer, signed data; then the signatures: their size, that of the first, its algorithm and its size.
i += 12 + 8
i += 4 + struct.unpack("<I", d[i:i + 4])[0]
d[i + 16 + 100] ^= 1
open(sys.argv[2], "wb").write(d)
PY
codigo=0
salida="$(comprueba "$sin" "$t/rota.apk" "$huella" 2>&1)" || codigo=$?
if [ "$codigo" = 1 ] && [[ "$salida" == *"apksigner no da por buena la firma"* && "$salida" != *"zona de firma"* && "$salida" != *"bloque v2"* && "$salida" != *entradas* ]]; then
    bien firma_v2_rota
else
    falla firma_v2_rota "salida $codigo: $salida"
fi

# Another classes.dex with one more byte, signed as it should: the signature is good, and the APK is not the one that was checked.
python3 -I - "$sin" "$t/cambiado.apk" << 'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as a, zipfile.ZipFile(sys.argv[2], "w") as b:
    for e in a.infolist():
        b.writestr(e, a.read(e) + (b"x" if e.filename == "classes.dex" else b""))
PY
firma "$t/cambiado.apk" "$t/otro.apk" > /dev/null
codigo=0
salida="$(comprueba "$sin" "$t/otro.apk" "$huella" 2>&1)" || codigo=$?
if [ "$codigo" = 1 ] && [[ "$salida" == *"cambian estas entradas: "*classes.dex* && "$salida" != *"clave de subida"* ]]; then bien apk_cambiado; else falla apk_cambiado "salida $codigo: $salida"; fi

# What somebody adds to the signing zone afterwards (Google's block of dependencies, or data in the padding) is signed by nobody.
python3 -I - "$t/firmado.apk" "$t/bloque.apk" "$t/relleno.apk" << 'PY'
import struct, sys
d = open(sys.argv[1], "rb").read()
en = struct.unpack("<I", d[-6:-2])[0]
zona = struct.unpack("<Q", d[en - 24:en - 16])[0]
inicio = en - zona - 8
par = struct.pack("<QI", 4 + 4, 0x504B4453) + b"mas!"
n = zona + len(par)
with open(sys.argv[2], "wb") as f:
    f.write(d[:inicio] + struct.pack("<Q", n) + d[inicio + 8:en - 24] + par + struct.pack("<Q", n) + d[en - 16:-6] + struct.pack("<I", en + len(par)) + d[-2:])
i = inicio + 8
while struct.unpack("<I", d[i + 8:i + 12])[0] != 0x42726577:
    i += 8 + struct.unpack("<Q", d[i:i + 8])[0]
with open(sys.argv[3], "wb") as f:
    f.write(d[:i + 12] + b"x" + d[i + 13:])
PY
"$apksigner" verify "$t/bloque.apk" > /dev/null 2>&1 || falla bloque_de_mas "apksigner ya lo rechaza: el caso no prueba nada"
rechaza bloque_de_mas "0x504b4453" "$t/bloque.apk" "$huella"
rechaza datos_en_el_relleno "el relleno de la zona de firma lleva datos" "$t/relleno.apk" "$huella"

# The same inside the v2 block (B-1 of the review of P.5): after its signer, and inside it after its three fields.
python3 -I - "$t/firmado.apk" "$t/tras-firmante.apk" "$t/en-firmante.apk" << 'PY'
import struct, sys
d = open(sys.argv[1], "rb").read()
en = struct.unpack("<I", d[-6:-2])[0]
zona = struct.unpack("<Q", d[en - 24:en - 16])[0]
i = inicio = en - zona - 8
i += 8
while struct.unpack("<I", d[i + 8:i + 12])[0] != 0x7109871A:
    i += 8 + struct.unpack("<Q", d[i:i + 8])[0]
largo = struct.unpack("<Q", d[i:i + 8])[0]
v2, fin = d[i + 12:i + 8 + largo], i + 8 + largo
mas = b"\x08\0\0\0nofirmado"[:12]
todos, uno = struct.unpack("<II", v2[:8])
for salida, nuevo in ((sys.argv[2], v2 + mas), (sys.argv[3], struct.pack("<II", todos + len(mas), uno + len(mas)) + v2[8:] + mas)):
    k = len(mas)
    with open(salida, "wb") as f:
        f.write(d[:inicio] + struct.pack("<Q", zona + k) + d[inicio + 8:i] + struct.pack("<QI", largo + k, 0x7109871A) + nuevo
                + d[fin:en - 24] + struct.pack("<Q", zona + k) + d[en - 16:-6] + struct.pack("<I", en + k) + d[-2:])
PY
for caso in tras-firmante en-firmante; do
    "$apksigner" verify "$t/$caso.apk" > /dev/null 2>&1 || falla "datos_$caso" "apksigner ya lo rechaza: el caso no prueba nada"
    rechaza "datos_$caso" "el bloque v2 lleva algo más que una firma" "$t/$caso.apk" "$huella"
done

# B-4: APKs well signed with that key whose content is not the one that was checked: one byte where no list of the entries looks
# (the date in a local header), one more entry, and the same entries with none of them aligned.
python3 -I - "$sin" "$t" << 'PY'
import struct, sys, zipfile
sin, t = sys.argv[1:]
d = bytearray(open(sin, "rb").read())
d[10] ^= 1
open(f"{t}/byte.apk", "wb").write(d)
with zipfile.ZipFile(sin) as a, zipfile.ZipFile(f"{t}/entrada.apk", "w") as b, zipfile.ZipFile(f"{t}/desalineado.apk", "w") as c:
    for e in a.infolist():
        datos = a.read(e)
        b.writestr(e, datos)
        n = zipfile.ZipInfo(e.filename, e.date_time)
        n.compress_type = e.compress_type
        if e.compress_type == zipfile.ZIP_STORED and c.fp.tell() % 2 == (30 + len(e.filename.encode())) % 2:
            n.extra = struct.pack("<HHB", 0xFFFF, 1, 0)
        c.writestr(n, datos)
    b.writestr("assets/de-mas.txt", "x")
PY
for caso in byte:"bytes distintos fuera de la zona de firma" entrada:"no tienen las mismas entradas" desalineado:"no está alineado a 16 KB"; do
    nombre="${caso%%:*}"
    firma "$t/$nombre.apk" "$t/$nombre-firmado.apk" > /dev/null
    codigo=0
    salida="$(comprueba "$sin" "$t/$nombre-firmado.apk" "$huella" 2>&1)" || codigo=$?
    if [ "$codigo" = 1 ] && [[ "$salida" == *"${caso#*:}"* && "$salida" != *"clave de subida"* && "$salida" != *"no da por buena"* ]]; then bien "$nombre"; else falla "$nombre" "salida $codigo: $salida"; fi
done

firma "$sin" "$t/segundo.apk" > /dev/null
if cmp -s "$t/firmado.apk" "$t/segundo.apk"; then bien dos_veces; else falla dos_veces "los dos APK no son idénticos"; fi

motivo=""
for variable in CLAVE_BASE64 CLAVE_ALMACEN CLAVE_ALIAS CLAVE_ENTRADA; do
    codigo=0
    salida="$(unset "$variable"; firma "$sin" "$t/nada.apk" 2>&1)" || codigo=$?
    [ "$codigo" = 1 ] && [ "$salida" = "firmar: falta $variable" ] && [ ! -e "$t/nada.apk" ] || motivo+="$variable: salida $codigo. "
done
# And with a password that is not: it fails, and says neither the good one nor the bad one.
codigo=0
salida="$(CLAVE_ALMACEN=otra-9d1e firma "$sin" "$t/nada.apk" 2>&1)" || codigo=$?
[ "$codigo" = 1 ] && [ ! -e "$t/nada.apk" ] && [[ "$salida" != *"$contrasena"* && "$salida" != *otra-9d1e* ]] || motivo+="Con otra contraseña: salida $codigo. "
if [ -z "$motivo" ]; then bien sin_contrasena; else falla sin_contrasena "$motivo"; fi

restos+="$(ls -A "$RUNNER_TEMP")"
if [ -z "$restos" ]; then bien restos; else falla restos "ha quedado: $restos"; fi

[ "$mal" = 0 ] || { echo "Ensayo de la firma: $mal de $casos casos, mal." >&2; exit 1; }
echo "Ensayo de la firma: $casos casos, bien."
