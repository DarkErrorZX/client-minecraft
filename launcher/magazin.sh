#!/bin/sh
# Pachetul pentru Microsoft Store. Valorile sunt in Partner Center, la Product identity:
#   ./magazin.sh "Package/Identity/Name" "Package/Identity/Publisher" "PublisherDisplayName"
# Cere programul construit de kit.sh, ImageMagick si makemsix (github.com/microsoft/msix-packaging, cu MSIX_PACK=on); calea lui in MAKEMSIX.
set -e
[ $# = 3 ] || { sed -n 2,4p "$0"; exit 1; }
cd "$(dirname "$0")"
V=$(sed -n 's/^version = "\(.*\)"/\1/p' Cargo.toml | head -1)
D=target/magazin
OUT="../dist/MayaCraft-Launcher-Store-$V.msix"
rm -rf "$D" "$OUT"
mkdir -p "$D/Assets"
cp target/win/x86_64-pc-windows-gnu/release/mayacraft-launcher.exe "$D/MayaCraft Launcher.exe"
icon() { convert assets/icon.png -filter point -resize "$2x$2" -background none -gravity center -extent "$3x$3" "$D/Assets/$1.png"; }
icon StoreLogo 50 50
icon Square44x44Logo 44 44
icon Square150x150Logo 96 150
python3 -I - "$D/AppxManifest.xml" "$V" "$@" <<'P'
import sys
from xml.sax.saxutils import escape
out, *v = sys.argv[1:]
s = open('magazin/AppxManifest.xml', encoding='utf-8').read()
for k, x in zip(('VERSION', 'NAME', 'PUBLISHER', 'DISPLAY'), v):
    s = s.replace(f'@{k}@', escape(x, {'"': '&quot;'}))
open(out, 'w', encoding='utf-8').write(s)
P
"${MAKEMSIX:-makemsix}" pack -d "$D" -p "$OUT"
