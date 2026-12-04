#!/usr/bin/env bash
# sign-update.sh STYLE|APP VERSION INPUT OUTPUT
set -eu
kind=${1:?}; version=${2:?}; source=${3:?}; output=${4:?}
case "$kind" in APP|STYLE) ;; *) exit 2;; esac
[[ $version =~ ^[1-9][0-9]{0,8}$ ]] || exit 2
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
printf '%-5s %09d\n' "$kind" "$version" > "$tmp/body"
cat "$source" >> "$tmp/body"
openssl pkeyutl -sign -rawin -inkey "${DESK_PUP_SIGNING_KEY:-$HOME/.local/share/desk-pup-release/signing.pem}" -in "$tmp/body" -out "$tmp/signature"
cat "$tmp/signature" "$tmp/body" > "$tmp/bundle"
install -m 644 "$tmp/bundle" "$output"
