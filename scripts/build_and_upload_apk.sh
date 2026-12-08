#!/usr/bin/env bash
set -euo pipefail

# Build naPhotoClean APK and upload it to Google Drive (apks/ folder).
# Usage: ./scripts/build_and_upload_apk.sh [debug|release]

BUILD_TYPE="${1:-debug}"
DRIVE_FOLDER_ID="${DRIVE_APKS_FOLDER_ID:-1WnW2XZfxYLvrFCO-lA8b1Rlv_SR2f7Ix}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$ROOT_DIR"

VERSION_NAME="$(grep -E 'versionName\s*=' app/build.gradle.kts | head -n 1 | sed -E 's/.*"([^"]+)".*/\1/')"
if [[ -z "$VERSION_NAME" ]]; then
  echo "Error: Could not extract versionName from app/build.gradle.kts" >&2
  exit 1
fi

case "$BUILD_TYPE" in
  debug)
    GRADLE_TASK=":app:assembleDebug"
    SOURCE_APK="app/build/outputs/apk/debug/app-debug.apk"
    ;;
  release)
    GRADLE_TASK=":app:assembleRelease"
    SOURCE_APK="app/build/outputs/apk/release/app-release.apk"
    ;;
  *)
    echo "Usage: $0 [debug|release]" >&2
    exit 1
    ;;
esac

echo "==> Building naPhotoClean v${VERSION_NAME} (${BUILD_TYPE})..."
./gradlew "$GRADLE_TASK"

if [[ ! -f "$SOURCE_APK" ]]; then
  echo "Error: Expected APK not found at $SOURCE_APK" >&2
  exit 1
fi

mkdir -p dist
TARGET_APK="dist/naPhotoClean-v${VERSION_NAME}.apk"
cp "$SOURCE_APK" "$TARGET_APK"
echo "==> APK ready: $TARGET_APK"

if command -v gdrive >/dev/null 2>&1; then
  echo "==> Uploading $TARGET_APK to Google Drive folder ($DRIVE_FOLDER_ID)..."
  gdrive mutate upload "$TARGET_APK" \
    --parent "$DRIVE_FOLDER_ID" \
    --mime-type "application/vnd.android.package-archive"
  echo "==> Upload complete."
else
  echo "Warning: 'gdrive' CLI not found on PATH. Skipping Google Drive upload." >&2
fi
