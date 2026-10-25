#!/usr/bin/env bash
# Semantic Photo Search
# Copyright (C) 2026 aymanmh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Install the benchmark APK over the existing install, but only when the
# signing certificate matches. Android refuses an update whose certificate
# differs, and the only workaround is an uninstall, which deletes the
# benchmark index and model. Refusing here makes that failure explicit.

set -euo pipefail

PACKAGE="io.github.aymanmh.semanticphotosearch.benchmark"
APK="${1:-app/build/outputs/apk/benchmark/app-benchmark.apk}"
ADB="${ADB:-adb}"

die() {
    echo "error: $*" >&2
    exit 1
}

[[ -f "$APK" ]] || die "APK not found: $APK"
command -v "$ADB" >/dev/null 2>&1 || die "adb not found: $ADB"

if [[ -z "${APKSIGNER:-}" ]]; then
    if [[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME/build-tools" ]]; then
        APKSIGNER="$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -type f -name apksigner |
            sort -V | tail -n 1)"
    fi
    if [[ -z "${APKSIGNER:-}" ]]; then
        APKSIGNER="$(command -v apksigner || true)"
    fi
fi
[[ -n "${APKSIGNER:-}" && -x "${APKSIGNER:-}" ]] ||
    die "apksigner not found; set ANDROID_HOME or APKSIGNER"

cert_sha256() {
    "$APKSIGNER" verify --print-certs "$1" 2>/dev/null |
        awk -F': ' '/certificate SHA-256 digest/ { print $2; exit }'
}

built_cert="$(cert_sha256 "$APK" || true)"
[[ -n "$built_cert" ]] || die "could not read a signing certificate from $APK"

installed_path="$("$ADB" shell pm path "$PACKAGE" 2>/dev/null |
    sed -n 's/^package://p' | tr -d '\r' | head -n 1)"

if [[ -z "$installed_path" ]]; then
    echo "$PACKAGE is not installed; installing $APK"
    "$ADB" install "$APK"
    exit 0
fi

tmpdir="$(mktemp -d)"
trap 'rm -rf "$tmpdir"' EXIT
"$ADB" pull "$installed_path" "$tmpdir/installed.apk" >/dev/null

installed_cert="$(cert_sha256 "$tmpdir/installed.apk" || true)"
[[ -n "$installed_cert" ]] ||
    die "could not read a signing certificate from the installed APK"

echo "installed: $installed_cert"
echo "built:     $built_cert"

if [[ "$installed_cert" != "$built_cert" ]]; then
    echo "REFUSING: signing certificate mismatch." >&2
    echo "Do not uninstall; ask the human." >&2
    exit 1
fi

echo "Certificates match; updating $PACKAGE in place."
"$ADB" install -r "$APK"
