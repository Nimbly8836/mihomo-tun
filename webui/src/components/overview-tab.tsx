import * as React from "react"
import { cn } from "cn"
import {
  AlertTriangleIcon,
  ArrowUpRightIcon,
  ChevronRightIcon,
  CopyIcon,
  ExternalLinkIcon,
  FileCode2Icon,
  GlobeIcon,
  LayersIcon,
  PauseIcon,
  PlayIcon,
  PowerIcon,
  RefreshCwIcon,
  RotateCcwIcon,
  TerminalIcon,
  XIcon,
} from "lucide-react"

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardAction,
  CardContent,
  CardDescription,
  CardFooter,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  Field,
  FieldContent,
  FieldDescription,
  FieldGroup,
  FieldLabel,
  FieldTitle,
} from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Separator } from "@/components/ui/separator"
import { Spinner } from "@/components/ui/spinner"
import { Switch } from "@/components/ui/switch"
import { toast } from "@/components/ui/toast"
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group"
import {
  type ProxyMode,
  type SystemInfo,
  type TetherMode,
  type UiPreset,
} from "@/lib/types"

interface OverviewTabProps {
  info: SystemInfo
  busyAction: string | null
  uiPreset: UiPreset
  uiCustomUrl: string
  onTogglePower: () => void
  onTogglePause: () => void
  onReload: () => void
  onRestart: () => void
  onSetMode: (mode: ProxyMode) => void
  onSetTether: (mode: TetherMode) => void
  onToggleAutoStart: (enabled: boolean) => void
  onClearValErr: () => void
  onChangeUiPreset: (preset: UiPreset) => void
  onChangeUiCustomUrl: (url: string) => void
  onOpenExternal: () => void
  onOpenEmbed: () => void
  onJumpToProfiles: () => void
}

const MODE_LABELS: Record<ProxyMode, string> = {
  rule: "规则分流",
  global: "全局代理",
  direct: "全局直连",
}

export function OverviewTab({
  info,
  busyAction,
  uiPreset,
  uiCustomUrl,
  onTogglePower,
  onTogglePause,
  onReload,
  onRestart,
  onSetMode,
  onSetTether,
  onToggleAutoStart,
  onClearValErr,
  onChangeUiPreset,
  onChangeUiCustomUrl,
  onOpenExternal,
  onOpenEmbed,
  onJumpToProfiles,
}: OverviewTabProps) {
  const connected = info.running && !info.paused
  const busy = busyAction !== null

  const presetItems: Array<{ value: UiPreset; label: string }> = React.useMemo(
    () => [
      {
        value: "config",
        label: info.extUi
          ? `跟随配置文件（${info.extUiName || info.extUi}）`
          : info.bundledUi
            ? "跟随配置文件（未指定 · 兜底内置 Zashboard）"
            : "跟随配置文件（未指定 · 在线 Zashboard）",
      },
      { value: "zashboard", label: "在线 Zashboard" },
      { value: "metacubexd", label: "在线 MetaCubeXD" },
      { value: "yacd", label: "在线 Yacd" },
      { value: "custom", label: "自定义面板 URL" },
    ],
    [info.bundledUi, info.extUi, info.extUiName]
  )

  const statusHeadline = !info.running
    ? "内核已停止"
    : info.paused
      ? "代理已暂停 · 当前直连"
      : `${MODE_LABELS[info.mode] || "运行中"}`

  const perappSummary =
    info.perappMode === "off"
      ? "分应用关闭"
      : info.perappMode === "blacklist"
        ? `黑名单 ${info.perappCount}`
        : `白名单 ${info.perappCount}`

  const copyCmd = async () => {
    const cmd = "su -c 'sh /data/adb/mihomo_tun/ctl.sh toggle'"
    try {
      await navigator.clipboard.writeText(cmd)
      toast.add({ title: "已复制快捷命令", type: "success" })
    } catch {
      toast.add({ title: "复制失败", type: "error" })
    }
  }

  return (
    <div className="flex w-full flex-col gap-4">
      {info.valErr && (
        <Alert variant="destructive">
          <AlertTriangleIcon />
          <AlertTitle className="flex items-center justify-between gap-2">
            <span>最近配置校验失败</span>
            <Button
              variant="ghost"
              size="icon-xs"
              onClick={onClearValErr}
              aria-label="清除校验错误"
            >
              <XIcon />
            </Button>
          </AlertTitle>
          <AlertDescription className="break-all">
            {info.valErr}
          </AlertDescription>
        </Alert>
      )}

      <div className="grid w-full grid-cols-1 gap-4 lg:grid-cols-12">
        {/* Left Primary Column */}
        <div className="flex flex-col gap-4 lg:col-span-7">
          {/* Hero Core Status & Control Card */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <span
                  className={cn(
                    "size-2.5 shrink-0 rounded-full transition-colors",
                    connected
                      ? "bg-status-ok"
                      : info.paused
                        ? "bg-status-warn"
                        : "bg-muted-foreground/40"
                  )}
                />
                <span>{statusHeadline}</span>
              </CardTitle>
              <CardDescription>
                {info.running
                  ? `${info.routing} · ${info.tunDev} (${info.tunStack}) · ${perappSummary}`
                  : "点击右侧按钮启动透明代理内核，或通过模块 Action 一键启停"}
              </CardDescription>
              <CardAction>
                <Button
                  size="default"
                  variant={
                    connected ? "default" : info.paused ? "secondary" : "default"
                  }
                  disabled={busy}
                  onClick={onTogglePower}
                >
                  {busyAction === "power" ? (
                    <Spinner data-icon="inline-start" />
                  ) : (
                    <PowerIcon data-icon="inline-start" />
                  )}
                  {info.running ? "停止" : "启动"}
                </Button>
              </CardAction>
            </CardHeader>

            <CardContent className="flex flex-col gap-3">
              {/* Compact Telemetry Strip */}
              <div className="grid grid-cols-3 gap-2">
                <div className="flex flex-col gap-0.5 rounded-lg border bg-muted/30 px-3 py-2">
                  <span className="text-[11px] text-muted-foreground">
                    TUN 接口
                  </span>
                  <span className="truncate text-sm font-medium">
                    {info.tunDev}
                  </span>
                </div>
                <div className="flex flex-col gap-0.5 rounded-lg border bg-muted/30 px-3 py-2">
                  <span className="text-[11px] text-muted-foreground">
                    控制端口
                  </span>
                  <span className="truncate text-sm font-medium">
                    :{info.port}
                  </span>
                </div>
                <div className="flex flex-col gap-0.5 rounded-lg border bg-muted/30 px-3 py-2">
                  <span className="text-[11px] text-muted-foreground">
                    分应用策略
                  </span>
                  <span className="truncate text-sm font-medium">
                    {perappSummary}
                  </span>
                </div>
              </div>

              {/* Active Profile Quick Strip */}
              <button
                type="button"
                onClick={onJumpToProfiles}
                className="flex w-full items-center justify-between gap-3 rounded-lg border bg-muted/40 px-3 py-2.5 text-left transition-colors hover:bg-muted/70 focus-visible:outline-2 focus-visible:outline-ring"
              >
                <div className="flex min-w-0 items-center gap-2.5">
                  <div className="flex size-8 shrink-0 items-center justify-center rounded-md border bg-background text-muted-foreground">
                    {info.activeProfileType === "remote" ? (
                      <GlobeIcon className="size-4" />
                    ) : (
                      <FileCode2Icon className="size-4" />
                    )}
                  </div>
                  <div className="flex min-w-0 flex-col gap-0.5">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-sm font-medium">
                        {info.activeProfileName}
                      </span>
                      <Badge
                        variant="secondary"
                        className="shrink-0 text-[10px]"
                      >
                        {info.activeProfileType === "remote" ? "订阅" : "本地"}
                      </Badge>
                    </div>
                    <span className="text-xs text-muted-foreground">
                      共 {info.profileCount} 个配置 · 点击管理或切换订阅
                    </span>
                  </div>
                </div>
                <ChevronRightIcon className="size-4 shrink-0 text-muted-foreground" />
              </button>

              {/* Secondary Lifecycle Actions */}
              <div className="grid grid-cols-3 gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={busy || !info.running}
                  onClick={onTogglePause}
                >
                  {busyAction === "pause" ? (
                    <Spinner data-icon="inline-start" />
                  ) : info.paused ? (
                    <PlayIcon data-icon="inline-start" />
                  ) : (
                    <PauseIcon data-icon="inline-start" />
                  )}
                  {info.paused ? "恢复" : "暂停"}
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={busy}
                  onClick={onReload}
                >
                  {busyAction === "reload" ? (
                    <Spinner data-icon="inline-start" />
                  ) : (
                    <RefreshCwIcon data-icon="inline-start" />
                  )}
                  热重载
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={busy || !info.running}
                  onClick={onRestart}
                >
                  {busyAction === "restart" ? (
                    <Spinner data-icon="inline-start" />
                  ) : (
                    <RotateCcwIcon data-icon="inline-start" />
                  )}
                  重启
                </Button>
              </div>
            </CardContent>
          </Card>

          {/* Routing & System Switches */}
          <Card>
            <CardHeader>
              <CardTitle>代理与网络行为</CardTitle>
              <CardDescription>所有选项均即时生效，无需重启内核</CardDescription>
            </CardHeader>
            <CardContent className="flex flex-col gap-4">
              <FieldGroup>
                <Field>
                  <FieldTitle id="proxy-mode-label">代理模式</FieldTitle>
                  <ToggleGroup
                    aria-labelledby="proxy-mode-label"
                    variant="outline"
                    spacing={0}
                    value={info.paused ? [] : [info.mode]}
                    onValueChange={(vals) => {
                      const next = vals[0] as ProxyMode | undefined
                      if (next) onSetMode(next)
                    }}
                    className="grid w-full grid-cols-3"
                  >
                    <ToggleGroupItem value="rule" className="w-full">
                      规则
                    </ToggleGroupItem>
                    <ToggleGroupItem value="global" className="w-full">
                      全局
                    </ToggleGroupItem>
                    <ToggleGroupItem value="direct" className="w-full">
                      直连
                    </ToggleGroupItem>
                  </ToggleGroup>
                </Field>

                <Field>
                  <FieldTitle id="tether-mode-label">
                    热点 / USB / 蓝牙共享
                  </FieldTitle>
                  <ToggleGroup
                    aria-labelledby="tether-mode-label"
                    variant="outline"
                    spacing={0}
                    value={[info.tether]}
                    onValueChange={(vals) => {
                      const next = vals[0] as TetherMode | undefined
                      if (next) onSetTether(next)
                    }}
                    className="grid w-full grid-cols-3"
                  >
                    <ToggleGroupItem value="proxy" className="w-full">
                      共享代理
                    </ToggleGroupItem>
                    <ToggleGroupItem value="bypass" className="w-full">
                      绕过直连
                    </ToggleGroupItem>
                    <ToggleGroupItem value="off" className="w-full">
                      关闭
                    </ToggleGroupItem>
                  </ToggleGroup>
                </Field>

                <Separator />

                <Field orientation="horizontal">
                  <FieldContent>
                    <FieldLabel htmlFor="auto-start-switch">
                      开机自动启动
                    </FieldLabel>
                    <FieldDescription>
                      等待 Android 默认路由就绪后自动拉起 mihomo 内核
                    </FieldDescription>
                  </FieldContent>
                  <Switch
                    id="auto-start-switch"
                    checked={info.autoStart}
                    onCheckedChange={onToggleAutoStart}
                  />
                </Field>
              </FieldGroup>
            </CardContent>
          </Card>
        </div>

        {/* Right Secondary Column */}
        <div className="flex flex-col gap-4 lg:col-span-5">
          {/* External Dashboard Card */}
          <Card className="flex-1">
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <LayersIcon className="size-4 text-muted-foreground" />
                <span>外部 Web 面板</span>
              </CardTitle>
              <CardDescription>
                直连 127.0.0.1:{info.port} 管理节点、测速、连接与规则，零 Root
                轮询开销
              </CardDescription>
            </CardHeader>
            <CardContent className="flex flex-col gap-3">
              <FieldGroup>
                <Field>
                  <FieldLabel>面板来源</FieldLabel>
                  <Select
                    items={presetItems}
                    value={uiPreset}
                    onValueChange={(val) => {
                      if (val) onChangeUiPreset(val as UiPreset)
                    }}
                  >
                    <SelectTrigger className="w-full">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectGroup>
                        {presetItems.map((it) => (
                          <SelectItem key={it.value} value={it.value}>
                            {it.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </Field>

                {uiPreset === "custom" && (
                  <Field>
                    <FieldLabel htmlFor="custom-ui-url">
                      自定义面板 URL
                    </FieldLabel>
                    <Input
                      id="custom-ui-url"
                      placeholder="http(s)://...（支持 {port} 和 {secret} 占位符）"
                      value={uiCustomUrl}
                      onChange={(e) => onChangeUiCustomUrl(e.target.value)}
                    />
                  </Field>
                )}
              </FieldGroup>

              <div className="flex flex-col gap-1.5 rounded-lg border bg-muted/30 px-3 py-2.5">
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="shrink-0 text-muted-foreground">
                    配置 external-ui
                  </span>
                  <div className="flex min-w-0 items-center gap-1.5">
                    <code className="truncate font-mono text-foreground">
                      {info.extUi || "未配置"}
                    </code>
                    <Badge variant="secondary" className="shrink-0 text-[10px]">
                      {info.extUi
                        ? "来自配置"
                        : info.bundledUi
                          ? "内置兜底"
                          : "在线兜底"}
                    </Badge>
                  </div>
                </div>
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="shrink-0 text-muted-foreground">
                    本地入口
                  </span>
                  <code className="truncate font-mono text-foreground">
                    http://127.0.0.1:{info.port}
                    {info.extUiName
                      ? `/ui/${info.extUiName.replace(/^\/+|\/+$/g, "")}/`
                      : "/ui/"}
                  </code>
                </div>
              </div>
            </CardContent>
            <CardFooter className="mt-auto grid grid-cols-2 gap-2">
              <Button onClick={onOpenExternal} className="w-full">
                <ExternalLinkIcon data-icon="inline-start" />
                浏览器打开
              </Button>
              <Button
                variant="outline"
                onClick={onOpenEmbed}
                className="w-full"
              >
                <ArrowUpRightIcon data-icon="inline-start" />
                页内打开
              </Button>
            </CardFooter>
          </Card>

          {/* Quick CLI & Action Shortcut Card */}
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <TerminalIcon className="size-4 text-muted-foreground" />
                <span>快捷启停与命令行</span>
              </CardTitle>
              <CardDescription>
                在管理器模块卡片点击「运行 / Action」可直接一键开关代理
              </CardDescription>
            </CardHeader>
            <CardContent className="flex flex-col gap-2.5">
              <div className="flex items-center justify-between gap-2 rounded-lg border bg-muted/35 px-3 py-2">
                <code className="truncate font-mono text-xs text-foreground/90">
                  su -c &apos;sh /data/adb/mihomo_tun/ctl.sh toggle&apos;
                </code>
                <Button
                  variant="ghost"
                  size="icon-xs"
                  aria-label="复制命令"
                  onClick={copyCmd}
                >
                  <CopyIcon />
                </Button>
              </div>
              <p className="text-xs text-muted-foreground">
                支持子命令：start / stop / restart / toggle / pause / resume /
                reload / profile_update_all
              </p>
            </CardContent>
          </Card>
        </div>
      </div>
    </div>
  )
}
