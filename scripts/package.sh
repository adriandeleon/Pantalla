#!/usr/bin/env bash
# Builds Pantalla's installers for the OS this runs on, with jpackage, plus a portable zip.
#
#   Linux    .deb, .rpm (if rpmbuild is installed), .zip
#   macOS    .dmg, .zip
#   Windows  .msi (needs the WiX Toolset), .zip      (run from Git Bash)
#
# Output goes to dist/, named pantalla-<version>-<os>-<arch>.<ext>.
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION=$(mvn -q -B help:evaluate -Dexpression=project.version -DforceStdout)
NAME=Pantalla
VENDOR="Adrián De León"
DESCRIPTION="Control your monitor's settings over DDC/CI"

case "$(uname -s)" in
    Linux)  OS=linux ;;
    Darwin) OS=macos ;;
    MINGW* | MSYS* | CYGWIN*) OS=windows ;;
    *) echo "Unsupported OS: $(uname -s)" >&2; exit 1 ;;
esac
case "$(uname -m)" in
    x86_64 | amd64) ARCH=x86_64 ;;
    arm64 | aarch64) ARCH=aarch64 ;;
    *) ARCH=$(uname -m) ;;
esac

echo "Packaging $NAME $VERSION for $OS-$ARCH"
mvn -q -B package -DskipTests

# Module path for jlink: the app jar and its dependencies. OpenJFX ships an empty jar with no
# classifier next to each platform jar (javafx-base-27.0.1.jar beside javafx-base-27.0.1-linux.jar);
# those are automatic modules, which jlink refuses, so leave them out.
WORK=target/jpackage
rm -rf "$WORK" dist
mkdir -p "$WORK/mods" "$WORK/out" dist
cp "target/pantalla-$VERSION.jar" "$WORK/mods/"
for jar in target/lib/*.jar; do
    if [[ $(basename "$jar") =~ ^javafx-[a-z]+-[0-9.]+\.jar$ ]]; then
        continue
    fi
    cp "$jar" "$WORK/mods/"
done

# macOS bundle versions can't start with 0, so 0.x releases get 1.0 inside the .app;
# the file name still carries the real version.
APP_VERSION=$VERSION
if [[ $OS == macos && $VERSION == 0.* ]]; then
    APP_VERSION=1.0
fi

COMMON=(
    --name "$NAME"
    --app-version "$APP_VERSION"
    --vendor "$VENDOR"
    --copyright "Copyright (c) 2026 $VENDOR"
    --description "$DESCRIPTION"
    --module-path "$WORK/mods"
    --module pantalla/pantalla.App
    --java-options "--enable-native-access=javafx.graphics,pantalla"
    --dest "$WORK/out"
)
case $OS in
    linux) COMMON+=(--icon packaging/icons/pantalla.png) ;;
    macos) COMMON+=(--icon packaging/icons/pantalla.icns) ;;
    windows) COMMON+=(--icon packaging/icons/pantalla.ico) ;;
esac

installer() {
    local type=$1
    shift
    echo "  $type"
    jpackage --type "$type" "${COMMON[@]}" "$@"
}

case $OS in
    linux)
        # Our own desktop entry (packaging/linux/Pantalla.desktop) adds StartupWMClass, so GNOME/KDE
        # show Pantalla's icon on its running windows instead of a generic one.
        LINUX=(--linux-package-name pantalla --linux-shortcut --linux-menu-group Settings --linux-app-category utils
            --resource-dir packaging/linux)
        installer deb "${LINUX[@]}" --linux-deb-maintainer "adriandeleon@users.noreply.github.com"
        mv "$WORK"/out/*.deb "dist/pantalla-$VERSION-$OS-$ARCH.deb"
        if command -v rpmbuild >/dev/null; then
            installer rpm "${LINUX[@]}"
            mv "$WORK"/out/*.rpm "dist/pantalla-$VERSION-$OS-$ARCH.rpm"
        else
            echo "  rpm skipped: rpmbuild isn't installed"
        fi
        ;;
    macos)
        # Built from a signed app image (see the zip below): jpackage keeps an image's signature
        # only when the image is marked signed, which sign-mac-app.sh does.
        ;;
    windows)
        # Fixed upgrade code: a newer MSI replaces an installed older one.
        installer msi --win-menu --win-menu-group "$NAME" --win-shortcut --win-dir-chooser \
            --win-upgrade-uuid 6f3c9a52-1d7e-4b8a-9c2f-5e0a7b4d8c61
        mv "$WORK"/out/*.msi "dist/pantalla-$VERSION-$OS-$ARCH.msi"
        ;;
esac

# The self-contained app folder (bundled Java runtime): the portable zip, and on macOS also what the
# dmg wraps.
echo "  app image"
if [[ $OS == macos ]]; then
    jpackage --type app-image "${COMMON[@]}" --mac-package-identifier io.github.adriandeleon.pantalla \
        --mac-package-name "$NAME"
    # Developer ID signing when PANTALLA_MAC_SIGN_IDENTITY is set (release.yml); a no-op otherwise.
    scripts/sign-mac-app.sh "$WORK/out/$NAME.app"
    echo "  dmg"
    mkdir -p "$WORK/dmg"
    jpackage --type dmg --app-image "$WORK/out/$NAME.app" --name "$NAME" --app-version "$APP_VERSION" \
        --dest "$WORK/dmg"
    DMG="dist/pantalla-$VERSION-$OS-$ARCH.dmg"
    mv "$WORK"/dmg/*.dmg "$DMG"
    if [[ -n ${PANTALLA_MAC_SIGN_IDENTITY:-} ]]; then
        sign=(codesign --force --timestamp --sign "$PANTALLA_MAC_SIGN_IDENTITY")
        [[ -n ${PANTALLA_MAC_KEYCHAIN:-} ]] && sign+=(--keychain "$PANTALLA_MAC_KEYCHAIN")
        "${sign[@]}" "$DMG"
        codesign --verify --verbose=2 "$DMG"
    fi
else
    jpackage --type app-image "${COMMON[@]}"
fi

# Portable zip. On macOS, release.yml rebuilds it after notarization with the app's ticket stapled.
echo "  zip"
ZIP="$PWD/dist/pantalla-$VERSION-$OS-$ARCH.zip"
case $OS in
    linux) (cd "$WORK/out" && zip -qry "$ZIP" "$NAME") ;;
    macos) ditto -c -k --keepParent "$WORK/out/$NAME.app" "$ZIP" ;;
    windows) (cd "$WORK/out" && 7z a -tzip -bso0 "$(cygpath -w "$ZIP")" "$NAME" ) ;;
esac

echo "Done:"
ls -l dist
