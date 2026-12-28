#!/bin/sh
# Construieste programul de Windows si kitul de instalare. Cere: rustup target x86_64-pc-windows-gnu, mingw-w64, nsis.
set -e
cd "$(dirname "$0")"
V=$(sed -n 's/^version = "\(.*\)"/\1/p' Cargo.toml | head -1)
cargo build --release --target x86_64-pc-windows-gnu --target-dir target/win
makensis -V2 -DVERSION="$V" -DEXE=target/win/x86_64-pc-windows-gnu/release/mayacraft-launcher.exe -DOUT="../dist/MayaCraft-Launcher-Setup-$V.exe" instalator.nsi
