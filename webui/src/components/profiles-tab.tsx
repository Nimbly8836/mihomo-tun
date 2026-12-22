import * as React from "react"
import { cn } from "cn"
import {
  CheckCircle2Icon,
  CheckIcon,
  CopyIcon,
  FileCode2Icon,
  FilePlus2Icon,
  GlobeIcon,
  Link2Icon,
  MoreHorizontalIcon,
  PencilIcon,
  PlusIcon,
  RefreshCwIcon,
  RotateCcwIcon,
  Settings2Icon,
  ShieldCheckIcon,
  Trash2Icon,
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
} from "@/components/ui/alert-dialog"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import {
  Empty,
  EmptyContent,
  EmptyDescription,
  EmptyHeader,
  EmptyMedia,
  EmptyTitle,
} from "@/components/ui/empty"
import {
  Field,
  FieldContent,
  FieldDescription,
  FieldGroup,
  FieldLabel,
  FieldTitle,
} from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import { Progress } from "@/components/ui/progress"
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetFooter,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet"
import { Skeleton } from "@/components/ui/skeleton"
import { Spinner } from "@/components/ui/spinner"
import { Switch } from "@/components/ui/switch"
import { Textarea } from "@/components/ui/textarea"
import { toast } from "@/components/ui/toast"
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group"
import { api } from "@/lib/ksu"
import {
  formatBytes,
  formatExpireDate,
  formatRelativeTime,
  type FetchMode,
  type ProfileItem,
  type ProfileType,
} from "@/lib/types"

interface ProfilesTabProps {
  hasBak: boolean
  onRefreshInfo: () => Promise<void>
}

const UA_PRESETS = [
  { value: "mihomo", label: "mihomo（默认推荐）" },
  { value: "clash.meta", label: "clash.meta" },
  { value: "clash-verge/v2.0.0", label: "clash-verge/v2.0.0" },
  { value: "ClashforWindows/0.20.39", label: "ClashforWindows" },
  { value: "__custom__", label: "自定义 User-Agent" },
]

function makeProfileId(type: ProfileType): string {
  const prefix = type === "remote" ? "sub" : "local"
  return `${prefix}_${Date.now().toString(36)}`
}

export function ProfilesTab({ hasBak, onRefreshInfo }: ProfilesTabProps) {
  const [loading, setLoading] = React.useState(true)
  const [activeId, setActiveId] = React.useState("default")
  const [profiles, setProfiles] = React.useState<ProfileItem[]>([])
  const [updatingId, setUpdatingId] = React.useState<string | null>(null)
  const [updatingAll, setUpdatingAll] = React.useState(false)
  const [switchingId, setSwitchingId] = React.useState<string | null>(null)

  // Add / Edit metadata dialog state
  const [metaOpen, setMetaOpen] = React.useState(false)
  const [editingMetaId, setEditingMetaId] = React.useState<string | null>(null)
  const [formType, setFormType] = React.useState<ProfileType>("remote")
  const [formName, setFormName] = React.useState("")
  const [formUrl, setFormUrl] = React.useState("")
  const [formUaPreset, setFormUaPreset] = React.useState("mihomo")
  const [formCustomUa, setFormCustomUa] = React.useState("")
  const [formFetchMode, setFormFetchMode] = React.useState<FetchMode>("auto")
  const [formFetchNow, setFormFetchNow] = React.useState(true)
  const [formActivateNow, setFormActivateNow] = React.useState(false)
  const [formUrlError, setFormUrlError] = React.useState("")
  const [metaSaving, setMetaSaving] = React.useState(false)

  // YAML Editor Sheet state
  const [editorProfile, setEditorProfile] = React.useState<ProfileItem | null>(
    null
  )
  const [yamlText, setYamlText] = React.useState("")
  const [yamlLoading, setYamlLoading] = React.useState(false)
  const [yamlSaving, setYamlSaving] = React.useState(false)
  const [checkingCfg, setCheckingCfg] = React.useState(false)

  // Delete confirmation dialog state
  const [deleteTarget, setDeleteTarget] = React.useState<ProfileItem | null>(
    null
  )

  const loadProfiles = React.useCallback(async (showSkeleton = false) => {
    if (showSkeleton) setLoading(true)
    try {
      const res = await api.listProfiles()
      setActiveId(res.activeId)
      setProfiles(res.profiles)
    } catch {
      toast.add({ title: "读取配置列表失败", type: "error" })
    } finally {
      setLoading(false)
    }
  }, [])

  React.useEffect(() => {
    loadProfiles(true)
  }, [loadProfiles])

  const openAddDialog = (type: ProfileType) => {
    setEditingMetaId(null)
    setFormType(type)
    setFormName("")
    setFormUrl("")
    setFormUaPreset("mihomo")
    setFormCustomUa("")
    setFormFetchMode("auto")
    setFormFetchNow(type === "remote")
    setFormActivateNow(true)
    setFormUrlError("")
    setMetaOpen(true)
  }

  const openEditMetaDialog = (item: ProfileItem) => {
    setEditingMetaId(item.id)
    setFormType(item.type)
    setFormName(item.name)
    setFormUrl(item.url)
    const knownUa = UA_PRESETS.find((u) => u.value === item.ua)
    if (knownUa) {
      setFormUaPreset(knownUa.value)
      setFormCustomUa("")
    } else {
      setFormUaPreset("__custom__")
      setFormCustomUa(item.ua)
    }
    setFormFetchMode(item.fetchMode)
    setFormFetchNow(false)
    setFormActivateNow(false)
    setFormUrlError("")
    setMetaOpen(true)
  }

  const handleSaveMeta = async (e: React.FormEvent) => {
    e.preventDefault()
    const cleanUrl = formUrl.trim()
    if (formType === "remote" && !/^https?:\/\/.+/i.test(cleanUrl)) {
      setFormUrlError("请输入有效的 http:// 或 https:// 订阅链接")
      return
    }
    setFormUrlError("")

    const id = editingMetaId || makeProfileId(formType)
    let displayName = formName.trim()
    if (!displayName) {
      if (formType === "remote") {
        try {
          displayName = new URL(cleanUrl).hostname
        } catch {
          displayName = "远程订阅"
        }
      } else {
        displayName = "本地配置"
      }
    }
    const ua =
      formUaPreset === "__custom__"
        ? formCustomUa.trim() || "mihomo"
        : formUaPreset

    setMetaSaving(true)
    try {
      const saveRes = await api.saveProfileMeta({
        id,
        type: formType,
        name: displayName,
        url: formType === "remote" ? cleanUrl : "",
        ua,
        fetchMode: formFetchMode,
        interval: 0,
      })
      if (/^error:/i.test(saveRes)) {
        toast.add({ title: "保存失败", description: saveRes, type: "error" })
        return
      }

      if (formType === "remote" && formFetchNow) {
        const upRes = await api.updateProfile(id)
        if (/^error:/i.test(upRes)) {
          toast.add({
            title: "订阅已保存，但拉取失败",
            description: upRes.replace(/^error:\s*/i, ""),
            type: "warning",
          })
          setMetaOpen(false)
          await loadProfiles(false)
          await onRefreshInfo()
          return
        }
      }

      if (formActivateNow) {
        const useRes = await api.useProfile(id)
        if (/^error:/i.test(useRes)) {
          toast.add({
            title: "保存成功，切换未通过校验",
            description: useRes.replace(/^error:\s*/i, ""),
            type: "warning",
          })
        } else {
          toast.add({ title: `已启用「${displayName}」`, type: "success" })
        }
      } else {
        toast.add({
          title: editingMetaId ? "配置设置已更新" : `已添加「${displayName}」`,
          type: "success",
        })
      }

      setMetaOpen(false)
      await loadProfiles(false)
      await onRefreshInfo()

      // For newly created local profile, open YAML editor right away for convenience
      if (!editingMetaId && formType === "local") {
        const latest = await api.listProfiles()
        const created = latest.profiles.find((p) => p.id === id)
        if (created) openYamlEditor(created)
      }
    } catch {
      toast.add({ title: "保存配置失败", type: "error" })
    } finally {
      setMetaSaving(false)
    }
  }

  const handleUpdateOne = async (item: ProfileItem) => {
    setUpdatingId(item.id)
    const tid = toast.add({
      title: `正在拉取「${item.name}」…`,
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.updateProfile(item.id)
      if (/^error:/i.test(out)) {
        toast.update(tid, {
          title: `更新「${item.name}」失败`,
          description: out.replace(/^error:\s*/i, ""),
          type: "error",
          timeout: 4500,
        })
      } else {
        toast.update(tid, {
          title: `「${item.name}」已更新并通过校验`,
          description: item.id === activeId ? "当前运行配置已自动热重载" : undefined,
          type: "success",
          timeout: 2600,
        })
      }
      await loadProfiles(false)
      void onRefreshInfo()
    } catch {
      toast.update(tid, { title: "更新订阅异常", type: "error", timeout: 3500 })
    } finally {
      setUpdatingId(null)
    }
  }

  const handleUpdateAll = async () => {
    setUpdatingAll(true)
    const tid = toast.add({
      title: "正在批量更新全部订阅…",
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.updateAllProfiles()
      const m = out.match(/ok=(\d+),fail=(\d+)/)
      if (m) {
        const ok = Number(m[1])
        const fail = Number(m[2])
        toast.update(tid, {
          title: fail > 0 ? `完成：成功 ${ok}，失败 ${fail}` : `全部 ${ok} 个订阅已更新`,
          type: fail > 0 ? "warning" : "success",
          timeout: 3000,
        })
      } else {
        toast.update(tid, { title: "订阅更新完成", type: "success", timeout: 2500 })
      }
      await loadProfiles(false)
      void onRefreshInfo()
    } catch {
      toast.update(tid, { title: "批量更新失败", type: "error", timeout: 3500 })
    } finally {
      setUpdatingAll(false)
    }
  }

  const handleSwitchActive = async (item: ProfileItem) => {
    if (item.id === activeId) return
    setSwitchingId(item.id)
    const tid = toast.add({
      title: `正在切换至「${item.name}」…`,
      type: "loading",
      timeout: 0,
    })
    try {
      const out = await api.useProfile(item.id)
      if (/^error:|fatal/i.test(out)) {
        toast.update(tid, {
          title: "切换失败（原配置已保留）",
          description: out.replace(/^error:\s*/i, "").slice(0, 120),
          type: "error",
          timeout: 4500,
        })
      } else {
        toast.update(tid, {
          title: `已切换至「${item.name}」`,
          type: "success",
          timeout: 2500,
        })
      }
      await loadProfiles(false)
      void onRefreshInfo()
    } catch {
      toast.update(tid, { title: "切换配置失败", type: "error", timeout: 3500 })
    } finally {
      setSwitchingId(null)
    }
  }

  const openYamlEditor = async (item: ProfileItem) => {
    setEditorProfile(item)
    setYamlLoading(true)
    try {
      const content = await api.readProfileYaml(item.id)
      setYamlText(content)
    } catch {
      toast.add({ title: "读取 YAML 失败", type: "error" })
    } finally {
      setYamlLoading(false)
    }
  }

  const handleSaveYaml = async () => {
    if (!editorProfile) return
    if (!yamlText.trim()) {
      toast.add({ title: "配置内容不能为空", type: "error" })
      return
    }
    setYamlSaving(true)
    try {
      const out = await api.saveProfileYaml(editorProfile.id, yamlText)
      if (/reloaded|applied|validated|started/.test(out)) {
        toast.add({
          title: "配置校验通过并已保存",
          description:
            editorProfile.id === activeId ? "已热重载生效" : undefined,
          type: "success",
        })
        setEditorProfile(null)
        await loadProfiles(false)
        await onRefreshInfo()
      } else {
        toast.add({
          title: "校验未通过，未覆盖原配置",
          description: out.replace(/^error:\s*/i, "").slice(0, 140),
          type: "error",
        })
      }
    } catch {
      toast.add({ title: "保存配置失败", type: "error" })
    } finally {
      setYamlSaving(false)
    }
  }

  const handleCheckActiveConfig = async () => {
    setCheckingCfg(true)
    try {
      const out = await api.checkConfig()
      if (out.trim() === "ok") {
        toast.add({ title: "配置校验通过 (mihomo -t OK)", type: "success" })
      } else {
        toast.add({
          title: "配置校验失败",
          description: out.slice(0, 120),
          type: "error",
        })
      }
      await onRefreshInfo()
    } finally {
      setCheckingCfg(false)
    }
  }

  const handleRestoreBackup = async () => {
    try {
      await api.restoreBackup()
      toast.add({ title: "已恢复上一份备份配置", type: "success" })
      setEditorProfile(null)
      await loadProfiles(false)
      await onRefreshInfo()
    } catch {
      toast.add({ title: "恢复备份失败", type: "error" })
    }
  }

  const handleDeleteConfirm = async () => {
    if (!deleteTarget) return
    const target = deleteTarget
    setDeleteTarget(null)
    try {
      const out = await api.deleteProfile(target.id)
      if (/^error:/i.test(out)) {
        toast.add({
          title: "删除失败",
          description: out.replace(/^error:\s*/i, ""),
          type: "error",
        })
      } else {
        toast.add({ title: `已删除「${target.name}」`, type: "success" })
        await loadProfiles(false)
        await onRefreshInfo()
      }
    } catch {
      toast.add({ title: "删除配置异常", type: "error" })
    }
  }

  const copyUrl = async (url: string) => {
    try {
      await navigator.clipboard.writeText(url)
      toast.add({ title: "已复制订阅链接", type: "success" })
    } catch {
      toast.add({ title: "复制失败", type: "error" })
    }
  }

  const remoteCount = profiles.filter((p) => p.type === "remote").length

  return (
    <div className="flex flex-col gap-4">
      {/* Action Toolbar */}
      <div className="flex flex-wrap items-center gap-2">
        <Button size="sm" onClick={() => openAddDialog("remote")}>
          <PlusIcon data-icon="inline-start" />
          新增订阅
        </Button>
        <Button
          size="sm"
          variant="outline"
          onClick={() => openAddDialog("local")}
        >
          <FilePlus2Icon data-icon="inline-start" />
          新建本地配置
        </Button>
        <div className="flex-1" />
        {remoteCount > 0 && (
          <Button
            size="sm"
            variant="outline"
            disabled={updatingAll}
            onClick={handleUpdateAll}
          >
            {updatingAll ? (
              <Spinner data-icon="inline-start" />
            ) : (
              <RefreshCwIcon data-icon="inline-start" />
            )}
            全部更新
          </Button>
        )}
      </div>

      {/* Profiles List */}
      {loading ? (
        <div className="flex flex-col gap-3">
          <Skeleton className="h-32 w-full rounded-xl" />
          <Skeleton className="h-28 w-full rounded-xl" />
        </div>
      ) : profiles.length === 0 ? (
        <Card>
          <CardContent className="pt-6">
            <Empty>
              <EmptyHeader>
                <EmptyMedia variant="icon">
                  <Link2Icon />
                </EmptyMedia>
                <EmptyTitle>暂无订阅或配置</EmptyTitle>
                <EmptyDescription>
                  添加你的自建订阅链接、机场订阅，或直接新建本地手写 YAML 配置
                </EmptyDescription>
              </EmptyHeader>
              <EmptyContent className="flex flex-row gap-2">
                <Button size="sm" onClick={() => openAddDialog("remote")}>
                  <PlusIcon data-icon="inline-start" />
                  新增订阅
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  onClick={() => openAddDialog("local")}
                >
                  新建本地配置
                </Button>
              </EmptyContent>
            </Empty>
          </CardContent>
        </Card>
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          {profiles.map((item) => {
            const isActive = item.id === activeId
            const isUpdating = updatingId === item.id || updatingAll
            const isSwitching = switchingId === item.id
            const traffic = item.traffic
            const used = traffic ? traffic.upload + traffic.download : 0
            const percent =
              traffic && traffic.total > 0
                ? Math.min(100, Math.round((used / traffic.total) * 100))
                : 0

            return (
              <Card
                key={item.id}
                className={cn(
                  "transition-colors",
                  isActive && "ring-1 ring-primary/40"
                )}
              >
                <CardHeader className="pb-3">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex min-w-0 flex-1 flex-col gap-1">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <CardTitle className="truncate text-sm">
                          {item.name}
                        </CardTitle>
                        <Badge
                          variant={item.type === "remote" ? "secondary" : "outline"}
                          className="text-[10px]"
                        >
                          {item.type === "remote" ? (
                            <>
                              <GlobeIcon className="mr-1 size-3" />
                              订阅
                            </>
                          ) : (
                            <>
                              <FileCode2Icon className="mr-1 size-3" />
                              本地
                            </>
                          )}
                        </Badge>
                        {isActive && (
                          <Badge className="text-[10px]">
                            <CheckIcon className="mr-1 size-3" />
                            当前使用
                          </Badge>
                        )}
                      </div>
                      <CardDescription className="truncate text-xs">
                        {item.type === "remote"
                          ? item.url || "未设置订阅链接"
                          : `/data/adb/mihomo_tun/profiles/${item.id}.yaml`}
                      </CardDescription>
                    </div>

                    <DropdownMenu>
                      <DropdownMenuTrigger
                        render={
                          <Button
                            variant="ghost"
                            size="icon-sm"
                            aria-label="更多操作"
                          />
                        }
                      >
                        <MoreHorizontalIcon />
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end">
                        <DropdownMenuGroup>
                          <DropdownMenuItem onClick={() => openYamlEditor(item)}>
                            <PencilIcon />
                            编辑 YAML 内容
                          </DropdownMenuItem>
                          <DropdownMenuItem
                            onClick={() => openEditMetaDialog(item)}
                          >
                            <Settings2Icon />
                            {item.type === "remote" ? "订阅设置" : "重命名配置"}
                          </DropdownMenuItem>
                          {item.type === "remote" && item.url && (
                            <DropdownMenuItem onClick={() => copyUrl(item.url)}>
                              <CopyIcon />
                              复制订阅链接
                            </DropdownMenuItem>
                          )}
                        </DropdownMenuGroup>
                        <DropdownMenuSeparator />
                        <DropdownMenuGroup>
                          <DropdownMenuItem
                            variant="destructive"
                            disabled={profiles.length <= 1}
                            onClick={() => setDeleteTarget(item)}
                          >
                            <Trash2Icon />
                            删除配置
                          </DropdownMenuItem>
                        </DropdownMenuGroup>
                      </DropdownMenuContent>
                    </DropdownMenu>
                  </div>
                </CardHeader>

                <CardContent className="flex flex-col gap-3">
                  {/* Subscription Traffic Progress */}
                  {traffic && traffic.total > 0 && (
                    <div className="flex flex-col gap-1.5 rounded-lg border bg-muted/30 p-2.5">
                      <div className="flex items-center justify-between text-xs">
                        <span className="text-muted-foreground">
                          已用 {formatBytes(used)} / {formatBytes(traffic.total)}
                        </span>
                        <span className="font-medium text-foreground">
                          {percent}% · 到期 {formatExpireDate(traffic.expire)}
                        </span>
                      </div>
                      <Progress value={percent} className="h-1.5" />
                    </div>
                  )}

                  {/* Last Fetch Error */}
                  {item.lastErr && (
                    <p className="text-xs text-destructive">{item.lastErr}</p>
                  )}

                  {/* Footer Meta + Quick Actions */}
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
                      <span>更新于 {formatRelativeTime(item.updatedAt)}</span>
                      <span>·</span>
                      <span>{formatBytes(item.size)}</span>
                      {item.type === "remote" && (
                        <>
                          <span>·</span>
                          <span>UA: {item.ua}</span>
                        </>
                      )}
                    </div>

                    <div className="flex items-center gap-1.5">
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => openYamlEditor(item)}
                      >
                        <PencilIcon data-icon="inline-start" />
                        编辑
                      </Button>

                      {item.type === "remote" && (
                        <Button
                          variant="outline"
                          size="sm"
                          disabled={isUpdating}
                          onClick={() => handleUpdateOne(item)}
                        >
                          {isUpdating ? (
                            <Spinner data-icon="inline-start" />
                          ) : (
                            <RefreshCwIcon data-icon="inline-start" />
                          )}
                          更新
                        </Button>
                      )}

                      {!isActive && (
                        <Button
                          size="sm"
                          disabled={isSwitching || isUpdating}
                          onClick={() => handleSwitchActive(item)}
                        >
                          {isSwitching ? (
                            <Spinner data-icon="inline-start" />
                          ) : (
                            <CheckCircle2Icon data-icon="inline-start" />
                          )}
                          启用
                        </Button>
                      )}
                    </div>
                  </div>
                </CardContent>
              </Card>
            )
          })}
        </div>
      )}

      {/* Subtle Hint Card */}
      <Card>
        <CardContent className="flex items-center justify-between gap-3 py-3">
          <p className="text-xs text-muted-foreground">
            零改写直通：所有订阅与本地配置在启用或更新前都会经{" "}
            <code className="font-mono text-foreground">mihomo -t</code>{" "}
            校验，异常不会覆盖当前可用配置。
          </p>
          <Button
            variant="outline"
            size="sm"
            disabled={checkingCfg}
            onClick={handleCheckActiveConfig}
            className="shrink-0"
          >
            {checkingCfg ? (
              <Spinner data-icon="inline-start" />
            ) : (
              <ShieldCheckIcon data-icon="inline-start" />
            )}
            校验当前
          </Button>
        </CardContent>
      </Card>

      {/* Add / Edit Subscription or Local Profile Dialog */}
      <Dialog open={metaOpen} onOpenChange={setMetaOpen}>
        <DialogContent className="max-h-[88dvh] overflow-y-auto sm:max-w-md">
          <DialogHeader>
            <DialogTitle>
              {editingMetaId
                ? formType === "remote"
                  ? "编辑订阅设置"
                  : "编辑本地配置"
                : formType === "remote"
                  ? "新增远程订阅"
                  : "新建本地配置"}
            </DialogTitle>
            <DialogDescription>
              {formType === "remote"
                ? "支持自建托管 YAML 订阅或机场订阅，拉取后原样保留规则并自动校验。"
                : "创建独立的本地手写 YAML 配置，支持随时编辑和一键切换。"}
            </DialogDescription>
          </DialogHeader>

          <form onSubmit={handleSaveMeta} className="flex flex-col gap-4">
            <FieldGroup>
              {!editingMetaId && (
                <Field>
                  <FieldTitle>配置类型</FieldTitle>
                  <ToggleGroup
                    variant="outline"
                    spacing={0}
                    value={[formType]}
                    onValueChange={(vals) => {
                      const next = vals[0] as ProfileType | undefined
                      if (next) {
                        setFormType(next)
                        setFormFetchNow(next === "remote")
                      }
                    }}
                    className="grid w-full grid-cols-2"
                  >
                    <ToggleGroupItem value="remote" className="w-full">
                      远程订阅 URL
                    </ToggleGroupItem>
                    <ToggleGroupItem value="local" className="w-full">
                      本地手写 YAML
                    </ToggleGroupItem>
                  </ToggleGroup>
                </Field>
              )}

              <Field>
                <FieldLabel htmlFor="prof-name">名称</FieldLabel>
                <Input
                  id="prof-name"
                  placeholder={
                    formType === "remote"
                      ? "例如：我的自建订阅 / 主力机场"
                      : "例如：自写分流规则"
                  }
                  value={formName}
                  onChange={(e) => setFormName(e.target.value)}
                />
              </Field>

              {formType === "remote" && (
                <>
                  <Field data-invalid={Boolean(formUrlError) || undefined}>
                    <FieldLabel htmlFor="prof-url">订阅链接</FieldLabel>
                    <Input
                      id="prof-url"
                      type="url"
                      placeholder="https://..."
                      aria-invalid={Boolean(formUrlError) || undefined}
                      value={formUrl}
                      onChange={(e) => {
                        setFormUrl(e.target.value)
                        if (formUrlError) setFormUrlError("")
                      }}
                    />
                    {formUrlError ? (
                      <FieldDescription className="text-destructive">
                        {formUrlError}
                      </FieldDescription>
                    ) : (
                      <FieldDescription>
                        兼容标准 Mihomo / Clash YAML 及 Base64 包装的 YAML 订阅
                      </FieldDescription>
                    )}
                  </Field>

                  <Field>
                    <FieldLabel>User-Agent</FieldLabel>
                    <Select
                      items={UA_PRESETS}
                      value={formUaPreset}
                      onValueChange={(val) => {
                        if (val) setFormUaPreset(val)
                      }}
                    >
                      <SelectTrigger className="w-full">
                        <SelectValue />
                      </SelectTrigger>
                      <SelectContent>
                        <SelectGroup>
                          {UA_PRESETS.map((u) => (
                            <SelectItem key={u.value} value={u.value}>
                              {u.label}
                            </SelectItem>
                          ))}
                        </SelectGroup>
                      </SelectContent>
                    </Select>
                  </Field>

                  {formUaPreset === "__custom__" && (
                    <Field>
                      <FieldLabel htmlFor="prof-custom-ua">
                        自定义 User-Agent
                      </FieldLabel>
                      <Input
                        id="prof-custom-ua"
                        placeholder="输入自定义 UA 字符串"
                        value={formCustomUa}
                        onChange={(e) => setFormCustomUa(e.target.value)}
                      />
                    </Field>
                  )}

                  <Field>
                    <FieldTitle>拉取网络路径</FieldTitle>
                    <ToggleGroup
                      variant="outline"
                      spacing={0}
                      value={[formFetchMode]}
                      onValueChange={(vals) => {
                        const next = vals[0] as FetchMode | undefined
                        if (next) setFormFetchMode(next)
                      }}
                      className="grid w-full grid-cols-3"
                    >
                      <ToggleGroupItem value="auto" className="w-full">
                        自动兜底
                      </ToggleGroupItem>
                      <ToggleGroupItem value="direct" className="w-full">
                        仅直连
                      </ToggleGroupItem>
                      <ToggleGroupItem value="proxy" className="w-full">
                        走代理
                      </ToggleGroupItem>
                    </ToggleGroup>
                    <FieldDescription>
                      自动模式先直连拉取，失败时若内核运行中则自动经本地代理重试
                    </FieldDescription>
                  </Field>

                  <Field orientation="horizontal">
                    <FieldContent>
                      <FieldLabel htmlFor="prof-fetch-now">
                        保存后立即拉取并校验
                      </FieldLabel>
                    </FieldContent>
                    <Switch
                      id="prof-fetch-now"
                      checked={formFetchNow}
                      onCheckedChange={setFormFetchNow}
                    />
                  </Field>
                </>
              )}

              {!editingMetaId && (
                <Field orientation="horizontal">
                  <FieldContent>
                    <FieldLabel htmlFor="prof-activate-now">
                      保存后立即切换为当前配置
                    </FieldLabel>
                  </FieldContent>
                  <Switch
                    id="prof-activate-now"
                    checked={formActivateNow}
                    onCheckedChange={setFormActivateNow}
                  />
                </Field>
              )}
            </FieldGroup>

            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => setMetaOpen(false)}
              >
                取消
              </Button>
              <Button type="submit" disabled={metaSaving}>
                {metaSaving && <Spinner data-icon="inline-start" />}
                {formType === "remote" && formFetchNow
                  ? "保存并拉取"
                  : "保存"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      {/* Full YAML Editor Sheet */}
      <Sheet
        open={Boolean(editorProfile)}
        onOpenChange={(open) => {
          if (!open) setEditorProfile(null)
        }}
      >
        <SheetContent
          side="bottom"
          className="flex !h-[88dvh] max-h-[88dvh] flex-col gap-0 p-0 pb-[var(--app-safe-bottom)]"
        >
          <SheetHeader className="shrink-0 border-b px-4 py-3">
            <SheetTitle className="flex items-center gap-2 pr-8">
              <FileCode2Icon className="size-4 text-muted-foreground" />
              <span className="truncate">{editorProfile?.name}</span>
              {editorProfile?.id === activeId && (
                <Badge variant="secondary" className="text-[10px]">
                  当前生效
                </Badge>
              )}
              {!yamlLoading && (
                <Badge variant="outline" className="ml-auto text-[10px]">
                  {yamlText ? yamlText.split("\n").length : 0} 行
                </Badge>
              )}
            </SheetTitle>
            <SheetDescription>
              保存前会执行 mihomo -t 校验；校验不通过时不会覆盖原有配置
            </SheetDescription>
          </SheetHeader>

          <div className="flex min-h-0 flex-1 flex-col p-4">
            {yamlLoading ? (
              <Skeleton className="h-full w-full rounded-lg" />
            ) : (
              <Textarea
                value={yamlText}
                onChange={(e) => setYamlText(e.target.value)}
                spellCheck={false}
                placeholder="在此粘贴或编辑 Mihomo YAML 配置…"
                className="h-full min-h-0 w-full flex-1 resize-none overflow-y-auto overscroll-contain font-mono text-xs leading-relaxed [field-sizing:fixed]"
              />
            )}
          </div>

          <SheetFooter className="shrink-0 flex-row flex-wrap items-center justify-between gap-2 border-t px-4 py-3">
            <div className="flex items-center gap-2">
              <Button
                type="button"
                variant="ghost"
                size="sm"
                disabled={yamlLoading || !yamlText}
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(yamlText)
                    toast.add({ title: "已复制完整配置内容", type: "success" })
                  } catch {
                    toast.add({ title: "复制失败", type: "error" })
                  }
                }}
              >
                <CopyIcon data-icon="inline-start" />
                复制
              </Button>
              {hasBak && editorProfile?.id === activeId && (
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={handleRestoreBackup}
                >
                  <RotateCcwIcon data-icon="inline-start" />
                  恢复备份
                </Button>
              )}
            </div>
            <div className="flex items-center gap-2">
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => setEditorProfile(null)}
              >
                取消
              </Button>
              <Button
                type="button"
                size="sm"
                disabled={yamlSaving || yamlLoading}
                onClick={handleSaveYaml}
              >
                {yamlSaving && <Spinner data-icon="inline-start" />}
                保存并校验{editorProfile?.id === activeId ? "重载" : ""}
              </Button>
            </div>
          </SheetFooter>
        </SheetContent>
      </Sheet>

      {/* Delete Confirmation AlertDialog */}
      <AlertDialog
        open={Boolean(deleteTarget)}
        onOpenChange={(open) => {
          if (!open) setDeleteTarget(null)
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>删除配置「{deleteTarget?.name}」？</AlertDialogTitle>
            <AlertDialogDescription>
              此操作将删除该配置及其本地 YAML 文件，无法撤销。
              {deleteTarget?.id === activeId
                ? " 由于当前正在使用此配置，删除后将自动切换至其他可用配置。"
                : ""}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>取消</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              onClick={handleDeleteConfirm}
            >
              确认删除
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}
