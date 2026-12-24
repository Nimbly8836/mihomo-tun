package com.mihomotun.app.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

val StatusOkLight = Color(0xFF16A34A)
val StatusOkDark = Color(0xFF4ADE80)
val StatusWarnLight = Color(0xFFD97706)
val StatusWarnDark = Color(0xFFFBBF24)

private val NeutralLightScheme = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color(0xFFFAFAFA),
    primaryContainer = Color(0xFFE4E4E7),
    onPrimaryContainer = Color(0xFF18181B),
    secondary = Color(0xFF52525B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF1F1F4),
    onSecondaryContainer = Color(0xFF18181B),
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF18181B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF52525B),
    outline = Color(0xFFD4D4D8),
    outlineVariant = Color(0xFFE4E4E7),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
)

private val NeutralDarkScheme = darkColorScheme(
    primary = Color(0xFFF4F4F5),
    onPrimary = Color(0xFF18181B),
    primaryContainer = Color(0xFF27272A),
    onPrimaryContainer = Color(0xFFF4F4F5),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color(0xFF18181B),
    secondaryContainer = Color(0xFF27272A),
    onSecondaryContainer = Color(0xFFF4F4F5),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF161619),
    onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF232327),
    onSurfaceVariant = Color(0xFFA1A1AA),
    outline = Color(0xFF3F3F46),
    outlineVariant = Color(0xFF27272A),
    error = Color(0xFFF87171),
    onError = Color(0xFF18181B),
)

enum class ThemePref(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(raw: String?): ThemePref = entries.firstOrNull { it.key == raw } ?: SYSTEM
    }
}

private val RippleEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
private const val RIPPLE_DURATION_MS = 450

private fun isReducedMotion(context: Context): Boolean = try {
    val scale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    scale == 0f
} catch (_: Throwable) {
    false
}

@Stable
class ThemeRippleController(
    private val context: Context,
    initialPref: ThemePref,
    private val onRequestToggle: (origin: Offset, nextDark: Boolean) -> Unit
) {
    var pref by mutableStateOf(initialPref)
        internal set

    fun toggle(origin: Offset, currentlyDark: Boolean) {
        onRequestToggle(origin, !currentlyDark)
    }

    internal fun persist(next: ThemePref) {
        pref = next
        context.getSharedPreferences("mihomo_tun_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("theme_pref", next.key)
            .apply()
    }
}

@Composable
fun MihomoTunTheme(
    darkTheme: Boolean,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> NeutralDarkScheme
        else -> NeutralLightScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

/**
 * Telegram / VitePress style circular-ripple Light/Dark theme transition container:
 * - Light -> Dark: new dark theme expands outward 0 -> R
 * - Dark -> Light: old dark snapshot shrinks inward R -> 0 revealing light theme underneath
 * - 450ms cubic-bezier(0.4, 0, 0.2, 1), rapid-click guard, reduced-motion fallback.
 */
@Composable
fun CircularRippleThemeRoot(
    onDarkChanged: (Boolean) -> Unit = {},
    content: @Composable (ThemeRippleController, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()

    val savedPref = remember {
        val sp = context.getSharedPreferences("mihomo_tun_prefs", Context.MODE_PRIVATE)
        ThemePref.fromKey(sp.getString("theme_pref", ThemePref.SYSTEM.key))
    }

    var pref by remember { mutableStateOf(savedPref) }
    val sysDark = isSystemInDarkTheme()
    val isDark = when (pref) {
        ThemePref.SYSTEM -> sysDark
        ThemePref.LIGHT -> false
        ThemePref.DARK -> true
    }

    SideEffect {
        onDarkChanged(isDark)
    }

    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var maxRadius by remember { mutableStateOf(0f) }
    var isShrinking by remember { mutableStateOf(false) }
    var animating by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    val controller = remember {
        ThemeRippleController(context, savedPref) { tapOrigin, nextDark ->
            if (animating) return@ThemeRippleController
            val nextPref = if (nextDark) ThemePref.DARK else ThemePref.LIGHT

            if (isReducedMotion(context) || rootSize.width <= 0 || rootSize.height <= 0) {
                pref = nextPref
                context.getSharedPreferences("mihomo_tun_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("theme_pref", nextPref.key)
                    .apply()
                return@ThemeRippleController
            }

            scope.launch {
                animating = true
                try {
                    val captured = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
                    if (captured == null) {
                        pref = nextPref
                        context.getSharedPreferences("mihomo_tun_prefs", Context.MODE_PRIVATE)
                            .edit()
                            .putString("theme_pref", nextPref.key)
                            .apply()
                        return@launch
                    }
                    val cx = if (tapOrigin == Offset.Unspecified) rootSize.width / 2f else tapOrigin.x
                    val cy = if (tapOrigin == Offset.Unspecified) rootSize.height / 2f else tapOrigin.y
                    val r = hypot(
                        max(cx, rootSize.width - cx).toDouble(),
                        max(cy, rootSize.height - cy).toDouble()
                    ).toFloat()

                    origin = Offset(cx, cy)
                    maxRadius = r
                    isShrinking = !nextDark // Dark -> Light shrinks old dark layer R -> 0
                    snapshot = captured
                    progress.snapTo(0f)

                    // Flip theme synchronously underneath the snapshot overlay
                    pref = nextPref
                    context.getSharedPreferences("mihomo_tun_prefs", Context.MODE_PRIVATE)
                        .edit()
                        .putString("theme_pref", nextPref.key)
                        .apply()

                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = RIPPLE_DURATION_MS,
                            easing = RippleEasing
                        )
                    )
                } finally {
                    snapshot = null
                    animating = false
                }
            }
        }
    }
    controller.pref = pref

    MihomoTunTheme(darkTheme = isDark) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords -> rootSize = coords.size }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        graphicsLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(graphicsLayer)
                    }
            ) {
                content(controller, isDark)
            }

            val bmp = snapshot
            if (bmp != null && maxRadius > 0f) {
                val p = progress.value
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (isShrinking) {
                        // Dark -> Light: old dark snapshot on top, shrinking circle R -> 0
                        val r = maxRadius * (1f - p)
                        if (r > 0.5f) {
                            val circle = Path().apply {
                                addOval(
                                    Rect(
                                        left = origin.x - r,
                                        top = origin.y - r,
                                        right = origin.x + r,
                                        bottom = origin.y + r
                                    )
                                )
                            }
                            clipPath(circle, clipOp = ClipOp.Intersect) {
                                drawImage(bmp)
                            }
                        }
                    } else {
                        // Light -> Dark: old light snapshot on top, punched out by expanding hole 0 -> R
                        // so the new dark UI underneath expands seamlessly 0 -> R!
                        val r = maxRadius * p
                        val hole = Path().apply {
                            addOval(
                                Rect(
                                    left = origin.x - r,
                                    top = origin.y - r,
                                    right = origin.x + r,
                                    bottom = origin.y + r
                                )
                            )
                        }
                        clipPath(hole, clipOp = ClipOp.Difference) {
                            drawImage(bmp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThemeToggleIconButton(
    isDark: Boolean,
    controller: ThemeRippleController,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var centerInRoot by remember { mutableStateOf(Offset.Unspecified) }

    val animSpec = tween<Float>(durationMillis = 300, easing = RippleEasing)
    val sunScale by animateFloatAsState(if (isDark) 0.5f else 1f, animSpec, label = "sunScale")
    val sunAlpha by animateFloatAsState(if (isDark) 0f else 1f, animSpec, label = "sunAlpha")
    val sunRot by animateFloatAsState(if (isDark) -90f else 0f, animSpec, label = "sunRot")

    val moonScale by animateFloatAsState(if (isDark) 1f else 0.5f, animSpec, label = "moonScale")
    val moonAlpha by animateFloatAsState(if (isDark) 1f else 0f, animSpec, label = "moonAlpha")
    val moonRot by animateFloatAsState(if (isDark) 0f else 90f, animSpec, label = "moonRot")

    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            controller.toggle(centerInRoot, isDark)
        },
        modifier = modifier.onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            centerInRoot = Offset(
                pos.x + coords.size.width / 2f,
                pos.y + coords.size.height / 2f
            )
        }
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(24.dp)) {
            Icon(
                imageVector = Icons.Outlined.LightMode,
                contentDescription = "切换到深色主题",
                modifier = Modifier
                    .scale(sunScale)
                    .rotate(sunRot)
                    .alpha(sunAlpha)
            )
            Icon(
                imageVector = Icons.Outlined.DarkMode,
                contentDescription = "切换到浅色主题",
                modifier = Modifier
                    .scale(moonScale)
                    .rotate(moonRot)
                    .alpha(moonAlpha)
            )
        }
    }
}
