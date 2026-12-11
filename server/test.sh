#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
./build.sh
if [[ ! -s ../build/desk-pup.jar ]]; then
  (cd .. && ./scripts/build.sh)
fi

mkdir -p build/test-classes
rm -rf build/test-classes/*
javac --release 21 -encoding UTF-8 \
  -cp "../build/desk-pup.jar:build/desk-pup-server.jar:build/lib/gson.jar:build/lib/sqlite-jdbc.jar" \
  -d build/test-classes \
  tests/ServerEndToEndTest.java

java -cp "build/test-classes:../build/desk-pup.jar:build/desk-pup-server.jar:build/lib/gson.jar:build/lib/sqlite-jdbc.jar:build/lib/slf4j-api.jar:build/lib/slf4j-nop.jar" \
  ServerEndToEndTest
