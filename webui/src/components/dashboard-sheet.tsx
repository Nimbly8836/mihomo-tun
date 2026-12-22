import { ExternalLinkIcon } from "lucide-react"

import { Button } from "@/components/ui/button"
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet"

interface DashboardSheetProps {
  open: boolean
  url: string
  onOpenChange: (open: boolean) => void
  onOpenExternal: () => void
}

export function DashboardSheet({
  open,
  url,
  onOpenChange,
  onOpenExternal,
}: DashboardSheetProps) {
  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent
        side="bottom"
        className="flex !h-[94dvh] max-h-[94dvh] flex-col gap-0 p-0 pb-[env(safe-area-inset-bottom,0px)]"
      >
        <SheetHeader className="flex-row items-center justify-between gap-2 border-b px-4 py-2.5 pr-12">
          <div className="flex min-w-0 flex-col">
            <SheetTitle className="text-sm">外部面板</SheetTitle>
            <SheetDescription className="truncate text-xs">
              {url}
            </SheetDescription>
          </div>
          <Button
            variant="outline"
            size="sm"
            onClick={onOpenExternal}
            className="shrink-0"
          >
            <ExternalLinkIcon data-icon="inline-start" />
            浏览器打开
          </Button>
        </SheetHeader>
        <div className="flex-1 bg-background">
          {open && (
            <iframe
              title="Mihomo Dashboard"
              src={url}
              sandbox="allow-same-origin allow-scripts allow-forms allow-popups allow-downloads"
              className="h-full w-full border-none"
            />
          )}
        </div>
      </SheetContent>
    </Sheet>
  )
}
