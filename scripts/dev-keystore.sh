#!/usr/bin/env bash
# Semantic Photo Search
# Copyright (C) 2026 aymanmh
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Create the pinned development signing keystore if it does not exist.
# The debug and benchmark APKs are signed with this file. Android only updates
# an installed app with an APK signed by the same certificate, and an uninstall
# deletes the benchmark index and model, so keep a backup of this file.

set -euo pipefail

KEYSTORE="${1:-${SPS_DEBUG_STORE_FILE:-$HOME/keys/semantic-photo-search-debug.keystore}}"
PASSWORD="android"
ALIAS="androiddebugkey"

if [[ -e "$KEYSTORE" ]]; then
    echo "Dev keystore already exists, leaving it untouched: $KEYSTORE"
else
    if ! command -v keytool >/dev/null 2>&1; then
        echo "keytool not found; install a JDK or put keytool on PATH" >&2
        exit 1
    fi
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -v \
        -keystore "$KEYSTORE" \
        -storetype PKCS12 \
        -alias "$ALIAS" \
        -storepass "$PASSWORD" \
        -keypass "$PASSWORD" \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US"
    chmod 600 "$KEYSTORE"
    echo "Created: $KEYSTORE"
fi

keytool -list -v -keystore "$KEYSTORE" -storepass "$PASSWORD" -alias "$ALIAS" |
    grep -E 'Alias name|SHA256:'
