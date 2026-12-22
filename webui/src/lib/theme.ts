import * as React from "react"
import { flushSync } from "react-dom"

export type ThemePreference = "system" | "light" | "dark"
export type ResolvedTheme = "light" | "dark"

export type ThemeOriginInput =
  | MouseEvent
  | React.MouseEvent
  | TouchEvent
  | React.TouchEvent
  | { x: number; y: number }
  | { clientX: number; clientY: number }
  | HTMLElement
  | null
  | undefined

const STORAGE_KEY = "mt-theme"
const TRANSITION_ATTR = "data-theme-transition"
const DURATION_MS = 450
const EASING = "cubic-bezier(0.4, 0, 0.2, 1)"

let inFlight = false
let runSeq = 0
let safetyTimer: ReturnType<typeof setTimeout> | null = null
let activeAnim: Animation | null = null

function safeStorageGet(key: string): string {
  try {
    return localStorage.getItem(key) || ""
  } catch {
    return ""
  }
}

function safeStorageSet(key: string, value: string): void {
  try {
    localStorage.setItem(key, value)
  } catch {
    // Ignore WebView storage restrictions.
  }
}

function getSystemTheme(): ResolvedTheme {
  try {
    if (
      typeof window !== "undefined" &&
      typeof window.matchMedia === "function"
    ) {
      return window.matchMedia("(prefers-color-scheme: dark)").matches
        ? "dark"
        : "light"
    }
  } catch {
    // Fallback below.
  }
  return "dark"
}

function prefersReducedMotion(): boolean {
  try {
    return Boolean(
      typeof window !== "undefined" &&
        typeof window.matchMedia === "function" &&
        window.matchMedia("(prefers-reduced-motion: reduce)").matches
    )
  } catch {
    return false
  }
}

export function normalizePreference(raw: string): ThemePreference {
  if (raw === "light" || raw === "dark" || raw === "system") return raw
  return "system"
}

export function resolveTheme(pref: ThemePreference): ResolvedTheme {
  return pref === "system" ? getSystemTheme() : pref
}

function getElementCenter(el: unknown): { x: number; y: number } | null {
  if (
    !el ||
    typeof el !== "object" ||
    typeof (el as HTMLElement).getBoundingClientRect !== "function"
  ) {
    return null
  }
  const rect = (el as HTMLElement).getBoundingClientRect()
  if (rect.width > 0 && rect.height > 0) {
    return { x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 }
  }
  return null
}

export function computeOrigin(
  input?: ThemeOriginInput,
  fallbackEl?: HTMLElement | null
): { x: number; y: number } {
  const w = typeof window !== "undefined" ? window.innerWidth : 0
  const h = typeof window !== "undefined" ? window.innerHeight : 0

  if (input && typeof input === "object") {
    const obj = input as Record<string, unknown>

    // Explicit { x, y }
    if (
      typeof obj.x === "number" &&
      typeof obj.y === "number" &&
      typeof obj.type !== "string"
    ) {
      return { x: obj.x, y: obj.y }
    }

    // TouchEvent
    const changed = obj.changedTouches as ArrayLike<Touch> | undefined
    const touches = obj.touches as ArrayLike<Touch> | undefined
    const touch = (changed && changed[0]) || (touches && touches[0])
    if (touch && typeof touch.clientX === "number") {
      return { x: touch.clientX, y: touch.clientY }
    }

    // Mouse / Pointer event
    if (typeof obj.clientX === "number" && typeof obj.clientY === "number") {
      const isKeyboardClick =
        obj.type === "click" &&
        obj.detail === 0 &&
        obj.clientX === 0 &&
        obj.clientY === 0
      if (!isKeyboardClick) {
        return { x: obj.clientX, y: obj.clientY }
      }
    }

    const targetCenter =
      getElementCenter(obj) ||
      getElementCenter(obj.currentTarget) ||
      getElementCenter(obj.target)
    if (targetCenter) return targetCenter
  }

  const fbCenter = getElementCenter(fallbackEl)
  if (fbCenter) return fbCenter

  return { x: w / 2, y: h / 2 }
}

export function computeMaxRadius(
  x: number,
  y: number,
  width = typeof window !== "undefined" ? window.innerWidth : 0,
  height = typeof window !== "undefined" ? window.innerHeight : 0
): number {
  return Math.hypot(Math.max(x, width - x), Math.max(y, height - y))
}

function applyDomTheme(resolved: ResolvedTheme): void {
  const root = document.documentElement
  root.classList.toggle("dark", resolved === "dark")
  root.dataset.theme = resolved
  root.style.colorScheme = resolved
}

const VT_STYLE_ID = "mt-vt-z-style"

function setDirectionAttr(dir: "expand" | "shrink" | null): void {
  const root = document.documentElement
  let styleEl = document.getElementById(VT_STYLE_ID) as HTMLStyleElement | null

  if (!dir) {
    root.removeAttribute(TRANSITION_ATTR)
    root.style.removeProperty("--vt-old-z")
    root.style.removeProperty("--vt-new-z")
    if (styleEl) styleEl.textContent = ""
  } else {
    root.setAttribute(TRANSITION_ATTR, dir)
    const oldZ = dir === "shrink" ? "9999" : "1"
    const newZ = dir === "shrink" ? "1" : "9999"
    root.style.setProperty("--vt-old-z", oldZ)
    root.style.setProperty("--vt-new-z", newZ)
    // Inject bare ::view-transition-old/new(root) z-index rules so older Android WebViews
    // (Chromium 111-125) that ignore attribute selectors or CSS vars on view-transition
    // pseudo-elements STILL place ::view-transition-old(root) strictly on top when shrinking.
    if (!styleEl) {
      styleEl = document.createElement("style")
      styleEl.id = VT_STYLE_ID
      document.head.appendChild(styleEl)
    }
    styleEl.textContent = `::view-transition-old(root){z-index:${oldZ}!important;animation:none!important;mix-blend-mode:normal!important;}::view-transition-new(root){z-index:${newZ}!important;animation:none!important;mix-blend-mode:normal!important;}`
  }
}

function triggerHaptic(): void {
  try {
    if (typeof navigator !== "undefined" && typeof navigator.vibrate === "function") {
      navigator.vibrate(10)
    }
  } catch {
    // Ignore vibration errors.
  }
}

type Listener = (pref: ThemePreference, resolved: ResolvedTheme) => void
const listeners = new Set<Listener>()

let currentPref: ThemePreference = normalizePreference(safeStorageGet(STORAGE_KEY))
let currentResolved: ResolvedTheme = resolveTheme(currentPref)

function emit(): void {
  for (const fn of listeners) fn(currentPref, currentResolved)
}

function commitTheme(pref: ThemePreference, resolved: ResolvedTheme): void {
  currentPref = pref
  currentResolved = resolved
  safeStorageSet(STORAGE_KEY, pref)
  applyDomTheme(resolved)
  emit()
}

function finishTransition(seq: number): void {
  if (seq !== runSeq) return
  inFlight = false
  if (safetyTimer) {
    clearTimeout(safetyTimer)
    safetyTimer = null
  }
  if (activeAnim) {
    try {
      activeAnim.cancel()
    } catch {
      // Ignore cancel errors.
    }
    activeAnim = null
  }
  setDirectionAttr(null)
}

export function setThemeWithRipple(
  nextPref: ThemePreference,
  eventOrPoint?: ThemeOriginInput,
  fallbackEl?: HTMLElement | null
): Promise<ResolvedTheme> {
  const normalized = normalizePreference(nextPref)
  const nextResolved = resolveTheme(normalized)

  if (nextResolved === currentResolved) {
    commitTheme(normalized, nextResolved)
    return Promise.resolve(nextResolved)
  }

  // Rapid-click protection
  if (inFlight) {
    return Promise.resolve(currentResolved)
  }

  if (eventOrPoint) triggerHaptic()

  const doc = document as Document & {
    startViewTransition?: (cb: () => void) => {
      ready: Promise<void>
      finished: Promise<void>
    }
  }

  // Reduced motion or unsupported browser fallback
  if (
    prefersReducedMotion() ||
    typeof doc.startViewTransition !== "function" ||
    typeof document.documentElement.animate !== "function"
  ) {
    commitTheme(normalized, nextResolved)
    return Promise.resolve(nextResolved)
  }

  const isShrink = currentResolved === "dark" && nextResolved === "light"
  const { x, y } = computeOrigin(eventOrPoint, fallbackEl)
  const radius = computeMaxRadius(x, y)

  const seq = ++runSeq
  inFlight = true
  if (activeAnim) {
    try {
      activeAnim.cancel()
    } catch {
      // Ignore cancel errors.
    }
    activeAnim = null
  }
  setDirectionAttr(isShrink ? "shrink" : "expand")

  safetyTimer = setTimeout(() => finishTransition(seq), DURATION_MS + 300)

  let transition: { ready: Promise<void>; finished: Promise<void> }
  try {
    transition = doc.startViewTransition(() => {
      flushSync(() => {
        commitTheme(normalized, nextResolved)
      })
    })
  } catch {
    finishTransition(seq)
    commitTheme(normalized, nextResolved)
    return Promise.resolve(nextResolved)
  }

  const startClip = `circle(0px at ${x}px ${y}px)`
  const endClip = `circle(${radius}px at ${x}px ${y}px)`
  const keyframes = isShrink
    ? { clipPath: [endClip, startClip] }
    : { clipPath: [startClip, endClip] }
  const pseudoElement = isShrink
    ? "::view-transition-old(root)"
    : "::view-transition-new(root)"

  transition.ready
    .then(() => {
      if (seq !== runSeq) return
      try {
        activeAnim = document.documentElement.animate(keyframes, {
          duration: DURATION_MS,
          easing: EASING,
          fill: "forwards",
          pseudoElement,
        })
      } catch {
        // Ignore pseudo-element animation errors.
      }
    })
    .catch(() => {})

  return transition.finished
    .catch(() => {})
    .then(() => {
      finishTransition(seq)
      return currentResolved
    })
}

export function toggleThemeWithRipple(
  eventOrPoint?: ThemeOriginInput,
  fallbackEl?: HTMLElement | null
): Promise<ResolvedTheme> {
  const next: ThemePreference = currentResolved === "light" ? "dark" : "light"
  return setThemeWithRipple(next, eventOrPoint, fallbackEl)
}

export function useTheme() {
  const [state, setState] = React.useState<{
    preference: ThemePreference
    resolved: ResolvedTheme
  }>(() => ({
    preference: currentPref,
    resolved: currentResolved,
  }))

  React.useEffect(() => {
    applyDomTheme(currentResolved)
    const onUpdate: Listener = (preference, resolved) => {
      setState({ preference, resolved })
    }
    listeners.add(onUpdate)

    const mq =
      typeof window !== "undefined" && typeof window.matchMedia === "function"
        ? window.matchMedia("(prefers-color-scheme: dark)")
        : null
    const onSystemChange = () => {
      if (currentPref !== "system") return
      const next = getSystemTheme()
      if (next !== currentResolved) {
        commitTheme("system", next)
      }
    }
    mq?.addEventListener?.("change", onSystemChange)

    return () => {
      listeners.delete(onUpdate)
      mq?.removeEventListener?.("change", onSystemChange)
    }
  }, [])

  return {
    preference: state.preference,
    resolved: state.resolved,
    setTheme: setThemeWithRipple,
    toggleTheme: toggleThemeWithRipple,
  }
}
