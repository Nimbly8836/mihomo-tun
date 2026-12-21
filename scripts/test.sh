#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

echo "==> 1. Shell syntax checks"
for s in module/ctl.sh module/customize.sh module/service.sh module/action.sh module/uninstall.sh module/update_core.sh module/META-INF/com/google/android/update-binary scripts/fetch-deps.sh; do
  sh -n "$s"
  echo "  ok: $s"
done

echo "==> 2. WebUI JS syntax & runtime VM tests"
node - <<'JS'
const fs = require("fs");
const vm = require("vm");
const html = fs.readFileSync("module/webroot/index.html", "utf8");
const m = html.match(/<script>([\s\S]*)<\/script>/);
if (!m) throw new Error("Missing <script> in index.html");
const js = m[1];
new vm.Script(js);

const elMap = {};
const mkEl = (id) => ({
  id, textContent: "", innerHTML: "", value: "", style: {}, dataset: {},
  classList: { add(){}, remove(){}, toggle(){} }
});
const infoOut = [
  "running=1",
  "paused=0",
  "mode=rule",
  "version=1.19.35",
  "port=9099",
  "secret=my#secret",
  "ext_ui=ui/zashboard",
  "ext_ui_name=",
  "bundled_ui=1",
  "tun_dev=MetaTun",
  "tun_stack=mixed",
  "routing=标记零延迟跟随",
  "tether=proxy",
  "perapp_mode=blacklist",
  "perapp_count=2",
  "auto_start=1",
  "val_err=",
  "has_bak=0"
].join("\n");

const sandbox = {
  window: {
    addEventListener(){},
    open(){},
    ksu: {
      exec(cmd, opts, cb) {
        if (cmd.includes("ctl.sh info")) sandbox.window[cb](0, infoOut, "");
        else if (cmd.includes("ctl.sh apps")) sandbox.window[cb](0, "com.tencent.mm|10256|1\ncom.android.chrome|10112|1", "");
        else if (cmd.includes("perapp_packages")) sandbox.window[cb](0, "com.tencent.mm\n", "");
        else sandbox.window[cb](0, "", "");
      }
    }
  },
  document: {
    documentElement: { dataset: {} },
    getElementById(id) { return elMap[id] || (elMap[id] = mkEl(id)); },
    querySelectorAll() { return []; }
  },
  localStorage: { getItem(){ throw new Error("SecurityError"); }, setItem(){ throw new Error("SecurityError"); } },
  TextEncoder, btoa, atob, encodeURIComponent, decodeURIComponent, setTimeout, clearTimeout, console
};
const ctx = vm.createContext(sandbox);
vm.runInContext(js, ctx);
setTimeout(() => {
  const r = vm.runInContext("({port:state.port, secret:state.secret, tunDev:state.tunDev, url:resolveDashboardUrl()})", ctx);
  if (r.port !== 9099) throw new Error("port mismatch: " + r.port);
  if (r.secret !== "my#secret") throw new Error("secret mismatch: " + r.secret);
  if (r.tunDev !== "MetaTun") throw new Error("tunDev mismatch: " + r.tunDev);
  if (!r.url.startsWith("http://127.0.0.1:9099/ui/?hostname=127.0.0.1&port=9099&secret=my%23secret")) {
    throw new Error("unexpected dashboard url: " + r.url);
  }
  if (!elMap["view"] || !elMap["view"].innerHTML.includes("浏览器打开面板")) {
    throw new Error("home view failed to render");
  }
  console.log("  ok: WebUI VM tests passed");
}, 50);
JS

echo "==> 3. ctl.sh minimal runtime.yaml & per-app UID tests"
TMPDIR="$(mktemp -d)"
trap 'rm -rf "$TMPDIR"' EXIT

SANDBOX="$TMPDIR/box"
mkdir -p "$SANDBOX/data/ui/zashboard" "$SANDBOX/run" "$SANDBOX/logs"
echo "<html></html>" > "$SANDBOX/data/ui/zashboard/index.html"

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

# Test 1: User config with custom tun + bundled zashboard fallback (since user omitted external-ui)
sh -eu -c '
  . "'"$SANDBOX"'/lib.sh"
  build_runtime_cfg "'"$SANDBOX"'/run/runtime.yaml"
  refresh_runtime_vars
  [ "$(cfg_port)" = "9099" ]
  [ "$(cfg_secret)" = "my#secret" ]
  [ "$(cfg_tun_device)" = "MetaTun" ]
  [ "$(cfg_routing_mark)" = "33554432" ]
  [ "$(cfg_external_ui)" = "ui/zashboard" ]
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
grep -q '^external-ui: ui/zashboard$' "$OUT"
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
! grep -q '^external-ui: ui/zashboard$' "$OUT"
grep -q '^  include-uid:$' "$OUT"
grep -q '^    - 1052$' "$OUT"
grep -q '^    - 10256$' "$OUT"

echo "ALL TESTS PASSED!"
