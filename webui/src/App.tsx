import * as React from "react"
import { cn } from "cn"
import {
  HomeIcon,
  LayersIcon,
  RefreshCwIcon,
  SettingsIcon,
  TerminalIcon,
} from "lucide-react"

import { DashboardSheet } from "@/components/dashboard-sheet"
import { OpsTab } from "@/components/ops-tab"
import { OverviewTab } from "@/components/overview-tab"
import { ProfilesTab } from "@/components/profiles-tab"
import { SettingsTab } from "@/components/settings-tab"
import { ThemeToggleButton } from "@/components/theme-toggle"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Toaster, toast } from "@/components/ui/toast"
import {
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
} from "@/components/ui/tooltip"
import {
  api,
  enableNativeEdgeToEdge,
  hapticTap,
  isPreviewMode,
  lsGet,
  lsSet,
  resolveDashboardUrl,
} from "@/lib/ksu"
import {
  type ProxyMode,
  type SystemInfo,
  type TetherMode,
  type UiPreset,
} from "@/lib/types"

const DEFAULT_INFO: SystemInfo = {
  running: false,
  paused: false,
  mode: "rule",
  version: "",
  port: 9090,
  secret: "",
  extUi: "",
  extUiName: "",
  extUiUrl: "",
  bundledUi: false,
  tunDev: "mihomo0",
  tunStack: "mixed",
  routing: "未运行",
  tether: "proxy",
  perappMode: "off",
  perappCount: 0,
  autoStart: true,
  valErr: "",
  hasBak: false,
  activeProfileId: "default",
  activeProfileName: "默认配置",
  activeProfileType: "local",
  profileCount: 1,
  overrideCount: 0,
}

export function App() {
  const [tab, setTab] = React.useState("home")
  const [info, setInfo] = React.useState<SystemInfo>(DEFAULT_INFO)
  const [initialLoading, setInitialLoading] = React.useState(true)
  const [refreshing, setRefreshing] = React.useState(false)
  const [busyAction, setBusyAction] = React.useState<string | null>(null)
  const [uiPreset, setUiPreset] = React.useState<UiPreset>(() => {
    const saved = lsGet("mt-ui-preset")
    if (
      saved === "config" ||
      saved === "zashboard" ||
      saved === "metacubexd" ||
      saved === "yacd" ||
      saved === "custom"
    ) {
      return saved
    }
    return "config"
  })
  const [uiCustomUrl, setUiCustomUrl] = React.useState(
    () => lsGet("mt-ui-custom") || ""
  )
  const [embedOpen, setEmbedOpen] = React.useState(false)

  const preview = isPreviewMode()

  const refreshInfo = React.useCallback(async (showToast = false) => {
    setRefreshing(true)
    try {
      const next = await api.getInfo()
      setInfo(next)
      if (showToast) toast.add({ title: "状态已刷新", type: "success" })
    } catch {
      if (showToast) toast.add({ title: "读取状态失败", type: "error" })
    } finally {
      setRefreshing(false)
      setInitialLoading(false)
    }
  }, [])

  React.useEffect(() => {
    enableNativeEdgeToEdge()
    refreshInfo(false)
  }, [refreshInfo])

  const handleTogglePower = async () => {
    hapticTap()
    setBusyAction("power")
    const starting = !info.running
    const tid = toast.add({
      title: starting ? "正在启动内核…" : "正在停止内核…",
      type: "loading",
      timeout: 0,
    })
    try {
      if (starting) {
        const out = await api.start()
        if (out.includes("started")) {
          toast.update(tid, { title: "内核已启动", type: "success", timeout: 2500 })
        } else if (out.includes("already running")) {
          toast.update(tid, { title: "内核已在运行", type: "info", timeout: 2500 })
        } else {
          toast.update(tid, {
            title: "启动失败",
            description: out.slice(0, 120),
            type: "error",
            timeout: 4500,
          })
        }
      } else {
        await api.stop()
        toast.update(tid, { title: "内核已停止", type: "info", timeout: 2500 })
      }
    } catch {
      toast.update(tid, { title: "操作失败", type: "error", timeout: 3500 })
    } finally {
      setBusyAction(null)
      await refreshInfo(false)
    }
  }

  const handleTogglePause = async () => {
    hapticTap()
    setBusyAction("pause")
    const resuming = info.paused
    const tid = toast.add({
      title: resuming ? "正在恢复代理…" : "正在暂停代理…",
      type: "loading",
      timeout: 0,
    })
    try {
      if (resuming) {
        await api.resume()
        toast.update(tid, { title: "代理已恢复", type: "success", timeout: 2500 })
      } else {
        await api.pause()
        toast.update(tid, { title: "已暂停为直连", type: "info", timeout: 2500 })
      }
    } catch {
      toast.update(tid, { title: "操作失败", type: "error", timeout: 3500 })
    } finally {
      setBusyAction(null)
      await refreshInfo(false)
    }
  }

  const handleReload = async () => {
    hapticTap()
    setBusyAction("reload")
    const tid = toast.add({
      title: "正在热重载配置…",
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.reload()
      if (/reloaded|validated|started/.test(out)) {
        toast.update(tid, { title: "配置已热重载", type: "success", timeout: 2500 })
      } else {
        toast.update(tid, {
          title: "重载失败",
          description: out.slice(0, 120),
          type: "error",
          timeout: 4500,
        })
      }
    } catch {
      toast.update(tid, { title: "重载失败", type: "error", timeout: 3500 })
    } finally {
      setBusyAction(null)
      await refreshInfo(false)
    }
  }

  const handleRestart = async () => {
    hapticTap()
    setBusyAction("restart")
    const tid = toast.add({
      title: "正在重启内核…",
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.restart()
      if (out.includes("started")) {
        toast.update(tid, { title: "内核已重启", type: "success", timeout: 2500 })
      } else {
        toast.update(tid, {
          title: "重启失败",
          description: out.slice(0, 120),
          type: "error",
          timeout: 4500,
        })
      }
    } catch {
      toast.update(tid, { title: "重启失败", type: "error", timeout: 3500 })
    } finally {
      setBusyAction(null)
      await refreshInfo(false)
    }
  }

  const handleSetMode = async (mode: ProxyMode) => {
    hapticTap()
    const prevMode = info.mode
    const label = { rule: "规则", global: "全局", direct: "直连" }[mode]
    setInfo((prev) => ({ ...prev, mode, paused: false }))
    const tid = toast.add({
      title: `正在切换为${label}模式…`,
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.setMode(mode)
      if (/^error:/i.test(out)) {
        setInfo((prev) => ({ ...prev, mode: prevMode }))
        toast.update(tid, {
          title: "切换模式失败",
          description: out.replace(/^error:\s*/i, ""),
          type: "error",
          timeout: 4000,
        })
      } else {
        toast.update(tid, {
          title: `已切换为${label}模式`,
          type: "success",
          timeout: 2200,
        })
      }
    } catch {
      setInfo((prev) => ({ ...prev, mode: prevMode }))
      toast.update(tid, { title: "切换模式失败", type: "error", timeout: 3500 })
    } finally {
      void refreshInfo(false)
    }
  }

  const handleSetTether = async (mode: TetherMode) => {
    hapticTap()
    const label = { proxy: "共享代理", bypass: "绕过直连", off: "关闭" }[mode]
    setInfo((prev) => ({ ...prev, tether: mode }))
    const tid = toast.add({
      title: `正在应用热点设置：${label}…`,
      type: "loading",
      timeout: 0,
    })
    try {
      await api.setTether(mode)
      toast.update(tid, {
        title: `热点共享：${label}`,
        type: "success",
        timeout: 2200,
      })
    } catch {
      toast.update(tid, { title: "切换热点共享失败", type: "error", timeout: 3500 })
    } finally {
      void refreshInfo(false)
    }
  }

  const handleToggleAutoStart = async (enabled: boolean) => {
    hapticTap()
    setInfo((prev) => ({ ...prev, autoStart: enabled }))
    try {
      await api.setAutoStart(enabled)
      toast.add({
        title: enabled ? "已开启开机自启" : "已关闭开机自启",
        type: "success",
      })
    } catch {
      toast.add({ title: "设置开机自启失败", type: "error" })
    }
  }

  const handleClearValErr = async () => {
    await api.clearValErr()
    setInfo((prev) => ({ ...prev, valErr: "" }))
  }

  const handleChangeUiPreset = (preset: UiPreset) => {
    setUiPreset(preset)
    lsSet("mt-ui-preset", preset)
  }

  const handleChangeUiCustomUrl = (url: string) => {
    setUiCustomUrl(url)
    lsSet("mt-ui-custom", url)
  }

  const dashboardUrl = resolveDashboardUrl(info, uiPreset, uiCustomUrl)

  const handleOpenExternal = async () => {
    if (!info.running) {
      toast.add({ title: "请先启动内核后再打开面板", type: "warning" })
      return
    }
    await api.openExternalUrl(dashboardUrl)
    toast.add({ title: "正在浏览器打开外部面板", type: "info" })
  }

  const handleOpenEmbed = () => {
    if (!info.running) {
      toast.add({ title: "请先启动内核后再打开面板", type: "warning" })
      return
    }
    setEmbedOpen(true)
  }

  const statusBadgeText = !info.running
    ? "未运行"
    : info.paused
      ? "已暂停"
      : "运行中"

  return (
    <TooltipProvider delay={500}>
      <Toaster>
        <div className="flex h-dvh w-full flex-col overflow-hidden bg-background text-foreground">
          {/* Native-Style Top App Bar (KernelSU + Android Edge-to-Edge Safe Area) */}
          <header className="w-full shrink-0 border-b border-border/60 bg-background/90 pt-[var(--app-safe-top)] backdrop-blur-xl">
            <div className="mx-auto flex h-14 w-full max-w-6xl items-center justify-between gap-3 px-4 md:px-6">
              <div className="flex min-w-0 items-center gap-2.5">
                <div className="flex size-8 shrink-0 items-center justify-center rounded-xl bg-primary text-primary-foreground shadow-xs">
                  <span className="text-xs font-bold tracking-tight">M</span>
                </div>
                <div className="flex min-w-0 flex-col">
                  <div className="flex items-center gap-2">
                    <h1 className="truncate text-[15px] font-semibold tracking-tight">
                      Mihomo TUN
                    </h1>
                    {preview && (
                      <Badge variant="outline" className="text-[10px]">
                        预览
                      </Badge>
                    )}
                  </div>
                  <div className="flex items-center gap-1.5 text-[11px] text-muted-foreground">
                    <span
                      className={cn(
                        "size-1.5 shrink-0 rounded-full",
                        info.running && !info.paused
                          ? "bg-status-ok"
                          : info.paused
                            ? "bg-status-warn"
                            : "bg-muted-foreground/45"
                      )}
                    />
                    <span className="truncate">
                      {statusBadgeText}
                      {info.version ? ` · v${info.version}` : ""}
                    </span>
                  </div>
                </div>
              </div>

              <div className="flex shrink-0 items-center gap-1">
                <Tooltip>
                  <TooltipTrigger
                    render={
                      <Button
                        variant="ghost"
                        size="icon"
                        aria-label="刷新状态"
                        onClick={() => refreshInfo(true)}
                      />
                    }
                  >
                    <RefreshCwIcon
                      className={cn(refreshing && "animate-spin")}
                    />
                  </TooltipTrigger>
                  <TooltipContent>刷新状态</TooltipContent>
                </Tooltip>

                <ThemeToggleButton />
              </div>
            </div>
          </header>

          {/* Locked App Shell: middle scroll pane + true native mobile bottom bar / desktop top strip */}
          <Tabs
            value={tab}
            onValueChange={(v) => setTab(String(v))}
            className="flex min-h-0 w-full flex-1 flex-col gap-0 overflow-hidden"
          >
            <nav className="order-2 w-full shrink-0 border-t border-border/60 bg-background/95 pb-[var(--app-safe-bottom)] backdrop-blur-xl md:order-1 md:border-t-0 md:border-b md:pb-0">
              <div className="mx-auto w-full max-w-6xl px-2 py-1 md:px-6 md:py-2">
                <TabsList className="grid !h-14 w-full grid-cols-4 bg-transparent p-0 md:inline-flex md:!h-9 md:w-auto md:gap-1 md:bg-muted/60 md:p-1">
                  <TabsTrigger
                    value="home"
                    className="group/nav flex h-full flex-col items-center justify-center gap-0.5 rounded-xl border-0 bg-transparent text-[11px] font-medium text-muted-foreground shadow-none transition-transform active:scale-95 data-active:!border-transparent data-active:!bg-transparent data-active:text-foreground data-active:!shadow-none dark:data-active:!border-transparent dark:data-active:!bg-transparent md:flex-row md:gap-1.5 md:rounded-md md:px-3.5 md:text-sm md:data-active:!bg-background md:data-active:!shadow-xs dark:md:data-active:!bg-background"
                  >
                    <span className="flex h-7 w-12 items-center justify-center rounded-full transition-colors group-data-active/nav:bg-secondary md:h-auto md:w-auto md:bg-transparent md:group-data-active/nav:bg-transparent">
                      <HomeIcon className="size-[18px] md:size-4" />
                    </span>
                    <span>概览</span>
                  </TabsTrigger>
                  <TabsTrigger
                    value="profiles"
                    className="group/nav flex h-full flex-col items-center justify-center gap-0.5 rounded-xl border-0 bg-transparent text-[11px] font-medium text-muted-foreground shadow-none transition-transform active:scale-95 data-active:!border-transparent data-active:!bg-transparent data-active:text-foreground data-active:!shadow-none dark:data-active:!border-transparent dark:data-active:!bg-transparent md:flex-row md:gap-1.5 md:rounded-md md:px-3.5 md:text-sm md:data-active:!bg-background md:data-active:!shadow-xs dark:md:data-active:!bg-background"
                  >
                    <span className="flex h-7 w-12 items-center justify-center rounded-full transition-colors group-data-active/nav:bg-secondary md:h-auto md:w-auto md:bg-transparent md:group-data-active/nav:bg-transparent">
                      <LayersIcon className="size-[18px] md:size-4" />
                    </span>
                    <span>订阅与配置</span>
                  </TabsTrigger>
                  <TabsTrigger
                    value="settings"
                    className="group/nav flex h-full flex-col items-center justify-center gap-0.5 rounded-xl border-0 bg-transparent text-[11px] font-medium text-muted-foreground shadow-none transition-transform active:scale-95 data-active:!border-transparent data-active:!bg-transparent data-active:text-foreground data-active:!shadow-none dark:data-active:!border-transparent dark:data-active:!bg-transparent md:flex-row md:gap-1.5 md:rounded-md md:px-3.5 md:text-sm md:data-active:!bg-background md:data-active:!shadow-xs dark:md:data-active:!bg-background"
                  >
                    <span className="flex h-7 w-12 items-center justify-center rounded-full transition-colors group-data-active/nav:bg-secondary md:h-auto md:w-auto md:bg-transparent md:group-data-active/nav:bg-transparent">
                      <SettingsIcon className="size-[18px] md:size-4" />
                    </span>
                    <span>设置</span>
                  </TabsTrigger>
                  <TabsTrigger
                    value="ops"
                    className="group/nav flex h-full flex-col items-center justify-center gap-0.5 rounded-xl border-0 bg-transparent text-[11px] font-medium text-muted-foreground shadow-none transition-transform active:scale-95 data-active:!border-transparent data-active:!bg-transparent data-active:text-foreground data-active:!shadow-none dark:data-active:!border-transparent dark:data-active:!bg-transparent md:flex-row md:gap-1.5 md:rounded-md md:px-3.5 md:text-sm md:data-active:!bg-background md:data-active:!shadow-xs dark:md:data-active:!bg-background"
                  >
                    <span className="flex h-7 w-12 items-center justify-center rounded-full transition-colors group-data-active/nav:bg-secondary md:h-auto md:w-auto md:bg-transparent md:group-data-active/nav:bg-transparent">
                      <TerminalIcon className="size-[18px] md:size-4" />
                    </span>
                    <span>运维</span>
                  </TabsTrigger>
                </TabsList>
              </div>
            </nav>

            <main className="order-1 min-h-0 flex-1 overflow-y-auto overscroll-y-contain [-webkit-overflow-scrolling:touch] md:order-2">
              <div className="mx-auto w-full max-w-6xl px-3.5 py-3.5 md:px-6 md:py-6">
                {initialLoading ? (
                  <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
                    <div className="flex flex-col gap-4 lg:col-span-7">
                      <Skeleton className="h-52 w-full rounded-xl" />
                      <Skeleton className="h-56 w-full rounded-xl" />
                    </div>
                    <div className="flex flex-col gap-4 lg:col-span-5">
                      <Skeleton className="h-56 w-full rounded-xl" />
                      <Skeleton className="h-44 w-full rounded-xl" />
                    </div>
                  </div>
                ) : (
                  <>
                    <TabsContent value="home" className="mt-0 w-full">
                      <OverviewTab
                        info={info}
                        busyAction={busyAction}
                        uiPreset={uiPreset}
                        uiCustomUrl={uiCustomUrl}
                        onTogglePower={handleTogglePower}
                        onTogglePause={handleTogglePause}
                        onReload={handleReload}
                        onRestart={handleRestart}
                        onSetMode={handleSetMode}
                        onSetTether={handleSetTether}
                        onToggleAutoStart={handleToggleAutoStart}
                        onClearValErr={handleClearValErr}
                        onChangeUiPreset={handleChangeUiPreset}
                        onChangeUiCustomUrl={handleChangeUiCustomUrl}
                        onOpenExternal={handleOpenExternal}
                        onOpenEmbed={handleOpenEmbed}
                        onJumpToProfiles={() => setTab("profiles")}
                      />
                    </TabsContent>

                    <TabsContent value="profiles" className="mt-0 w-full">
                      <ProfilesTab
                        hasBak={info.hasBak}
                        onRefreshInfo={() => refreshInfo(false)}
                      />
                    </TabsContent>

                    <TabsContent value="settings" className="mt-0 w-full">
                      <SettingsTab
                        initialPerAppMode={info.perappMode}
                        perAppCount={info.perappCount}
                        onRefreshInfo={() => refreshInfo(false)}
                      />
                    </TabsContent>

                    <TabsContent value="ops" className="mt-0 w-full">
                      <OpsTab onRefreshInfo={() => refreshInfo(false)} />
                    </TabsContent>
                  </>
                )}
              </div>
            </main>
          </Tabs>

          <DashboardSheet
            open={embedOpen}
            url={dashboardUrl}
            onOpenChange={setEmbedOpen}
            onOpenExternal={handleOpenExternal}
          />
        </div>
      </Toaster>
    </TooltipProvider>
  )
}

export default App
