# Material de difusión de Clavero (historias y vídeos)

Hecho el 2-12-2026. Todo es gratis y en español: las imágenes y la animación, en HTML y CSS; la música, sintetizada con `scripts/musica2.py`; la voz, con los créditos gratis de ElevenLabs (voz «Íñigo», modelo `eleven_v4`). No se pagó nada.

Esta carpeta es de trabajo: **no se publica**. GitHub Pages sirve solo `docs/`. Si algún vídeo pasa a la web, se copia a `docs/` con su revisión (Abogado al principio y al final).

## Qué hay

| Archivo en `salida/` | Qué es | Fuente | Voz |
|---|---|---|---|
| `clavero-historia-1.png`, `-2.png`, `-3.png` | Tres historias (1080×1920): qué es, qué hace y dónde descargarla | `fuentes/historias.html` (con `scripts/shot.cjs`) | — |
| `clavero-video-con-voz.mp4` | 14 s, presentación corta | `fuentes/video.html` | `voces/video-14s.mp3` |
| `clavero-resumen.mp4` | 50 s, resumen de lo que da Clavero | `fuentes/largo.html` | `voces/resumen-50s.mp3` (texto en `guiones/resumen.txt`) |
| `clavero-manual.mp4` | 1 min 53 s, el manual paso a paso, más técnico, con toques simulados y varias tomas | `fuentes/manual.html` | `voces/manual-1m53.mp3` (`guiones/manual.txt`) |
| `clavero-instalar.mp4` | 1 min 07 s, cómo instalar el APK sin tienda de apps (Android 13 o posterior; Honor como ejemplo) | `fuentes/instalar.html` | `voces/instalar-1m07.mp3` (`guiones/instalar.txt`) |

Los textos siguen las reglas de la web: nada de «segura», ningún nombre de otra app (salvo Play Protect y Honor en el de instalar, pendientes del Abogado si van a la web), datos inventados, «Ilustración: la app real puede verse distinta», y el aviso de que la contraseña maestra no se recupera.

## Cómo se rehace un vídeo

Hace falta Node con Playwright (Chromium), Python 3 con numpy y ffmpeg.

1. **Tiempos.** Cada escena es una `<section class="sc">`. Sus inicios están en el `<script>` del final (`T`, en segundos) y la duración total en `END`. Dentro de cada escena, `--d` es el retraso de cada elemento desde el inicio de la escena, y las tomas (`.shot`) entran en `--a` y salen en `--b`. La voz empieza a los 0,8 s del vídeo. Las pausas de la voz salen con:
   `ffmpeg -i voz.mp3 -af silencedetect=noise=-35dB:d=0.3 -f null -`
2. **Fotogramas** (desde una carpeta que tenga `fuentes/`):
   `HTML=fuentes/manual.html node scripts/frames3.cjs "$PWD" 30 113.5` → `fl/0000.png…`
   Una vista previa de unos segundos sueltos: `HTML=fuentes/manual.html node scripts/frames3.cjs "$PWD" 1 1 "10,20,30"` → `prev-10.png…`
3. **Música:** `python3 scripts/musica2.py musica.wav 114`
4. **Mezcla** (la música baja cuando habla la voz):
   ```
   ffmpeg -i musica.wav -i voz.mp3 -filter_complex "[0:a]atrim=0:DUR,afade=t=in:d=1,afade=t=out:st=DUR-3:d=3,volume=0.9[m];[1:a]aformat=sample_rates=44100:channel_layouts=stereo,adelay=800|800,volume=1.6,apad=whole_dur=DUR,asplit=2[voz][side];[m][side]sidechaincompress=threshold=0.03:ratio=6:attack=20:release=400[mus];[mus][voz]amix=inputs=2:normalize=0,alimiter=limit=0.95[a]" -map "[a]" -c:a aac -b:a 192k mezcla.m4a
   ```
5. **Vídeo:** `ffmpeg -framerate 30 -i fl/%04d.png -i mezcla.m4a -c:v libx264 -crf 20 -pix_fmt yuv420p -c:a copy -shortest -movflags +faststart salida.mp4`

## La voz de ElevenLabs

Claude no puede descargar los audios de ElevenLabs (el clasificador lo bloquea): la voz se genera con el conector, el dueño la descarga desde su cuenta y la sube a la sesión. Créditos gastados hasta el 2-12-2026: unos 4 360 de los 10 000 gratis del mes. El conector de Higgsfield solo lista modelos y créditos: no genera nada.
