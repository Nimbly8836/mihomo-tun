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

echo "==> 5. ctl.sh runtime behavior overrides tests"
cat > "$SANDBOX/data/config.yaml" <<'YAML'
mixed-port: 7897
allow-lan: true
ipv6: true
log-level: info
tun:
  enable: true
  stack: system
  strict-route: true
  mtu: 9000
rules:
  - MATCH,DIRECT
YAML
OV_ORIG_SHA="$(sha256sum "$SANDBOX/data/config.yaml" | cut -d' ' -f1)"
cat > "$SANDBOX/overrides.conf" <<'OV'
ipv6=false
tun_stack=gvisor
strict_route=false
tun_mtu=1500
tun_device=eth9
dns_mode=redir-host
disable_mixed_port=true
allow_lan=false
tcp_concurrent=true
unified_delay=true
find_process_mode=off
log_level=debug
OV
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  [ "$(overrides_active_count)" = "12" ]
  ipv6_disabled
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.ov.yaml"
'
OV_OUT="$SANDBOX/run/runtime.ov.yaml"
grep -q '^ipv6: false$' "$OV_OUT"
! grep -q '^ipv6: true$' "$OV_OUT"
grep -q '^mixed-port: 0$' "$OV_OUT"
grep -q '^port: 0$' "$OV_OUT"
grep -q '^socks-port: 0$' "$OV_OUT"
grep -q '^allow-lan: false$' "$OV_OUT"
grep -q '^tcp-concurrent: true$' "$OV_OUT"
grep -q '^unified-delay: true$' "$OV_OUT"
grep -q '^find-process-mode: off$' "$OV_OUT"
grep -q '^log-level: debug$' "$OV_OUT"
grep -q '^  stack: gvisor$' "$OV_OUT"
grep -q '^  device: eth9$' "$OV_OUT"
grep -q '^  strict-route: false$' "$OV_OUT"
grep -q '^  mtu: 1500$' "$OV_OUT"
grep -q '^  enhanced-mode: redir-host$' "$OV_OUT"
[ "$(sha256sum "$SANDBOX/data/config.yaml" | cut -d' ' -f1)" = "$OV_ORIG_SHA" ]
echo "  ok: runtime behavior & banking-stealth overrides tests passed"

echo "==> 6. Android DNS hijack / fallback & routing-mark safety tests"
rm -f "$SANDBOX/overrides.conf" "$SANDBOX/perapp_mode" "$SANDBOX/perapp_packages"

# 6a. Subscription with NO dns: and NO tun: must get working fallback dns + tcp/udp dns-hijack
cat > "$SANDBOX/data/config.yaml" <<'YAML'
mixed-port: 7890
proxies: []
rules:
  - MATCH,DIRECT
YAML
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.nodns.yaml"
'
grep -q '^dns:$' "$SANDBOX/run/runtime.nodns.yaml"
grep -q '^  enable: true$' "$SANDBOX/run/runtime.nodns.yaml"
grep -q '^    - any:53$' "$SANDBOX/run/runtime.nodns.yaml"
grep -q '^    - tcp://any:53$' "$SANDBOX/run/runtime.nodns.yaml"
grep -q 'connectivitycheck.gstatic.com' "$SANDBOX/run/runtime.nodns.yaml"

# 6b. Config with dns.enable: false + tun without dns-hijack must enable dns & inject dns-hijack
cat > "$SANDBOX/data/config.yaml" <<'YAML'
mixed-port: 7890
tun:
  enable: true
  stack: mixed
dns:
  enable: false
  nameserver:
    - 223.5.5.5
rules:
  - MATCH,DIRECT
YAML
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.fixdns.yaml"
'
! grep -q '^  enable: false$' "$SANDBOX/run/runtime.fixdns.yaml"
grep -q '^  dns-hijack:$' "$SANDBOX/run/runtime.fixdns.yaml"
grep -q '^    - tcp://any:53$' "$SANDBOX/run/runtime.fixdns.yaml"
grep -q '^    - 223.5.5.5$' "$SANDBOX/run/runtime.fixdns.yaml"

# 6c. Non-zero lower-16-bit routing-mark (e.g. 6666) must NOT pass mark_routing_ready on Android
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  SELF_MARK_DEC=6666
  MOCK_R4="$(printf "8920: from all fwmark 0x1a0a/0x1a0a goto 9010\n31000: from all fwmark 0x0/0xffff lookup wlan0\n")"
  ! mark_routing_ready "{\"routing-mark\":6666}" "$MOCK_R4" ""
  SELF_MARK_DEC=16777216
  MOCK_R4_OK="$(printf "8920: from all fwmark 0x1000000/0x1000000 goto 9010\n19000: from all fwmark 0x0/0xffff lookup wlan0\n")"
  mark_routing_ready "{\"routing-mark\":16777216}" "$MOCK_R4_OK" ""
  # extract_json_mode must ignore find-process-mode / enhanced-mode / dns-mode
  SAMPLE_JSON="{\"mode\":\"rule\",\"find-process-mode\":\"strict\",\"enhanced-mode\":\"fake-ip\",\"dns-mode\":\"hijack\"}"
  [ "$(extract_json_mode "$SAMPLE_JSON")" = "rule" ]
  SAMPLE_JSON2="{\"mode\": \"Global\", \"find-process-mode\": \"always\"}"
  [ "$(extract_json_mode "$SAMPLE_JSON2")" = "global" ]
'
echo "  ok: Android DNS & routing-mark safety tests passed"

echo "==> 7. ctl.sh list_apps multi-line pm & packages.list test"
mkdir -p "$SANDBOX/mockbin"
cat > "$SANDBOX/mockbin/pm" <<'PM'
#!/bin/sh
if [ "$1" = "list" ] && [ "$2" = "packages" ] && [ "$3" = "-3" ]; then
  printf 'package:com.tencent.mm\npackage:com.android.chrome\npackage:org.telegram.messenger\n'
elif [ "$1" = "list" ] && [ "$2" = "packages" ] && [ "$3" = "-U" ]; then
  printf 'package:com.tencent.mm uid:10201\npackage:com.android.chrome uid:10202\npackage:com.android.systemui uid:10042\npackage:org.telegram.messenger uid:10203\n'
fi
PM
chmod +x "$SANDBOX/mockbin/pm"
cat > "$SANDBOX/packages.list" <<'PKGLIST'
com.tencent.mm 10201 0 /data/user/0/com.tencent.mm default:targetSdkVersion=34 none 0 1
com.android.chrome 10202 0 /data/user/0/com.android.chrome default:targetSdkVersion=34 none 0 1
com.android.systemui 10042 0 /data/user/0/com.android.systemui platform:privapp none 0 1
org.telegram.messenger 10203 0 /data/user/0/org.telegram.messenger default:targetSdkVersion=34 none 0 1
PKGLIST

APPS_OUT="$(PATH="$SANDBOX/mockbin:$PATH" PACKAGES_LIST_FILE="$SANDBOX/packages.list" sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  list_apps
')"
printf '%s\n' "$APPS_OUT" | grep -q '^com\.tencent\.mm|10201|1$'
printf '%s\n' "$APPS_OUT" | grep -q '^com\.android\.chrome|10202|1$'
printf '%s\n' "$APPS_OUT" | grep -q '^com\.android\.systemui|10042|0$'
printf '%s\n' "$APPS_OUT" | grep -q '^org\.telegram\.messenger|10203|1$'

# Also verify fallback when packages.list is absent (pm list packages -U only)
APPS_OUT2="$(PATH="$SANDBOX/mockbin:$PATH" PACKAGES_LIST_FILE="$SANDBOX/nonexistent" sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  list_apps
')"
printf '%s\n' "$APPS_OUT2" | grep -q '^com\.tencent\.mm|10201|1$'
printf '%s\n' "$APPS_OUT2" | grep -q '^com\.android\.systemui|10042|0$'

# Verify fast single-pass awk resolve_perapp_uids & instant PATCH JSON builder
printf 'blacklist\n' > "$SANDBOX/perapp_mode"
printf 'com.tencent.mm\norg.telegram.messenger\ncom.tencent.mm\n' > "$SANDBOX/perapp_packages"
PJ_BL="$(PACKAGES_LIST_FILE="$SANDBOX/packages.list" sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  perapp_patch_json
')"
[ "$PJ_BL" = '{"tun":{"enable":true,"include-uid":[],"exclude-uid":[10201,10203]}}' ]

printf 'whitelist\n' > "$SANDBOX/perapp_mode"
printf 'proxy\n' > "$SANDBOX/tether_mode"
PJ_WL="$(PACKAGES_LIST_FILE="$SANDBOX/packages.list" sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  perapp_patch_json
')"
[ "$PJ_WL" = '{"tun":{"enable":true,"include-uid":[1052,10201,10203],"exclude-uid":[]}}' ]

printf 'off\n' > "$SANDBOX/perapp_mode"
PJ_OFF="$(PACKAGES_LIST_FILE="$SANDBOX/packages.list" sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  perapp_patch_json
')"
[ "$PJ_OFF" = '{"tun":{"enable":true,"include-uid":[],"exclude-uid":[]}}' ]
echo "  ok: list_apps, fast single-pass UID resolver & instant perapp PATCH JSON tests passed"

echo "==> 8. FlDash auto-seed, CORS fallback, BOM/CRLF, mips stack & Android toybox safety tests"
# Guard against non-portable GNU sed \x escapes (crashes Android toybox sed -> 0-byte clean file!)
! grep -q '\\x[0-9a-fA-F]' module/ctl.sh
printf '\357\273\277---\r\nmixed-port: 7897\r\nexternal-controller: ":29090"\r\nexternal-ui: "./FlDash/"\r\nexternal-ui-url: https://github.com/Nimbly8836/FlDash/releases/latest/download/dist.zip\r\ntun:\r\n  enable: true\r\n  stack: mips\r\n  device: utun-mihomo\r\n\r\n  auto-route: true\r\n  auto-detect-interface: true\r\ndns:\r\n  enable: true\r\n  nameserver:\r\n    - https://1.1.1.1/dns-query\r\nrules:\r\n  - MATCH,DIRECT\r\n...\r\n' > "$SANDBOX/data/config.yaml"
rm -rf "$SANDBOX/data/FlDash" "$SANDBOX/overrides.conf"
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.s8.yaml"
  [ "$(cfg_port "'"$SANDBOX"'/run/runtime.s8.yaml")" = "29090" ]
  [ "$(cfg_tun_device "'"$SANDBOX"'/run/runtime.s8.yaml")" = "utun-mihomo" ]
  [ "$(count_nonempty_lines "'"$SANDBOX"'/empty_file_test")" = "0" ]
  [ "$(tun_nop_pref "9000: from all lookup 2022
9010: from all nop
9020: from all nop")" = "9020" ]
'
test -s "$SANDBOX/data/FlDash/index.html"
grep -q '^external-controller-cors:$' "$SANDBOX/run/runtime.s8.yaml"
grep -q '^  stack: mips$' "$SANDBOX/run/runtime.s8.yaml"
grep -q '^  auto-detect-interface: false$' "$SANDBOX/run/runtime.s8.yaml"
grep -q '^  - MATCH,DIRECT$' "$SANDBOX/run/runtime.s8.yaml"
! grep -q '^---$' "$SANDBOX/run/runtime.s8.yaml"
! grep -q $'\r' "$SANDBOX/run/runtime.s8.yaml"
echo "  ok: FlDash auto-seed, CORS, BOM/CRLF, mips stack & toybox safety tests passed"

echo "==> 9. Power-save & low-memory overrides (disable-keep-alive, memconservative, lazy+interval) & zero-polling netwatch guard"
# Ensure netwatch uses event-driven ip monitor (rule+addr only, avoiding noisy IPv6 RA route churn)
grep -q 'ip monitor rule addr' module/ctl.sh
! grep -q 'ip monitor rule addr route' module/ctl.sh
grep -q 'supervise_core()' module/ctl.sh
grep -q 'GOMEMLIMIT=48MiB' module/ctl.sh
cat > "$SANDBOX/data/config.yaml" <<'YAML'
keep-alive-interval: 15
disable-keep-alive: false
geodata-loader: standard
proxy-providers:
  sub1:
    type: http
    interval: 300
    health-check:
      enable: true
      interval: 180
      lazy: false
proxy-groups:
  - { name: Auto, type: url-test, interval: 120, lazy: false, proxies: [DIRECT] }
  - name: SlowGroup
    type: fallback
    interval: 3600
    proxies: [DIRECT]
rules:
  - MATCH,DIRECT
YAML
printf 'power_save=true\nlow_memory=balanced\nlog_level=error\n' > "$SANDBOX/overrides.conf"
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  [ "$(ov_get power_save)" = "true" ]
  [ "$(ov_get low_memory)" = "balanced" ]
  [ "$(overrides_active_count)" = "3" ]
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.ps.yaml"
'
PS_OUT="$SANDBOX/run/runtime.ps.yaml"
grep -q '^disable-keep-alive: true$' "$PS_OUT"
! grep -q '^disable-keep-alive: false$' "$PS_OUT"
grep -q '^geodata-loader: memconservative$' "$PS_OUT"
! grep -q '^geodata-loader: standard$' "$PS_OUT"
grep -q '^keep-alive-interval: 15$' "$PS_OUT"
grep -q '    interval: 1800$' "$PS_OUT"
grep -q '      interval: 1800$' "$PS_OUT"
grep -q '      lazy: true$' "$PS_OUT"
grep -q 'name: Auto, type: url-test, interval: 1800, lazy: true' "$PS_OUT"
grep -q '    interval: 3600$' "$PS_OUT"
! grep -q 'lazy: false' "$PS_OUT"
echo "  ok: power-save, low-memory & zero-polling netwatch tests passed"

echo "==> 10. Experimental Rust (meow-rs) engine runtime config, static proxy filter & validation tests"
# Create a mock executable meow binary that echoes meow's real validation message
mkdir -p "$SANDBOX/bin"
cat > "$SANDBOX/bin/meow" <<'MOCK'
#!/bin/sh
echo "INFO meow: Configuration test passed"
exit 0
MOCK
chmod 755 "$SANDBOX/bin/meow"
cat > "$SANDBOX/data/config.yaml" <<'YAML'
proxies:
- { name: zero-ind-good-hy2, type: hysteria2, server: 1.1.1.1, port: 443, password: p }
- { name: zero-ind-bad-mieru, "type": "mieru", server: 1.1.1.2, port: 443, username: u, password: p }
- { name: zero-ind-bad-tuic, type : 'tuic', server: 1.1.1.3, port: 443 }
- { name: zero-ind-bad-hy1, type: hysteria, server: 1.1.1.4, port: 443 }
- name: block-bad-mieru
  type: mieru
  server: 2.2.2.2
  port: 443
  port-range: 1000-2000
  alpn:
    - h2
- name: block-good-vless
  type: vless
  server: 3.3.3.3
  port: 443
  alpn:
    - h2
    - http/1.1
- name: block-bad-ssh
  type: ssh
  server: 4.4.4.4
  port: 22
proxy-groups:
  - { name: Proxy, type: select, proxies: [zero-ind-good-hy2, zero-ind-bad-mieru, block-good-vless, DIRECT] }
  - { name: ai, type: select, proxies: [zero-ind-good-hy2, DIRECT] }
dns:
  enable: true
  nameserver:
    - 223.5.5.5#DIRECT&disable-ipv6=true
  nameserver-policy:
    "rule-set:ai_domain":
      - "https://1.1.1.1/dns-query#ai&disable-ipv6=true&disable-qtype-65=true"
      - "https://dns.google/dns-query#h3=true&disable-ipv6=true"
rules:
  - MATCH,Proxy
YAML
printf 'meow\n' > "$SANDBOX/core_engine"
printf '0.33.3' > "$SANDBOX/.meow_version"
printf 'blacklist\n' > "$SANDBOX/perapp_mode"
printf 'com.example.a\n' > "$SANDBOX/perapp_packages"
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  [ "$(active_engine)" = "meow" ]
  [ "$(active_bin)" = "'"$SANDBOX"'/bin/meow" ]
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.meow.yaml" "'"$SANDBOX"'/data/config.yaml" "wlan0"
  validate_runtime_cfg "'"$SANDBOX"'/run/runtime.meow.yaml"
'
MEOW_OUT="$SANDBOX/run/runtime.meow.yaml"
grep -q '^  outbound-interface: wlan0$' "$MEOW_OUT"
! grep -q 'exclude-uid:' "$MEOW_OUT"
! grep -q 'auto-detect-interface:' "$MEOW_OUT"
grep -q 'zero-ind-good-hy2' "$MEOW_OUT"
grep -q 'name: block-good-vless' "$MEOW_OUT"
grep -q '    - http/1.1' "$MEOW_OUT"
grep -q '223.5.5.5#DIRECT$' "$MEOW_OUT"
grep -q '"https://1.1.1.1/dns-query?proxy=ai"' "$MEOW_OUT"
grep -q '"https://dns.google/dns-query"' "$MEOW_OUT"
! grep -q 'disable-qtype-65' "$MEOW_OUT"
! grep -q 'zero-ind-bad-mieru' "$MEOW_OUT"
! grep -q 'zero-ind-bad-tuic' "$MEOW_OUT"
! grep -q 'zero-ind-bad-hy1' "$MEOW_OUT"
! grep -q 'name: block-bad-mieru' "$MEOW_OUT"
! grep -q 'name: block-bad-ssh' "$MEOW_OUT"
# Verify original config.yaml still keeps mieru untouched for Mihomo!
grep -q 'zero-ind-bad-mieru' "$SANDBOX/data/config.yaml"
rm -f "$SANDBOX/core_engine"
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  [ "$(active_engine)" = "mihomo" ]
'
echo "  ok: experimental Rust (meow-rs) engine & proxy filter tests passed"

echo "ALL TESTS PASSED!"
