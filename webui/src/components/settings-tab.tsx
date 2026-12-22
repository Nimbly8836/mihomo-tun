import * as React from "react"
import {
  CheckIcon,
  CpuIcon,
  Grid2x2Icon,
  NetworkIcon,
  RotateCcwIcon,
  ShieldCheckIcon,
  SlidersHorizontalIcon,
} from "lucide-react"

import { AppsTab } from "@/components/apps-tab"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardAction,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  Field,
  FieldDescription,
  FieldGroup,
  FieldLabel,
  FieldTitle,
} from "@/components/ui/field"
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Separator } from "@/components/ui/separator"
import { Skeleton } from "@/components/ui/skeleton"
import { Spinner } from "@/components/ui/spinner"
import { toast } from "@/components/ui/toast"
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group"
import { api, hapticTap } from "@/lib/ksu"
import {
  DEFAULT_OVERRIDES,
  type OverrideBool,
  type OverrideDisableMixed,
  type OverrideDnsMode,
  type OverrideFindProcess,
  type OverrideLogLevel,
  type OverrideTunDevice,
  type OverrideTunMtu,
  type OverrideTunStack,
  type PerAppMode,
  type RuntimeOverrides,
} from "@/lib/types"

interface SettingsTabProps {
  initialPerAppMode: PerAppMode
  perAppCount: number
  onRefreshInfo: () => Promise<void>
}

type SettingsSection = "overrides" | "perapp"

const LOG_LEVEL_ITEMS: Array<{ value: OverrideLogLevel; label: string }> = [
  { value: "config", label: "跟随配置文件" },
  { value: "silent", label: "silent（静默）" },
  { value: "error", label: "error（仅错误）" },
  { value: "warning", label: "warning（警告）" },
  { value: "info", label: "info（常规）" },
  { value: "debug", label: "debug（调试排障）" },
]

function countActiveOverrides(ov: RuntimeOverrides): number {
  return Object.values(ov).filter((v) => v !== "config").length
}

function sameOverrides(a: RuntimeOverrides, b: RuntimeOverrides): boolean {
  return (
    a.ipv6 === b.ipv6 &&
    a.tunStack === b.tunStack &&
    a.strictRoute === b.strictRoute &&
    a.tunMtu === b.tunMtu &&
    a.tunDevice === b.tunDevice &&
    a.dnsMode === b.dnsMode &&
    a.disableMixedPort === b.disableMixedPort &&
    a.allowLan === b.allowLan &&
    a.tcpConcurrent === b.tcpConcurrent &&
    a.unifiedDelay === b.unifiedDelay &&
    a.findProcessMode === b.findProcessMode &&
    a.logLevel === b.logLevel
  )
}

export function SettingsTab({
  initialPerAppMode,
  perAppCount,
  onRefreshInfo,
}: SettingsTabProps) {
  const [section, setSection] = React.useState<SettingsSection>("overrides")
  const [loading, setLoading] = React.useState(true)
  const [saving, setSaving] = React.useState(false)
  const [savedOv, setSavedOv] = React.useState<RuntimeOverrides>(DEFAULT_OVERRIDES)
  const [ov, setOv] = React.useState<RuntimeOverrides>(DEFAULT_OVERRIDES)

  React.useEffect(() => {
    let cancelled = false
    setLoading(true)
    api
      .getOverrides()
      .then((res) => {
        if (cancelled) return
        setSavedOv(res)
        setOv(res)
      })
      .catch(() => {
        if (!cancelled) toast.add({ title: "读取覆写设置失败", type: "error" })
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  const activeCount = countActiveOverrides(ov)
  const isDirty = !sameOverrides(ov, savedOv)

  const handleSaveOverrides = async (target: RuntimeOverrides = ov) => {
    hapticTap()
    setSaving(true)
    const tid = toast.add({
      title: "正在应用覆写设置…",
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.saveOverrides(target)
      if (/reloaded|validated|started|applied/.test(out)) {
        setSavedOv(target)
        setOv(target)
        toast.update(tid, {
          title: "运行时覆写已保存并生效",
          description: "仅作用于临时 runtime.yaml，原始配置文件未改动",
          type: "success",
          timeout: 2600,
        })
      } else {
        toast.update(tid, {
          title: "保存失败（已自动回滚）",
          description: out.slice(0, 120),
          type: "error",
          timeout: 4500,
        })
      }
      void onRefreshInfo()
    } catch {
      toast.update(tid, {
        title: "保存覆写设置失败",
        type: "error",
        timeout: 3500,
      })
    } finally {
      setSaving(false)
    }
  }

  const handleApplyBankingStealthPreset = () => {
    hapticTap()
    const next: RuntimeOverrides = {
      ...ov,
      tunDevice: "eth9",
      dnsMode: "redir-host",
      allowLan: "false",
      disableMixedPort: "true",
    }
    setOv(next)
    toast.add({
      title: "已填入「银行防检测」预设",
      description: "点击下方「保存并应用」即刻生效",
      type: "info",
    })
  }

  const handleResetAll = () => {
    hapticTap(5)
    setOv({ ...DEFAULT_OVERRIDES })
  }

  return (
    <div className="flex w-full flex-col gap-4">
      {/* Section Switcher */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <ToggleGroup
          variant="outline"
          spacing={0}
          value={[section]}
          onValueChange={(vals) => {
            const next = vals[0] as SettingsSection | undefined
            if (next) setSection(next)
          }}
          className="grid w-full grid-cols-2 sm:inline-flex sm:w-auto"
        >
          <ToggleGroupItem value="overrides" className="gap-1.5 px-4">
            <SlidersHorizontalIcon className="size-4" />
            <span>行为覆盖</span>
            {activeCount > 0 && (
              <Badge variant="secondary" className="ml-0.5 text-[10px]">
                {activeCount}
              </Badge>
            )}
          </ToggleGroupItem>
          <ToggleGroupItem value="perapp" className="gap-1.5 px-4">
            <Grid2x2Icon className="size-4" />
            <span>分应用代理</span>
            {initialPerAppMode !== "off" && (
              <Badge variant="secondary" className="ml-0.5 text-[10px]">
                {perAppCount}
              </Badge>
            )}
          </ToggleGroupItem>
        </ToggleGroup>

        {section === "overrides" && (
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={saving || activeCount === 0}
              onClick={handleResetAll}
            >
              <RotateCcwIcon data-icon="inline-start" />
              全部跟随配置
            </Button>
          </div>
        )}
      </div>

      {section === "perapp" ? (
        <AppsTab
          initialMode={initialPerAppMode}
          onRefreshInfo={onRefreshInfo}
          onOpenStealthSettings={() => setSection("overrides")}
        />
      ) : loading ? (
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          <Skeleton className="h-80 w-full rounded-xl" />
          <Skeleton className="h-80 w-full rounded-xl" />
        </div>
      ) : (
        <div className="flex flex-col gap-4">
          {/* Card 0: Banking & Anti-Detection Stealth Card */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <ShieldCheckIcon className="size-4 text-muted-foreground" />
                <span>银行 App / 防代理检测隐匿</span>
              </CardTitle>
              <CardDescription>
                针对银行 / 金融类 App 的网卡名扫描、198.18 假 IP 探测与本地端口探测进行隐匿
              </CardDescription>
              <CardAction>
                <Button
                  size="sm"
                  variant="secondary"
                  disabled={saving}
                  onClick={handleApplyBankingStealthPreset}
                >
                  一键填入推荐
                </Button>
              </CardAction>
            </CardHeader>
            <CardContent>
              <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
                <Field>
                  <div className="flex items-center justify-between gap-2">
                    <FieldTitle id="ov-dev-label">隐匿 TUN 网卡名</FieldTitle>
                    {ov.tunDevice !== "config" && (
                      <Badge variant="secondary" className="text-[10px]">
                        已覆盖
                      </Badge>
                    )}
                  </div>
                  <ToggleGroup
                    aria-labelledby="ov-dev-label"
                    variant="outline"
                    spacing={0}
                    value={[ov.tunDevice]}
                    onValueChange={(vals) => {
                      const next = vals[0] as OverrideTunDevice | undefined
                      if (next) setOv((p) => ({ ...p, tunDevice: next }))
                    }}
                    className="grid w-full grid-cols-3"
                  >
                    <ToggleGroupItem value="config" className="w-full text-xs">
                      跟随配置
                    </ToggleGroupItem>
                    <ToggleGroupItem value="eth9" className="w-full text-xs">
                      eth9
                    </ToggleGroupItem>
                    <ToggleGroupItem value="ccmni9" className="w-full text-xs">
                      ccmni9
                    </ToggleGroupItem>
                  </ToggleGroup>
                  <FieldDescription>
                    避开含 utun / mihomo 字样的网卡名（银行 App 重点检测项）
                  </FieldDescription>
                </Field>

                <Field>
                  <div className="flex items-center justify-between gap-2">
                    <FieldTitle id="ov-dnsmode-label">DNS 增强模式</FieldTitle>
                    {ov.dnsMode !== "config" && (
                      <Badge variant="secondary" className="text-[10px]">
                        已覆盖
                      </Badge>
                    )}
                  </div>
                  <ToggleGroup
                    aria-labelledby="ov-dnsmode-label"
                    variant="outline"
                    spacing={0}
                    value={[ov.dnsMode]}
                    onValueChange={(vals) => {
                      const next = vals[0] as OverrideDnsMode | undefined
                      if (next) setOv((p) => ({ ...p, dnsMode: next }))
                    }}
                    className="grid w-full grid-cols-3"
                  >
                    <ToggleGroupItem value="config" className="w-full text-xs">
                      跟随配置
                    </ToggleGroupItem>
                    <ToggleGroupItem
                      value="redir-host"
                      className="w-full text-xs"
                    >
                      redir-host
                    </ToggleGroupItem>
                    <ToggleGroupItem value="fake-ip" className="w-full text-xs">
                      fake-ip
                    </ToggleGroupItem>
                  </ToggleGroup>
                  <FieldDescription>
                    黑名单模式下改为 redir-host，防止系统 DNS 把 198.18 假 IP 泄漏给银行 App
                  </FieldDescription>
                </Field>

                <Field>
                  <div className="flex items-center justify-between gap-2">
                    <FieldTitle id="ov-nomixed-label">本地代理端口</FieldTitle>
                    {ov.disableMixedPort !== "config" && (
                      <Badge variant="secondary" className="text-[10px]">
                        已覆盖
                      </Badge>
                    )}
                  </div>
                  <ToggleGroup
                    aria-labelledby="ov-nomixed-label"
                    variant="outline"
                    spacing={0}
                    value={[ov.disableMixedPort]}
                    onValueChange={(vals) => {
                      const next = vals[0] as OverrideDisableMixed | undefined
                      if (next) setOv((p) => ({ ...p, disableMixedPort: next }))
                    }}
                    className="grid w-full grid-cols-2"
                  >
                    <ToggleGroupItem value="config" className="w-full text-xs">
                      跟随配置
                    </ToggleGroupItem>
                    <ToggleGroupItem value="true" className="w-full text-xs">
                      强制关闭 (0)
                    </ToggleGroupItem>
                  </ToggleGroup>
                  <FieldDescription>
                    纯 TUN 模式下可关闭 7890/7897 本地端口，防止 App 探测代理端口
                  </FieldDescription>
                </Field>
              </div>
            </CardContent>
          </Card>

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            {/* Card 1: TUN & Network Overrides */}
            <Card>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <NetworkIcon className="size-4 text-muted-foreground" />
                  <span>TUN 与网络行为覆盖</span>
                </CardTitle>
                <CardDescription>
                  仅在生成临时 runtime.yaml 时覆写，绝不修改你的 config.yaml 或订阅原文
                </CardDescription>
              </CardHeader>
              <CardContent>
                <FieldGroup>
                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-ipv6-label">IPv6 策略</FieldTitle>
                      {ov.ipv6 !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-ipv6-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.ipv6]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideBool | undefined
                        if (next) setOv((p) => ({ ...p, ipv6: next }))
                      }}
                      className="grid w-full grid-cols-3"
                    >
                      <ToggleGroupItem value="config" className="w-full">
                        跟随配置
                      </ToggleGroupItem>
                      <ToggleGroupItem value="true" className="w-full">
                        强制开启
                      </ToggleGroupItem>
                      <ToggleGroupItem value="false" className="w-full">
                        强制关闭
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      强制关闭时将同步启用 TUN IPv6 拦截，防止 IPv6 流量泄漏或无响应
                    </FieldDescription>
                  </Field>

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-stack-label">TUN 协议栈</FieldTitle>
                      {ov.tunStack !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-stack-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.tunStack]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideTunStack | undefined
                        if (next) setOv((p) => ({ ...p, tunStack: next }))
                      }}
                      className="grid w-full grid-cols-5"
                    >
                      <ToggleGroupItem value="config" className="w-full text-xs">
                        跟随
                      </ToggleGroupItem>
                      <ToggleGroupItem value="mixed" className="w-full text-xs">
                        mixed
                      </ToggleGroupItem>
                      <ToggleGroupItem value="system" className="w-full text-xs">
                        system
                      </ToggleGroupItem>
                      <ToggleGroupItem value="gvisor" className="w-full text-xs">
                        gvisor
                      </ToggleGroupItem>
                      <ToggleGroupItem value="mips" className="w-full text-xs">
                        mips
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      mixed 均衡推荐，system 吞吐高省电，gvisor 兼容性最强，mips 为 Mihomo 新版协议栈
                    </FieldDescription>
                  </Field>

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-strict-label">
                        TUN 严格路由（strict-route）
                      </FieldTitle>
                      {ov.strictRoute !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-strict-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.strictRoute]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideBool | undefined
                        if (next) setOv((p) => ({ ...p, strictRoute: next }))
                      }}
                      className="grid w-full grid-cols-3"
                    >
                      <ToggleGroupItem value="config" className="w-full">
                        跟随配置
                      </ToggleGroupItem>
                      <ToggleGroupItem value="true" className="w-full">
                        开启
                      </ToggleGroupItem>
                      <ToggleGroupItem value="false" className="w-full">
                        关闭
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      遇局域网设备互访异常或热点共享受阻时可尝试关闭
                    </FieldDescription>
                  </Field>

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-mtu-label">TUN MTU</FieldTitle>
                      {ov.tunMtu !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-mtu-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.tunMtu]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideTunMtu | undefined
                        if (next) setOv((p) => ({ ...p, tunMtu: next }))
                      }}
                      className="grid w-full grid-cols-5"
                    >
                      <ToggleGroupItem value="config" className="w-full text-xs">
                        跟随
                      </ToggleGroupItem>
                      <ToggleGroupItem value="9000" className="w-full text-xs">
                        9000
                      </ToggleGroupItem>
                      <ToggleGroupItem value="1500" className="w-full text-xs">
                        1500
                      </ToggleGroupItem>
                      <ToggleGroupItem value="1400" className="w-full text-xs">
                        1400
                      </ToggleGroupItem>
                      <ToggleGroupItem value="1280" className="w-full text-xs">
                        1280
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      部分运营商/校园网大 MTU 易断流或卡顿，可改为 1500 或 1400
                    </FieldDescription>
                  </Field>
                </FieldGroup>
              </CardContent>
            </Card>

            {/* Card 2: Core Performance & Debug Overrides */}
            <Card>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <CpuIcon className="size-4 text-muted-foreground" />
                  <span>内核性能与通用覆盖</span>
                </CardTitle>
                <CardDescription>
                  针对连接并发、测速精度、局域网共享与排障日志的常用快捷覆盖
                </CardDescription>
              </CardHeader>
              <CardContent>
                <FieldGroup>
                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-lan-label">
                        允许局域网连接（allow-lan）
                      </FieldTitle>
                      {ov.allowLan !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-lan-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.allowLan]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideBool | undefined
                        if (next) setOv((p) => ({ ...p, allowLan: next }))
                      }}
                      className="grid w-full grid-cols-3"
                    >
                      <ToggleGroupItem value="config" className="w-full">
                        跟随配置
                      </ToggleGroupItem>
                      <ToggleGroupItem value="true" className="w-full">
                        开启
                      </ToggleGroupItem>
                      <ToggleGroupItem value="false" className="w-full">
                        关闭
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      允许同一 Wi-Fi / 热点下的其他设备连接本机代理端口
                    </FieldDescription>
                  </Field>

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-tcp-label">
                        TCP 并发（tcp-concurrent）
                      </FieldTitle>
                      {ov.tcpConcurrent !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-tcp-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.tcpConcurrent]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideBool | undefined
                        if (next) setOv((p) => ({ ...p, tcpConcurrent: next }))
                      }}
                      className="grid w-full grid-cols-3"
                    >
                      <ToggleGroupItem value="config" className="w-full">
                        跟随配置
                      </ToggleGroupItem>
                      <ToggleGroupItem value="true" className="w-full">
                        开启
                      </ToggleGroupItem>
                      <ToggleGroupItem value="false" className="w-full">
                        关闭
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      同时尝试域名解析出的多个 IP，加快首包响应
                    </FieldDescription>
                  </Field>

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-delay-label">
                        统一延迟（unified-delay）
                      </FieldTitle>
                      {ov.unifiedDelay !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-delay-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.unifiedDelay]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideBool | undefined
                        if (next) setOv((p) => ({ ...p, unifiedDelay: next }))
                      }}
                      className="grid w-full grid-cols-3"
                    >
                      <ToggleGroupItem value="config" className="w-full">
                        跟随配置
                      </ToggleGroupItem>
                      <ToggleGroupItem value="true" className="w-full">
                        开启
                      </ToggleGroupItem>
                      <ToggleGroupItem value="false" className="w-full">
                        关闭
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      二次握手测速消除不同协议握手差异，延迟更贴近真实访问
                    </FieldDescription>
                  </Field>

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldTitle id="ov-proc-label">
                        进程匹配（find-process-mode）
                      </FieldTitle>
                      {ov.findProcessMode !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <ToggleGroup
                      aria-labelledby="ov-proc-label"
                      variant="outline"
                      spacing={0}
                      value={[ov.findProcessMode]}
                      onValueChange={(vals) => {
                        const next = vals[0] as OverrideFindProcess | undefined
                        if (next) setOv((p) => ({ ...p, findProcessMode: next }))
                      }}
                      className="grid w-full grid-cols-4"
                    >
                      <ToggleGroupItem value="config" className="w-full text-xs">
                        跟随
                      </ToggleGroupItem>
                      <ToggleGroupItem value="strict" className="w-full text-xs">
                        strict
                      </ToggleGroupItem>
                      <ToggleGroupItem value="always" className="w-full text-xs">
                        always
                      </ToggleGroupItem>
                      <ToggleGroupItem value="off" className="w-full text-xs">
                        off
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      无需 PROCESS-NAME 规则时设为 off 可降低后台唤醒与耗电
                    </FieldDescription>
                  </Field>

                  <Separator />

                  <Field>
                    <div className="flex items-center justify-between gap-2">
                      <FieldLabel>日志级别（log-level）</FieldLabel>
                      {ov.logLevel !== "config" && (
                        <Badge variant="secondary" className="text-[10px]">
                          已覆盖
                        </Badge>
                      )}
                    </div>
                    <Select
                      items={LOG_LEVEL_ITEMS}
                      value={ov.logLevel}
                      onValueChange={(val) => {
                        if (val) {
                          setOv((p) => ({
                            ...p,
                            logLevel: val as OverrideLogLevel,
                          }))
                        }
                      }}
                    >
                      <SelectTrigger className="w-full">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectGroup>
                          {LOG_LEVEL_ITEMS.map((it) => (
                            <SelectItem key={it.value} value={it.value}>
                              {it.label}
                            </SelectItem>
                          ))}
                        </SelectGroup>
                      </SelectContent>
                    </Select>
                    <FieldDescription>
                      排查连接问题可临时切到 debug，日常使用建议 warning 或 info
                    </FieldDescription>
                  </Field>
                </FieldGroup>
              </CardContent>
            </Card>
          </div>

          {/* Sticky Apply Bar */}
          <Card className="sticky bottom-2 bg-card/95 shadow-md backdrop-blur-md">
            <CardContent className="flex flex-wrap items-center justify-between gap-3 py-3">
              <div className="flex min-w-0 flex-col">
                <div className="flex items-center gap-2">
                  <span className="text-sm font-medium">
                    当前覆盖 {activeCount} 项行为
                  </span>
                  {isDirty && (
                    <Badge variant="outline" className="text-[10px]">
                      有未保存更改
                    </Badge>
                  )}
                </div>
                <span className="text-xs text-muted-foreground">
                  应用前将自动执行 mihomo -t 校验并热重载，不改动原配置
                </span>
              </div>
              <div className="flex items-center gap-2">
                {isDirty && (
                  <Button
                    variant="outline"
                    size="sm"
                    disabled={saving}
                    onClick={() => setOv(savedOv)}
                  >
                    撤销更改
                  </Button>
                )}
                <Button
                  size="sm"
                  disabled={saving || !isDirty}
                  onClick={() => handleSaveOverrides()}
                >
                  {saving ? (
                    <Spinner data-icon="inline-start" />
                  ) : (
                    <CheckIcon data-icon="inline-start" />
                  )}
                  保存并应用
                </Button>
              </div>
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  )
}
