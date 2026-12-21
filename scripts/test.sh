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
const assert = require("assert");
const html = fs.readFileSync("module/webroot/index.html", "utf8");
const themeJs = fs.readFileSync("module/webroot/theme-toggle.js", "utf8");
new vm.Script(themeJs);

const inlineScripts = [];
const scriptRe = /<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g;
let match;
while ((match = scriptRe.exec(html)) !== null) {
  inlineScripts.push(match[1]);
}
if (inlineScripts.length < 2) throw new Error("Expected early init + main inline <script> in index.html");
inlineScripts.forEach((code) => new vm.Script(code));

const elMap = {};
const mkEl = (id) => ({
  id, textContent: "", innerHTML: "", value: "", style: {}, dataset: {},
  attrs: {},
  setAttribute(k, v) { this.attrs[k] = String(v); },
  removeAttribute(k) { delete this.attrs[k]; },
  addEventListener() {},
  removeEventListener() {},
  getBoundingClientRect() { return { left: 320, top: 16, width: 36, height: 36 }; },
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

const docAttrs = {};
const sandbox = {
  window: {
    innerWidth: 400,
    innerHeight: 800,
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
    documentElement: {
      dataset: {},
      style: {},
      setAttribute(k, v) { docAttrs[k] = String(v); },
      removeAttribute(k) { delete docAttrs[k]; }
    },
    getElementById(id) { return elMap[id] || (elMap[id] = mkEl(id)); },
    querySelectorAll() { return []; }
  },
  localStorage: { getItem(){ throw new Error("SecurityError"); }, setItem(){ throw new Error("SecurityError"); } },
  TextEncoder, btoa, atob, encodeURIComponent, decodeURIComponent, setTimeout, clearTimeout, console
};
const ctx = vm.createContext(sandbox);
vm.runInContext(themeJs, ctx);
sandbox.window.ThemeToggle = sandbox.ThemeToggle;
inlineScripts.forEach((code) => vm.runInContext(code, ctx));

// Unit tests for ThemeToggle circular ripple geometry, bidirectional View Transitions, reduced motion & guard
async function runThemeTests() {
  const storage = {};
  let reducedMotion = false;
  let systemDark = true;
  let systemChangeCb = null;
  const animations = [];
  let pendingFinish = null;
  let vtCalls = 0;

  const tAttrs = {};
  const tDocEl = {
    dataset: {},
    style: {},
    clientWidth: 400,
    clientHeight: 800,
    setAttribute(k, v) { tAttrs[k] = String(v); },
    removeAttribute(k) { delete tAttrs[k]; },
    animate(keyframes, options) {
      animations.push({ keyframes, options });
      return { cancel() {} };
    }
  };
  const tBtn = {
    dataset: {},
    attrs: {},
    setAttribute(k, v) { this.attrs[k] = String(v); },
    addEventListener(ev, fn) { this._click = fn; },
    removeEventListener() { this._click = null; },
    getBoundingClientRect() { return { left: 300, top: 20, width: 40, height: 40 }; }
  };

  const tSandbox = {
    window: {
      innerWidth: 400,
      innerHeight: 800,
      matchMedia(q) {
        if (q.includes("prefers-reduced-motion")) return { matches: reducedMotion };
        if (q.includes("prefers-color-scheme")) {
          return {
            get matches() { return systemDark; },
            addEventListener(_, fn) { systemChangeCb = fn; },
            removeEventListener() { systemChangeCb = null; }
          };
        }
        return { matches: false };
      }
    },
    document: {
      documentElement: tDocEl,
      startViewTransition(cb) {
        vtCalls++;
        cb();
        let resolveFinished;
        const finished = new Promise((r) => { resolveFinished = r; });
        pendingFinish = resolveFinished;
        return { ready: Promise.resolve(), finished, skipTransition() { resolveFinished(); } };
      }
    },
    navigator: { vibrate() {} },
    localStorage: {
      getItem(k) { return storage[k] || null; },
      setItem(k, v) { storage[k] = String(v); }
    },
    setTimeout, clearTimeout, console
  };
  const tCtx = vm.createContext(tSandbox);
  vm.runInContext(themeJs, tCtx);
  const TT = tSandbox.ThemeToggle;

  // 1. Origin & max radius geometry
  assert.deepStrictEqual({ ...TT.computeOrigin({ clientX: 350, clientY: 30 }, tBtn) }, { x: 350, y: 30 });
  assert.deepStrictEqual({ ...TT.computeOrigin({ type: "click", detail: 0, clientX: 0, clientY: 0, currentTarget: tBtn }, tBtn) }, { x: 320, y: 40 });
  assert.deepStrictEqual({ ...TT.computeOrigin(undefined, tBtn) }, { x: 320, y: 40 });
  assert.deepStrictEqual({ ...TT.computeOrigin(undefined, null) }, { x: 200, y: 400 });
  const expectedR = Math.hypot(Math.max(350, 400 - 350), Math.max(30, 800 - 30));
  assert.strictEqual(TT.computeMaxRadius(350, 30, 400, 800), expectedR);

  // 2. Early init follows system dark by default
  const early = TT.initEarly({ storageKey: "mt-theme", defaultPreference: "system", fallbackTheme: "dark", injectStyles: false });
  assert.strictEqual(early.resolved, "dark");
  assert.strictEqual(tDocEl.dataset.theme, "dark");

  const ctrl = TT.create({ storageKey: "mt-theme", defaultPreference: "system", fallbackTheme: "dark", injectStyles: false });
  ctrl.bindButton(tBtn).init();

  // 3. Dark -> Light (shrink: old dark snapshot on top, R -> 0)
  const p1 = ctrl.toggleTheme({ clientX: 350, clientY: 30 });
  assert.strictEqual(ctrl.isTransitioning(), true);
  assert.strictEqual(tAttrs["data-theme-transition"], "shrink");
  assert.strictEqual(tDocEl.dataset.theme, "light");
  assert.strictEqual(storage["mt-theme"], "light");

  // Rapid-click guard while transitioning
  await ctrl.toggleTheme({ clientX: 100, clientY: 100 });
  assert.strictEqual(vtCalls, 1, "rapid click during active transition must be blocked");

  await Promise.resolve();
  assert.strictEqual(animations.length, 1);
  assert.strictEqual(animations[0].options.pseudoElement, "::view-transition-old(root)");
  assert.strictEqual(animations[0].options.duration, 450);
  assert.strictEqual(animations[0].options.easing, "cubic-bezier(0.4, 0, 0.2, 1)");
  assert.strictEqual(animations[0].keyframes.clipPath[0], `circle(${expectedR}px at 350px 30px)`);
  assert.strictEqual(animations[0].keyframes.clipPath[1], "circle(0px at 350px 30px)");

  pendingFinish();
  await p1;
  assert.strictEqual(ctrl.isTransitioning(), false);
  assert.strictEqual(tAttrs["data-theme-transition"], undefined);

  // 4. Light -> Dark (expand: new dark theme on top, 0 -> R)
  const p2 = ctrl.toggleTheme({ x: 50, y: 60 });
  assert.strictEqual(tAttrs["data-theme-transition"], "expand");
  assert.strictEqual(tDocEl.dataset.theme, "dark");
  await Promise.resolve();
  const r2 = Math.hypot(Math.max(50, 350), Math.max(60, 740));
  assert.strictEqual(animations[1].options.pseudoElement, "::view-transition-new(root)");
  assert.strictEqual(animations[1].keyframes.clipPath[0], "circle(0px at 50px 60px)");
  assert.strictEqual(animations[1].keyframes.clipPath[1], `circle(${r2}px at 50px 60px)`);
  pendingFinish();
  await p2;

  // 5. prefers-reduced-motion: reduce skips View Transition ripple
  reducedMotion = true;
  await ctrl.toggleTheme({ x: 10, y: 10 });
  assert.strictEqual(tDocEl.dataset.theme, "light");
  assert.strictEqual(vtCalls, 2, "reduced motion must skip startViewTransition");
  reducedMotion = false;

  // 6. System preference live tracking
  const p3 = ctrl.setTheme("system");
  assert.strictEqual(ctrl.getPreference(), "system");
  assert.strictEqual(tDocEl.dataset.theme, "dark");
  pendingFinish();
  await p3;
  systemDark = false;
  systemChangeCb();
  assert.strictEqual(tDocEl.dataset.theme, "light");

  // 7. Unsupported View Transitions API degrades cleanly
  delete tSandbox.document.startViewTransition;
  await ctrl.toggleTheme({ x: 20, y: 20 });
  assert.strictEqual(tDocEl.dataset.theme, "dark");

  ctrl.destroy();
  console.log("  ok: ThemeToggle circular ripple tests passed");
}

setTimeout(async () => {
  try {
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
    await runThemeTests();
  } catch (err) {
    console.error(err);
    process.exit(1);
  }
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
