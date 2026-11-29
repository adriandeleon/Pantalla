#!/usr/bin/env bash
# Adds Pantalla to your Linux app menu and gives its windows the Pantalla icon in the dock / taskbar,
# for runs that weren't installed from the .deb or .rpm (the portable zip, or this source checkout).
#
#   scripts/install-desktop-entry.sh                     launch from this checkout (mvn javafx:run)
#   scripts/install-desktop-entry.sh /path/Pantalla/bin/Pantalla   launch an unzipped portable build
#   scripts/install-desktop-entry.sh --remove            undo
#
# GNOME and KDE match a window to its menu entry by StartupWMClass; JavaFX names Pantalla's windows
# after the application class, pantalla.App.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
APPS=${XDG_DATA_HOME:-$HOME/.local/share}/applications
ICONS=${XDG_DATA_HOME:-$HOME/.local/share}/icons/hicolor
ENTRY=$APPS/io.github.adriandeleon.Pantalla.desktop

if [[ ${1:-} == --remove ]]; then
    rm -f "$ENTRY" "$ICONS"/*/apps/io.github.adriandeleon.Pantalla.png
    update-desktop-database "$APPS" 2>/dev/null || true
    echo "Removed the Pantalla menu entry."
    exit 0
fi

if [[ $# -ge 1 ]]; then
    EXEC=$(realpath "$1")
else
    EXEC="sh -c \"cd '$ROOT' && mvn -q javafx:run\""
fi

mkdir -p "$APPS"
for size in 16 32 48 64 128 256; do
    mkdir -p "$ICONS/${size}x${size}/apps"
    cp "$ROOT/src/main/resources/pantalla/icon-$size.png" "$ICONS/${size}x${size}/apps/io.github.adriandeleon.Pantalla.png"
done
EXEC_SED=${EXEC//&/\\&}   # & means "the matched text" to sed
sed -e "s|^Exec=.*|Exec=$EXEC_SED|" -e "s|^Icon=.*|Icon=io.github.adriandeleon.Pantalla|" \
    "$ROOT/packaging/linux/Pantalla.desktop" > "$ENTRY"
update-desktop-database "$APPS" 2>/dev/null || true
gtk-update-icon-cache -q -t "$ICONS" 2>/dev/null || true
echo "Installed $ENTRY"
