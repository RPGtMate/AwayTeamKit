#!/bin/sh
# Packs the built character creator (vite build of bcholmes/StarTrek2d20, WebTools) for the app: sta.sh <build folder>
set -eu
out="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets/sta.tar.xz"
COPYFILE_DISABLE=1 tar --format ustar -C "$1" -cf - . | xz -9 -T0 > "$out"; ls -l "$out"
