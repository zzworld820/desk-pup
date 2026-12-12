#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
counter=$(sed -n 's/.*BASE_VERSION = \([0-9]*\);/\1/p' src/PetUpdates.java)
[[ $counter =~ ^[1-9][0-9]*$ ]]
curl --fail --silent --show-error --retry 3 --max-time 120 --max-filesize 33554512 \
  "https://deskpup.life/api/v1/updates/$counter.pup" -o build/release.pup
javac --release 17 -cp build/desk-pup.jar -d build scripts/SeedInstaller.java
java -cp build:build/desk-pup.jar SeedInstaller build/release.pup build/verified.jar
mv build/verified.jar build/desk-pup.jar
