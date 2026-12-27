#!/bin/bash
# Rifà le immagini delle persone dei movimenti (il soggetto uomo, il soggetto donna e le altre) (app/src/main/assets/persona). Serve Git Bash, curl e unzip; scarica
# Blender 4.2 portatile, MPFB (MakeHuman per Blender) e le risorse CC0 di MakeHuman in una cartella di lavoro.
# Per rifarle tutte ci vuole più di un'ora: Cycles sul processore.
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="${1:-$HERE/work}"
OUT="$HERE/../../app/src/main/assets/persona"
mkdir -p "$WORK" && cd "$WORK"
B=blender-4.2.23-windows-x64/blender.exe
if [ ! -f "$B" ]; then
  curl -sL -o blender.zip https://download.blender.org/release/Blender4.2/blender-4.2.23-windows-x64.zip && unzip -q blender.zip
  mkdir -p blender-4.2.23-windows-x64/portable   # le impostazioni restano qui, non nel profilo dell'utente
  curl -sL -o mpfb.zip "https://extensions.blender.org/download/sha256:c075b3e9b94b8e5556a5f03f4653602d02ea306de08126e8f55ed6dee28a2dad/add-on-mpfb-v2.0.18.zip"
  $B --factory-startup -b --command extension install-file -r user_default -e mpfb.zip
  curl -sL -o assets.zip http://files.makehumancommunity.org/asset_packs/makehuman_system_assets/makehuman_system_assets_cc0.zip
  DATA=blender-4.2.23-windows-x64/portable/extensions/.user/user_default/mpfb/data
  mkdir -p $DATA && unzip -q -o assets.zip -d $DATA
  # la maglietta bianca senza il logo di MakeHuman
  T=$DATA/clothes/male_casualsuit06/male_casualsuit06_diffuse.png
  $B -b --factory-startup -P "$HERE/clean_tex.py" -- "$(cygpath -w $T)" "$(cygpath -w $T)" 380,220,630,340 880,180,1300,440 1460,290,1560,400
  $B -b --factory-startup -P "$HERE/donna_tex.py" -- "$(cygpath -w $DATA/clothes/female_casualsuit01/female_casualsuit01_diffuse.png)"
fi
cp "$HERE"/*.py .
W="$(cygpath -w "$PWD")"
# la pelle della donna più calda e gli occhi castano scuro (una volta sola: ritocca le immagini scaricate)
D=blender-4.2.23-windows-x64/portable/extensions/.user/user_default/mpfb/data
if [ ! -f pelle.fatta ]; then
  $B -b --factory-startup -P pelle.py -- "$(cygpath -w "$(find $D/skins/young_caucasian_female -name '*diffuse*' | head -1)")" "$(cygpath -w "$(find $D/eyes -name '*brown*.png' | head -1)")"
  touch pelle.fatta
fi
# il soggetto: maglietta bianca e jeans; le altre persone: giacca e jeans
$B -b -P build.py -- "$W\\subject.blend" male_casualsuit06 shoes05 short02 young_caucasian_male
$B -b -P build.py -- "$W\\crowd.blend" male_casualsuit05 shoes01 short04 young_caucasian_male2
# il soggetto donna, coi capelli lunghi («subject»: alta come serve perché gli occhi stiano dove quelli dell'uomo)
$B -b -P build.py -- "$W\\donna.blend" female_casualsuit01 shoes01 long01 young_caucasian_female woman subject
# i passanti: una donna con la gonna, un uomo in completo, uno con la camicia di jeans
$B -b -P build.py -- "$W\\p.blend" female_elegantsuit01 shoes06 bob01 young_caucasian_female2 woman
$B -b -P build.py -- "$W\\q.blend" male_elegantsuit01 shoes03 short03 middleage_caucasian_male
$B -b -P build.py -- "$W\\v.blend" male_casualsuit01 shoes04 short01 young_african_male
# gli elenchi delle immagini che servono ai movimenti li scrive il test peopleImages (gradle testReleaseUnitTest);
# quelle che ci sono già si tengono: per rifarle tutte, cancellare prima assets/persona
LISTS="$HERE/../../app/build/persona"
mkdir -p "$OUT"
S="$(cygpath -w "$(cd "$OUT" && pwd)")"
L="$(cygpath -w "$(cd "$LISTS" && pwd)")"
$B -b subject.blend -P render_set.py -- "$S" m 640 80 "$L\\m.list"
$B -b subject.blend -P render_set.py -- "$S" l 1280 80 "$L\\l.list"
$B -b subject.blend -P render_set.py -- "$S" n 1800 80 "$L\\n.list"
$B -b crowd.blend -P render_set.py -- "$S" c 320 80 "$L\\c.list"
$B -b crowd.blend -P render_set.py -- "$S" d 640 80 "$L\\d.list"
for g in p q v; do $B -b $g.blend -P render_set.py -- "$S" $g 240 78 "$L\\passanti.list"; done
# da vicinissimo, solo di fronte: il viso e l'occhio sinistro (People.MODEL_EYE)
echo "stand 0 0" > front.list
SAMPLES=96 SPAN=0.6 ASPECT=1 CENTER=0,1.6 $B -b subject.blend -P render_set.py -- "$S" f 2400 85 front.list
SAMPLES=96 SPAN=0.1 ASPECT=1.6 CENTER=0.0311,1.7107 $B -b subject.blend -P render_set.py -- "$S" e 1000 88 front.list
# la donna: le stesse viste dell'uomo (il suo occhio sinistro è un filo più in là)
for s in "m 640 80" "l 1280 80" "n 1800 80"; do
  set -- $s
  $B -b donna.blend -P render_set.py -- "$S" w$1 $2 $3 "$L\\$1.list"
done
SAMPLES=96 SPAN=0.6 ASPECT=1 CENTER=0,1.6 $B -b donna.blend -P render_set.py -- "$S" wf 2400 85 front.list
SAMPLES=96 SPAN=0.1 ASPECT=1.6 CENTER=0.0325,1.7107 $B -b donna.blend -P render_set.py -- "$S" we 1000 88 front.list
# le immagini che non servono più
for g in m l n c d wm wl wn; do
  for f in "$OUT/$g"/*.webp; do
    n="$(basename "$f" .webp)"; p="${n%%_e*}"; r="${n#*_e}"
    grep -qx "$p ${r%%_a*} ${r##*_a}" "$LISTS/${g#w}.list" || rm "$f"
  done
done
echo "Fatto: $OUT"
