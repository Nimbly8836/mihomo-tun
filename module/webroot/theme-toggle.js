/**
 * ThemeToggle - Circular Ripple Full-Screen Theme Transition (Telegram / VitePress style)
 *
 * Features:
 * - Exact click/touch origin (x, y) with fallback to button center -> viewport center
 * - Max Euclidean corner distance R = Math.hypot(Math.max(x, W - x), Math.max(y, H - y))
 * - Bidirectional View Transitions API animation:
 *     Light -> Dark: new dark theme on top, expands 0 -> R
 *     Dark  -> Light: old dark snapshot on top, shrinks R -> 0
 * - 450ms cubic-bezier(0.4, 0, 0.2, 1), crisp clip-path without cross-fade ghosting
 * - Rapid-click protection & safe cleanup
 * - system / light / dark persistence with zero first-paint flash (initEarly)
 * - prefers-reduced-motion: reduce & unsupported browser graceful degradation
 * - Optional haptic light feedback on mobile WebView
 */
(function (root, factory) {
  if (typeof module === "object" && module.exports) {
    module.exports = factory();
  } else {
    root.ThemeToggle = factory();
  }
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
  "use strict";

  const VALID_PREFS = new Set(["system", "light", "dark"]);
  const DEFAULT_OPTIONS = {
    storageKey: "mt-theme",
    attribute: "data-theme",
    transitionAttribute: "data-theme-transition",
    defaultPreference: "system",
    fallbackTheme: "dark",
    duration: 450,
    easing: "cubic-bezier(0.4, 0, 0.2, 1)",
    mode: "bidirectional", // "bidirectional" | "expand"
    reducedMotion: "instant", // "instant" | "fade"
    haptic: true,
    allowInterrupt: false,
    injectStyles: true,
    onChange: null
  };

  const STYLE_ID = "theme-toggle-vt-styles";
  const VT_CSS = [
    "::view-transition-old(root),",
    "::view-transition-new(root){animation:none;mix-blend-mode:normal}",
    "::view-transition-old(root){z-index:1}",
    "::view-transition-new(root){z-index:9999}",
    "html[data-theme-transition=\"shrink\"]::view-transition-old(root){z-index:9999}",
    "html[data-theme-transition=\"shrink\"]::view-transition-new(root){z-index:1}"
  ].join("\n");

  function safeStorageGet(key) {
    try {
      return typeof localStorage !== "undefined" ? localStorage.getItem(key) || "" : "";
    } catch (_) {
      return "";
    }
  }

  function safeStorageSet(key, value) {
    try {
      if (typeof localStorage !== "undefined") localStorage.setItem(key, value);
    } catch (_) {
      // Ignore storage quota or WebView sandbox errors.
    }
  }

  function getMediaQuery(query) {
    try {
      if (typeof window !== "undefined" && typeof window.matchMedia === "function") {
        return window.matchMedia(query);
      }
    } catch (_) {
      // Ignore matchMedia errors in restricted environments.
    }
    return null;
  }

  function getSystemTheme(fallbackTheme) {
    const mq = getMediaQuery("(prefers-color-scheme: dark)");
    if (mq && typeof mq.matches === "boolean") {
      return mq.matches ? "dark" : "light";
    }
    return fallbackTheme === "light" ? "light" : "dark";
  }

  function prefersReducedMotion() {
    const mq = getMediaQuery("(prefers-reduced-motion: reduce)");
    return Boolean(mq && mq.matches);
  }

  function normalizePreference(value, defaultPreference) {
    if (VALID_PREFS.has(value)) return value;
    return VALID_PREFS.has(defaultPreference) ? defaultPreference : "system";
  }

  function resolveTheme(preference, fallbackTheme) {
    if (preference === "light" || preference === "dark") return preference;
    return getSystemTheme(fallbackTheme);
  }

  function getViewportSize() {
    const w =
      (typeof window !== "undefined" && typeof window.innerWidth === "number" && window.innerWidth > 0)
        ? window.innerWidth
        : (typeof document !== "undefined" && document.documentElement && document.documentElement.clientWidth) || 0;
    const h =
      (typeof window !== "undefined" && typeof window.innerHeight === "number" && window.innerHeight > 0)
        ? window.innerHeight
        : (typeof document !== "undefined" && document.documentElement && document.documentElement.clientHeight) || 0;
    return { width: w, height: h };
  }

  function getElementCenter(el) {
    if (!el || typeof el.getBoundingClientRect !== "function") return null;
    try {
      const rect = el.getBoundingClientRect();
      if (rect && rect.width > 0 && rect.height > 0) {
        return {
          x: rect.left + rect.width / 2,
          y: rect.top + rect.height / 2
        };
      }
    } catch (_) {
      // Ignore layout query errors.
    }
    return null;
  }

  /**
   * Computes the circular ripple origin (x, y).
   * Priority:
   * 1. Explicit { x, y } point or pointer/mouse/touch event coordinates
   *    (ignoring keyboard-synthesized click events where detail === 0 && clientX === 0 && clientY === 0)
   * 2. Trigger button center (event.currentTarget / event.target / fallbackEl)
   * 3. Viewport center (W / 2, H / 2)
   */
  function computeOrigin(eventOrPoint, fallbackEl) {
    const vp = getViewportSize();

    if (eventOrPoint && typeof eventOrPoint === "object") {
      // Explicit point: { x, y }
      if (typeof eventOrPoint.x === "number" && typeof eventOrPoint.y === "number" &&
          typeof eventOrPoint.type !== "string") {
        return { x: eventOrPoint.x, y: eventOrPoint.y };
      }

      // TouchEvent
      const touch =
        (eventOrPoint.changedTouches && eventOrPoint.changedTouches[0]) ||
        (eventOrPoint.touches && eventOrPoint.touches[0]);
      if (touch && typeof touch.clientX === "number" && typeof touch.clientY === "number") {
        return { x: touch.clientX, y: touch.clientY };
      }

      // MouseEvent / PointerEvent / { clientX, clientY }
      if (typeof eventOrPoint.clientX === "number" && typeof eventOrPoint.clientY === "number") {
        const isKeyboardClick =
          eventOrPoint.type === "click" &&
          eventOrPoint.detail === 0 &&
          eventOrPoint.clientX === 0 &&
          eventOrPoint.clientY === 0;
        if (!isKeyboardClick) {
          return { x: eventOrPoint.clientX, y: eventOrPoint.clientY };
        }
      }

      // DOM element passed directly or event target
      const elCenter =
        getElementCenter(eventOrPoint) ||
        getElementCenter(eventOrPoint.currentTarget) ||
        getElementCenter(eventOrPoint.target);
      if (elCenter) return elCenter;
    }

    const fallbackCenter = getElementCenter(fallbackEl);
    if (fallbackCenter) return fallbackCenter;

    return { x: vp.width / 2, y: vp.height / 2 };
  }

  /**
   * Computes the furthest Euclidean distance from (x, y) to the four viewport corners.
   */
  function computeMaxRadius(x, y, width, height) {
    const vp = (typeof width === "number" && typeof height === "number")
      ? { width: width, height: height }
      : getViewportSize();
    return Math.hypot(Math.max(x, vp.width - x), Math.max(y, vp.height - y));
  }

  function injectStyles() {
    if (typeof document === "undefined" || !document.head) return;
    if (document.getElementById(STYLE_ID)) return;
    const style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent = VT_CSS;
    document.head.appendChild(style);
  }

  function triggerHaptic() {
    try {
      if (typeof navigator !== "undefined" && typeof navigator.vibrate === "function") {
        navigator.vibrate(10);
      }
    } catch (_) {
      // Ignore vibration permission errors.
    }
  }

  function applyDomTheme(resolved, attribute) {
    if (typeof document === "undefined" || !document.documentElement) return;
    const el = document.documentElement;
    if (attribute === "data-theme" && el.dataset) {
      el.dataset.theme = resolved;
    }
    if (typeof el.setAttribute === "function") {
      el.setAttribute(attribute, resolved);
    }
    if (el.style) {
      el.style.colorScheme = resolved;
    }
  }

  function setTransitionDirection(direction, transitionAttribute) {
    if (typeof document === "undefined" || !document.documentElement) return;
    const el = document.documentElement;
    if (!direction) {
      if (typeof el.removeAttribute === "function") {
        el.removeAttribute(transitionAttribute);
      } else if (el.dataset) {
        delete el.dataset.themeTransition;
      }
      return;
    }
    if (typeof el.setAttribute === "function") {
      el.setAttribute(transitionAttribute, direction);
    } else if (el.dataset) {
      el.dataset.themeTransition = direction;
    }
  }

  function supportsViewTransitions() {
    return (
      typeof document !== "undefined" &&
      typeof document.startViewTransition === "function" &&
      document.documentElement &&
      typeof document.documentElement.animate === "function"
    );
  }

  /**
   * Synchronous head initializer to apply persisted/system theme before first paint
   * and prevent white-flash / dark-flash on cold start.
   */
  function initEarly(userOptions) {
    const opts = Object.assign({}, DEFAULT_OPTIONS, userOptions || {});
    const stored = safeStorageGet(opts.storageKey);
    const pref = normalizePreference(stored, opts.defaultPreference);
    const resolved = resolveTheme(pref, opts.fallbackTheme);
    applyDomTheme(resolved, opts.attribute);
    if (opts.injectStyles) injectStyles();
    return { preference: pref, resolved: resolved };
  }

  function createThemeController(userOptions) {
    const opts = Object.assign({}, DEFAULT_OPTIONS, userOptions || {});
    let preference = normalizePreference(safeStorageGet(opts.storageKey), opts.defaultPreference);
    let resolved = resolveTheme(preference, opts.fallbackTheme);
    let boundButton = null;
    let buttonClickHandler = null;
    let systemMq = null;
    let systemMqHandler = null;
    let inFlight = false;
    let runSeq = 0;
    let activeTransition = null;
    let activeAnimation = null;
    let safetyTimer = null;

    function syncButton(el) {
      if (!el) return;
      const isDark = resolved === "dark";
      const nextLabel = isDark ? "切换到浅色主题" : "切换到深色主题";
      if (typeof el.setAttribute === "function") {
        el.setAttribute("aria-label", nextLabel);
        el.setAttribute("aria-pressed", String(isDark));
        el.setAttribute("title", nextLabel);
      }
      if (el.dataset) {
        el.dataset.themeState = resolved;
      }
    }

    function notifyChange(prevResolved) {
      syncButton(boundButton);
      if (typeof opts.onChange === "function") {
        try {
          opts.onChange({ preference: preference, resolved: resolved, previous: prevResolved });
        } catch (_) {
          // Never break theme switching because of listener error.
        }
      }
    }

    function clearTransitionState(seq) {
      if (seq !== runSeq) return;
      inFlight = false;
      activeTransition = null;
      activeAnimation = null;
      if (safetyTimer) {
        clearTimeout(safetyTimer);
        safetyTimer = null;
      }
      setTransitionDirection(null, opts.transitionAttribute);
    }

    function applyImmediate(nextPref, nextResolved) {
      const prevResolved = resolved;
      preference = nextPref;
      resolved = nextResolved;
      safeStorageSet(opts.storageKey, preference);
      applyDomTheme(resolved, opts.attribute);
      notifyChange(prevResolved);
    }

    function applyReducedMotionFade(nextPref, nextResolved) {
      const prevResolved = resolved;
      if (typeof document !== "undefined" && document.documentElement && document.documentElement.animate) {
        applyImmediate(nextPref, nextResolved);
        try {
          document.documentElement.animate(
            [{ opacity: 0.92 }, { opacity: 1 }],
            { duration: 150, easing: "ease-out" }
          );
        } catch (_) {
          // Ignore animation error.
        }
      } else {
        applyImmediate(nextPref, nextResolved);
      }
      return prevResolved;
    }

    function setTheme(nextPreference, eventOrPoint) {
      const normalizedPref = normalizePreference(nextPreference, opts.defaultPreference);
      const nextResolved = resolveTheme(normalizedPref, opts.fallbackTheme);

      // Preference changed (e.g., light -> system while system is also light) without visual theme change.
      if (nextResolved === resolved) {
        preference = normalizedPref;
        safeStorageSet(opts.storageKey, preference);
        notifyChange(resolved);
        return Promise.resolve(resolved);
      }

      // Guard against rapid clicks during active transition.
      if (inFlight) {
        if (!opts.allowInterrupt) {
          return Promise.resolve(resolved);
        }
        try {
          if (activeAnimation && typeof activeAnimation.cancel === "function") activeAnimation.cancel();
          if (activeTransition && typeof activeTransition.skipTransition === "function") activeTransition.skipTransition();
        } catch (_) {
          // Ignore skip errors.
        }
        clearTransitionState(runSeq);
      }

      if (opts.haptic && eventOrPoint) {
        triggerHaptic();
      }

      // Accessibility: honor prefers-reduced-motion.
      if (prefersReducedMotion()) {
        if (opts.reducedMotion === "fade") {
          applyReducedMotionFade(normalizedPref, nextResolved);
        } else {
          applyImmediate(normalizedPref, nextResolved);
        }
        return Promise.resolve(resolved);
      }

      // Graceful degradation when View Transitions API is unavailable.
      if (!supportsViewTransitions()) {
        applyImmediate(normalizedPref, nextResolved);
        return Promise.resolve(resolved);
      }

      const prevResolved = resolved;
      const isShrink =
        opts.mode !== "expand" &&
        prevResolved === "dark" &&
        nextResolved === "light";

      const origin = computeOrigin(eventOrPoint, boundButton);
      const vp = getViewportSize();
      const radius = computeMaxRadius(origin.x, origin.y, vp.width, vp.height);

      const seq = ++runSeq;
      inFlight = true;
      setTransitionDirection(isShrink ? "shrink" : "expand", opts.transitionAttribute);

      // Failsafe cleanup in case the browser never resolves finished.
      safetyTimer = setTimeout(function () {
        clearTransitionState(seq);
      }, opts.duration + 300);

      let transition;
      try {
        transition = document.startViewTransition(function () {
          applyImmediate(normalizedPref, nextResolved);
        });
        activeTransition = transition;
      } catch (_) {
        clearTransitionState(seq);
        applyImmediate(normalizedPref, nextResolved);
        return Promise.resolve(resolved);
      }

      const startClip = "circle(0px at " + origin.x + "px " + origin.y + "px)";
      const endClip = "circle(" + radius + "px at " + origin.x + "px " + origin.y + "px)";
      const keyframes = isShrink
        ? { clipPath: [endClip, startClip] }
        : { clipPath: [startClip, endClip] };
      const pseudoElement = isShrink
        ? "::view-transition-old(root)"
        : "::view-transition-new(root)";

      if (transition && transition.ready && typeof transition.ready.then === "function") {
        transition.ready.then(function () {
          if (seq !== runSeq) return;
          try {
            activeAnimation = document.documentElement.animate(keyframes, {
              duration: opts.duration,
              easing: opts.easing,
              fill: "both",
              pseudoElement: pseudoElement
            });
          } catch (_) {
            // If pseudo-element animation fails, transition still completes cleanly.
          }
        }).catch(function () {
          // Ignore AbortError or skipped transition errors.
        });
      }

      const finished =
        transition && transition.finished && typeof transition.finished.then === "function"
          ? transition.finished
          : Promise.resolve();

      return finished
        .catch(function () {
          // Swallow ViewTransition abort errors cleanly.
        })
        .then(function () {
          clearTransitionState(seq);
          return resolved;
        });
    }

    function toggleTheme(eventOrPoint) {
      const next = resolved === "light" ? "dark" : "light";
      return setTheme(next, eventOrPoint);
    }

    function bindButton(el) {
      if (boundButton && buttonClickHandler && typeof boundButton.removeEventListener === "function") {
        boundButton.removeEventListener("click", buttonClickHandler);
      }
      boundButton = el || null;
      if (boundButton) {
        syncButton(boundButton);
        buttonClickHandler = function (ev) {
          toggleTheme(ev);
        };
        if (typeof boundButton.addEventListener === "function") {
          boundButton.addEventListener("click", buttonClickHandler);
        }
      }
      return controller;
    }

    function init() {
      if (opts.injectStyles) injectStyles();
      preference = normalizePreference(safeStorageGet(opts.storageKey), opts.defaultPreference);
      resolved = resolveTheme(preference, opts.fallbackTheme);
      applyDomTheme(resolved, opts.attribute);
      syncButton(boundButton);

      // Follow OS color scheme live when preference is "system".
      systemMq = getMediaQuery("(prefers-color-scheme: dark)");
      if (systemMq) {
        systemMqHandler = function () {
          if (preference !== "system") return;
          const next = getSystemTheme(opts.fallbackTheme);
          if (next !== resolved) {
            applyImmediate("system", next);
          }
        };
        if (typeof systemMq.addEventListener === "function") {
          systemMq.addEventListener("change", systemMqHandler);
        } else if (typeof systemMq.addListener === "function") {
          systemMq.addListener(systemMqHandler);
        }
      }

      return controller;
    }

    function destroy() {
      if (boundButton && buttonClickHandler && typeof boundButton.removeEventListener === "function") {
        boundButton.removeEventListener("click", buttonClickHandler);
      }
      boundButton = null;
      buttonClickHandler = null;
      if (systemMq && systemMqHandler) {
        if (typeof systemMq.removeEventListener === "function") {
          systemMq.removeEventListener("change", systemMqHandler);
        } else if (typeof systemMq.removeListener === "function") {
          systemMq.removeListener(systemMqHandler);
        }
      }
      systemMq = null;
      systemMqHandler = null;
      clearTransitionState(runSeq);
    }

    const controller = {
      init: init,
      destroy: destroy,
      bindButton: bindButton,
      setTheme: setTheme,
      toggleTheme: toggleTheme,
      getPreference: function () { return preference; },
      getResolvedTheme: function () { return resolved; },
      isTransitioning: function () { return inFlight; }
    };

    return controller;
  }

  return {
    create: createThemeController,
    initEarly: initEarly,
    injectStyles: injectStyles,
    computeOrigin: computeOrigin,
    computeMaxRadius: computeMaxRadius
  };
});
