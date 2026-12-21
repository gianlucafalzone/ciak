#!/bin/bash
# Rifà le immagini delle persone dei movimenti (app/src/main/assets/persona). Serve Git Bash, curl e unzip; scarica
# Blender 4.2 portatile, MPFB (MakeHuman per Blender) e le risorse CC0 di MakeHuman in una cartella di lavoro.
# Ci vuole circa un'ora: Cycles sul processore.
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
fi
cp "$HERE"/*.py .
W="$(cygpath -w "$PWD")"
# il soggetto: maglietta bianca e jeans; le altre persone: giacca e jeans
$B -b -P build.py -- "$W\\subject.blend" male_casualsuit06 shoes05 short02 young_caucasian_male
$B -b -P build.py -- "$W\\crowd.blend" male_casualsuit05 shoes01 short04 young_caucasian_male2
rm -rf sprites && mkdir sprites
S="$W\\sprites"
$B -b subject.blend -P render_set.py -- "$S" m 640 80 "stand:0,35:72;stand:70:36;stand:90:24;walk:0,35:24;walk:70:12;run:0,35:24"
$B -b subject.blend -P render_set.py -- "$S" l 1800 82 "stand:0,20:48"
$B -b crowd.blend -P render_set.py -- "$S" c 320 80 "stand:0,35,70,90:12;walk:0,35,70:12;run:0,35:12"
# da vicinissimo, solo di fronte: il viso e l'occhio sinistro (People.MODEL_EYE)
SAMPLES=96 SPAN=0.6 ASPECT=1 CENTER=0,1.6 $B -b subject.blend -P render_set.py -- "$S" f 2400 85 "stand:0:1"
SAMPLES=96 SPAN=0.1 ASPECT=1.6 CENTER=0.0311,1.7107 $B -b subject.blend -P render_set.py -- "$S" e 1000 88 "stand:0:1"
rm -rf "$OUT" && mkdir -p "$OUT" && cp -r sprites/* "$OUT"/ && rm -f "$OUT"/*.log
echo "Fatto: $OUT"
