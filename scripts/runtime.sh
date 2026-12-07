#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "$1" in
linux) archive=linux-x64.tgz; upstream=OpenJDK21U-jre_x64_linux_hotspot_21.0.13.1_2.tar.gz; hash=18f44fab9065217f3ba61d0eef8a7b5f3c3713aa7293001b0d4ac10ede3850f0;;
windows) archive=win.zip; upstream=OpenJDK21U-jre_x64_windows_hotspot_21.0.13.1_2.zip; hash=e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1;;
mac) archive=mac.tgz; upstream=OpenJDK21U-jre_aarch64_mac_hotspot_21.0.13.1_2.tar.gz; hash=848feb1906c7de79de4f8391636042193fbd46eff86e26299506c4656f62c260;;
*) exit 2;;
esac
mkdir -p build
cd build
if [[ ! -e "$archive" ]]; then
 curl --fail --location --retry 3 "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/$upstream" -o "$archive.part"
 mv "$archive.part" "$archive"
fi
printf '%s  %s\n' "$hash" "$archive" | shasum -a 256 -c -
