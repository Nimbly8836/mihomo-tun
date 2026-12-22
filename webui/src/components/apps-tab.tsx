import * as React from "react"
import { cn } from "cn"
import {
  CheckIcon,
  EraserIcon,
  PackageIcon,
  RefreshCwIcon,
  SearchIcon,
  XIcon,
} from "lucide-react"

import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Checkbox } from "@/components/ui/checkbox"
import {
  Empty,
  EmptyContent,
  EmptyDescription,
  EmptyHeader,
  EmptyMedia,
  EmptyTitle,
} from "@/components/ui/empty"
import { Field, FieldDescription, FieldTitle } from "@/components/ui/field"
import {
  InputGroup,
  InputGroupAddon,
  InputGroupButton,
  InputGroupInput,
} from "@/components/ui/input-group"
import { Skeleton } from "@/components/ui/skeleton"
import { Spinner } from "@/components/ui/spinner"
import { toast } from "@/components/ui/toast"
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group"
import { api } from "@/lib/ksu"
import { type AppEntry, type PerAppMode } from "@/lib/types"

interface AppsTabProps {
  initialMode: PerAppMode
  onRefreshInfo: () => Promise<void>
}

type AppFilter = "user" | "sys" | "sel" | "all"

function appMonogram(app: AppEntry): string {
  const src = (app.label || app.pkg.split(".").pop() || app.pkg).trim()
  return src ? Array.from(src)[0].toUpperCase() : "?"
}

export function AppsTab({ initialMode, onRefreshInfo }: AppsTabProps) {
  const [mode, setMode] = React.useState<PerAppMode>(initialMode)
  const [apps, setApps] = React.useState<AppEntry[]>([])
  const [selected, setSelected] = React.useState<Set<string>>(() => new Set())
  const [loading, setLoading] = React.useState(true)
  const [saving, setSaving] = React.useState(false)
  const [filter, setFilter] = React.useState<AppFilter>("user")
  const [query, setQuery] = React.useState("")

  React.useEffect(() => {
    setMode(initialMode)
  }, [initialMode])

  const loadAppList = React.useCallback(async (showToast = false) => {
    setLoading(true)
    try {
      const res = await api.loadApps()
      setApps(res.apps)
      setSelected(res.selected)
      if (showToast) {
        toast.add({
          title:
            res.apps.length > 0
              ? `已加载 ${res.apps.length} 个应用`
              : "未读取到应用列表",
          type: res.apps.length > 0 ? "success" : "warning",
        })
      }
    } catch {
      toast.add({ title: "读取应用列表失败", type: "error" })
    } finally {
      setLoading(false)
    }
  }, [])

  React.useEffect(() => {
    loadAppList(false)
  }, [loadAppList])

  const counts = React.useMemo(() => {
    let user = 0
    let sys = 0
    for (const a of apps) {
      if (a.isUser) user++
      else sys++
    }
    return { user, sys, sel: selected.size, all: apps.length }
  }, [apps, selected.size])

  const filteredApps = React.useMemo(() => {
    const q = query.trim().toLowerCase()
    return apps
      .filter((a) => {
        if (filter === "user" && !a.isUser) return false
        if (filter === "sys" && a.isUser) return false
        if (filter === "sel" && !selected.has(a.pkg)) return false
        if (!q) return true
        return (
          a.pkg.toLowerCase().includes(q) ||
          a.label.toLowerCase().includes(q) ||
          a.uid.includes(q)
        )
      })
      .sort((a, b) => {
        const sa = selected.has(a.pkg) ? 0 : 1
        const sb = selected.has(b.pkg) ? 0 : 1
        if (sa !== sb) return sa - sb
        return (a.label || a.pkg).localeCompare(b.label || b.pkg)
      })
  }, [apps, filter, query, selected])

  const togglePkg = (pkg: string) => {
    setSelected((prev) => {
      const next = new Set(prev)
      if (next.has(pkg)) next.delete(pkg)
      else next.add(pkg)
      return next
    })
  }

  const handleSave = async () => {
    setSaving(true)
    try {
      const out = await api.savePerApp(mode, selected)
      if (/error|fatal|failed/i.test(out)) {
        toast.add({
          title: "保存失败",
          description: out.slice(0, 100),
          type: "error",
        })
      } else {
        toast.add({ title: "分应用规则已保存并生效", type: "success" })
      }
      await onRefreshInfo()
    } catch {
      toast.add({ title: "保存分应用规则失败", type: "error" })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="flex flex-col gap-4">
      <Card>
        <CardHeader>
          <CardTitle>分应用代理模式</CardTitle>
          <CardDescription>
            通过 TUN 层 include-uid / exclude-uid 生效，不修改你的配置文件
          </CardDescription>
        </CardHeader>
        <CardContent>
          <Field>
            <FieldTitle className="sr-only">分应用模式</FieldTitle>
            <ToggleGroup
              variant="outline"
              spacing={0}
              value={[mode]}
              onValueChange={(vals) => {
                const next = vals[0] as PerAppMode | undefined
                if (next) setMode(next)
              }}
              className="grid w-full grid-cols-3"
            >
              <ToggleGroupItem value="off" className="w-full">
                关闭
              </ToggleGroupItem>
              <ToggleGroupItem value="blacklist" className="w-full">
                黑名单直连
              </ToggleGroupItem>
              <ToggleGroupItem value="whitelist" className="w-full">
                白名单代理
              </ToggleGroupItem>
            </ToggleGroup>
            <FieldDescription>
              {mode === "off"
                ? "当前关闭：完全沿用你配置文件自身规则"
                : mode === "blacklist"
                  ? "黑名单模式：下方勾选的应用将绕过 TUN 直连"
                  : "白名单模式：仅下方勾选的应用流量进入代理"}
            </FieldDescription>
          </Field>
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-3">
          <div className="flex flex-col gap-3">
            <div className="flex items-center gap-2">
              <InputGroup className="flex-1">
                <InputGroupAddon align="inline-start">
                  <SearchIcon className="size-4 text-muted-foreground" />
                </InputGroupAddon>
                <InputGroupInput
                  placeholder="搜索应用名称、包名或 UID…"
                  value={query}
                  onChange={(e) => setQuery(e.target.value)}
                />
                {query && (
                  <InputGroupAddon align="inline-end">
                    <InputGroupButton
                      size="icon-xs"
                      aria-label="清空搜索"
                      onClick={() => setQuery("")}
                    >
                      <XIcon />
                    </InputGroupButton>
                  </InputGroupAddon>
                )}
              </InputGroup>
              <Button
                variant="outline"
                size="icon"
                disabled={loading}
                aria-label="刷新应用列表"
                onClick={() => loadAppList(true)}
                className="shrink-0"
              >
                <RefreshCwIcon className={cn(loading && "animate-spin")} />
              </Button>
            </div>

            <ToggleGroup
              variant="outline"
              size="sm"
              spacing={0}
              value={[filter]}
              onValueChange={(vals) => {
                const next = vals[0] as AppFilter | undefined
                if (next) setFilter(next)
              }}
              className="grid w-full grid-cols-4"
            >
              <ToggleGroupItem value="user" className="w-full px-1 text-xs">
                用户 ({counts.user})
              </ToggleGroupItem>
              <ToggleGroupItem value="sys" className="w-full px-1 text-xs">
                系统 ({counts.sys})
              </ToggleGroupItem>
              <ToggleGroupItem value="sel" className="w-full px-1 text-xs">
                已选 ({counts.sel})
              </ToggleGroupItem>
              <ToggleGroupItem value="all" className="w-full px-1 text-xs">
                全部 ({counts.all})
              </ToggleGroupItem>
            </ToggleGroup>
          </div>
        </CardHeader>

        <CardContent className="flex flex-col gap-2">
          {loading ? (
            <div className="flex flex-col gap-2">
              {Array.from({ length: 6 }).map((_, i) => (
                <Skeleton key={i} className="h-14 w-full rounded-xl" />
              ))}
            </div>
          ) : filteredApps.length === 0 ? (
            <Empty>
              <EmptyHeader>
                <EmptyMedia variant="icon">
                  <PackageIcon />
                </EmptyMedia>
                <EmptyTitle>
                  {apps.length === 0 ? "暂未读取到应用列表" : "未找到匹配应用"}
                </EmptyTitle>
                <EmptyDescription>
                  {apps.length === 0
                    ? "请确认已在管理器中授予 Root 权限，或点击下方按钮重试加载"
                    : "请尝试更换关键词或切换上方的应用分类筛选"}
                </EmptyDescription>
              </EmptyHeader>
              <EmptyContent className="flex flex-row gap-2">
                {apps.length === 0 ? (
                  <Button size="sm" onClick={() => loadAppList(true)}>
                    <RefreshCwIcon data-icon="inline-start" />
                    重新加载
                  </Button>
                ) : (
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => {
                      setQuery("")
                      setFilter("all")
                    }}
                  >
                    显示全部应用
                  </Button>
                )}
              </EmptyContent>
            </Empty>
          ) : (
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
              {filteredApps.slice(0, 300).map((app) => {
                const isSelected = selected.has(app.pkg)
                return (
                  <label
                    key={app.pkg}
                    className={cn(
                      "flex cursor-pointer items-center gap-3 rounded-xl border px-3 py-2.5 transition-[background-color,border-color,transform] active:scale-[0.99]",
                      isSelected
                        ? "border-primary/45 bg-accent/65"
                        : "bg-card hover:bg-muted/40"
                    )}
                  >
                    <div
                      className={cn(
                        "flex size-9 shrink-0 items-center justify-center rounded-xl text-xs font-semibold transition-colors",
                        isSelected
                          ? "bg-primary text-primary-foreground"
                          : "bg-muted text-muted-foreground"
                      )}
                    >
                      {appMonogram(app)}
                    </div>
                    <div className="flex min-w-0 flex-1 flex-col gap-0.5">
                      <div className="flex items-center gap-1.5">
                        <span className="truncate text-sm font-medium">
                          {app.label || app.pkg}
                        </span>
                        {!app.isUser && (
                          <Badge
                            variant="outline"
                            className="shrink-0 px-1.5 py-0 text-[10px]"
                          >
                            系统
                          </Badge>
                        )}
                      </div>
                      <span className="truncate text-xs text-muted-foreground">
                        {app.pkg} · UID {app.uid}
                      </span>
                    </div>
                    <Checkbox
                      checked={isSelected}
                      onCheckedChange={() => togglePkg(app.pkg)}
                      className="shrink-0"
                    />
                  </label>
                )
              })}
            </div>
          )}
        </CardContent>
      </Card>

      {/* Sticky Apply Bar */}
      <Card className="sticky bottom-2 bg-card/95 shadow-md backdrop-blur-md">
        <CardContent className="flex items-center justify-between gap-3 py-3">
          <div className="flex min-w-0 flex-col">
            <span className="text-sm font-medium">
              已选 {selected.size} 个应用
            </span>
            <span className="text-xs text-muted-foreground">
              模式：
              {mode === "off"
                ? "关闭"
                : mode === "blacklist"
                  ? "黑名单直连"
                  : "白名单代理"}
            </span>
          </div>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={selected.size === 0 || saving}
              onClick={() => setSelected(new Set())}
            >
              <EraserIcon data-icon="inline-start" />
              清空
            </Button>
            <Button size="sm" disabled={saving} onClick={handleSave}>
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
  )
}
