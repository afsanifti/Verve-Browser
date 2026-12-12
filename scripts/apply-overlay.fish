#!/usr/bin/env fish
set -l CHROMIUM_SRC ~/chromium/src
set -l VERVE_REPO /home/knoight/StudioProjects/VerveBrowser
set -l PATCH_FILE "$VERVE_REPO/patches/verve-chromium.patch"

if not test -d "$CHROMIUM_SRC/.git"
    echo "Error: Chromium repo not found at $CHROMIUM_SRC"
    exit 1
end

echo "==> Restoring Verve Kotlin/Java overlay..."
mkdir -p "$CHROMIUM_SRC/chrome/android/java/src/org/chromium/chrome/browser/verve"
rsync -av --delete \
    "$VERVE_REPO/overlay/java/" \
    "$CHROMIUM_SRC/chrome/android/java/src/org/chromium/chrome/browser/verve/"

if test -d "$VERVE_REPO/overlay/res_verve"
    echo "==> Restoring Verve Android resources..."
    mkdir -p "$CHROMIUM_SRC/chrome/android/java/res_verve"
    rsync -av --delete \
        "$VERVE_REPO/overlay/res_verve/" \
        "$CHROMIUM_SRC/chrome/android/java/res_verve/"
end

if test -s "$PATCH_FILE"
    echo "==> Applying patches/verve-chromium.patch..."
    cd "$CHROMIUM_SRC"
    if git apply --check "$PATCH_FILE" 2>/dev/null
        git apply "$PATCH_FILE"
        echo "Patch applied cleanly."
    else
        echo "Warning: Direct apply hit context drift; attempting 3-way merge..."
        git apply --3way "$PATCH_FILE"
    end
end

if test -f "$VERVE_REPO/config/args.gn" -a -d "$CHROMIUM_SRC/out/Default"
    cp "$VERVE_REPO/config/args.gn" "$CHROMIUM_SRC/out/Default/args.gn"
    echo "==> Restored out/Default/args.gn"
end
