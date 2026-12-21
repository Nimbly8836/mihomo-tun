#!/usr/bin/env bash
# Fetches mihomo (android-arm64-v8), geoip.metadb, geosite.dat, and offline Zashboard dist.
# Usage: bash scripts/fetch-deps.sh [mihomo-tag]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MIRROR="${MIRROR:-}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

gh_url() {
  if [ -n "$MIRROR" ]; then
    printf '%s%s' "$MIRROR" "$1"
  else
    printf '%s' "$1"
  fi
}

VERSION="${1:-}"
if [ -z "$VERSION" ]; then
  echo "==> resolving latest mihomo release"
  REL_JSON="$(curl -fsSL --retry 3 "https://api.github.com/repos/MetaCubeX/mihomo/releases/latest")"
  VERSION="$(printf '%s' "$REL_JSON" | sed -n 's/.*"tag_name":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
fi
[ -n "$VERSION" ] || VERSION="v1.19.35"

echo "==> mihomo ${VERSION}"
curl -fL --retry 3 -o "$TMP/mihomo.gz" \
  "$(gh_url "https://github.com/MetaCubeX/mihomo/releases/download/${VERSION}/mihomo-android-arm64-v8-${VERSION}.gz")"
mkdir -p "$ROOT/module/bin" "$ROOT/module/geo" "$ROOT/module/ui/zashboard"
gunzip -c "$TMP/mihomo.gz" > "$ROOT/module/bin/mihomo"
chmod 755 "$ROOT/module/bin/mihomo"
printf '%s\n' "${VERSION#v}" > "$ROOT/module/core.version"

echo "==> geo databases"
for f in geoip.metadb geosite.dat; do
  curl -fL --retry 3 -o "$ROOT/module/geo/$f" \
    "$(gh_url "https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest/$f")"
done

echo "==> offline zashboard"
curl -fL --retry 3 -o "$TMP/zashboard.zip" \
  "$(gh_url "https://github.com/Zephyruso/zashboard/releases/latest/download/dist.zip")"
mkdir -p "$TMP/zash_extract"
unzip -qo "$TMP/zashboard.zip" -d "$TMP/zash_extract"
rm -rf "$ROOT/module/ui/zashboard"
mkdir -p "$ROOT/module/ui/zashboard"
if [ -f "$TMP/zash_extract/dist/index.html" ]; then
  cp -a "$TMP/zash_extract/dist/." "$ROOT/module/ui/zashboard/"
elif [ -f "$TMP/zash_extract/index.html" ]; then
  cp -a "$TMP/zash_extract/." "$ROOT/module/ui/zashboard/"
else
  echo "error: zashboard dist.zip layout not recognized" >&2
  ls -la "$TMP/zash_extract" >&2
  exit 1
fi

echo "done: mihomo ${VERSION} ($(du -h "$ROOT/module/bin/mihomo" | cut -f1)), geo + zashboard ready"
