#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p build/classes dist
test -s build/gson.jar || curl -fL https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar -o build/gson.jar
test -s build/jna.jar || curl -fL https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.16.0/jna-5.16.0.jar -o build/jna.jar
test -s build/hook.jar || curl -fL https://repo.maven.apache.org/maven2/com/github/kwhat/jnativehook/2.2.2/jnativehook-2.2.2.jar -o build/hook.jar
javac --release 17 -encoding UTF-8 -cp "build/gson.jar:build/jna.jar:build/hook.jar" -d build/classes src/*.java
(cd build/classes && jar xf ../hook.jar && jar xf ../jna.jar && jar xf ../gson.jar && rm -f module-info.class)
jar --create --file build/desk-pup.jar --main-class Pup -C build/classes . -C assets release-key.der -C assets dog.properties -C assets meals.tsv -C assets status.html -C assets terrier-parts.png
