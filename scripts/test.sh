#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

echo "==> 1. Shell syntax checks"
for s in module/ctl.sh module/customize.sh module/service.sh module/action.sh module/uninstall.sh module/update_core.sh module/META-INF/com/google/android/update-binary scripts/fetch-deps.sh; do
  sh -n "$s"
  echo "  ok: $s"
done

echo "==> 2. WebUI TypeScript, build & asset checks"
(
  cd webui
  npm run typecheck
)
test -s module/webroot/index.html
grep -q 'mt-theme' module/webroot/index.html
ls module/webroot/assets/*.js >/dev/null
ls module/webroot/assets/*.css >/dev/null
echo "  ok: shadcn/ui WebUI typecheck & built bundle verified"

echo "==> 3. ctl.sh minimal runtime.yaml & per-app UID tests"
TMPDIR="$(mktemp -d)"
trap 'rm -rf "$TMPDIR"' EXIT

SANDBOX="$TMPDIR/box"
mkdir -p "$SANDBOX/data/ui/fldash" "$SANDBOX/run" "$SANDBOX/logs"
echo "<html></html>" > "$SANDBOX/data/ui/fldash/index.html"

cat > "$SANDBOX/data/config.yaml" <<'YAML'
mixed-port: 7897
allow-lan: true
external-controller: "0.0.0.0:9099" # custom port
secret: "my#secret" # comment
routing-mark: 0x2000000
geodata-mode: true
tun:
  enable: false
  stack: system
  device: MetaTun
  auto-route: false
  auto-detect-interface: true
  strict-route: true
dns:
  enable: true
  enhanced-mode: redir-host
rules:
  - DOMAIN-SUFFIX,example.com,DIRECT
  - MATCH,PROXY
YAML

# Patch DIR in a sandboxed copy of ctl.sh and test build_runtime_cfg + parsers
sed "s|DIR=/data/adb/mihomo_tun|DIR=$SANDBOX|" module/ctl.sh > "$SANDBOX/ctl.sh"
ORIG_SHA="$(sha256sum "$SANDBOX/data/config.yaml" | cut -d' ' -f1)"

# Extract functions up to the final case statement
sed '/^case "\$1" in$/,$d' "$SANDBOX/ctl.sh" > "$SANDBOX/lib.sh"

# Test 1: User config with custom tun + bundled FlDash fallback (since user omitted external-ui)
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.yaml"
  refresh_runtime_vars
  [ "$(cfg_port)" = "9099" ]
  [ "$(cfg_secret)" = "my#secret" ]
  [ "$(cfg_tun_device)" = "MetaTun" ]
  [ "$(cfg_routing_mark)" = "33554432" ]
  [ "$(cfg_external_ui)" = "ui/fldash" ]
'
OUT="$SANDBOX/run/runtime.yaml"
grep -q '^mixed-port: 7897$' "$OUT"
grep -q '^geodata-mode: true$' "$OUT"
grep -q '^  enable: true$' "$OUT"
grep -q '^  device: MetaTun$' "$OUT"
grep -q '^  auto-route: true$' "$OUT"
grep -q '^  auto-detect-interface: false$' "$OUT"
grep -q '^  strict-route: true$' "$OUT"
grep -q '^  enhanced-mode: redir-host$' "$OUT"
grep -q '^external-ui: ui/fldash$' "$OUT"
grep -q '^external-ui-url: https://github.com/Nimbly8836/FlDash/releases/latest/download/dist.zip$' "$OUT"
! grep -q 'IP-CIDR6,::/0,REJECT' "$OUT"
! grep -q 'GEOSITE,cn,DIRECT' "$OUT"

# Verify original config.yaml was NEVER modified
AFTER_SHA="$(sha256sum "$SANDBOX/data/config.yaml" | cut -d' ' -f1)"
[ "$ORIG_SHA" = "$AFTER_SHA" ]

# Test 2: Bare user config without tun / controller / routing-mark + per-app whitelist with mock UID resolver
cat > "$SANDBOX/data/config.yaml" <<'YAML'
mixed-port: 7891
external-ui: my-custom-ui
dns:
  enable: true
rules:
  - MATCH,DIRECT
YAML
printf 'whitelist\n' > "$SANDBOX/perapp_mode"
printf 'proxy\n' > "$SANDBOX/tether_mode"
printf 'com.example.a\n' > "$SANDBOX/perapp_packages"

sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  resolve_perapp_uids() { printf "1052\n10256\n"; }
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.yaml"
  refresh_runtime_vars
  [ "$(cfg_port)" = "9090" ]
  [ "$(cfg_tun_device)" = "mihomo0" ]
  [ "$(cfg_routing_mark)" = "16777216" ]
  [ "$(cfg_external_ui)" = "my-custom-ui" ]
'
grep -q '^external-controller: 127.0.0.1:9090$' "$OUT"
grep -q '^routing-mark: 16777216$' "$OUT"
grep -q '^external-ui: my-custom-ui$' "$OUT"
! grep -q '^external-ui: ui/fldash$' "$OUT"
grep -q '^  include-uid:$' "$OUT"
grep -q '^    - 1052$' "$OUT"
grep -q '^    - 10256$' "$OUT"

echo "==> 4. ctl.sh multi-profile & subscription management tests"
NAME_B64="$(printf '自建订阅' | base64 | tr -d '\r\n')"
URL_B64="$(printf 'https://sub.example.dev/custom.yaml' | base64 | tr -d '\r\n')"
UA_B64="$(printf 'mihomo' | base64 | tr -d '\r\n')"
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  profiles_init
  [ "$(active_profile_id)" = "default" ]
  [ -s "'"$SANDBOX"'/profiles/default.yaml" ]

  # Save remote subscription metadata safely
  out="$(profile_save_meta "sub_custom" "remote" "'"$NAME_B64"'" "'"$URL_B64"'" "'"$UA_B64"'" "auto" "24")"
  [ "$out" = "saved:sub_custom" ]
  list="$(profiles_list)"
  printf "%s\n" "$list" | grep -q "^active=default$"
  printf "%s\n" "$list" | grep -q "^id=sub_custom$"
  printf "%s\n" "$list" | grep -q "^name=自建订阅$"
  printf "%s\n" "$list" | grep -q "^url=https://sub.example.dev/custom.yaml$"

  # Reject invalid profile IDs (path traversal guard)
  ! profile_save_meta "../evil" "local" "'"$NAME_B64"'" "" "'"$UA_B64"'" "auto" "0" 2>/dev/null

  # Apply YAML and switch active profile
  printf "mixed-port: 7895\nrules:\n  - MATCH,DIRECT\n" > "'"$SANDBOX"'/profiles/sub_custom.yaml.new"
  out="$(profile_apply_yaml "sub_custom")"
  [ "$out" = "applied:sub_custom" ]
  out="$(profile_use "sub_custom")"
  [ "$out" = "switched:sub_custom" ]
  [ "$(active_profile_id)" = "sub_custom" ]
  grep -q "^mixed-port: 7895$" "'"$SANDBOX"'/data/config.yaml"

  # Delete active profile switches cleanly back to remaining profile, and blocks deleting last profile
  out="$(profile_delete "sub_custom")"
  [ "$out" = "deleted:sub_custom" ]
  [ "$(active_profile_id)" = "default" ]
  ! profile_delete "default" 2>/dev/null
'
echo "  ok: multi-profile & subscription backend tests passed"

echo "ALL TESTS PASSED!"
