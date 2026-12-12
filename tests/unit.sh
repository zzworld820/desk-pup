#!/usr/bin/env bash
# Headless unit tests that need neither multicast networking nor a real desktop.
# Usage: tests/unit.sh            (builds first)
#        SKIP_BUILD=1 tests/unit.sh
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ "${SKIP_BUILD:-0}" != 1 ]]; then scripts/build.sh; fi
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes"
tests=(CloudRelayTest CompanionshipTest DayTransitionTest DesktopEdgesTest DesktopRaceTest DesktopScenesTest JourneyTest WalkPartyTest FriendVisitTest I18nTest LanMailRetryTest LanServerTest MacFinderHomeTest MealMemoryTest PetRosterTest RescueDogArtTest SocialReleaseTest WorkdayRhythmTest)
sources=()
for name in "${tests[@]}"; do sources+=("tests/$name.java"); done
javac -encoding UTF-8 -cp build/desk-pup.jar -d "$work/classes" "${sources[@]}"
failed=0
for name in "${tests[@]}"; do
    home="$work/home-$name"
    mkdir -p "$home"
    if java -Djava.awt.headless=true -Ddesk.home="$home" -cp "build/desk-pup.jar:$work/classes" "$name" >"$work/$name.log" 2>&1; then
        echo "PASS $name"
    else
        echo "FAIL $name"
        sed 's/^/    /' "$work/$name.log"
        failed=1
    fi
done
exit "$failed"
