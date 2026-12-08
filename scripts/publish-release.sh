#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
repo=$1
tag=$2
commit=$3
mode=$4
notes=$5
version=$(cat VERSION)
assets=("DeskPup-v$version.jar" "DeskPup-Windows-x64-v$version.exe"
        "DeskPup-macOS-arm64-v$version.dmg" "DeskPup-Linux-amd64-v$version.deb" SHA256SUMS.txt)
if [[ -f "dist/release/DeskPup-v$version.pup" ]]; then assets+=("DeskPup-v$version.pup"); fi
files=()
for asset in "${assets[@]}"; do files+=("dist/release/$asset"); done
(cd dist/release && shasum -a 256 -c SHA256SUMS.txt)
if [[ $mode == stable ]]; then
  flags=(--latest)
  title="工位小狗 $tag"
elif [[ $mode == preview ]]; then
  flags=(--prerelease --latest=false)
  title="工位小狗 v$version · ${commit:0:7}"
else
  exit 2
fi

if draft=$(gh release view "$tag" -R "$repo" --json isDraft --jq .isDraft 2>/dev/null); then
  if [[ $draft == false ]]; then
    test "$(gh api "repos/$repo/commits/$tag" --jq .sha)" = "$commit"
    gh release view "$tag" -R "$repo" --json url --jq .url
    exit 0
  fi
  test "$(gh release view "$tag" -R "$repo" --json targetCommitish --jq .targetCommitish)" = "$commit"
else
  gh release create "$tag" -R "$repo" --draft --target "$commit" \
    --title "$title" --notes-file "$notes" "${flags[@]}"
fi
gh release upload "$tag" -R "$repo" --clobber "${files[@]}"
release_id=$(gh release view "$tag" -R "$repo" --json databaseId --jq .databaseId)
asset_list=$(mktemp)
trap 'rm -f "$asset_list"' EXIT
gh api "repos/$repo/releases/$release_id/assets?per_page=100" > "$asset_list"
python3 - "$asset_list" "${files[@]}" <<'PY'
import hashlib
import json
from pathlib import Path
import sys

assets = {row["name"]: row for row in json.loads(Path(sys.argv[1]).read_text())}
for file in map(Path, sys.argv[2:]):
    asset = assets[file.name]
    digest = hashlib.sha256(file.read_bytes()).hexdigest()
    if (asset["state"] != "uploaded" or asset["size"] != file.stat().st_size
            or asset["digest"] != "sha256:" + digest):
        raise SystemExit(f"Release verification failed for {file.name}")
    print(f"Verified {file.name}")
PY
gh release edit "$tag" -R "$repo" --draft=false "${flags[@]}"
test "$(gh api "repos/$repo/commits/$tag" --jq .sha)" = "$commit"
gh release view "$tag" -R "$repo" --json url,isDraft,assets --jq '{url,isDraft,assets:[.assets[].name]}'
