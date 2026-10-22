#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Semantic Photo Search: host setup check for Ubuntu (x86_64).
#
# Checks the base tools the build needs (JDK, Android SDK pieces, a Gradle to
# bootstrap the wrapper, git, gh, adb access to the phone, environment variables),
# prints what is missing, asks before installing anything, and can write the
# environment variables to your shell rc file.
#
# Libraries resolved by Gradle (AGP, Kotlin, AndroidX, LiteRT-LM, ...) are NOT
# installed here; the build downloads them.
#
# Usage:
#   ./setup-host.sh              check, then offer to install what is missing
#   ./setup-host.sh --check      check only, change nothing (exit 1 if something required is missing)
#   ./setup-host.sh --yes        install everything missing without asking (required + optional)
#   ./setup-host.sh --android-home DIR   SDK location (default: $ANDROID_HOME or ~/Android/Sdk)
#   ./setup-host.sh --rc FILE    shell rc file for the env block (default: ~/.bashrc, or ~/.zshrc for zsh)
#
# Run as your normal user. It calls sudo only for apt and udev changes, and asks first.

set -euo pipefail

# ---------------------------------------------------------------------------
# Pinned versions (from toolchain-versions.md, 2026-10-22)
# ---------------------------------------------------------------------------
JDK_MAJOR_REQUIRED=17          # AGP 9.4 minimum
JDK_APT_PACKAGE="openjdk-21-jdk"  # what we install if missing
SDK_PLATFORM="platforms;android-37.0"  # compileSdk 37 (Android 17 ships as "android-37.0"; any API-37 folder is accepted)
SDK_BUILD_TOOLS="build-tools;36.0.0"   # AGP 9.4 default; provides apksigner
SDK_BUILD_TOOLS_DIR="36.0.0"
SDK_NDK="ndk;30.0.16248370"            # optional: lets AGP strip LiteRT-LM .so files (pinned as ndkVersion in :app)
CMDLINE_TOOLS_ZIP="commandlinetools-linux-15859902_latest.zip"
CMDLINE_TOOLS_SHA256="4e4c464f145a7512b57d088ac6c278c03c9eea610886b35a5e0804e74eedf583"
GRADLE_VERSION="9.8.2"                 # only to generate the wrapper once (slice 0)
MIN_FREE_GB=15

# ---------------------------------------------------------------------------
# Arguments
# ---------------------------------------------------------------------------
MODE="interactive"
ANDROID_HOME_DIR="${ANDROID_HOME:-$HOME/Android/Sdk}"
case "${SHELL:-}" in
  *zsh) RC_FILE="$HOME/.zshrc" ;;
  *)    RC_FILE="$HOME/.bashrc" ;;
esac

while [[ $# -gt 0 ]]; do
  case "$1" in
    --check) MODE="check" ;;
    --yes|-y) MODE="yes" ;;
    --android-home) ANDROID_HOME_DIR="$2"; shift ;;
    --rc) RC_FILE="$2"; shift ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 2 ;;
  esac
  shift
done

if [[ $EUID -eq 0 ]]; then
  echo "Run this as your normal user, not root. It asks for sudo when needed." >&2
  exit 2
fi

# ---------------------------------------------------------------------------
# Output helpers
# ---------------------------------------------------------------------------
if [[ -t 1 ]]; then
  C_OK=$'\e[32m'; C_BAD=$'\e[31m'; C_OPT=$'\e[33m'; C_DIM=$'\e[2m'; C_B=$'\e[1m'; C_0=$'\e[0m'
else
  C_OK=""; C_BAD=""; C_OPT=""; C_DIM=""; C_B=""; C_0=""
fi

declare -a ROWS=()          # summary lines
declare -a MISSING_REQ=()   # ids of missing required items
declare -a MISSING_OPT=()   # ids of missing optional items
declare -A DESC=()          # id -> description of the fix
declare -a NOTES=()         # manual follow-ups

row() { ROWS+=("$1|$2|$3|$4"); }   # status|name|found|detail
ok()       { row "OK"   "$1" "$2" "${3:-}"; }
missing()  { row "MISS" "$1" "$2" "$4"; MISSING_REQ+=("$3"); DESC[$3]="$4"; }
optional() { row "OPT"  "$1" "$2" "$4"; MISSING_OPT+=("$3"); DESC[$3]="$4"; }
info()     { row "INFO" "$1" "$2" "${3:-}"; }

ask() {  # ask "question" -> 0 for yes
  [[ $MODE == "yes" ]] && return 0
  local reply
  read -r -p "$1 [y/N] " reply
  [[ $reply =~ ^[Yy]$ ]]
}

have() { command -v "$1" >/dev/null 2>&1; }
apt_installed() { dpkg-query -W -f='${Status}' "$1" 2>/dev/null | grep -q "install ok installed"; }

# ---------------------------------------------------------------------------
# Checks
# ---------------------------------------------------------------------------
SDKMANAGER="$ANDROID_HOME_DIR/cmdline-tools/latest/bin/sdkmanager"

java_major() {  # prints the major version of the java on PATH or under JAVA_HOME
  local j="${1:-java}"
  "$j" -version 2>&1 | awk -F'"' '/version/ {print $2}' | awk -F. '{ if ($1 == "1") print $2; else print $1 }'
}

detect_java_home() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/javac" ]]; then echo "$JAVA_HOME"; return; fi
  if have javac; then dirname "$(dirname "$(readlink -f "$(command -v javac)")")"; return; fi
  for d in /usr/lib/jvm/java-21-openjdk-* /usr/lib/jvm/java-2[1-9]-openjdk-* /usr/lib/jvm/java-17-openjdk-*; do
    [[ -x "$d/bin/javac" ]] && { echo "$d"; return; }
  done
  echo ""
}

FOUND_PKG_DIR=""
sdk_pkg_installed() {  # "platforms;android-37" -> 0 if installed; sets FOUND_PKG_DIR
  local p="$1" d
  FOUND_PKG_DIR=""
  if [[ -d "$ANDROID_HOME_DIR/${p//;//}" ]]; then FOUND_PKG_DIR="${p//;//}"; return 0; fi
  if [[ "$p" == platforms\;android-* ]]; then
    # Studio may install the platform as android-37, android-37.0, android-37-ext..., etc.
    # Accept any platform folder whose source.properties declares the same API level.
    local api="${p#platforms;android-}"; api="${api%%.*}"
    for d in "$ANDROID_HOME_DIR"/platforms/android-"$api"*; do
      [[ -f "$d/source.properties" ]] || continue
      if grep -Eq "^AndroidVersion\.ApiLevel=${api}([^0-9]|$)" "$d/source.properties"; then
        FOUND_PKG_DIR="platforms/$(basename "$d")"; return 0
      fi
    done
  fi
  return 1
}

find_android_studio() {  # prints where Android Studio was found, or nothing
  local c
  for c in \
    "$HOME/.local/share/JetBrains/Toolbox/scripts/studio" \
    "$HOME/.local/share/JetBrains/Toolbox/apps/android-studio/bin/studio.sh" \
    "$HOME"/.local/share/JetBrains/Toolbox/apps/AndroidStudio/ch-*/*/bin/studio.sh \
    "$HOME"/.local/share/JetBrains/Toolbox/apps/android-studio*/bin/studio.sh \
    "$HOME/android-studio/bin/studio.sh" \
    /opt/android-studio/bin/studio.sh \
    /usr/local/android-studio/bin/studio.sh; do
    [[ -x "$c" ]] && { echo "$c"; return; }
  done
  have studio && { command -v studio; return; }
  have studio.sh && { command -v studio.sh; return; }
  have android-studio && { command -v android-studio; return; }
  if have snap && snap list android-studio >/dev/null 2>&1; then echo "snap android-studio"; return; fi
  ls "$HOME"/.local/share/applications/jetbrains-studio*.desktop >/dev/null 2>&1 && { echo "Toolbox (desktop entry)"; return; }
  echo ""
}

run_checks() {
  ROWS=(); MISSING_REQ=(); MISSING_OPT=(); NOTES=(); DESC=()

  # OS
  local os="unknown"
  [[ -r /etc/os-release ]] && os="$(. /etc/os-release; echo "${PRETTY_NAME:-unknown}")"
  if [[ "$(uname -m)" != "x86_64" ]]; then
    info "Host" "$os / $(uname -m)" "untested architecture; Android SDK tools are x86_64 on Linux"
  else
    info "Host" "$os / x86_64"
  fi

  # Disk space
  local free_gb
  free_gb=$(df -BG --output=avail "$HOME" | tail -1 | tr -dc '0-9')
  if (( free_gb >= MIN_FREE_GB )); then ok "Free disk in \$HOME" "${free_gb} GB"
  else row "WARN" "Free disk in \$HOME" "${free_gb} GB" "SDK + Gradle caches need ~${MIN_FREE_GB} GB"; fi

  # Base CLI tools
  local base_missing=()
  for t in git curl unzip zip sha256sum; do have "$t" || base_missing+=("$t"); done
  if ((${#base_missing[@]} == 0)); then ok "git, curl, unzip, zip, sha256sum" "present"
  else missing "Base tools" "missing: ${base_missing[*]}" "apt_base" "apt install ${base_missing[*]/sha256sum/coreutils}"; fi

  # JDK
  local jh; jh="$(detect_java_home)"
  if [[ -n "$jh" ]]; then
    local jm; jm="$(java_major "$jh/bin/java")"
    if (( jm >= JDK_MAJOR_REQUIRED )); then ok "JDK (javac)" "$jm at $jh"
    else missing "JDK" "$jm at $jh (too old)" "apt_jdk" "apt install $JDK_APT_PACKAGE (AGP 9.4 needs JDK $JDK_MAJOR_REQUIRED+)"; fi
  else
    missing "JDK" "not found" "apt_jdk" "apt install $JDK_APT_PACKAGE"
  fi
  JAVA_HOME_DETECTED="$jh"

  # Android SDK command-line tools
  if [[ -x "$SDKMANAGER" ]]; then ok "Android cmdline-tools" "$ANDROID_HOME_DIR/cmdline-tools/latest"
  else missing "Android cmdline-tools" "not in $ANDROID_HOME_DIR" "sdk_cmdline" "download $CMDLINE_TOOLS_ZIP (SHA-256 checked) into $ANDROID_HOME_DIR/cmdline-tools/latest"; fi

  # SDK packages
  local pkg
  for pkg in "platform-tools" "$SDK_PLATFORM" "$SDK_BUILD_TOOLS"; do
    if sdk_pkg_installed "$pkg"; then ok "SDK $pkg" "installed ($FOUND_PKG_DIR)"
    else missing "SDK $pkg" "not installed" "sdk:$pkg" "sdkmanager \"$pkg\""; fi
  done
  if sdk_pkg_installed "$SDK_NDK"; then ok "SDK $SDK_NDK" "installed"
  else optional "SDK $SDK_NDK (optional)" "not installed" "sdk:$SDK_NDK" "sdkmanager \"$SDK_NDK\" (~1 GB; without it AGP warns it cannot strip LiteRT-LM .so files)"; fi

  # SDK licenses
  if [[ -f "$ANDROID_HOME_DIR/licenses/android-sdk-license" ]]; then ok "SDK licenses" "accepted"
  else missing "SDK licenses" "not accepted" "sdk_licenses" "sdkmanager --licenses (you read and accept them)"; fi

  # Gradle for bootstrapping the wrapper
  local gv=""
  if have gradle; then gv="$(gradle --version 2>/dev/null | awk '/^Gradle /{print $2}')"; fi
  if [[ "$gv" == "$GRADLE_VERSION" ]]; then ok "Gradle (wrapper bootstrap)" "$gv"
  elif [[ -n "$gv" ]]; then ok "Gradle (wrapper bootstrap)" "$gv" "any version can run 'gradle wrapper --gradle-version $GRADLE_VERSION'"
  else missing "Gradle (wrapper bootstrap)" "not found" "gradle" "install Gradle $GRADLE_VERSION to ~/.local/opt (SHA-256 checked), link ~/.local/bin/gradle"; fi

  # GitHub CLI
  if have gh; then
    if gh auth status >/dev/null 2>&1; then ok "GitHub CLI (gh)" "$(gh --version | head -1 | awk '{print $3}'), logged in"
    else ok "GitHub CLI (gh)" "$(gh --version | head -1 | awk '{print $3}')" "not logged in"; NOTES+=("Run 'gh auth login' before the first release (slice 9)."); fi
  else missing "GitHub CLI (gh)" "not found" "apt_gh" "apt install gh (used by the release script)"; fi

  # adb access to USB phones
  local udev_ok="no"
  if apt_installed android-sdk-platform-tools-common || [[ -f /etc/udev/rules.d/51-android.rules ]] || [[ -f /lib/udev/rules.d/51-android.rules ]]; then udev_ok="yes"; fi
  if [[ $udev_ok == "yes" ]]; then ok "adb udev rules" "present"
  else missing "adb udev rules" "not found" "udev" "apt install android-sdk-platform-tools-common (or a Samsung rule in /etc/udev/rules.d/51-android.rules)"; fi
  if id -nG "$USER" | tr ' ' '\n' | grep -qx plugdev; then ok "User in 'plugdev' group" "yes"
  else missing "User in 'plugdev' group" "no" "plugdev" "sudo usermod -aG plugdev $USER (log out and in afterwards)"; fi

  # Android Studio (optional)
  local studio; studio="$(find_android_studio)"
  if [[ -n "$studio" ]]; then
    ok "Android Studio" "$studio"
  else
    optional "Android Studio (optional)" "not found" "studio" "install with JetBrains Toolbox or: snap install android-studio --classic (the build itself runs from the command line)"
  fi

  # Environment variables (as seen by this shell)
  if [[ "${ANDROID_HOME:-}" == "$ANDROID_HOME_DIR" ]]; then ok "ANDROID_HOME" "$ANDROID_HOME"
  else missing "ANDROID_HOME" "${ANDROID_HOME:-unset}" "env" "export ANDROID_HOME=$ANDROID_HOME_DIR (written to $RC_FILE)"; fi
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/javac" ]]; then ok "JAVA_HOME" "$JAVA_HOME"
  else missing "JAVA_HOME" "${JAVA_HOME:-unset}" "env" "export JAVA_HOME=<detected JDK> (written to $RC_FILE)"; fi
  local p_missing=()
  for d in "$ANDROID_HOME_DIR/platform-tools" "$ANDROID_HOME_DIR/cmdline-tools/latest/bin" "$ANDROID_HOME_DIR/build-tools/$SDK_BUILD_TOOLS_DIR" "$HOME/.local/bin"; do
    [[ ":$PATH:" == *":$d:"* ]] || p_missing+=("$d")
  done
  if ((${#p_missing[@]} == 0)); then ok "PATH entries" "adb, sdkmanager, apksigner, ~/.local/bin"
  else missing "PATH entries" "${#p_missing[@]} missing" "env" "add to PATH in $RC_FILE: ${p_missing[*]}"; fi

  # Phone (informational)
  local adb_bin="$ANDROID_HOME_DIR/platform-tools/adb"
  if [[ -x "$adb_bin" ]]; then
    local devs; devs="$("$adb_bin" devices 2>/dev/null | awk 'NR>1 && NF {print $2}' | sort | uniq -c | xargs || true)"
    if [[ -z "$devs" ]]; then info "Phone over adb" "none connected" "connect the S22 with USB debugging on, then re-run --check"
    else info "Phone over adb" "$devs" "'unauthorized' means: accept the prompt on the phone"; fi
  fi
}

print_summary() {
  echo
  echo "${C_B}Semantic Photo Search: host check${C_0}   ${C_DIM}(SDK: $ANDROID_HOME_DIR, rc: $RC_FILE)${C_0}"
  echo
  local r st name found detail tag
  for r in "${ROWS[@]}"; do
    IFS='|' read -r st name found detail <<<"$r"
    case "$st" in
      OK)   tag="${C_OK}  ok  ${C_0}" ;;
      MISS) tag="${C_BAD}MISSING${C_0}" ;;
      OPT)  tag="${C_OPT} opt.  ${C_0}" ;;
      WARN) tag="${C_OPT} warn  ${C_0}" ;;
      *)    tag="${C_DIM} info  ${C_0}" ;;
    esac
    printf "  %s  %-34s %s\n" "$tag" "$name" "$found"
    if [[ -n "$detail" && "$st" != "OK" ]]; then printf "           %s→ %s%s\n" "$C_DIM" "$detail" "$C_0"
    elif [[ -n "$detail" ]]; then printf "           %s%s%s\n" "$C_DIM" "$detail" "$C_0"; fi
  done
  echo
  local uniq_req; uniq_req=$(printf '%s\n' "${MISSING_REQ[@]:-}" | { grep -v '^$' || true; } | sort -u | wc -l)
  echo "  Required missing: ${C_B}${uniq_req}${C_0}   Optional missing: ${#MISSING_OPT[@]}"
  local n
  while IFS= read -r n; do [[ -n "$n" ]] && echo "  Note: $n"; done < <(printf '%s\n' "${NOTES[@]:-}" | awk '!seen[$0]++')
  echo
}

# ---------------------------------------------------------------------------
# Installers
# ---------------------------------------------------------------------------
APT_UPDATED="no"
apt_install() {
  if [[ $APT_UPDATED == "no" ]]; then sudo apt-get update; APT_UPDATED="yes"; fi
  sudo apt-get install -y "$@"
}

install_apt_base() {
  local pk=()
  for t in git curl unzip zip; do have "$t" || pk+=("$t"); done
  have sha256sum || pk+=(coreutils)
  if ((${#pk[@]})); then apt_install "${pk[@]}"; fi
}

install_jdk() { apt_install "$JDK_APT_PACKAGE"; }

install_cmdline_tools() {
  local tmp; tmp="$(mktemp -d)"
  echo "Downloading $CMDLINE_TOOLS_ZIP ..."
  if ! curl -fL --progress-bar -o "$tmp/clt.zip" "https://dl.google.com/android/repository/$CMDLINE_TOOLS_ZIP" \
     || ! echo "$CMDLINE_TOOLS_SHA256  $tmp/clt.zip" | sha256sum -c -; then
    echo "Download or checksum failed. If Google published a newer build, update CMDLINE_TOOLS_ZIP/SHA256 at the top of this script." >&2
    rm -rf "$tmp"; return 1
  fi
  unzip -q "$tmp/clt.zip" -d "$tmp"
  mkdir -p "$ANDROID_HOME_DIR/cmdline-tools"
  rm -rf "$ANDROID_HOME_DIR/cmdline-tools/latest"
  mv "$tmp/cmdline-tools" "$ANDROID_HOME_DIR/cmdline-tools/latest"
  rm -rf "$tmp"
}

sdkm() { JAVA_HOME="${JAVA_HOME_DETECTED:-${JAVA_HOME:-}}" "$SDKMANAGER" --sdk_root="$ANDROID_HOME_DIR" "$@"; }

install_sdk_licenses() {
  if [[ $MODE == "yes" ]]; then
    yes | sdkm --licenses >/dev/null
  else
    echo "The Android SDK licenses will be shown; read and accept them."
    sdkm --licenses
  fi
}

install_sdk_pkg() { sdkm "$1"; }

install_gradle() {
  local tmp; tmp="$(mktemp -d)"
  local zip="gradle-$GRADLE_VERSION-bin.zip" sum=""
  echo "Downloading $zip ..."
  if ! curl -fL --progress-bar -o "$tmp/$zip" "https://services.gradle.org/distributions/$zip" \
     || ! sum="$(curl -fsSL "https://services.gradle.org/distributions/$zip.sha256")" \
     || ! echo "$sum  $tmp/$zip" | sha256sum -c -; then
    echo "Download or checksum failed." >&2
    rm -rf "$tmp"; return 1
  fi
  mkdir -p "$HOME/.local/opt" "$HOME/.local/bin"
  rm -rf "$HOME/.local/opt/gradle-$GRADLE_VERSION"
  unzip -q "$tmp/$zip" -d "$HOME/.local/opt"
  ln -sf "$HOME/.local/opt/gradle-$GRADLE_VERSION/bin/gradle" "$HOME/.local/bin/gradle"
  rm -rf "$tmp"
}

install_gh() { apt_install gh; }

install_udev() {
  if apt_install android-sdk-platform-tools-common; then
    sudo udevadm control --reload-rules && sudo udevadm trigger || true
    return
  fi
  echo "Package not available; writing a Samsung-only rule instead."
  echo 'SUBSYSTEM=="usb", ATTR{idVendor}=="04e8", MODE="0660", GROUP="plugdev", TAG+="uaccess"' \
    | sudo tee /etc/udev/rules.d/51-android.rules >/dev/null
  sudo udevadm control --reload-rules && sudo udevadm trigger || true
}

install_plugdev() {
  getent group plugdev >/dev/null || sudo groupadd plugdev
  sudo usermod -aG plugdev "$USER"
  NOTES+=("Log out and back in for the 'plugdev' group to apply.")
}

install_studio() {
  have snap || { echo "snap is not available; install Android Studio manually from developer.android.com/studio." >&2; return 1; }
  sudo snap install android-studio --classic
}

ENV_BEGIN="# >>> semantic-photo-search toolchain >>>"
ENV_END="# <<< semantic-photo-search toolchain <<<"

env_block() {
  local jh="${JAVA_HOME_DETECTED:-$(detect_java_home)}"
  cat <<EOF
$ENV_BEGIN
export ANDROID_HOME="$ANDROID_HOME_DIR"
export JAVA_HOME="$jh"
export PATH="\$HOME/.local/bin:\$ANDROID_HOME/platform-tools:\$ANDROID_HOME/cmdline-tools/latest/bin:\$ANDROID_HOME/build-tools/$SDK_BUILD_TOOLS_DIR:\$JAVA_HOME/bin:\$PATH"
$ENV_END
EOF
}

install_env() {
  local block; block="$(env_block)"
  if grep -qF "$ENV_BEGIN" "$RC_FILE" 2>/dev/null; then
    # replace the existing block
    local tmp; tmp="$(mktemp)"
    awk -v b="$ENV_BEGIN" -v e="$ENV_END" '
      $0==b {skip=1; next} $0==e {skip=0; next} !skip {print}' "$RC_FILE" > "$tmp"
    printf '%s\n' "$block" >> "$tmp"
    cp "$RC_FILE" "$RC_FILE.bak.$(date +%Y%m%d%H%M%S)"
    mv "$tmp" "$RC_FILE"
  else
    [[ -f "$RC_FILE" ]] && cp "$RC_FILE" "$RC_FILE.bak.$(date +%Y%m%d%H%M%S)"
    printf '\n%s\n' "$block" >> "$RC_FILE"
  fi
  NOTES+=("Environment written to $RC_FILE. Open a new terminal or run: source $RC_FILE")
  # apply to this process too, so the final re-check sees it
  eval "$(env_block | grep '^export')"
}

run_fix() {  # id
  case "$1" in
    apt_base)     install_apt_base ;;
    apt_jdk)      install_jdk ;;
    sdk_cmdline)  install_cmdline_tools ;;
    sdk_licenses) install_sdk_licenses ;;
    sdk:*)        install_sdk_pkg "${1#sdk:}" ;;
    gradle)       install_gradle ;;
    apt_gh)       install_gh ;;
    udev)         install_udev ;;
    plugdev)      install_plugdev ;;
    studio)       install_studio ;;
    env)          install_env ;;
    *) echo "No installer for $1" >&2; return 1 ;;
  esac
}

# Order matters: JDK and cmdline-tools before SDK packages and licenses; env last.
ORDER=(apt_base apt_jdk sdk_cmdline sdk_licenses "sdk:platform-tools" "sdk:$SDK_PLATFORM" "sdk:$SDK_BUILD_TOOLS" gradle apt_gh udev plugdev "sdk:$SDK_NDK" studio env)

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------
run_checks
print_summary

uniq_ids() { printf '%s\n' "$@" | { grep -v '^$' || true; } | sort -u; }
mapfile -t REQ < <(uniq_ids "${MISSING_REQ[@]:-}")
mapfile -t OPT < <(uniq_ids "${MISSING_OPT[@]:-}")

if [[ $MODE == "check" ]]; then
  ((${#REQ[@]} == 0)) && exit 0 || exit 1
fi

if ((${#REQ[@]} == 0 && ${#OPT[@]} == 0)); then
  echo "${C_OK}Everything is in place.${C_0}"
  exit 0
fi

echo "${C_B}Proposed changes:${C_0}"
declare -a PLAN=()
for id in "${ORDER[@]}"; do
  for m in "${REQ[@]:-}" "${OPT[@]:-}"; do
    [[ "$m" == "$id" ]] || continue
    kind="required"; for o in "${OPT[@]:-}"; do [[ "$o" == "$id" ]] && kind="optional"; done
    printf "  - [%s] %s\n" "$kind" "${DESC[$id]}"
    PLAN+=("$id|$kind")
  done
done
if printf '%s\n' "${REQ[@]:-}" | grep -qx env; then
  echo
  echo "  Environment block for $RC_FILE:"
  env_block | sed 's/^/      /'
fi
echo

for entry in "${PLAN[@]}"; do
  IFS='|' read -r id kind <<<"$entry"
  if ask "Apply [$kind] ${DESC[$id]}?"; then
    if ! run_fix "$id"; then echo "${C_BAD}Failed: $id${C_0} (continuing)"; fi
    # cmdline-tools may have just appeared
    SDKMANAGER="$ANDROID_HOME_DIR/cmdline-tools/latest/bin/sdkmanager"
    # JDK may have just appeared
    JAVA_HOME_DETECTED="$(detect_java_home)"
  else
    echo "  skipped"
  fi
done

echo
echo "${C_B}Re-checking...${C_0}"
SAVED_NOTES=("${NOTES[@]:-}")
run_checks
NOTES+=("${SAVED_NOTES[@]:-}")
print_summary
