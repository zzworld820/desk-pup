#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ "${SKIP_BUILD:-0}" != 1 ]]; then scripts/build.sh; fi
version=$(cat VERSION)
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo 'VERSION 必须使用 主版本.次版本.修订号' >&2; exit 2; }
copy_app() {
 cp build/desk-pup.jar "$1/"
 if [[ -n "${DESK_PUP_RELEASE_BUNDLE:-}" ]]; then
   cp "$DESK_PUP_RELEASE_BUNDLE" "$1/release.pup"
 elif [[ -f "$1/release.pup" ]]; then
   rm "$1/release.pup"
 fi
}
case "${1:-}" in
linux)
 root=build/debian
 mkdir -p "$root"/{DEBIAN,opt/desk-pup,usr/bin,usr/share/applications}
 if [[ ! -d "$root/opt/desk-pup/runtime" ]]; then
  if [[ $(uname -s) == Linux && $(uname -m) == x86_64 ]]; then
   jlink --add-modules java.desktop,java.net.http,jdk.httpserver,jdk.crypto.ec,jdk.localedata --strip-debug --no-header-files --no-man-pages --output "$root/opt/desk-pup/runtime"
  else
   scripts/runtime.sh linux
   runtime=$(mktemp -d "$root/opt/desk-pup/runtime.XXXXXX")
   tar -xzf build/linux-x64.tgz -C "$runtime" --strip-components=1
   mv "$runtime" "$root/opt/desk-pup/runtime"
  fi
 fi
 copy_app "$root/opt/desk-pup"
 printf '#!/bin/sh\nexec /opt/desk-pup/runtime/bin/java -jar /opt/desk-pup/desk-pup.jar "$@"\n' > "$root/usr/bin/desk-pup"
 chmod +x "$root/usr/bin/desk-pup"
 printf '[Desktop Entry]\nType=Application\nName=Desk Pup\nName[zh_CN]=工位小狗\nExec=desk-pup\nCategories=Game;\n' > "$root/usr/share/applications/desk-pup.desktop"
 printf 'Package: desk-pup\nVersion: %s\nArchitecture: amd64\nMaintainer: Desk Pup Team\nDepends: libc6, libx11-6, libxext6, libxi6, libxrender1, libxtst6, libfreetype6, fontconfig\nDescription: Animated desktop dog companion\n' "$version" > "$root/DEBIAN/control"
 dpkg-deb --root-owner-group -Zgzip --build "$root" dist/DeskPup-Linux-amd64.deb;;
windows)
 scripts/runtime.sh windows
 mkdir -p build/windows
 if [ ! -d build/windows/runtime ]; then unzip -qo build/win.zip -d build/windows; mv build/windows/jdk-*-jre build/windows/runtime; fi
 copy_app build/windows
 "${MAKENSIS:-makensis}" scripts/launcher.nsi
 "${MAKENSIS:-makensis}" "-DPRODUCT_VERSION=$version" scripts/installer.nsi;;
mac)
 scripts/runtime.sh mac
 app="build/mac/Desk Pup.app/Contents"
 mkdir -p "$app"/{MacOS,Resources}
 if [ ! -d "$app/Resources/runtime" ]; then mkdir -p build/mac-runtime; tar xzf build/mac.tgz -C build/mac-runtime; mv build/mac-runtime/jdk-*-jre/Contents/Home "$app/Resources/runtime"; fi
 copy_app "$app/Resources"
 cp assets/desk-pup.icns "$app/Resources/DeskPup.icns"
 cat > "$app/MacOS/DeskPup" <<'LAUNCH'
#!/bin/sh
cd "$(dirname "$0")/../Resources" || exit 1
exec ./runtime/bin/java -Xdock:name="Desk Pup" -Xdock:icon=DeskPup.icns -jar desk-pup.jar
LAUNCH
 chmod +x "$app/MacOS/DeskPup"
 cat > "$app/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict><key>CFBundleExecutable</key><string>DeskPup</string><key>CFBundleIdentifier</key><string>local.deskpup.pet</string><key>CFBundleName</key><string>Desk Pup</string><key>CFBundleIconFile</key><string>DeskPup</string><key>CFBundlePackageType</key><string>APPL</string><key>CFBundleVersion</key><string>$version</string><key>CFBundleShortVersionString</key><string>$version</string><key>NSAppleEventsUsageDescription</key><string>工位小狗需要访达权限，为自己的小屋设置背景并读取小屋窗口边界。</string></dict></plist>
PLIST
 ln -sfn /Applications build/mac/Applications
 if command -v hdiutil >/dev/null; then hdiutil create -ov -srcfolder build/mac -format UDZO dist/DeskPup-macOS-arm64.dmg; else
 "${GENISOIMAGE:-genisoimage}" -quiet -R -J -V 'Desk Pup' -o build/mac.iso build/mac
 "${DMG:-dmg}" dmg build/mac.iso dist/DeskPup-macOS-arm64.dmg > build/dmg-build.log; fi;;
*) echo 'Usage: scripts/package.sh linux|windows|mac' >&2; exit 2;;
esac
