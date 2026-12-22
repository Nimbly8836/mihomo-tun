import {
  DEFAULT_OVERRIDES,
  parseSubscriptionUserInfo,
  type AppEntry,
  type FetchMode,
  type OverrideBool,
  type OverrideDisableMixed,
  type OverrideDnsMode,
  type OverrideFindProcess,
  type OverrideLogLevel,
  type OverrideTunDevice,
  type OverrideTunMtu,
  type OverrideTunStack,
  type PerAppMode,
  type ProfileItem,
  type ProfileType,
  type ProxyMode,
  type RuntimeOverrides,
  type SystemInfo,
  type TetherMode,
  type UiPreset,
} from "./types"

const DIR = "/data/adb/mihomo_tun"

interface KsuPackageInfo {
  packageName?: string
  appLabel?: string
  uid?: number | string
  isSystem?: boolean
  error?: string
}

interface KsuBridge {
  exec?: (
    cmd: string,
    opts?: string,
    cb?: string
  ) => unknown | Promise<unknown>
  enableEdgeToEdge?: (enable: boolean) => void
  listPackages?: (type: string) => string | string[]
  getPackagesInfo?: (pkgsJson: string) => string | KsuPackageInfo[]
  pm?: () => {
    listPackages?: (type: string) => string | string[]
    getPackagesInfo?: (pkgsJson: string) => string | KsuPackageInfo[]
  }
}

export function enableNativeEdgeToEdge(): void {
  const ksu = getKsu()
  try {
    if (ksu && typeof ksu.enableEdgeToEdge === "function") {
      ksu.enableEdgeToEdge(true)
    }
  } catch {
    // Ignore on managers without edge-to-edge bridge.
  }
}

export function hapticTap(ms = 8): void {
  try {
    if (typeof navigator !== "undefined" && typeof navigator.vibrate === "function") {
      navigator.vibrate(ms)
    }
  } catch {
    // Ignore on devices without vibration permission.
  }
}

function getKsu(): KsuBridge | null {
  if (typeof window === "undefined") return null
  const w = window as unknown as { ksu?: KsuBridge; kernelsu?: KsuBridge }
  const k = w.ksu || w.kernelsu || null
  return k && typeof k.exec === "function" ? k : null
}

export function isPreviewMode(): boolean {
  return !getKsu()
}

export function lsGet(key: string): string {
  try {
    return localStorage.getItem(key) || ""
  } catch {
    return ""
  }
}

export function lsSet(key: string, value: string): void {
  try {
    localStorage.setItem(key, value)
  } catch {
    // Ignore storage errors.
  }
}

function b64Encode(text: string): string {
  const bytes = new TextEncoder().encode(String(text))
  let bin = ""
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i])
  return btoa(bin)
}

let cbSeq = 0
async function sh(cmd: string): Promise<string> {
  const ksu = getKsu()
  if (!ksu || typeof ksu.exec !== "function") {
    throw new Error("未检测到 KernelSU/APatch 环境")
  }

  // IMPORTANT: On Android WebView @JavascriptInterface (KernelSU / SukiSU / APatch),
  // overloaded Java methods ALWAYS report `ksu.exec.length === 0` in JS!
  // We MUST always invoke the official 3-arg async signature `ksu.exec(cmd, "{}", cb)`
  // (which returns full multi-line stdout/stderr via callback) instead of 1-arg `ksu.exec(cmd)`
  // (which calls libsu ShellUtils.fastCmd and truncates multi-line stdout to only the last line).
  return await new Promise<string>((resolve, reject) => {
    const cb = `__mt_cb_${++cbSeq}_${Date.now()}`
    const w = window as unknown as Record<string, unknown>
    let done = false

    const finish = (raw: unknown) => {
      if (done) return
      done = true
      clearTimeout(timer)
      try {
        delete w[cb]
      } catch {
        // ignore
      }
      let out = ""
      if (typeof raw === "string") {
        out = raw
        const t = raw.trim()
        if (t.startsWith("{")) {
          try {
            const j = JSON.parse(t) as { stdout?: unknown; stderr?: unknown }
            if (typeof j.stdout === "string") out = j.stdout
            else if (typeof j.stderr === "string") out = j.stderr
          } catch {
            // keep raw string
          }
        }
      } else if (raw && typeof raw === "object") {
        const obj = raw as { stdout?: unknown; stderr?: unknown }
        if (obj.stdout != null && String(obj.stdout).trim() !== "") {
          out = String(obj.stdout)
        } else if (obj.stderr != null) {
          out = String(obj.stderr)
        }
      }
      resolve(out.replace(/\r/g, "").replace(/\s+$/, ""))
    }

    const fail = (err: unknown) => {
      if (done) return
      done = true
      clearTimeout(timer)
      try {
        delete w[cb]
      } catch {
        // ignore
      }
      reject(err)
    }

    const timer = setTimeout(() => {
      finish("")
    }, 45000)

    w[cb] = (_errno: number, stdout: unknown, stderr: unknown) => {
      const outStr = String(stdout ?? "").replace(/\r/g, "").replace(/\s+$/, "")
      const errStr = String(stderr ?? "").replace(/\r/g, "").replace(/\s+$/, "")
      finish(outStr || errStr)
    }

    try {
      const ret = ksu.exec!(cmd, "{}", cb)
      if (ret && typeof (ret as Promise<unknown>).then === "function") {
        ;(ret as Promise<unknown>).then(finish).catch(fail)
      } else if (typeof ret === "string") {
        // Some legacy single-arg JS bridges ignore extra arguments and return stdout synchronously.
        finish(ret)
      } else if (ret && typeof ret === "object" && "stdout" in ret) {
        finish(ret)
      }
    } catch (e3) {
      // Fallback only if a non-standard bridge strictly rejects 3 arguments.
      try {
        const ret1 = ksu.exec!(cmd)
        if (ret1 && typeof (ret1 as Promise<unknown>).then === "function") {
          ;(ret1 as Promise<unknown>).then(finish).catch(fail)
        } else {
          finish(ret1)
        }
      } catch {
        fail(e3)
      }
    }
  })
}

async function writeFileChunked(path: string, text: string): Promise<void> {
  const enc = b64Encode(text)
  const chunk = 24576
  if (enc.length <= chunk) {
    await sh(`printf '%s' '${enc}' | base64 -d > '${path}.tmp' && mv -f '${path}.tmp' '${path}'`)
    return
  }
  await sh(`: > '${path}.tmp'`)
  for (let i = 0; i < enc.length; i += chunk) {
    await sh(`printf '%s' '${enc.slice(i, i + chunk)}' >> '${path}.tmp'`)
  }
  await sh(`base64 -d '${path}.tmp' > '${path}' && rm -f '${path}.tmp'`)
}

export function resolveDashboardUrl(
  info: SystemInfo,
  preset: UiPreset,
  customUrl: string
): string {
  const port = info.port || 9090
  const secEnc = encodeURIComponent(info.secret || "")
  const qs = `?hostname=127.0.0.1&port=${port}${info.secret ? `&secret=${secEnc}` : ""}`
  const localPath = info.extUiName
    ? `/ui/${info.extUiName.replace(/^\/+|\/+$/g, "")}/`
    : "/ui/"
  const localUrl = `http://127.0.0.1:${port}${localPath}${qs}`
  const zashOnline = `https://board.zash.run.place/#/setup?http=true&hostname=127.0.0.1&port=${port}${info.secret ? `&secret=${secEnc}` : ""}`
  const metaOnline = `https://metacubex.github.io/metacubexd/#/setup?http=true&hostname=127.0.0.1&port=${port}${info.secret ? `&secret=${secEnc}` : ""}`
  const yacdOnline = `https://yacd.metacubex.one/${qs}`

  switch (preset) {
    case "zashboard":
      return zashOnline
    case "metacubexd":
      return metaOnline
    case "yacd":
      return yacdOnline
    case "custom": {
      const u = customUrl.trim()
      return u
        ? u.replace(/\{port\}/g, String(port)).replace(/\{secret\}/g, secEnc)
        : localUrl
    }
    case "config":
    default:
      // Directly use the UI configured inside config.yaml (external-ui / external-ui-name),
      // falling back to bundled offline FlDash or online Zashboard only when unset.
      return info.extUi || info.bundledUi ? localUrl : zashOnline
  }
}

// ---------- Interactive Preview Mock Store (auto-used in desktop browser) ----------

interface MockProfile extends ProfileItem {
  yaml: string
}

const SAMPLE_SELF_SUB_YAML = `# 自建订阅（自定义分流 + 自写规则）
mixed-port: 7890
allow-lan: true
mode: rule
log-level: info
external-controller: 127.0.0.1:9090
external-ui: ui/fldash
external-ui-url: https://github.com/Nimbly8836/FlDash/releases/latest/download/dist.zip
routing-mark: 16777216

dns:
  enable: true
  enhanced-mode: fake-ip
  fake-ip-range: 198.18.0.1/16
  nameserver:
    - https://dns.alidns.com/dns-query
    - https://doh.pub/dns-query

tun:
  enable: true
  stack: mixed
  device: mihomo0
  auto-route: true
  auto-detect-interface: false
  dns-hijack:
    - any:53

proxies:
  - name: "HK-Self-01"
    type: vless
    server: hk.example.dev
    port: 443
    uuid: 00000000-0000-0000-0000-000000000000
    tls: true

proxy-groups:
  - name: PROXY
    type: select
    proxies:
      - HK-Self-01
      - DIRECT

rules:
  - GEOSITE,cn,DIRECT
  - GEOIP,CN,DIRECT
  - MATCH,PROXY
`

const SAMPLE_AIRPORT_YAML = `# 主力机场订阅
mixed-port: 7890
mode: rule
external-controller: 127.0.0.1:9090

proxies:
  - name: "SG-IEPL-01"
    type: trojan
    server: sg.airport.example
    port: 443
    password: demo

proxy-groups:
  - name: PROXY
    type: url-test
    proxies:
      - SG-IEPL-01

rules:
  - GEOSITE,private,DIRECT
  - GEOSITE,cn,DIRECT
  - MATCH,PROXY
`

const SAMPLE_LOCAL_YAML = `# 本地手写配置 (config.yaml)
mixed-port: 7897
external-controller: 127.0.0.1:9090
geodata-mode: true

dns:
  enable: true
  enhanced-mode: fake-ip

rules:
  - DOMAIN-SUFFIX,local,DIRECT
  - MATCH,DIRECT
`

const mockStore = {
  running: true,
  paused: false,
  mode: "rule" as ProxyMode,
  tether: "proxy" as TetherMode,
  perappMode: "blacklist" as PerAppMode,
  autoStart: true,
  valErr: "",
  hasBak: true,
  activeProfileId: "sub_self",
  overrides: { ...DEFAULT_OVERRIDES } as RuntimeOverrides,
  selectedPkgs: new Set<string>(["com.tencent.mm", "com.eg.android.AlipayGphone"]),
  profiles: [
    {
      id: "sub_self",
      type: "remote" as ProfileType,
      name: "我的自建订阅",
      url: "https://sub.my-domain.dev/mihomo/custom.yaml",
      ua: "mihomo",
      fetchMode: "auto" as FetchMode,
      updatedAt: Math.floor(Date.now() / 1000) - 720,
      userinfo: "",
      traffic: null,
      interval: 24,
      lastErr: "",
      size: SAMPLE_SELF_SUB_YAML.length,
      yaml: SAMPLE_SELF_SUB_YAML,
    },
    {
      id: "sub_main",
      type: "remote" as ProfileType,
      name: "主力机场订阅",
      url: "https://api.airport.example/sub?token=demo&flag=meta",
      ua: "clash-verge/v2.0",
      fetchMode: "auto" as FetchMode,
      updatedAt: Math.floor(Date.now() / 1000) - 5400,
      userinfo:
        "upload=15421812736; download=68719476736; total=214748364800; expire=1798675200",
      traffic: parseSubscriptionUserInfo(
        "upload=15421812736; download=68719476736; total=214748364800; expire=1798675200"
      ),
      interval: 12,
      lastErr: "",
      size: SAMPLE_AIRPORT_YAML.length,
      yaml: SAMPLE_AIRPORT_YAML,
    },
    {
      id: "local_manual",
      type: "local" as ProfileType,
      name: "本地手写配置",
      url: "",
      ua: "mihomo",
      fetchMode: "auto" as FetchMode,
      updatedAt: Math.floor(Date.now() / 1000) - 86400,
      userinfo: "",
      traffic: null,
      interval: 0,
      lastErr: "",
      size: SAMPLE_LOCAL_YAML.length,
      yaml: SAMPLE_LOCAL_YAML,
    },
  ] as MockProfile[],
  apps: [
    { pkg: "com.tencent.mm", uid: "10256", isUser: true, label: "微信" },
    { pkg: "com.eg.android.AlipayGphone", uid: "10218", isUser: true, label: "支付宝" },
    { pkg: "org.telegram.messenger", uid: "10312", isUser: true, label: "Telegram" },
    { pkg: "com.android.chrome", uid: "10112", isUser: true, label: "Chrome" },
    { pkg: "com.twitter.android", uid: "10345", isUser: true, label: "X" },
    { pkg: "com.google.android.youtube", uid: "10290", isUser: true, label: "YouTube" },
    { pkg: "com.github.android", uid: "10388", isUser: true, label: "GitHub" },
    { pkg: "tv.danmaku.bili", uid: "10275", isUser: true, label: "哔哩哔哩" },
    { pkg: "com.android.vending", uid: "10105", isUser: false, label: "Google Play 商店" },
    { pkg: "com.google.android.gms", uid: "10089", isUser: false, label: "Google Play 服务" },
  ] as AppEntry[],
  logs: [
    'time="2026-12-21T14:40:12+08:00" level=info msg="Start initial configuration in progress"',
    'time="2026-12-21T14:40:12+08:00" level=info msg="Geodata Loader mode: memconservative"',
    'time="2026-12-21T14:40:13+08:00" level=info msg="RESTful API listening at: 127.0.0.1:9090"',
    'time="2026-12-21T14:40:13+08:00" level=info msg="Tun adapter listening at: mihomo0(198.18.0.1)"',
    'level=info msg="[tether] mode=proxy applied for: wlan1"',
    'level=info msg="[netwatch] handoff on wlan0 (192.168.1.42) mark=1"',
  ],
}

const delay = (ms: number) => new Promise((r) => setTimeout(r, ms))

function extractYamlScalar(yaml: string, key: string): string {
  const re = new RegExp(`^${key}:\\s*(.+)$`, "m")
  const m = yaml.match(re)
  if (!m) return ""
  return m[1]
    .replace(/\s+#.*$/, "")
    .trim()
    .replace(/^['"]|['"]$/g, "")
}

function mockInfo(): SystemInfo {
  const active =
    mockStore.profiles.find((p) => p.id === mockStore.activeProfileId) ||
    mockStore.profiles[0]
  const yaml = active?.yaml || ""
  const extUi = extractYamlScalar(yaml, "external-ui")
  const extUiName = extractYamlScalar(yaml, "external-ui-name")
  const extUiUrl = extractYamlScalar(yaml, "external-ui-url")
  return {
    running: mockStore.running,
    paused: mockStore.paused,
    mode: mockStore.mode,
    version: "1.19.35",
    port: 9090,
    secret: "",
    extUi,
    extUiName,
    extUiUrl,
    bundledUi: true,
    tunDev: "mihomo0",
    tunStack: "mixed",
    routing: mockStore.running ? "标记零延迟跟随" : "未运行",
    tether: mockStore.tether,
    perappMode: mockStore.perappMode,
    perappCount: mockStore.selectedPkgs.size,
    autoStart: mockStore.autoStart,
    valErr: mockStore.valErr,
    hasBak: mockStore.hasBak,
    activeProfileId: active?.id || "default",
    activeProfileName: active?.name || "默认配置",
    activeProfileType: active?.type || "local",
    profileCount: mockStore.profiles.length,
    overrideCount: Object.values(mockStore.overrides).filter((v) => v !== "config").length,
  }
}

// ---------- Unified API ----------

export const api = {
  async getInfo(): Promise<SystemInfo> {
    if (isPreviewMode()) {
      await delay(120)
      return mockInfo()
    }
    const raw = await sh(`sh ${DIR}/ctl.sh info`)
    const kv: Record<string, string> = {}
    for (const line of raw.split("\n")) {
      const idx = line.indexOf("=")
      if (idx > 0) kv[line.slice(0, idx)] = line.slice(idx + 1)
    }
    return {
      running: kv.running === "1",
      paused: kv.paused === "1",
      mode: (kv.mode as ProxyMode) || "rule",
      version: kv.version || "",
      port: parseInt(kv.port || "9090", 10) || 9090,
      secret: kv.secret || "",
      extUi: kv.ext_ui || "",
      extUiName: kv.ext_ui_name || "",
      extUiUrl: kv.ext_ui_url || "",
      bundledUi: kv.bundled_ui === "1",
      tunDev: kv.tun_dev || "mihomo0",
      tunStack: kv.tun_stack || "mixed",
      routing: kv.routing || "未运行",
      tether: (kv.tether as TetherMode) || "proxy",
      perappMode: (kv.perapp_mode as PerAppMode) || "off",
      perappCount: parseInt(kv.perapp_count || "0", 10) || 0,
      autoStart: kv.auto_start === "1",
      valErr: kv.val_err || "",
      hasBak: kv.has_bak === "1",
      activeProfileId: kv.active_profile_id || "default",
      activeProfileName: kv.active_profile_name || "默认配置",
      activeProfileType: (kv.active_profile_type as ProfileType) || "local",
      profileCount: parseInt(kv.profile_count || "1", 10) || 1,
      overrideCount: parseInt(kv.override_count || "0", 10) || 0,
    }
  },

  async start(): Promise<string> {
    if (isPreviewMode()) {
      await delay(320)
      mockStore.running = true
      mockStore.paused = false
      mockStore.logs.push(`level=info msg="[core] started (${mockInfo().activeProfileName})"`)
      return "started"
    }
    return await sh(`sh ${DIR}/ctl.sh start 2>&1`)
  },

  async stop(): Promise<string> {
    if (isPreviewMode()) {
      await delay(260)
      mockStore.running = false
      mockStore.paused = false
      mockStore.logs.push('level=info msg="[core] stopped"')
      return "stopped"
    }
    return await sh(`sh ${DIR}/ctl.sh stop 2>&1`)
  },

  async restart(): Promise<string> {
    if (isPreviewMode()) {
      await delay(420)
      mockStore.running = true
      mockStore.paused = false
      mockStore.logs.push('level=info msg="[core] restarted"')
      return "started"
    }
    return await sh(`sh ${DIR}/ctl.sh restart 2>&1`)
  },

  async pause(): Promise<string> {
    if (isPreviewMode()) {
      await delay(180)
      mockStore.paused = true
      return "paused"
    }
    return await sh(`sh ${DIR}/ctl.sh pause 2>&1`)
  },

  async resume(): Promise<string> {
    if (isPreviewMode()) {
      await delay(180)
      mockStore.paused = false
      return "resumed"
    }
    return await sh(`sh ${DIR}/ctl.sh resume 2>&1`)
  },

  async reload(): Promise<string> {
    if (isPreviewMode()) {
      await delay(280)
      mockStore.logs.push('level=info msg="[core] config hot-reloaded"')
      return "reloaded"
    }
    return await sh(`sh ${DIR}/ctl.sh reload 2>&1`)
  },

  async setMode(mode: ProxyMode): Promise<string> {
    if (isPreviewMode()) {
      mockStore.mode = mode
      mockStore.paused = false
      return `mode=${mode}`
    }
    return await sh(`sh ${DIR}/ctl.sh mode ${mode} 2>&1`)
  },

  async setTether(mode: TetherMode): Promise<void> {
    if (isPreviewMode()) {
      mockStore.tether = mode
      return
    }
    await writeFileChunked(`${DIR}/tether_mode`, `${mode}\n`)
    await sh(`sh ${DIR}/ctl.sh sync_tether`)
  },

  async setAutoStart(enabled: boolean): Promise<void> {
    if (isPreviewMode()) {
      mockStore.autoStart = enabled
      return
    }
    if (enabled) await sh(`printf '1\\n' > ${DIR}/auto_start`)
    else await sh(`rm -f ${DIR}/auto_start`)
  },

  async clearValErr(): Promise<void> {
    if (isPreviewMode()) {
      mockStore.valErr = ""
      return
    }
    await sh(`rm -f ${DIR}/logs/validate.log`)
  },

  async openExternalUrl(url: string): Promise<void> {
    if (isPreviewMode()) {
      window.open(url, "_blank", "noopener,noreferrer")
      return
    }
    try {
      await sh(
        `am start -a android.intent.action.VIEW -d '${url.replace(/'/g, "'\\''")}' >/dev/null 2>&1`
      )
    } catch {
      window.open(url, "_blank", "noopener,noreferrer")
    }
  },

  // ---------- Profiles & Subscriptions ----------

  async listProfiles(): Promise<{ activeId: string; profiles: ProfileItem[] }> {
    if (isPreviewMode()) {
      await delay(120)
      return {
        activeId: mockStore.activeProfileId,
        profiles: mockStore.profiles.map((p) => ({
          ...p,
          traffic: parseSubscriptionUserInfo(p.userinfo),
        })),
      }
    }
    const raw = await sh(`sh ${DIR}/ctl.sh profiles_list`)
    let activeId = "default"
    const profiles: ProfileItem[] = []
    let cur: Record<string, string> | null = null

    const flush = () => {
      if (!cur || !cur.id) return
      const userinfo = cur.userinfo || ""
      profiles.push({
        id: cur.id,
        type: cur.type === "remote" ? "remote" : "local",
        name: cur.name || cur.id,
        url: cur.url || "",
        ua: cur.ua || "mihomo",
        fetchMode: (cur.fetch_mode as FetchMode) || "auto",
        updatedAt: parseInt(cur.updated_at || "0", 10) || 0,
        userinfo,
        traffic: parseSubscriptionUserInfo(userinfo),
        interval: parseInt(cur.interval || "0", 10) || 0,
        lastErr: cur.last_err || "",
        size: parseInt(cur.size || "0", 10) || 0,
      })
    }

    for (const line of raw.split("\n")) {
      if (line === "---PROFILE---") {
        flush()
        cur = {}
        continue
      }
      const idx = line.indexOf("=")
      if (idx <= 0) continue
      const k = line.slice(0, idx)
      const v = line.slice(idx + 1)
      if (!cur && k === "active") {
        activeId = v.trim()
      } else if (cur) {
        cur[k] = v
      }
    }
    flush()
    return { activeId, profiles }
  },

  async saveProfileMeta(input: {
    id: string
    type: ProfileType
    name: string
    url: string
    ua: string
    fetchMode: FetchMode
    interval: number
  }): Promise<string> {
    if (isPreviewMode()) {
      await delay(180)
      const existing = mockStore.profiles.find((p) => p.id === input.id)
      if (existing) {
        existing.type = input.type
        existing.name = input.name
        existing.url = input.url
        existing.ua = input.ua || "mihomo"
        existing.fetchMode = input.fetchMode
        existing.interval = input.interval
      } else {
        const initYaml = input.type === "local" ? SAMPLE_LOCAL_YAML : ""
        mockStore.profiles.unshift({
          id: input.id,
          type: input.type,
          name: input.name,
          url: input.url,
          ua: input.ua || "mihomo",
          fetchMode: input.fetchMode,
          updatedAt: Math.floor(Date.now() / 1000),
          userinfo: "",
          traffic: null,
          interval: input.interval,
          lastErr: "",
          size: initYaml.length,
          yaml: initYaml,
        })
      }
      return `saved:${input.id}`
    }
    return await sh(
      `sh ${DIR}/ctl.sh profile_save_meta '${input.id}' '${input.type}' '${b64Encode(input.name)}' '${b64Encode(input.url)}' '${b64Encode(input.ua || "mihomo")}' '${input.fetchMode}' '${input.interval || 0}' 2>&1`
    )
  },

  async updateProfile(id: string): Promise<string> {
    if (isPreviewMode()) {
      await delay(650)
      const p = mockStore.profiles.find((x) => x.id === id)
      if (!p) return "error: profile not found"
      if (!/^https?:\/\//i.test(p.url)) {
        p.lastErr = "无效订阅地址（需 http:// 或 https://）"
        return `error: ${p.lastErr}`
      }
      p.updatedAt = Math.floor(Date.now() / 1000)
      p.lastErr = ""
      if (!p.yaml) {
        p.yaml = SAMPLE_SELF_SUB_YAML
        p.size = p.yaml.length
      }
      mockStore.logs.push(`level=info msg="[sub] updated ${p.name} (${p.size} B)"`)
      return `updated:${id}`
    }
    return await sh(`sh ${DIR}/ctl.sh profile_update '${id}' 2>&1`)
  },

  async updateAllProfiles(): Promise<string> {
    if (isPreviewMode()) {
      await delay(750)
      let ok = 0
      for (const p of mockStore.profiles) {
        if (p.type === "remote") {
          p.updatedAt = Math.floor(Date.now() / 1000)
          p.lastErr = ""
          ok++
        }
      }
      return `updated_all:ok=${ok},fail=0`
    }
    return await sh(`sh ${DIR}/ctl.sh profile_update_all 2>&1`)
  },

  async useProfile(id: string): Promise<string> {
    if (isPreviewMode()) {
      await delay(320)
      const p = mockStore.profiles.find((x) => x.id === id)
      if (!p || !p.yaml.trim()) {
        return "error: 配置文件为空，请先更新订阅或编辑内容"
      }
      mockStore.activeProfileId = id
      mockStore.logs.push(`level=info msg="[profile] switched to ${p.name}"`)
      return mockStore.running ? "reloaded" : `switched:${id}`
    }
    return await sh(`sh ${DIR}/ctl.sh profile_use '${id}' 2>&1`)
  },

  async readProfileYaml(id: string): Promise<string> {
    if (isPreviewMode()) {
      await delay(100)
      return mockStore.profiles.find((p) => p.id === id)?.yaml || ""
    }
    return await sh(`cat '${DIR}/profiles/${id}.yaml' 2>/dev/null`)
  },

  async saveProfileYaml(id: string, yaml: string): Promise<string> {
    if (isPreviewMode()) {
      await delay(320)
      if (!yaml.trim() || !yaml.includes(":")) {
        return "error: YAML 语法校验失败（缺少有效键值）"
      }
      const p = mockStore.profiles.find((x) => x.id === id)
      if (p) {
        p.yaml = yaml
        p.size = yaml.length
        p.updatedAt = Math.floor(Date.now() / 1000)
        p.lastErr = ""
      }
      return mockStore.activeProfileId === id && mockStore.running
        ? "reloaded"
        : `applied:${id}`
    }
    await writeFileChunked(`${DIR}/profiles/${id}.yaml.new`, yaml)
    return await sh(`sh ${DIR}/ctl.sh profile_apply_yaml '${id}' 2>&1`)
  },

  async deleteProfile(id: string): Promise<string> {
    if (isPreviewMode()) {
      await delay(200)
      if (mockStore.profiles.length <= 1) {
        return "error: 至少保留一个配置文件"
      }
      mockStore.profiles = mockStore.profiles.filter((p) => p.id !== id)
      if (mockStore.activeProfileId === id && mockStore.profiles[0]) {
        mockStore.activeProfileId = mockStore.profiles[0].id
      }
      return `deleted:${id}`
    }
    return await sh(`sh ${DIR}/ctl.sh profile_delete '${id}' 2>&1`)
  },

  async checkConfig(): Promise<string> {
    if (isPreviewMode()) {
      await delay(220)
      return "ok"
    }
    return await sh(`sh ${DIR}/ctl.sh check 2>&1`)
  },

  async restoreBackup(): Promise<void> {
    if (isPreviewMode()) {
      await delay(220)
      return
    }
    await sh(
      `[ -s ${DIR}/data/config.yaml.bak ] && cp -f ${DIR}/data/config.yaml.bak ${DIR}/data/config.yaml && sh ${DIR}/ctl.sh reload >/dev/null 2>&1`
    )
  },

  // ---------- Runtime Overrides ----------

  async getOverrides(): Promise<RuntimeOverrides> {
    if (isPreviewMode()) {
      await delay(100)
      return { ...mockStore.overrides }
    }
    const raw = await sh(`sh ${DIR}/ctl.sh overrides_get`)
    const kv: Record<string, string> = {}
    for (const line of raw.split("\n")) {
      const idx = line.indexOf("=")
      if (idx > 0) kv[line.slice(0, idx)] = line.slice(idx + 1).trim()
    }
    return {
      ipv6: (kv.ipv6 as OverrideBool) || "config",
      tunStack: (kv.tun_stack as OverrideTunStack) || "config",
      strictRoute: (kv.strict_route as OverrideBool) || "config",
      tunMtu: (kv.tun_mtu as OverrideTunMtu) || "config",
      tunDevice: (kv.tun_device as OverrideTunDevice) || "config",
      dnsMode: (kv.dns_mode as OverrideDnsMode) || "config",
      disableMixedPort: (kv.disable_mixed_port as OverrideDisableMixed) || "config",
      allowLan: (kv.allow_lan as OverrideBool) || "config",
      tcpConcurrent: (kv.tcp_concurrent as OverrideBool) || "config",
      unifiedDelay: (kv.unified_delay as OverrideBool) || "config",
      findProcessMode:
        (kv.find_process_mode as OverrideFindProcess) || "config",
      logLevel: (kv.log_level as OverrideLogLevel) || "config",
    }
  },

  async saveOverrides(ov: RuntimeOverrides): Promise<string> {
    if (isPreviewMode()) {
      await delay(280)
      mockStore.overrides = { ...ov }
      mockStore.logs.push('level=info msg="[overrides] applied and hot-reloaded"')
      return "reloaded"
    }
    const content = [
      `ipv6=${ov.ipv6}`,
      `tun_stack=${ov.tunStack}`,
      `strict_route=${ov.strictRoute}`,
      `tun_mtu=${ov.tunMtu}`,
      `tun_device=${ov.tunDevice}`,
      `dns_mode=${ov.dnsMode}`,
      `disable_mixed_port=${ov.disableMixedPort}`,
      `allow_lan=${ov.allowLan}`,
      `tcp_concurrent=${ov.tcpConcurrent}`,
      `unified_delay=${ov.unifiedDelay}`,
      `find_process_mode=${ov.findProcessMode}`,
      `log_level=${ov.logLevel}`,
      "",
    ].join("\n")
    await writeFileChunked(`${DIR}/overrides.conf.new`, content)
    return await sh(`sh ${DIR}/ctl.sh overrides_apply 2>&1`)
  },

  // ---------- Per-App ----------

  async loadApps(): Promise<{ apps: AppEntry[]; selected: Set<string> }> {
    if (isPreviewMode()) {
      await delay(220)
      return {
        apps: [...mockStore.apps],
        selected: new Set(mockStore.selectedPkgs),
      }
    }
    const savedRaw = await sh(`cat ${DIR}/perapp_packages 2>/dev/null`)
    const selected = new Set(
      savedRaw
        .split("\n")
        .map((x) => x.trim())
        .filter(Boolean)
    )

    // 1. Prefer KernelSU / WebUI-X native PackageManager bridge (instant, localized app labels + UIDs).
    const ksu = getKsu()
    if (ksu) {
      try {
        const pmApi = typeof ksu.pm === "function" ? ksu.pm() : null
        const listFn =
          pmApi && typeof pmApi.listPackages === "function"
            ? (t: string) => pmApi.listPackages!(t)
            : typeof ksu.listPackages === "function"
              ? (t: string) => ksu.listPackages!(t)
              : null
        const infoFn =
          pmApi && typeof pmApi.getPackagesInfo === "function"
            ? (j: string) => pmApi.getPackagesInfo!(j)
            : typeof ksu.getPackagesInfo === "function"
              ? (j: string) => ksu.getPackagesInfo!(j)
              : null

        if (listFn && infoFn) {
          const allRaw = listFn("all")
          const pkgNames: string[] =
            typeof allRaw === "string"
              ? JSON.parse(allRaw || "[]")
              : Array.isArray(allRaw)
                ? allRaw
                : []
          if (pkgNames.length > 0) {
            const seen = new Set<string>()
            const nativeRows: AppEntry[] = []
            // Query in batches of 120 to stay well within Android WebView bridge payload limits.
            for (let i = 0; i < pkgNames.length; i += 120) {
              const slice = pkgNames.slice(i, i + 120)
              const infoRaw = infoFn(JSON.stringify(slice))
              const infos: KsuPackageInfo[] =
                typeof infoRaw === "string"
                  ? JSON.parse(infoRaw || "[]")
                  : Array.isArray(infoRaw)
                    ? infoRaw
                    : []
              for (const it of infos) {
                if (!it?.packageName || it.error || seen.has(it.packageName)) {
                  continue
                }
                seen.add(it.packageName)
                nativeRows.push({
                  pkg: it.packageName,
                  uid: it.uid != null ? String(it.uid) : "",
                  isUser: it.isSystem === false,
                  label: it.appLabel || "",
                })
              }
            }
            if (nativeRows.length > 0) {
              return { apps: nativeRows, selected }
            }
          }
        }
      } catch {
        // Fall through to shell ctl.sh apps fallback.
      }
    }

    // 2. Shell fallback (fixed awk without multi-line -v + pure pm fallback).
    const listRaw = await sh(`sh ${DIR}/ctl.sh apps`)
    const rows: AppEntry[] = listRaw
      .split("\n")
      .map((l) => {
        const p = l.split("|")
        return p[0]
          ? { pkg: p[0], uid: p[1] || "", isUser: p[2] === "1", label: "" }
          : null
      })
      .filter((x): x is AppEntry => Boolean(x))

    if (ksu && rows.length) {
      try {
        const pmApi = typeof ksu.pm === "function" ? ksu.pm() : null
        const infoFn =
          pmApi && typeof pmApi.getPackagesInfo === "function"
            ? (j: string) => pmApi.getPackagesInfo!(j)
            : typeof ksu.getPackagesInfo === "function"
              ? (j: string) => ksu.getPackagesInfo!(j)
              : null
        if (infoFn) {
          const map: Record<string, string> = {}
          for (let i = 0; i < rows.length; i += 120) {
            const slice = rows.slice(i, i + 120).map((r) => r.pkg)
            const infoRaw = infoFn(JSON.stringify(slice))
            const infos: KsuPackageInfo[] =
              typeof infoRaw === "string"
                ? JSON.parse(infoRaw || "[]")
                : Array.isArray(infoRaw)
                  ? infoRaw
                  : []
            for (const it of infos) {
              if (it?.packageName && it?.appLabel) map[it.packageName] = it.appLabel
            }
          }
          for (const r of rows) {
            if (map[r.pkg]) r.label = map[r.pkg]
          }
        }
      } catch {
        // ignore label lookup errors
      }
    }
    return { apps: rows, selected }
  },

  async savePerApp(mode: PerAppMode, pkgs: Set<string>): Promise<string> {
    if (isPreviewMode()) {
      await delay(300)
      mockStore.perappMode = mode
      mockStore.selectedPkgs = new Set(pkgs)
      return "applied"
    }
    await writeFileChunked(`${DIR}/perapp_mode`, `${mode}\n`)
    const list = Array.from(pkgs).sort().join("\n")
    await writeFileChunked(`${DIR}/perapp_packages`, list ? `${list}\n` : "")
    return await sh(`sh ${DIR}/ctl.sh perapp_apply 2>&1`)
  },

  // ---------- Operations ----------

  async loadOps(): Promise<{ diag: string; logs: string }> {
    if (isPreviewMode()) {
      await delay(150)
      const info = mockInfo()
      const diag = [
        `内核版本: v${info.version}`,
        `运行状态: ${info.running ? (info.paused ? "已暂停" : "运行中") : "已停止"}`,
        `当前配置: ${info.activeProfileName} (${info.activeProfileType === "remote" ? "远程订阅" : "本地配置"})`,
        `配置文件: ${DIR}/data/config.yaml`,
        `控制器: 127.0.0.1:${info.port} (external-ui: ${info.extUi || "无"})`,
        `TUN 设备: ${info.tunDev} (${info.tunStack})`,
        `防回环标记: 16777216 (0x1000000) · pref 8920: active`,
        `默认出口网卡: wlan0`,
        `策略规则数 (table 2022): 4 · 路由数: 1`,
        `分应用模式: ${info.perappMode} (${info.perappCount} 个应用)`,
        `热点共享: ${info.tether} · 活动共享网卡: wlan1`,
        `开机自启: ${info.autoStart ? "开启" : "关闭"}`,
      ].join("\n")
      return { diag, logs: mockStore.logs.join("\n") }
    }
    const [diag, logs] = await Promise.all([
      sh(`sh ${DIR}/ctl.sh diag 2>/dev/null`),
      sh(`tail -n 150 ${DIR}/logs/core.log 2>/dev/null`),
    ])
    return { diag, logs }
  },

  async clearLogs(): Promise<void> {
    if (isPreviewMode()) {
      mockStore.logs = []
      return
    }
    await sh(`: > ${DIR}/logs/core.log`)
  },

  async cleanupRoutes(): Promise<void> {
    if (isPreviewMode()) {
      await delay(260)
      mockStore.logs.push('level=info msg="[routes] cleaned stale policy rules"')
      return
    }
    await sh(`sh ${DIR}/ctl.sh cleanup`)
  },

  async updateCore(onStatus: (line: string) => void): Promise<void> {
    if (isPreviewMode()) {
      onStatus("正在检查最新 mihomo 版本…")
      await delay(500)
      onStatus("already latest: v1.19.35")
      return
    }
    await sh(`nohup sh ${DIR}/update_core.sh >/dev/null 2>&1 &`)
    for (let i = 0; i < 40; i++) {
      await delay(3000)
      const t = await sh(`tail -n 2 ${DIR}/logs/update.log 2>/dev/null`)
      if (t) {
        const last = t.trim().split("\n").pop() || ""
        onStatus(last)
        if (/updated to|already latest|failed|rolled back/.test(t)) break
      }
    }
  },
}
