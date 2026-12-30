import * as React from "react"
import { cn } from "cn"
import { CheckIcon, MonitorIcon, MoonIcon, SunIcon } from "lucide-react"

import { Button } from "@/components/ui/button"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { type ThemePreference, useTheme } from "@/lib/theme"

const OPTIONS: {
  value: ThemePreference
  label: string
  Icon: typeof SunIcon
}[] = [
  { value: "system", label: "跟随系统", Icon: MonitorIcon },
  { value: "light", label: "浅色模式", Icon: SunIcon },
  { value: "dark", label: "深色模式", Icon: MoonIcon },
]

export function ThemeToggleButton() {
  const { preference, setTheme } = useTheme()
  const btnRef = React.useRef<HTMLButtonElement>(null)
  const currentLabel =
    OPTIONS.find((o) => o.value === preference)?.label ?? "跟随系统"

  return (
    <DropdownMenu>
      <DropdownMenuTrigger
        render={
          <Button
            ref={btnRef}
            variant="ghost"
            size="icon"
            type="button"
            aria-label={`外观主题：${currentLabel}`}
            title={`外观主题：${currentLabel}`}
            className="relative overflow-hidden"
          />
        }
      >
        <MonitorIcon
          aria-hidden="true"
          className={cn(
            "theme-toggle-icon absolute",
            preference === "system"
              ? "scale-100 rotate-0 opacity-100"
              : "scale-50 -rotate-45 opacity-0"
          )}
        />
        <SunIcon
          aria-hidden="true"
          className={cn(
            "theme-toggle-icon absolute",
            preference === "light"
              ? "scale-100 rotate-0 opacity-100"
              : "scale-50 -rotate-90 opacity-0"
          )}
        />
        <MoonIcon
          aria-hidden="true"
          className={cn(
            "theme-toggle-icon absolute",
            preference === "dark"
              ? "scale-100 rotate-0 opacity-100"
              : "scale-50 rotate-90 opacity-0"
          )}
        />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="min-w-36">
        {OPTIONS.map(({ value, label, Icon }) => {
          const selected = preference === value
          return (
            <DropdownMenuItem
              key={value}
              onClick={() => setTheme(value, btnRef.current, btnRef.current)}
              className="flex items-center justify-between gap-2"
            >
              <span className="flex items-center gap-2">
                <Icon className="size-4" />
                <span>{label}</span>
              </span>
              {selected && <CheckIcon className="size-3.5 text-primary" />}
            </DropdownMenuItem>
          )
        })}
      </DropdownMenuContent>
    </DropdownMenu>
  )
}
