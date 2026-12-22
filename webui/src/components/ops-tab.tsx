import * as React from "react"
import {
  ActivityIcon,
  CopyIcon,
  DownloadCloudIcon,
  RefreshCwIcon,
  TerminalIcon,
  Trash2Icon,
  WrenchIcon,
} from "lucide-react"

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { ScrollArea } from "@/components/ui/scroll-area"
import { Skeleton } from "@/components/ui/skeleton"
import { Spinner } from "@/components/ui/spinner"
import { toast } from "@/components/ui/toast"
import { api } from "@/lib/ksu"

interface OpsTabProps {
  onRefreshInfo: () => Promise<void>
}

export function OpsTab({ onRefreshInfo }: OpsTabProps) {
  const [loading, setLoading] = React.useState(true)
  const [diag, setDiag] = React.useState("")
  const [logs, setLogs] = React.useState("")
  const [updatingCore, setUpdatingCore] = React.useState(false)
  const [updateMsg, setUpdateMsg] = React.useState("")
  const [cleaning, setCleaning] = React.useState(false)

  const refresh = React.useCallback(async (showToast = false) => {
    setLoading(true)
    try {
      const res = await api.loadOps()
      setDiag(res.diag)
      setLogs(res.logs)
      if (showToast) toast.add({ title: "诊断与日志已刷新", type: "success" })
    } catch {
      toast.add({ title: "加载运维信息失败", type: "error" })
    } finally {
      setLoading(false)
    }
  }, [])

  React.useEffect(() => {
    refresh(false)
  }, [refresh])

  const copyText = async (text: string, msg: string) => {
    if (!text.trim()) {
      toast.add({ title: "暂无内容可复制", type: "info" })
      return
    }
    try {
      await navigator.clipboard.writeText(text)
      toast.add({ title: msg, type: "success" })
    } catch {
      toast.add({ title: "复制失败", type: "error" })
    }
  }

  const handleUpdateCore = async () => {
    setUpdatingCore(true)
    setUpdateMsg("开始检查更新…")
    try {
      await api.updateCore((line) => setUpdateMsg(line))
      await onRefreshInfo()
      await refresh(false)
      toast.add({ title: "内核检查完成", type: "success" })
    } catch {
      toast.add({ title: "更新内核失败", type: "error" })
    } finally {
      setUpdatingCore(false)
    }
  }

  const handleCleanupRoutes = async () => {
    setCleaning(true)
    try {
      await api.cleanupRoutes()
      await onRefreshInfo()
      await refresh(false)
      toast.add({ title: "已清理残留策略路由与 TUN 规则", type: "success" })
    } catch {
      toast.add({ title: "清理路由失败", type: "error" })
    } finally {
      setCleaning(false)
    }
  }

  const handleClearLogs = async () => {
    try {
      await api.clearLogs()
      setLogs("")
      toast.add({ title: "内核日志已清空", type: "success" })
    } catch {
      toast.add({ title: "清空日志失败", type: "error" })
    }
  }

  return (
    <div className="flex flex-col gap-4">
      {/* Core & Route Maintenance + CLI Shortcut */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <Card className="lg:col-span-7">
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <WrenchIcon className="size-4 text-muted-foreground" />
              <span>内核与路由维护</span>
            </CardTitle>
            <CardDescription>
              支持在线校验更新 mihomo 内核（失败自动回滚）或一键清理异常残留策略路由
            </CardDescription>
          </CardHeader>
          <CardContent className="flex flex-col gap-3">
            <div className="grid grid-cols-2 gap-2">
              <Button
                variant="outline"
                disabled={updatingCore}
                onClick={handleUpdateCore}
              >
                {updatingCore ? (
                  <Spinner data-icon="inline-start" />
                ) : (
                  <DownloadCloudIcon data-icon="inline-start" />
                )}
                在线更新内核
              </Button>

              <AlertDialog>
                <AlertDialogTrigger
                  render={
                    <Button variant="destructive" disabled={cleaning} />
                  }
                >
                  {cleaning ? (
                    <Spinner data-icon="inline-start" />
                  ) : (
                    <Trash2Icon data-icon="inline-start" />
                  )}
                  清理残留路由
                </AlertDialogTrigger>
                <AlertDialogContent>
                  <AlertDialogHeader>
                    <AlertDialogTitle>确认清理残留策略路由？</AlertDialogTitle>
                    <AlertDialogDescription>
                      将清除 table 2022 策略规则、防回环标记及热点转发链并恢复直连网络，适用于内核异常退出后的排障。
                    </AlertDialogDescription>
                  </AlertDialogHeader>
                  <AlertDialogFooter>
                    <AlertDialogCancel>取消</AlertDialogCancel>
                    <AlertDialogAction
                      variant="destructive"
                      onClick={handleCleanupRoutes}
                    >
                      确认清理
                    </AlertDialogAction>
                  </AlertDialogFooter>
                </AlertDialogContent>
              </AlertDialog>
            </div>

            {updateMsg && (
              <div className="rounded-lg border bg-muted/40 px-3 py-2 font-mono text-xs text-muted-foreground">
                {updateMsg}
              </div>
            )}
          </CardContent>
        </Card>

        <Card className="lg:col-span-5">
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <TerminalIcon className="size-4 text-muted-foreground" />
              <span>命令行快捷控制</span>
            </CardTitle>
            <CardDescription>
              管理器模块「运行 / Action」按钮也可一键开关透明代理
            </CardDescription>
          </CardHeader>
          <CardContent className="flex flex-col gap-2">
            <div className="flex items-center justify-between gap-2 rounded-lg border bg-muted/35 px-3 py-2">
              <code className="truncate font-mono text-xs text-foreground/90">
                su -c &apos;sh /data/adb/mihomo_tun/ctl.sh toggle&apos;
              </code>
              <Button
                variant="ghost"
                size="icon-xs"
                aria-label="复制命令"
                onClick={() =>
                  copyText(
                    "su -c 'sh /data/adb/mihomo_tun/ctl.sh toggle'",
                    "已复制快捷命令"
                  )
                }
              >
                <CopyIcon />
              </Button>
            </div>
            <p className="text-xs text-muted-foreground">
              子命令：start / stop / restart / toggle / pause / resume / reload
              / profile_update_all
            </p>
          </CardContent>
        </Card>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        {/* Diagnostics */}
        <Card>
          <CardHeader className="pb-3">
            <div className="flex items-center justify-between gap-2">
              <CardTitle className="flex items-center gap-2">
                <ActivityIcon className="size-4 text-muted-foreground" />
                <span>运行诊断</span>
              </CardTitle>
              <div className="flex items-center gap-1.5">
                <Button
                  variant="ghost"
                  size="icon-sm"
                  aria-label="刷新诊断"
                  onClick={() => refresh(true)}
                >
                  <RefreshCwIcon />
                </Button>
                <Button
                  variant="ghost"
                  size="icon-sm"
                  aria-label="复制诊断报告"
                  onClick={() => copyText(diag, "已复制诊断报告")}
                >
                  <CopyIcon />
                </Button>
              </div>
            </div>
          </CardHeader>
          <CardContent>
            {loading ? (
              <Skeleton className="h-60 w-full rounded-lg" />
            ) : (
              <ScrollArea className="h-64 rounded-lg border bg-muted/35 p-3 lg:h-80">
                <pre className="font-mono text-xs leading-relaxed whitespace-pre-wrap break-all text-foreground/90">
                  {diag || "暂无诊断信息"}
                </pre>
              </ScrollArea>
            )}
          </CardContent>
        </Card>

        {/* Core Logs */}
        <Card>
          <CardHeader className="pb-3">
            <div className="flex items-center justify-between gap-2">
              <div className="flex flex-col gap-0.5">
                <CardTitle className="flex items-center gap-2">
                  <TerminalIcon className="size-4 text-muted-foreground" />
                  <span>内核日志</span>
                </CardTitle>
                <CardDescription>最近 150 行 · 按需手动刷新</CardDescription>
              </div>
              <div className="flex items-center gap-1.5">
                <Button
                  variant="ghost"
                  size="icon-sm"
                  aria-label="刷新日志"
                  onClick={() => refresh(true)}
                >
                  <RefreshCwIcon />
                </Button>
                <Button
                  variant="ghost"
                  size="icon-sm"
                  aria-label="复制日志"
                  onClick={() => copyText(logs, "已复制内核日志")}
                >
                  <CopyIcon />
                </Button>
                <AlertDialog>
                  <AlertDialogTrigger
                    render={
                      <Button
                        variant="ghost"
                        size="icon-sm"
                        aria-label="清空日志"
                      />
                    }
                  >
                    <Trash2Icon />
                  </AlertDialogTrigger>
                  <AlertDialogContent>
                    <AlertDialogHeader>
                      <AlertDialogTitle>清空内核日志？</AlertDialogTitle>
                      <AlertDialogDescription>
                        将清空 /data/adb/mihomo_tun/logs/core.log 的历史记录。
                      </AlertDialogDescription>
                    </AlertDialogHeader>
                    <AlertDialogFooter>
                      <AlertDialogCancel>取消</AlertDialogCancel>
                      <AlertDialogAction
                        variant="destructive"
                        onClick={handleClearLogs}
                      >
                        清空
                      </AlertDialogAction>
                    </AlertDialogFooter>
                  </AlertDialogContent>
                </AlertDialog>
              </div>
            </div>
          </CardHeader>
          <CardContent>
            {loading ? (
              <Skeleton className="h-60 w-full rounded-lg" />
            ) : (
              <ScrollArea className="h-64 rounded-lg border bg-muted/35 p-3 lg:h-80">
                <pre className="font-mono text-xs leading-relaxed whitespace-pre-wrap break-all text-foreground/90">
                  {logs || "暂无日志"}
                </pre>
              </ScrollArea>
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  )
}
