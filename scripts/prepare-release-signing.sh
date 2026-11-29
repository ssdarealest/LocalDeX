#!/usr/bin/env bash
set -euo pipefail

configured=0
for name in LOCALDEX_KEYSTORE_BASE64 LOCALDEX_KEYSTORE_PASSWORD LOCALDEX_KEY_ALIAS LOCALDEX_KEY_PASSWORD; do
  if [[ -n "${!name:-}" ]]; then configured=$((configured + 1)); fi
done

if ((configured == 0)); then
  if [[ "${REQUIRE_RELEASE_SIGNING:-false}" == "true" ]]; then
    printf '%s\n' 'Release signing credentials are required for publication.' >&2
    exit 1
  fi
  printf 'configured=false\n' >> "${GITHUB_OUTPUT:?GITHUB_OUTPUT is required}"
  exit 0
fi
if ((configured != 4)); then
  printf '%s\n' 'Incomplete release signing configuration: supply all four LOCALDEX signing secrets.' >&2
  exit 1
fi

: "${GITHUB_OUTPUT:?GITHUB_OUTPUT is required}"
keystore="${RUNNER_TEMP:?RUNNER_TEMP is required}/localdex-release.jks"
umask 077
: > "$keystore"
chmod 600 "$keystore"
if ! printf '%s' "$LOCALDEX_KEYSTORE_BASE64" | base64 --decode > "$keystore"; then
  rm -f -- "$keystore"
  printf '%s\n' 'Invalid base64 keystore.' >&2
  exit 1
fi
if [[ ! -s "$keystore" ]]; then
  rm -f -- "$keystore"
  printf '%s\n' 'Invalid base64 keystore: empty file.' >&2
  exit 1
fi
printf 'configured=true\nkeystore_path=%s\n' "$keystore" >> "$GITHUB_OUTPUT"
