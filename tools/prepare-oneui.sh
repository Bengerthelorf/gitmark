#!/usr/bin/env bash
# Prepare the exact upstream SESL 8 revisions used by the source build.
set -euo pipefail

cd "$(dirname "$0")/.."
mkdir -p .oneui
checkout() {
    local folder=".oneui/$1" repo="$2" revision="$3"
    if [[ -e "$folder" ]]; then
        if [[ -d "$folder/.git" && "$(git -C "$folder" rev-parse HEAD)" == "$revision" ]]; then
            printf '%s already at %s\n' "$folder" "$revision"
            return
        fi
        echo "Existing $folder isn't the expected revision. Move it aside before retrying." >&2
        exit 1
    fi

    local temp
    temp="$(mktemp -d "$folder.XXXXXXXX")"
    git -C "$temp" init --quiet
    git -C "$temp" remote add origin "https://github.com/tribalfs/$repo.git"
    git -C "$temp" fetch --depth=1 --no-tags origin "$revision"
    git -C "$temp" checkout --quiet --detach "$revision"
    mv "$temp" "$folder"
}

checkout androidx sesl-androidx 1b28636ae7960b1a7a159b98a91359364f87c16f
checkout material sesl-material-components-android b6cb4f4cd44b39d877a7507d104690c7808a0706
checkout design oneui-design 1befedd193025f2271f741e10fd12bc0f101b17e
