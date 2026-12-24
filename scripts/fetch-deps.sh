#!/usr/bin/env bash
# Fetches slimmed module dependencies: mihomo (android-arm64-v8), geoip-lite.metadb (~400 KB),
# and offline FlDash dist (without source maps). geosite.dat is omitted to save ~4.4 MB and
# downloaded automatically by mihomo only if a user config actually uses GEOSITE rules.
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
  if [ -n "${GH_TOKEN:-}" ]; then
    REL_JSON="$(curl -fsSL --retry 3 -H "Authorization: Bearer ${GH_TOKEN}" "https://api.github.com/repos/MetaCubeX/mihomo/releases/latest")"
  else
    REL_JSON="$(curl -fsSL --retry 3 "https://api.github.com/repos/MetaCubeX/mihomo/releases/latest")"
  fi
  VERSION="$(printf '%s' "$REL_JSON" | sed -n 's/.*"tag_name":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
fi
[ -n "$VERSION" ] || VERSION="v1.19.35"

echo "==> mihomo ${VERSION}"
curl -fL --retry 3 -o "$TMP/mihomo.gz" \
  "$(gh_url "https://github.com/MetaCubeX/mihomo/releases/download/${VERSION}/mihomo-android-arm64-v8-${VERSION}.gz")"
mkdir -p "$ROOT/module/bin" "$ROOT/module/geo" "$ROOT/module/ui/fldash"
gunzip -c "$TMP/mihomo.gz" > "$ROOT/module/bin/mihomo"
chmod 755 "$ROOT/module/bin/mihomo"
printf '%s\n' "${VERSION#v}" > "$ROOT/module/core.version"

echo "==> geoip-lite.metadb (slim offline geoip)"
rm -f "$ROOT/module/geo/geosite.dat"
curl -fL --retry 3 -o "$ROOT/module/geo/geoip.metadb" \
  "$(gh_url "https://github.com/MetaCubeX/meta-rules-dat/releases/download/latest/geoip-lite.metadb")"

echo "==> offline FlDash"
curl -fL --retry 3 -o "$TMP/fldash.zip" \
  "$(gh_url "https://github.com/Nimbly8836/FlDash/releases/latest/download/dist.zip")"
mkdir -p "$TMP/fldash_extract"
unzip -qo "$TMP/fldash.zip" -d "$TMP/fldash_extract"
rm -rf "$ROOT/module/ui/fldash" "$ROOT/module/ui/zashboard"
mkdir -p "$ROOT/module/ui/fldash"
if [ -f "$TMP/fldash_extract/dist/index.html" ]; then
  cp -a "$TMP/fldash_extract/dist/." "$ROOT/module/ui/fldash/"
elif [ -f "$TMP/fldash_extract/index.html" ]; then
  cp -a "$TMP/fldash_extract/." "$ROOT/module/ui/fldash/"
else
  echo "error: FlDash dist.zip layout not recognized" >&2
  ls -la "$TMP/fldash_extract" >&2
  exit 1
fi
# Strip sourcemaps & redundant metadata to minimize module zip size
find "$ROOT/module/ui/fldash" -type f \( -name '*.map' -o -name '.DS_Store' -o -name 'LICENSE*' -o -name '*.txt' \) -delete 2>/dev/null || true

echo "done: mihomo ${VERSION} ($(du -h "$ROOT/module/bin/mihomo" | cut -f1)), geoip-lite ($(du -h "$ROOT/module/geo/geoip.metadb" | cut -f1)) + FlDash ($(du -sh "$ROOT/module/ui/fldash" | cut -f1)) ready"
