#!/usr/bin/env bash
# Builds the vault library (written in Rust, GPL-3.0) and makes the Kotlin code that talks to it.
#
#   scripts/build-sdk.sh desktop    # library for this computer (Windows .dll / Linux .so) + its Kotlin code
#   scripts/build-sdk.sh android    # libraries for phones (arm64-v8a, armeabi-v7a, x86_64) + their Kotlin code
#
# Licence: the app is GPL-3.0 and uses the vault library under its GPL-3.0 option.
# The non-commercial `--cfg` flag below makes the build FAIL if any part under a commercial
# licence is ever pulled in. Only the one package below is built, never everything at once
# and never with every feature turned on.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="$ROOT/third_party/sdk-internal"
OUT="$ROOT/composeApp/sdk"
TARGET_KIND="${1:-desktop}"
# The compiler writes source file paths into the library (for error messages). These paths
# include the user's home folder, so they're swapped for short neutral names (/home, /cargo, /src).
# The flags are passed in cargo's encoded form, because folder paths can contain spaces.
winpath() { if command -v cygpath >/dev/null; then cygpath -w "$1"; else printf '%s' "$1"; fi; }
read -r -a EXTRA_FLAGS <<< "${RUSTFLAGS:-}"
FLAGS=("${EXTRA_FLAGS[@]}" --cfg bitwarden_ensure_non_commercial
  "--remap-path-prefix=$(winpath "$HOME")=/home"
  "--remap-path-prefix=$(winpath "${CARGO_HOME:-$HOME/.cargo}")=/cargo"
  "--remap-path-prefix=$(winpath "$ROOT")=/src")
CARGO_ENCODED_RUSTFLAGS="$(IFS=$'\x1f'; printf '%s' "${FLAGS[*]}")"
export CARGO_ENCODED_RUSTFLAGS
unset RUSTFLAGS

[[ -d "$SDK/crates/bitwarden-uniffi" ]] || { echo "Missing $SDK (git clone https://github.com/bitwarden/sdk-internal third_party/sdk-internal)" >&2; exit 1; }
SDK_COMMIT="$(git -C "$SDK" rev-parse HEAD)"
echo "sdk-internal commit: $SDK_COMMIT"
# Saved so the app can show which library version it has (Settings → About).
mkdir -p "$OUT" && printf '%s\n' "$SDK_COMMIT" > "$OUT/sdk-commit.txt"

# The newest desktop app version right now, which the app tells the server it is.
# The server refuses apps that are too old, so this goes up with each library update.
# With no internet, the last value is kept (or the build's built-in value is used).
CLIENT_VERSION="$(git ls-remote --tags --refs https://github.com/bitwarden/clients 'refs/tags/desktop-v*' 2>/dev/null \
  | sed -n 's#.*refs/tags/desktop-v\([0-9]\{4\}\.[0-9]\{1,\}\.[0-9]\{1,\}\)$#\1#p' | sort -t. -k1,1n -k2,2n -k3,3n | tail -n 1)"
if [[ -n "$CLIENT_VERSION" ]]; then
  printf '%s\n' "$CLIENT_VERSION" > "$OUT/client-version.txt"
  echo "Bitwarden client version: $CLIENT_VERSION"
else
  echo "Couldn't look up the current Bitwarden desktop version; keeping $(cat "$OUT/client-version.txt" 2>/dev/null || echo 'the built-in one')." >&2
fi

# Makes the Kotlin code for a built library. $1 = the library, $2 = where to put it, $3 = for phones (true/false)
generate() {
  local lib="$1" out="$2" android="$3" cfg
  cfg="$(mktemp)"
  # Extra settings for each part, added on top of its own settings file:
  #  - omit_checksums: turns off a check made when the library loads, which otherwise fails.
  #    One part is missing this setting, so it's added here. It's safe because the Kotlin code
  #    and the library come from the same build.
  #  - android = false (computer only): the phone version uses things a computer's Java doesn't have.
  while IFS= read -r config; do
    local crate_dir crate_name
    crate_dir="$(dirname "$config")"
    crate_name="$(sed -n 's/^name = "\(.*\)"$/\1/p' "$crate_dir/Cargo.toml" | head -n 1)"
    printf '[crates.%s.bindings.kotlin]\nomit_checksums = true\n' "${crate_name//-/_}" >> "$cfg"
    if [[ "$android" == "false" ]] && grep -q '^android = true' "$config"; then printf 'android = false\n' >> "$cfg"; fi
    printf '\n' >> "$cfg"
  done < <(grep -rl --include=uniffi.toml '^\[bindings.kotlin\]' "$SDK/crates")
  rm -rf "$out" && mkdir -p "$out"
  (cd "$SDK" && cargo run -q -p uniffi-bindgen generate "$lib" --language kotlin --no-format \
     --config "$cfg" --out-dir "$out")
  if grep -rq "checksum mismatch" "$out"; then echo "Generated bindings still contain checksum checks" >&2; exit 1; fi
  rm -f "$cfg"
  if [[ "$android" == "false" ]] && grep -rqE '^import androidx?\.|android\.system\.' "$out"; then
    echo "Desktop bindings still reference Android APIs" >&2; exit 1
  fi
}

case "$TARGET_KIND" in
  desktop)
    (cd "$SDK" && cargo build -p bitwarden-uniffi --release)
    case "$(uname -s)" in
      MINGW*|MSYS*|CYGWIN*) LIB="$SDK/target/release/bitwarden_uniffi.dll"; JNA_DIR="win32-x86-64" ;;
      Linux)                LIB="$SDK/target/release/libbitwarden_uniffi.so"; JNA_DIR="linux-x86-64" ;;
      Darwin)               LIB="$SDK/target/release/libbitwarden_uniffi.dylib"; JNA_DIR="darwin-$(uname -m | sed 's/arm64/aarch64/;s/x86_64/x86-64/')" ;;
      *) echo "Unsupported host $(uname -s)" >&2; exit 1 ;;
    esac
    generate "$LIB" "$OUT/desktop/kotlin" false
    # The library loader looks for it in a folder named <system>-<chip>/<library>.
    mkdir -p "$OUT/desktop/resources/$JNA_DIR"
    cp "$LIB" "$OUT/desktop/resources/$JNA_DIR/"
    echo "Desktop SDK ready: $OUT/desktop ($JNA_DIR)"
    ;;
  android)
    command -v cargo-ndk >/dev/null || { echo "Install cargo-ndk: cargo install cargo-ndk" >&2; exit 1; }
    (cd "$SDK" && rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android >/dev/null \
      && cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o "$OUT/android/jniLibs" build -p bitwarden-uniffi --release)
    generate "$OUT/android/jniLibs/arm64-v8a/libbitwarden_uniffi.so" "$OUT/android/kotlin" true
    # On phones, the library's certificate checker (MIT/Apache licence) needs a small Java helper.
    # The helper comes inside that part's own download.
    AAR="$(find "${CARGO_HOME:-$HOME/.cargo}/registry/src" -path '*rustls-platform-verifier-android*' -name 'rustls-platform-verifier-*.aar' | sort | tail -n 1)"
    [[ -n "$AAR" ]] || { echo "rustls-platform-verifier-android not found in the cargo registry" >&2; exit 1; }
    mkdir -p "$OUT/android/libs" && cp "$AAR" "$OUT/android/libs/rustls-platform-verifier.aar"
    echo "Android SDK ready: $OUT/android"
    ;;
  *) echo "usage: $0 desktop|android" >&2; exit 1 ;;
esac
