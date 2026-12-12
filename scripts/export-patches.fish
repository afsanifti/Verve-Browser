#!/usr/bin/env fish
set -l CHROMIUM_SRC ~/chromium/src
set -l VERVE_REPO /home/knoight/StudioProjects/VerveBrowser

if not test -d "$CHROMIUM_SRC/.git"
    echo "Error: Chromium repo not found at $CHROMIUM_SRC"
    exit 1
end

mkdir -p "$VERVE_REPO/overlay/java" "$VERVE_REPO/overlay/res_verve" "$VERVE_REPO/patches" "$VERVE_REPO/config"

echo "==> Syncing Verve Kotlin/Java overlay..."
rsync -av --delete --exclude='.idea' --exclude='*.iml' \
    "$CHROMIUM_SRC/chrome/android/java/src/org/chromium/chrome/browser/verve/" \
    "$VERVE_REPO/overlay/java/"

echo "==> Syncing Verve Android resources (res_verve)..."
if test -d "$CHROMIUM_SRC/chrome/android/java/res_verve"
    rsync -av --delete --exclude='.idea' --exclude='*.iml' \
        "$CHROMIUM_SRC/chrome/android/java/res_verve/" \
        "$VERVE_REPO/overlay/res_verve/"
end

echo "==> Exporting all modified & new upstream Chromium files..."
cd "$CHROMIUM_SRC"
git reset HEAD -- \
    chrome/android/java/src/org/chromium/chrome/browser/verve \
    chrome/android/java/res_verve 2>/dev/null

git add -N -- \
    ':!chrome/android/java/src/org/chromium/chrome/browser/verve' \
    ':!chrome/android/java/res_verve' 2>/dev/null

git diff HEAD -- \
    ':!chrome/android/java/src/org/chromium/chrome/browser/verve' \
    ':!chrome/android/java/res_verve' \
    > "$VERVE_REPO/patches/verve-chromium.patch"

if test -f "$CHROMIUM_SRC/out/Default/args.gn"
    cp "$CHROMIUM_SRC/out/Default/args.gn" "$VERVE_REPO/config/args.gn"
end

echo "==> Files captured in patches/verve-chromium.patch:"
git apply --stat "$VERVE_REPO/patches/verve-chromium.patch"
