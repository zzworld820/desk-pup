#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/build.sh
work=$(mktemp -d)
sender=""
receiver=""
cleanup() {
    if [[ -n $sender ]]; then kill "$sender" 2>/dev/null || true; fi
    if [[ -n $receiver ]]; then kill "$receiver" 2>/dev/null || true; fi
    rm -rf "$work"
}
trap cleanup EXIT
mkdir -p "$work"/{classes,sender,receiver,crypto}
javac -cp build/desk-pup.jar -d "$work/classes" tests/MailTest.java
java -Djava.awt.headless=true -Ddesk.home="$work/crypto" -cp "$work/classes:build/desk-pup.jar" MailTest crypto
java -Djava.awt.headless=true -Ddesk.home="$work/sender" -cp "$work/classes:build/desk-pup.jar" MailTest queue
java -Djava.awt.headless=true -Ddesk.home="$work/sender" -cp "$work/classes:build/desk-pup.jar" MailTest sender & sender=$!
for ((i=0;i<140;i++)); do [[ -f "$work/sender/waiting" ]] && break; sleep .1; done
[[ -f "$work/sender/waiting" ]]
java -Djava.awt.headless=true -Ddesk.home="$work/receiver" -cp "$work/classes:build/desk-pup.jar" MailTest receiver & receiver=$!
wait "$sender"; sender=""
wait "$receiver"; receiver=""
echo 'PASS: offline queue across restart, social off, automatic delivery, receipt and duplicate handling, encrypted frames'
