export type ProxyMode = "rule" | "global" | "direct"
export type TetherMode = "proxy" | "bypass" | "off"
export type PerAppMode = "off" | "blacklist" | "whitelist"
export type UiPreset = "config" | "zashboard" | "metacubexd" | "yacd" | "custom"
export type ProfileType = "remote" | "local"
export type FetchMode = "auto" | "direct" | "proxy"

export type OverrideBool = "config" | "true" | "false"
export type OverrideTunStack = "config" | "mixed" | "system" | "gvisor" | "mips"
export type OverrideTunMtu = "config" | "9000" | "1500" | "1400" | "1280"
export type OverrideTunDevice = "config" | "eth9" | "ccmni9"
export type OverrideDnsMode = "config" | "redir-host" | "fake-ip"
export type OverrideDisableMixed = "config" | "true"
export type OverrideFindProcess = "config" | "strict" | "always" | "off"
export type OverrideLogLevel =
  | "config"
  | "silent"
  | "error"
  | "warning"
  | "info"
  | "debug"

export interface RuntimeOverrides {
  ipv6: OverrideBool
  tunStack: OverrideTunStack
  strictRoute: OverrideBool
  tunMtu: OverrideTunMtu
  tunDevice: OverrideTunDevice
  dnsMode: OverrideDnsMode
  disableMixedPort: OverrideDisableMixed
  allowLan: OverrideBool
  tcpConcurrent: OverrideBool
  unifiedDelay: OverrideBool
  findProcessMode: OverrideFindProcess
  logLevel: OverrideLogLevel
}

export const DEFAULT_OVERRIDES: RuntimeOverrides = {
  ipv6: "config",
  tunStack: "config",
  strictRoute: "config",
  tunMtu: "config",
  tunDevice: "config",
  dnsMode: "config",
  disableMixedPort: "config",
  allowLan: "config",
  tcpConcurrent: "config",
  unifiedDelay: "config",
  findProcessMode: "config",
  logLevel: "config",
}

export interface SystemInfo {
  running: boolean
  paused: boolean
  mode: ProxyMode
  version: string
  port: number
  secret: string
  extUi: string
  extUiName: string
  extUiUrl: string
  bundledUi: boolean
  tunDev: string
  tunStack: string
  routing: string
  tether: TetherMode
  perappMode: PerAppMode
  perappCount: number
  autoStart: boolean
  valErr: string
  hasBak: boolean
  activeProfileId: string
  activeProfileName: string
  activeProfileType: ProfileType
  profileCount: number
  overrideCount: number
}

export interface TrafficInfo {
  upload: number
  download: number
  total: number
  expire: number
}

export interface ProfileItem {
  id: string
  type: ProfileType
  name: string
  url: string
  ua: string
  fetchMode: FetchMode
  updatedAt: number
  userinfo: string
  traffic: TrafficInfo | null
  interval: number
  lastErr: string
  size: number
}

export interface AppEntry {
  pkg: string
  uid: string
  isUser: boolean
  label: string
}

export function parseSubscriptionUserInfo(raw: string): TrafficInfo | null {
  if (!raw || !raw.trim()) return null
  const out: TrafficInfo = { upload: 0, download: 0, total: 0, expire: 0 }
  let matched = false
  for (const part of raw.split(";")) {
    const [k, v] = part.split("=").map((s) => s.trim())
    const num = Number(v)
    if (!Number.isFinite(num)) continue
    if (k === "upload") {
      out.upload = num
      matched = true
    } else if (k === "download") {
      out.download = num
      matched = true
    } else if (k === "total") {
      out.total = num
      matched = true
    } else if (k === "expire") {
      out.expire = num
      matched = true
    }
  }
  return matched ? out : null
}

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return "0 B"
  const units = ["B", "KB", "MB", "GB", "TB"]
  let idx = 0
  let value = bytes
  while (value >= 1024 && idx < units.length - 1) {
    value /= 1024
    idx++
  }
  return `${value >= 100 || idx === 0 ? value.toFixed(0) : value.toFixed(1)} ${units[idx]}`
}

export function formatRelativeTime(unixSeconds: number): string {
  if (!unixSeconds || unixSeconds <= 0) return "未更新"
  const diff = Math.max(0, Math.floor(Date.now() / 1000) - unixSeconds)
  if (diff < 60) return "刚刚"
  if (diff < 3600) return `${Math.floor(diff / 60)} 分钟前`
  if (diff < 86400) return `${Math.floor(diff / 3600)} 小时前`
  return `${Math.floor(diff / 86400)} 天前`
}

export function formatExpireDate(unixSeconds: number): string {
  if (!unixSeconds || unixSeconds <= 0) return "长期有效"
  const d = new Date(unixSeconds * 1000)
  if (Number.isNaN(d.getTime())) return "长期有效"
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, "0")
  const day = String(d.getDate()).padStart(2, "0")
  return `${y}-${m}-${day}`
}
