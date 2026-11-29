#!/usr/bin/env bash
# Télécharge les cœurs libretro (arm64) utilisés par le lecteur intégré de HORIZON.
# Les cœurs sont sous licence GPL (voir LICENSE-GPL.md). Un cœur introuvable est ignoré :
# l'application propose alors l'émulateur externe pour cette console.
set -u
DEST="app/src/main/jniLibs/arm64-v8a"
BASE="https://buildbot.libretro.com/nightly/android/latest/arm64-v8a"
mkdir -p "$DEST"
tmp="$(mktemp -d)"
for core in ppsspp swanstation fceumm snes9x genesis_plus_gx mgba melonds; do
  if curl -fsSL --retry 3 -o "$tmp/$core.zip" "$BASE/${core}_libretro_android.so.zip" \
     && unzip -oq "$tmp/$core.zip" -d "$tmp/$core"; then
    cp "$tmp/$core/${core}_libretro_android.so" "$DEST/lib${core}_libretro_android.so"
    echo "OK   $core"
  else
    echo "SKIP $core (téléchargement impossible)"
  fi
done
ls -la "$DEST"
