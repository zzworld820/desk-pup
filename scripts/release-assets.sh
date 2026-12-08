#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $(uname -s) != Darwin || $(uname -m) != arm64 ]]; then
  echo '完整发行包需要 Apple Silicon macOS 构建机。' >&2
  exit 1
fi
export PATH="$(brew --prefix gnu-tar)/libexec/gnubin:$PATH"
version=$(cat VERSION)
bash scripts/build.sh
if [[ -n "${DESK_PUP_SIGNING_KEY:-}" ]]; then
  counter=$(sed -n 's/.*BASE_VERSION = \([0-9]*\);/\1/p' src/PetUpdates.java)
  export DESK_PUP_RELEASE_BUNDLE="$PWD/dist/DeskPup-v$version.pup"
  bash scripts/sign-update.sh APP "$counter" build/desk-pup.jar "$DESK_PUP_RELEASE_BUNDLE"
fi
for target in windows mac linux; do
  SKIP_BUILD=1 bash scripts/package.sh "$target"
done
mkdir -p dist/release
cp build/desk-pup.jar "dist/release/DeskPup-v$version.jar"
cp dist/DeskPup-Windows-x64.exe "dist/release/DeskPup-Windows-x64-v$version.exe"
cp dist/DeskPup-macOS-arm64.dmg "dist/release/DeskPup-macOS-arm64-v$version.dmg"
cp dist/DeskPup-Linux-amd64.deb "dist/release/DeskPup-Linux-amd64-v$version.deb"
if [[ -n "${DESK_PUP_RELEASE_BUNDLE:-}" ]]; then cp "$DESK_PUP_RELEASE_BUNDLE" "dist/release/DeskPup-v$version.pup"; fi
(cd dist/release
 shasum -a 256 "DeskPup-v$version.jar" "DeskPup-Windows-x64-v$version.exe" \
   "DeskPup-macOS-arm64-v$version.dmg" "DeskPup-Linux-amd64-v$version.deb" > SHA256SUMS.txt
 if [[ -n "${DESK_PUP_RELEASE_BUNDLE:-}" ]]; then shasum -a 256 "DeskPup-v$version.pup" >> SHA256SUMS.txt; fi
 shasum -a 256 -c SHA256SUMS.txt)
