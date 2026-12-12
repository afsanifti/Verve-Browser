#!/usr/bin/env fish
if test (count $argv) -lt 1
    echo "Usage: fish scripts/release-apk.fish <tag>  (e.g., v2.0.0-alpha.1, v2.0.0-beta.1, v2.0.0)"
    exit 1
end

set -l RELEASE_TAG $argv[1]
if not string match -rq '^v[0-9]+\.[0-9]+\.[0-9]+(-(alpha|beta)\.[0-9]+)?$' "$RELEASE_TAG"
    echo "Error: Tag must be vMAJOR.MINOR.PATCH, vMAJOR.MINOR.PATCH-alpha.N, or vMAJOR.MINOR.PATCH-beta.N"
    exit 1
end

set -l CHROMIUM_SRC ~/chromium/src
set -l VERVE_REPO /home/knoight/StudioProjects/VerveBrowser
set -l RAW_APK "$CHROMIUM_SRC/out/Default/apks/ChromePublic.apk"
set -l KEYSTORE (test -n "$VERVE_KEYSTORE"; and echo "$VERVE_KEYSTORE"; or echo "$HOME/.keys/verve-release.keystore")
set -l RELEASE_DIR "$VERVE_REPO/release-apks"
set -l APK_ASSET_NAME "Verve-Browser.apk"
set -l FINAL_APK "$RELEASE_DIR/$APK_ASSET_NAME"
set -l MANIFEST_PATH "$RELEASE_DIR/update.json"

cd "$VERVE_REPO"
set -l CURRENT_BRANCH (git branch --show-current)

set -l EXPECTED_BRANCH "main"
set -l PRERELEASE_FLAG "--latest"
if string match -rq -- '-alpha\.' "$RELEASE_TAG"
    set EXPECTED_BRANCH "alpha"
    set PRERELEASE_FLAG "--prerelease"
else if string match -rq -- '-beta\.' "$RELEASE_TAG"
    set EXPECTED_BRANCH "beta"
    set PRERELEASE_FLAG "--prerelease"
end

if test "$CURRENT_BRANCH" != "$EXPECTED_BRANCH"
    echo "Error: Tag '$RELEASE_TAG' must be released from branch '$EXPECTED_BRANCH' (currently on '$CURRENT_BRANCH')."
    exit 1
end

set -l DIRTY_STATUS (git status -s)
if test -n "$DIRTY_STATUS"
    echo "Error: Working tree has uncommitted changes. Commit and push '$CURRENT_BRANCH' first."
    exit 1
end

for cmd in gh jq sha256sum curl git
    if not type -q $cmd
        echo "Error: Missing required command '$cmd'. Install with: sudo pacman -S github-cli jq curl"
        exit 1
    end
end

if not test -s "$RAW_APK"
    echo "Error: $RAW_APK not found. Run 'autoninja -C out/Default chrome_public_apk' first."
    exit 1
end

if not test -s "$KEYSTORE"
    echo "Error: Release keystore not found at $KEYSTORE"
    exit 1
end

set -l APKSIGNER (find "$CHROMIUM_SRC/third_party/android_sdk/public/build-tools" -name "apksigner" 2>/dev/null | sort -V | tail -n 1)
set -l AAPT2 (find "$CHROMIUM_SRC/third_party/android_sdk/public/build-tools" -name "aapt2" 2>/dev/null | sort -V | tail -n 1)
if test -z "$APKSIGNER" -o -z "$AAPT2"
    echo "Error: apksigner or aapt2 not found in Chromium SDK build-tools."
    exit 1
end

set -l RAW_VER (string replace -r '^v' '' "$RELEASE_TAG")
set -l BASE_VER (string replace -r -- '-.*$' '' "$RAW_VER")
set -l PARTS (string split '.' "$BASE_VER")
set -l MAJOR $PARTS[1]
set -l MINOR $PARTS[2]
set -l PATCH $PARTS[3]
set -l STAGE_OFFSET 99

if string match -rq -- '-alpha\.' "$RAW_VER"
    set -l NUM (string replace -r '^.*-alpha\.' '' "$RAW_VER")
    set STAGE_OFFSET (math "min(49, max(1, $NUM))")
else if string match -rq -- '-beta\.' "$RAW_VER"
    set -l NUM (string replace -r '^.*-beta\.' '' "$RAW_VER")
    set STAGE_OFFSET (math "50 + min(48, max(1, $NUM))")
end
set -l EXPECTED_VERSION_CODE (math "$MAJOR * 1000000 + $MINOR * 10000 + $PATCH * 100 + $STAGE_OFFSET")

mkdir -p "$RELEASE_DIR"
rm -f "$FINAL_APK" "$MANIFEST_PATH"

echo "==> Signing $RAW_APK -> $FINAL_APK..."
"$APKSIGNER" sign --ks "$KEYSTORE" --out "$FINAL_APK" "$RAW_APK"
or exit 1

"$APKSIGNER" verify --print-certs "$FINAL_APK"
or exit 1

set -l BADGING ("$AAPT2" dump badging "$FINAL_APK")
set -l ACTUAL_PACKAGE_NAME (printf "%s\n" $BADGING | sed -n "s/.*package: name='\([^']*\)'.*/\1/p" | head -n 1)
set -l ACTUAL_VERSION_CODE (printf "%s\n" $BADGING | sed -n "s/.*versionCode='\([^']*\)'.*/\1/p" | head -n 1)
set -l ACTUAL_VERSION_NAME (printf "%s\n" $BADGING | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -n 1)

if test "$ACTUAL_PACKAGE_NAME" != "com.verve.browser"
    echo "Error: APK package is '$ACTUAL_PACKAGE_NAME' (must be 'com.verve.browser'). Check args.gn."
    exit 1
end

if test "$ACTUAL_VERSION_CODE" != "$EXPECTED_VERSION_CODE"
    echo "Error: APK versionCode ($ACTUAL_VERSION_CODE) != expected ($EXPECTED_VERSION_CODE) for $RELEASE_TAG."
    echo "Update android_default_version_code = \"$EXPECTED_VERSION_CODE\" in out/Default/args.gn and rebuild."
    exit 1
end

set -l APK_SIZE_BYTES (stat -c%s "$FINAL_APK")
set -l SHA256_HASH (sha256sum "$FINAL_APK" | awk '{print $1}')
set -l GH_REPO (gh repo view --json nameWithOwner -q .nameWithOwner)
set -l APK_DOWNLOAD_URL "https://github.com/$GH_REPO/releases/download/$RELEASE_TAG/$APK_ASSET_NAME"

set -l RELEASE_NOTES ""
if test -s "$VERVE_REPO/release_notes.txt"
    set RELEASE_NOTES (tr -d '\r' < "$VERVE_REPO/release_notes.txt" | awk 'NF {p=1} p' | tac | awk 'NF {p=1} p' | tac | string collect)
end
if test -z "$RELEASE_NOTES"
    set RELEASE_NOTES "## Changes"\n"- Verve Browser $RELEASE_TAG (Chromium engine)"
end

set -l NOTES_FILE (mktemp /tmp/verve-notes-XXXXXX.md)
printf "%s\n" "$RELEASE_NOTES" > "$NOTES_FILE"

jq -n \
    --argjson versionCode "$ACTUAL_VERSION_CODE" \
    --arg versionName "$ACTUAL_VERSION_NAME" \
    --arg apkAssetName "$APK_ASSET_NAME" \
    --arg apkDownloadUrl "$APK_DOWNLOAD_URL" \
    --argjson apkSizeBytes "$APK_SIZE_BYTES" \
    --arg sha256 "$SHA256_HASH" \
    --arg releaseNotes "$RELEASE_NOTES" \
    '{
      versionCode: $versionCode,
      versionName: $versionName,
      apkAssetName: $apkAssetName,
      apkDownloadUrl: $apkDownloadUrl,
      apkSizeBytes: $apkSizeBytes,
      sha256: $sha256,
      releaseNotes: $releaseNotes
    }' > "$MANIFEST_PATH"

jq -e '
  (.versionCode | type == "number" and . > 0) and
  (.versionName | type == "string" and length > 0) and
  (.apkAssetName | type == "string" and length > 0) and
  (.apkDownloadUrl | type == "string" and startswith("https://")) and
  (.apkSizeBytes | type == "number" and . > 0) and
  (.sha256 | type == "string" and test("^[a-fA-F0-9]{64}$")) and
  (.releaseNotes | type == "string" and length > 0)
' "$MANIFEST_PATH" > /dev/null
or begin
    echo "Error: update.json failed schema validation."
    exit 1
end

git push origin "$CURRENT_BRANCH"
if not git rev-parse -q --verify "refs/tags/$RELEASE_TAG" >/dev/null
    git tag -a "$RELEASE_TAG" -F "$NOTES_FILE"
    git push origin "$RELEASE_TAG"
end

echo "==> Publishing GitHub Release $RELEASE_TAG ($PRERELEASE_FLAG)..."
if gh release view "$RELEASE_TAG" >/dev/null 2>&1
    gh release upload "$RELEASE_TAG" "$FINAL_APK" "$MANIFEST_PATH" --clobber
    gh release edit "$RELEASE_TAG" --title "Verve $RELEASE_TAG" --notes-file "$NOTES_FILE" $PRERELEASE_FLAG
else
    gh release create "$RELEASE_TAG" "$FINAL_APK" "$MANIFEST_PATH" \
        --title "Verve $RELEASE_TAG" \
        --notes-file "$NOTES_FILE" \
        --verify-tag \
        $PRERELEASE_FLAG
end

set -l RELEASE_MANIFEST_URL "https://github.com/$GH_REPO/releases/download/$RELEASE_TAG/update.json"
set -l HTTP_CODE (curl -sS -L -w "%{http_code}" -o /dev/null "$RELEASE_MANIFEST_URL")
echo "==> CDN manifest check ($RELEASE_MANIFEST_URL): HTTP $HTTP_CODE"

rm -f "$NOTES_FILE"
echo "==> Done: https://github.com/$GH_REPO/releases/tag/$RELEASE_TAG"
