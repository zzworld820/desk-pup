#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build/classes build/lib

fetch() {
  local file=$1 hash=$2 url=$3
  if [[ ! -s "build/lib/$file" ]]; then
    curl -fL --retry 3 "$url" -o "build/lib/$file.part"
    mv "build/lib/$file.part" "build/lib/$file"
  fi
  printf '%s  %s\n' "$hash" "build/lib/$file" | shasum -a 256 -c --status - || {
    echo "依赖校验失败：build/lib/$file，请删除后重新构建" >&2
    exit 3
  }
}

maven=https://repo.maven.apache.org/maven2
fetch gson.jar        57928d6e5a6edeb2abd3770a8f95ba44dce45f3b23b7a9dc2b309c581552a78b "$maven/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar"
fetch sqlite-jdbc.jar 4a4832720a65eaf7f4d6fd7ede52087b994dc5633c076f9e994dc0c8b4b0b4fa "$maven/org/xerial/sqlite-jdbc/3.46.1.3/sqlite-jdbc-3.46.1.3.jar"
fetch slf4j-api.jar   a12578dde1ba00bd9b816d388a0b879928d00bab3c83c240f7013bf4196c579a "$maven/org/slf4j/slf4j-api/2.0.16/slf4j-api-2.0.16.jar"
fetch slf4j-nop.jar   deca6c04ed35515a0a911fa44c0e836bee92c0c59d2e8fa9bab8ffbc464a9ba7 "$maven/org/slf4j/slf4j-nop/2.0.16/slf4j-nop-2.0.16.jar"

rm -rf build/classes/*
javac --release 21 -encoding UTF-8 -cp "build/lib/gson.jar:build/lib/sqlite-jdbc.jar" -d build/classes src/*.java
cp web/forest-trail.png build/classes/forest-trail.png
cp -R web/travel build/classes/travel
cp web/site.html build/classes/site.html
cp web/admin.html build/classes/admin.html
cp web/pets/terrier-anim.png build/classes/terrier-anim.png
cp web/pets/chestnut-anim.png build/classes/chestnut-anim.png
cp web/pets/sesame-anim.png build/classes/sesame-anim.png
cp ../assets/release-key.der build/classes/release-key.der
cp ../assets/desk-pup-icon.png build/classes/desk-pup-icon.png
cp ../assets/cabin-window.jpg build/classes/cabin-window.jpg

jar --create --file build/desk-pup-server.jar --main-class RelayServer -C build/classes .
echo "Built server/build/desk-pup-server.jar"
