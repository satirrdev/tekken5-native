#!/usr/bin/env bash
# make-source-package.sh — build the GPL-3.0 Corresponding Source package
# for Tekken 5 Native Launcher v0.21.
#
# Snapshots the live workspace trees at run time:
#   armsx2-core/  ARMSX2 3.1 (pinned commit) with our modifications
#   launcher/     launcher skin source
#   gpl/          license text, attribution, removed-components note
#   SOURCE-PACKAGE-README.md  -> README.md in the archive
#   *.sh at workspace root    build scripts (including this script)
# plus generated MODIFICATIONS.txt and changes-vs-upstream.patch
# (exact diff of armsx2-core/ against the pinned upstream commit).
#
# Excluded: .git, Gradle/CMake build outputs, downloaded toolchains and
# dependency caches, signing keys/keystores, disc images (ISO/CHD/CUE),
# APK/AAB outputs. Prebuilt .so blobs that ship in the APK (ANGLE etc.
# under jniLibs/) are INCLUDED as-is and inventoried in MODIFICATIONS.txt.
#
# Usage:
#   ./make-source-package.sh [--dry-run] [--list] [--output PATH]
#     --dry-run      stage and report what would be archived; write no archive
#     --list         also print the full file list (archive paths)
#     --output PATH  archive path (default: <workspace>/tekken5-native-v0.21-source.tar.gz)
#
# Idempotent: safe to re-run; the archive is written to a temp file in the
# destination directory and atomically moved into place. Prints archive
# size and SHA-256. Read-only with respect to armsx2-core/ and launcher/
# (git is invoked with --no-optional-locks).
#
# Environment:
#   SOURCE_DATE_EPOCH  if set, used for the snapshot date and tar mtimes
#                      (reproducible archive for an unchanged tree).

set -euo pipefail

UPSTREAM_REPO="https://github.com/ARMSX2/ARMSX2"
UPSTREAM_TAG="3.1"
UPSTREAM_PIN="68122704675408cfb032120f91aada0998003a91"
PKG_NAME="tekken5-native-v0.21-source"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DRY_RUN=0
LIST=0
OUTPUT=""

usage() { sed -n '2,32p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }

while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run) DRY_RUN=1; shift ;;
    --list) LIST=1; shift ;;
    --output) [ $# -ge 2 ] || { echo "ERROR: --output needs a path" >&2; exit 2; }
              OUTPUT="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "ERROR: unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

[ -n "$OUTPUT" ] || OUTPUT="$SCRIPT_DIR/$PKG_NAME.tar.gz"
case "$OUTPUT" in /*) ;; *) OUTPUT="$PWD/$OUTPUT" ;; esac

for tool in rsync tar gzip sha256sum find du; do
  command -v "$tool" >/dev/null 2>&1 || { echo "ERROR: required tool not found: $tool" >&2; exit 1; }
done

# --- sanity: required inputs -------------------------------------------------
missing=0
for p in "armsx2-core/COPYING.GPLv3" "launcher" "gpl/COPYING.GPLv3" \
         "gpl/ATTRIBUTION.md" "gpl/REMOVED-COMPONENTS.md" \
         "SOURCE-PACKAGE-README.md"; do
  if [ ! -e "$SCRIPT_DIR/$p" ]; then
    echo "ERROR: required input missing: $p" >&2; missing=1
  fi
done
[ "$missing" -eq 0 ] || exit 1

# --- staging -----------------------------------------------------------------
# Stage next to the output archive (same filesystem): the snapshot is
# ~435 MB, which does not fit a small tmpfs /tmp. Cleaned up on exit.
mkdir -p "$(dirname "$OUTPUT")"
STAGE_PARENT="$(mktemp -d "$(dirname "$OUTPUT")/.tekken5-srcpkg.XXXXXXXX")"
STAGE="$STAGE_PARENT/$PKG_NAME"
mkdir -p "$STAGE"
TMP_ARCHIVE=""
cleanup() {
  rm -rf "$STAGE_PARENT"
  if [ -n "$TMP_ARCHIVE" ]; then rm -f "$TMP_ARCHIVE"; fi
  return 0
}
trap cleanup EXIT

# Exclusions shared by both trees. Anchored patterns are relative to the
# tree being copied. NOTE: *.so is deliberately NOT excluded — jniLibs
# prebuilt blobs ship in the APK and must be in the source package.
COMMON_EXCLUDES=(
  --exclude='.git/'
  --exclude='.gradle/'
  --exclude='.cxx/'
  --exclude='.kotlin/'
  --exclude='node_modules/'
  --exclude='__pycache__/'
  --exclude='*.pyc'
  --exclude='.DS_Store'
  --exclude='CMakeCache.txt'
  --exclude='CMakeFiles/'
  --exclude='build.ninja'
  --exclude='.ninja_log'
  --exclude='.ninja_deps'
  --exclude='*.o'
  --exclude='*.obj'
  --exclude='*.apk'
  --exclude='*.aab'
  --exclude='*.apks'
  --exclude='*.idsig'
  --exclude='*.keystore'
  --exclude='*.jks'
  --exclude='*.p12'
  --exclude='*.pem'
  --exclude='*.key'
  --exclude='local.properties'
  --exclude='*.iso'
  --exclude='*.chd'
  --exclude='*.cue'
)

echo "Staging snapshot from: $SCRIPT_DIR"

# armsx2-core: additionally drop known build-output locations and any
# build-time extracted dependency sources (fetched again by build scripts).
rsync -a "${COMMON_EXCLUDES[@]}" \
  --exclude='/build/' \
  --exclude='/platforms/android/build/' \
  --exclude='/platforms/android/app/build/' \
  --exclude='/platforms/android/app/src/main/cpp/3rdparty/ffmpeg/ffmpeg-*/' \
  --exclude='/platforms/android/app/src/main/cpp/3rdparty/librashader/librashader-*/' \
  "$SCRIPT_DIR/armsx2-core/" "$STAGE/armsx2-core/"

# launcher skin: drop its build output (contains APKs + debug.keystore).
rsync -a "${COMMON_EXCLUDES[@]}" \
  --exclude='/build/' \
  "$SCRIPT_DIR/launcher/" "$STAGE/launcher/"

rsync -a "${COMMON_EXCLUDES[@]}" "$SCRIPT_DIR/gpl/" "$STAGE/gpl/"
cp -a "$SCRIPT_DIR/SOURCE-PACKAGE-README.md" "$STAGE/README.md"

# Build scripts at workspace root (including this script) + BUILDING notes.
shopt -s nullglob
for f in "$SCRIPT_DIR"/*.sh "$SCRIPT_DIR"/BUILDING*.md; do
  cp -a "$f" "$STAGE/"
done
shopt -u nullglob

# --- safety scan of the staged tree ------------------------------------------
# Belt and braces: nothing below may ever enter the source package.
forbidden="$(find "$STAGE" -type f \( \
    -iname '*.keystore' -o -iname '*.jks' -o -iname '*.p12' \
    -o -iname '*.iso' -o -iname '*.chd' -o -iname '*.apk' \
    -o -iname 'libdiscord*.so' -o -iname 'discord*.aar' \
  \) -print)"
if [ -n "$forbidden" ]; then
  echo "ERROR: forbidden files in staged tree (keys/disc images/APKs/proprietary Discord SDK):" >&2
  echo "$forbidden" >&2
  exit 1
fi

# --- generated: MODIFICATIONS.txt + changes-vs-upstream.patch ----------------
if [ -n "${SOURCE_DATE_EPOCH:-}" ]; then
  SNAPSHOT_DATE="$(date -u -d "@$SOURCE_DATE_EPOCH" '+%Y-%m-%d %H:%M:%S UTC')"
else
  SNAPSHOT_DATE="$(date -u '+%Y-%m-%d %H:%M:%S UTC')"
fi

HEAD_SHA="(no .git in armsx2-core)"
GIT_OK=0
if git -C "$SCRIPT_DIR/armsx2-core" rev-parse --git-dir >/dev/null 2>&1; then
  GIT_OK=1
  HEAD_SHA="$(git --no-optional-locks -C "$SCRIPT_DIR/armsx2-core" rev-parse HEAD 2>/dev/null || echo '(unknown)')"
fi

{
  echo "Tekken 5 Native Launcher v0.21 — modifications vs. upstream"
  echo "==========================================================="
  echo "Snapshot date (UTC):   $SNAPSHOT_DATE"
  echo "Upstream:              $UPSTREAM_REPO"
  echo "Upstream tag:          $UPSTREAM_TAG"
  echo "Upstream pinned commit: $UPSTREAM_PIN"
  echo "armsx2-core HEAD:      $HEAD_SHA"
  if [ "$GIT_OK" -eq 1 ] && [ "$HEAD_SHA" != "$UPSTREAM_PIN" ]; then
    echo "NOTE: HEAD differs from the pinned commit (modifications may be"
    echo "      committed on top). The patch below is still computed"
    echo "      against the pinned commit, so it covers both committed"
    echo "      and uncommitted tracked changes."
  fi
  echo
  echo "Human-readable summary of modifications: see README.md"
  echo "Exact diff: changes-vs-upstream.patch (tracked files)"
  echo "Untracked/added files are listed below and included in the snapshot."
  echo
  if [ "$GIT_OK" -eq 1 ]; then
    echo "--- git status --porcelain (armsx2-core) ---"
    git --no-optional-locks -C "$SCRIPT_DIR/armsx2-core" status --porcelain || true
    echo
    echo "--- git diff --stat $UPSTREAM_PIN (tracked changes) ---"
    git --no-optional-locks -C "$SCRIPT_DIR/armsx2-core" diff --stat "$UPSTREAM_PIN" || true
    echo
  else
    echo "WARNING: armsx2-core/.git not available; cannot compute diff"
    echo "against the pinned commit. Verify modifications manually."
    echo
  fi
  echo "--- Prebuilt native libraries in snapshot (jniLibs) ---"
  jni_dir="$STAGE/armsx2-core/platforms/android/app/src/main/jniLibs"
  if [ -d "$jni_dir" ]; then
    (cd "$STAGE" && find "armsx2-core/platforms/android/app/src/main/jniLibs" \
       -type f -exec sha256sum {} + | sort -k2) || true
  else
    echo "(none — no jniLibs directory in snapshot)"
  fi
  echo
  echo "--- Exclusions applied by make-source-package.sh ---"
  echo ".git, .gradle/.cxx/.kotlin caches, Gradle/CMake build outputs,"
  echo "downloaded toolchains/dependency extractions, signing keys and"
  echo "keystores, disc images (*.iso/*.chd/*.cue), APK/AAB outputs."
} > "$STAGE/MODIFICATIONS.txt"

if [ "$GIT_OK" -eq 1 ]; then
  git --no-optional-locks -C "$SCRIPT_DIR/armsx2-core" diff "$UPSTREAM_PIN" \
    > "$STAGE/changes-vs-upstream.patch" || true
else
  echo "# No .git available at packaging time; diff against $UPSTREAM_PIN unavailable." \
    > "$STAGE/changes-vs-upstream.patch"
fi

# --- report staging ------------------------------------------------------------
FILE_COUNT="$(find "$STAGE" -type f | wc -l | tr -d ' ')"
STAGE_BYTES="$(du -sb "$STAGE" | cut -f1)"
echo "Staged files:          $FILE_COUNT"
echo "Staged size (bytes):   $STAGE_BYTES"
echo "armsx2-core HEAD:      $HEAD_SHA"
echo "Upstream pin ($UPSTREAM_TAG): $UPSTREAM_PIN"
if [ "$GIT_OK" -eq 1 ] && [ "$HEAD_SHA" != "$UPSTREAM_PIN" ]; then
  echo "WARNING: armsx2-core HEAD != pinned commit (see MODIFICATIONS.txt)" >&2
fi
echo "Top-level contents:"
(cd "$STAGE" && find . -mindepth 1 -maxdepth 1 | sort | sed 's|^\./|  |')
echo "Per-tree file counts:"
for d in armsx2-core launcher gpl; do
  printf '  %-14s %s files\n' "$d/" "$(find "$STAGE/$d" -type f | wc -l | tr -d ' ')"
done

if [ "$LIST" -eq 1 ]; then
  echo "--- full file list (archive paths) ---"
  (cd "$STAGE_PARENT" && find "$PKG_NAME" -type f | sort)
fi

if [ "$DRY_RUN" -eq 1 ]; then
  echo "DRY RUN: no archive written. Would write: $OUTPUT"
  exit 0
fi

# --- archive (atomic) ----------------------------------------------------------
TMP_ARCHIVE="$(dirname "$OUTPUT")/.$(basename "$OUTPUT").tmp.$$"
TAR_MTIME=()
if [ -n "${SOURCE_DATE_EPOCH:-}" ]; then
  TAR_MTIME=(--mtime="@$SOURCE_DATE_EPOCH")
fi
tar --sort=name --owner=0 --group=0 --numeric-owner "${TAR_MTIME[@]}" \
    -cf - -C "$STAGE_PARENT" "$PKG_NAME" | gzip -n -6 > "$TMP_ARCHIVE"
mv -f "$TMP_ARCHIVE" "$OUTPUT"
TMP_ARCHIVE=""

ARCHIVE_BYTES="$(stat -c '%s' "$OUTPUT")"
ARCHIVE_SHA="$(sha256sum "$OUTPUT" | cut -d' ' -f1)"
echo "Archive written:       $OUTPUT"
echo "Archive size (bytes):  $ARCHIVE_BYTES"
echo "Archive size (MiB):    $(awk -v b="$ARCHIVE_BYTES" 'BEGIN { printf "%.1f", b/1048576 }')"
echo "SHA-256:               $ARCHIVE_SHA"
echo "Files in archive:      $FILE_COUNT"
