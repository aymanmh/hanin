#!/usr/bin/env bash
# Hanin
# Copyright (C) 2026 aymanmh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Build, verify, tag and publish a release. Stops at the first failure; the tag is created
# only after the signed APK exists and apksigner accepted it.
#
# Usage: scripts/release.sh X.Y.Z
#
# The version is passed to Gradle because the tag cannot exist before the build: normal builds
# read the latest vX.Y.Z tag, but this script tags the commit only after assembleRelease succeeded.

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

die() {
    echo "error: $*" >&2
    exit 1
}

usage() {
    echo "usage: scripts/release.sh X.Y.Z" >&2
    exit 1
}

VERSION="${1:-}"
[[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || usage
TAG="v$VERSION"
IFS=. read -r MAJOR MINOR PATCH <<<"$VERSION"
VERSION_CODE=$((MAJOR * 10000 + MINOR * 100 + PATCH))

for tool in git gh sha256sum; do
    command -v "$tool" >/dev/null 2>&1 || die "$tool not found"
done

# Fail before the build if the release cannot be published. Building first would leave
# a local tag and overwritten dist/ files behind when the push or gh call fails.
if ! git remote get-url origin >/dev/null 2>&1; then
    die "no origin remote; create https://github.com/aymanmh/hanin and run: git remote add origin https://github.com/aymanmh/hanin.git"
fi

if ! gh auth status >/dev/null 2>&1; then
    die "gh is not authenticated; run: gh auth login"
fi

if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then
    die "tag $TAG already exists"
fi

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

# Fail early if the SPS_RELEASE_* properties are missing, instead of publishing an unsigned APK.
./gradlew -q :app:checkReleaseSigning

./gradlew check
./gradlew :app:assembleRelease \
    -Psps.versionName="$VERSION" \
    -Psps.versionCode="$VERSION_CODE"

APK="app/build/outputs/apk/release/app-release.apk"
[[ -f "$APK" ]] || die "release APK not found: $APK"

"$APKSIGNER" verify --print-certs "$APK"

mkdir -p dist
cp "$APK" dist/hanin.apk
(
    cd dist
    sha256sum hanin.apk >hanin.apk.sha256
)

git tag "$TAG"
git push --tags
gh release create "$TAG" dist/hanin.apk dist/hanin.apk.sha256

echo "Released $TAG"
