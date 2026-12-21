import * as React from "react"
import { cn } from "cn"
import { MoonIcon, SunIcon } from "lucide-react"

import { Button } from "@/components/ui/button"
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from "@/components/ui/tooltip"
import { useTheme } from "@/lib/theme"

export function ThemeToggleButton() {
  const { resolved, toggleTheme } = useTheme()
  const btnRef = React.useRef<HTMLButtonElement>(null)
  const isDark = resolved === "dark"
  const label = isDark ? "切换到浅色主题" : "切换到深色主题"

  return (
    <Tooltip>
      <TooltipTrigger
        render={
          <Button
            ref={btnRef}
            variant="outline"
            size="icon"
            type="button"
            aria-label={label}
            aria-pressed={isDark}
            onClick={(e) => toggleTheme(e, btnRef.current)}
            className="relative overflow-hidden"
          />
        }
      >
        <SunIcon
          aria-hidden="true"
          className={cn(
            "theme-toggle-icon absolute",
            isDark
              ? "scale-50 -rotate-90 opacity-0"
              : "scale-100 rotate-0 opacity-100"
          )}
        />
        <MoonIcon
          aria-hidden="true"
          className={cn(
            "theme-toggle-icon absolute",
            isDark
              ? "scale-100 rotate-0 opacity-100"
              : "scale-50 rotate-90 opacity-0"
          )}
        />
      </TooltipTrigger>
      <TooltipContent>{label}</TooltipContent>
    </Tooltip>
  )
}
