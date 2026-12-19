#!/usr/bin/env bash
# Builds the app's installers for this computer's system, and a signed update list.
#
#   scripts/package.sh                                   # installers only, into composeApp/build/release/<version>/
#   scripts/package.sh --base-url https://host/sudovault --notes "What changed"
#                                                        # also makes manifest.json and manifest.json.sig
#   scripts/package.sh --skip-sdk --skip-tests ...       # reuse the vault library already built / skip tests
#
# On Windows this builds the per-user MSI. On Linux it builds .deb and .rpm (needs dpkg-deb,
# rpmbuild and fakeroot). The phone app is added when androidKeystore and the other signing settings
# are set (see README "Packaging"). Each system can only build its own installers: to publish both,
# run this on each, copy the files into one build/release/<version>/ folder, then run it again
# with --manifest-only --base-url ….
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SKIP_SDK=false SKIP_TESTS=false MANIFEST_ONLY=false BASE_URL="" NOTES=""

usage() { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit "${1:-0}"; }
while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-sdk) SKIP_SDK=true ;;
    --skip-tests) SKIP_TESTS=true ;;
    --manifest-only) MANIFEST_ONLY=true ;;
    --base-url) BASE_URL="${2:?--base-url needs a value}"; shift ;;
    --notes) NOTES="${2:?--notes needs a value}"; shift ;;
    -h|--help) usage ;;
    *) echo "Unknown option: $1" >&2; usage 1 ;;
  esac
  shift
done

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) GRADLEW=("$ROOT/gradlew.bat") ;;
  *) GRADLEW=("$ROOT/gradlew") ;;
esac
gradle() { (cd "$ROOT" && "${GRADLEW[@]}" --console=plain "$@"); }

VERSION="$(sed -n 's/^appVersion=//p' "$ROOT/gradle.properties" | tr -d '[:space:]')"
echo "==> SudoVault $VERSION"

if [[ "$MANIFEST_ONLY" == false ]]; then
  if [[ "$SKIP_SDK" == false ]]; then
    echo "==> Building the Bitwarden SDK (desktop)"
    bash "$ROOT/scripts/build-sdk.sh" desktop
    if grep -q '^androidKeystore=' "${GRADLE_USER_HOME:-$HOME/.gradle}/gradle.properties" 2>/dev/null; then
      echo "==> Building the Bitwarden SDK (android)"
      bash "$ROOT/scripts/build-sdk.sh" android
    fi
  fi
  if [[ "$SKIP_TESTS" == false ]]; then
    echo "==> Running tests"
    gradle :composeApp:desktopTest
  fi
  echo "==> Building installers"
  gradle :composeApp:collectRelease
fi

if [[ -n "$BASE_URL" ]]; then
  echo "==> Writing and signing the update manifest"
  args=(:composeApp:releaseManifest "-PreleaseBaseUrl=$BASE_URL")
  [[ -n "$NOTES" ]] && args+=("-PreleaseNotes=$NOTES")
  gradle "${args[@]}"
elif [[ "$MANIFEST_ONLY" == true ]]; then
  echo "--manifest-only needs --base-url" >&2; exit 1
fi

echo "==> Done: $ROOT/composeApp/build/release/$VERSION"
ls -l "$ROOT/composeApp/build/release/$VERSION"
