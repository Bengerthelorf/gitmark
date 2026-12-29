#!/usr/bin/env bash
# Optional. Record a public repository for rendering GitMark's review screens.
# Tests without these recordings use the small offline examples in UiTest.
set -euo pipefail
cd "$(dirname "$0")/.."
dest="${1:-$PWD/build/preview}"
mkdir -p "$dest/avatars"
repo=Bengerthelorf/pikpak-droid
api="https://api.github.com/repos/$repo"
get() { curl --fail --show-error --silent --location --retry 2 "$1" --output "$dest/$2"; }
get "$api" repo.json
get "$api/branches?per_page=100&page=1" branches.json
revision="$(python3 - "$dest/branches.json" <<'PY'
import json, sys
with open(sys.argv[1]) as f:
    print(next(item["commit"]["sha"] for item in json.load(f) if item["name"] == "master"))
PY
)"
get "$api/contents?ref=$revision" root.json
get "$api/contents/docs?ref=$revision" docs.json
get "$api/git/trees/$revision?recursive=1" files.json

if [[ ! -e "$dest/data" ]]; then
    git init -q "$dest/data"
    git -C "$dest/data" remote add origin "https://github.com/$repo.git"
fi
if [[ "$(git -C "$dest/data" remote get-url origin)" != "https://github.com/$repo.git" ]] ||
    [[ -n "$(git -C "$dest/data" status --short)" ]]; then
    echo "Use a new preview directory. $dest/data already contains other files or changes." >&2
    exit 1
fi
git -C "$dest/data" fetch --quiet --no-tags --depth=1 origin "$revision"
git -C "$dest/data" checkout --quiet --detach "$revision"
for id in 14101776 6154722 6128107 9919 92011459; do
    get "https://avatars.githubusercontent.com/u/$id?size=96" "avatars/$id.png"
done
printf 'Preview fixtures from %s at %s are ready in %s\n' "$repo" "$revision" "$dest"
