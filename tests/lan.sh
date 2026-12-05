#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/build.sh
tmp=$(mktemp -d)
seed=""
trap 'if [[ -n $seed ]]; then kill "$seed" 2>/dev/null || true; fi; rm -rf "$tmp"' EXIT
mkdir -p "$tmp/classes" "$tmp/seed/updates" "$tmp/client"
openssl genpkey -algorithm ED25519 -out "$tmp/key.pem"
openssl pkey -in "$tmp/key.pem" -pubout -outform DER -out "$tmp/classes/release-key.der"
export DESK_PUP_SIGNING_KEY="$tmp/key.pem"
javac -cp build/desk-pup.jar -d "$tmp/classes" tests/NetworkTest.java
read -r next_app newest_app < <(java -cp "$tmp/classes:build/desk-pup.jar" NetworkTest versions)
printf 'art=classic\ncoat=#223344\n' > "$tmp/style"
scripts/sign-update.sh STYLE 3 "$tmp/style" "$tmp/seed/updates/STYLE.pup"
scripts/sign-update.sh APP "$next_app" build/desk-pup.jar "$tmp/seed/updates/APP.pup"
printf 'art=classic\ncoat=#B16B49\n' > "$tmp/newer-style"
scripts/sign-update.sh STYLE 4 "$tmp/newer-style" "$tmp/seed/newer-style.pup"
scripts/sign-update.sh APP "$newest_app" build/desk-pup.jar "$tmp/seed/newer-app.pup"
run() { java -Djava.awt.headless=true -Ddesk.home="$tmp/$1" -cp "$tmp/classes:build/desk-pup.jar" NetworkTest "$1"; }
mkdir "$tmp/drop"
cp "$tmp/seed/updates/STYLE.pup" "$tmp/drop/形象.PUP"
cp "$tmp/seed/updates/APP.pup" "$tmp/drop/新本领.pup"
run drop
run seed & seed=$!
for ((i=0;i<150;i++)); do [[ -f "$tmp/seed/ready" ]] && break; sleep .1; done
[[ -f "$tmp/seed/ready" ]]
run client
touch "$tmp/seed/finish"
wait "$seed"; seed=""
mkdir -p "$tmp/probe" "$tmp/restart"
cat > "$tmp/probe/Pup.java" <<JAVA
import java.nio.file.*;
public class Pup {
    public static void main(String[] args) throws Exception {
        String version=System.getProperty("desk.app.version");
        if(version.equals("$newest_app"))System.exit(1);
        Files.writeString(Path.of(System.getProperty("desk.home"),"started"),version);
    }
}
JAVA
javac -d "$tmp/probe" "$tmp/probe/Pup.java"
jar --create --file "$tmp/probe.jar" --main-class Pup -C "$tmp/probe" Pup.class
scripts/sign-update.sh APP "$next_app" "$tmp/probe.jar" "$tmp/restart/works.pup"
scripts/sign-update.sh APP "$newest_app" "$tmp/probe.jar" "$tmp/restart/fails.pup"
run restart
echo 'PASS: LAN discovery, privacy, updates with both social switches off, drag-and-drop, staging and rollback'
