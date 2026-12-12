#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p build/classes dist
version=$(cat VERSION)
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo 'VERSION 必须使用 主版本.次版本.修订号' >&2; exit 2; }
printf 'Implementation-Version: %s\n' "$version" > build/version.mf
cp VERSION build/desk-pup-version.txt
# Dependencies are pinned by SHA-256, both on first download and when reused from build/.
fetch() {
  local file=$1 hash=$2 url=$3
  if [[ ! -s "build/$file" ]]; then
    curl -fL --retry 3 "$url" -o "build/$file.part"
    mv "build/$file.part" "build/$file"
  fi
  printf '%s  %s\n' "$hash" "build/$file" | shasum -a 256 -c --status - || { echo "依赖校验失败：build/$file，请删除后重新构建" >&2; exit 3; }
}
maven=https://repo.maven.apache.org/maven2
fetch gson.jar 57928d6e5a6edeb2abd3770a8f95ba44dce45f3b23b7a9dc2b309c581552a78b "$maven/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar"
fetch jna.jar 3f5233589a799eb66dc2969afa3433fb56859d3d787c58b9bc7dd9e86f0a250c "$maven/net/java/dev/jna/jna/5.16.0/jna-5.16.0.jar"
fetch hook.jar 2c7904423bc680af02d9ea9557ae233c35199e302d072773a9d0304b568acd41 "$maven/com/github/kwhat/jnativehook/2.2.2/jnativehook-2.2.2.jar"
javac --release 17 -encoding UTF-8 -cp "build/gson.jar:build/jna.jar:build/hook.jar" -d build/classes src/*.java
(cd build/classes && jar xf ../hook.jar && jar xf ../jna.jar && jar xf ../gson.jar && rm -f module-info.class)
jar --create --file build/desk-pup.jar --main-class Pup --manifest build/version.mf -C build desk-pup-version.txt -C build/classes . -C assets release-key.der -C assets desk-pup-icon.png -C assets dog.properties -C assets dog-chestnut.properties -C assets dog-sesame.properties -C assets village-trail.png -C assets journeys -C assets meals.tsv -C assets status.html -C assets terrier-parts.png -C assets sesame-parts.png -C assets chestnut-parts.png -C assets mail-paper.jpg -C assets cabin-window.jpg -C assets finder-home.jpg -C assets finder-home.applescript -C assets i18n
