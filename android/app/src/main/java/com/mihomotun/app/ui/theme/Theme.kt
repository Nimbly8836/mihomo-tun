package com.mihomotun.app.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.text.font.FontWeight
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

enum class ThemePref(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色模式"),
    DARK("dark", "深色模式");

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
    initialPref: ThemePref,
    private val onRequestSetPref: (origin: Offset, nextPref: ThemePref) -> Unit
) {
    var pref by mutableStateOf(initialPref)
        internal set

    fun setPreference(origin: Offset, nextPref: ThemePref) {
        onRequestSetPref(origin, nextPref)
    }

    fun toggle(origin: Offset, currentlyDark: Boolean) {
        onRequestSetPref(origin, if (currentlyDark) ThemePref.LIGHT else ThemePref.DARK)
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
 * Telegram / VitePress style circular-ripple Light/Dark/System theme transition container:
 * - Supports SYSTEM / LIGHT / DARK persisted preferences.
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

    val latestSysDark by rememberUpdatedState(sysDark)
    val latestIsDark by rememberUpdatedState(isDark)
    val latestPref by rememberUpdatedState(pref)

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

    fun persistPref(next: ThemePref) {
        pref = next
        context.getSharedPreferences("mihomo_tun_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("theme_pref", next.key)
            .apply()
    }

    val controller = remember {
        ThemeRippleController(savedPref) { tapOrigin, nextPref ->
            if (animating || nextPref == latestPref) return@ThemeRippleController

            val nextDark = when (nextPref) {
                ThemePref.SYSTEM -> latestSysDark
                ThemePref.LIGHT -> false
                ThemePref.DARK -> true
            }

            // If visual light/dark appearance doesn't change (e.g. Dark -> System while system is dark),
            // persist immediately without an unnecessary ripple flash.
            if (nextDark == latestIsDark || isReducedMotion(context) || rootSize.width <= 0 || rootSize.height <= 0) {
                persistPref(nextPref)
                return@ThemeRippleController
            }

            scope.launch {
                animating = true
                try {
                    val captured = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
                    if (captured == null) {
                        persistPref(nextPref)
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
                    persistPref(nextPref)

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
    onPrefSelected: (ThemePref) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var centerInRoot by remember { mutableStateOf(Offset.Unspecified) }
    var menuExpanded by remember { mutableStateOf(false) }

    val currentPref = controller.pref

    Box(modifier = modifier) {
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                menuExpanded = true
            },
            modifier = Modifier.onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                centerInRoot = Offset(
                    pos.x + coords.size.width / 2f,
                    pos.y + coords.size.height / 2f
                )
            }
        ) {
            AnimatedContent(
                targetState = currentPref,
                transitionSpec = {
                    (fadeIn(tween(240, easing = RippleEasing)) +
                        scaleIn(animationSpec = tween(240, easing = RippleEasing), initialScale = 0.65f)) togetherWith
                        (fadeOut(tween(180)) +
                            scaleOut(animationSpec = tween(180), targetScale = 0.65f))
                },
                label = "themeIconMorph"
            ) { pref ->
                val (icon, desc) = when (pref) {
                    ThemePref.SYSTEM -> Icons.Outlined.BrightnessAuto to "外观主题：跟随系统"
                    ThemePref.LIGHT -> Icons.Outlined.LightMode to "外观主题：浅色模式"
                    ThemePref.DARK -> Icons.Outlined.DarkMode to "外观主题：深色模式"
                }
                Icon(
                    imageVector = icon,
                    contentDescription = desc,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(16.dp)
        ) {
            ThemePref.entries.forEach { option ->
                val selected = option == currentPref
                val icon = when (option) {
                    ThemePref.SYSTEM -> Icons.Outlined.BrightnessAuto
                    ThemePref.LIGHT -> Icons.Outlined.LightMode
                    ThemePref.DARK -> Icons.Outlined.DarkMode
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "当前已选",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else null,
                    onClick = {
                        menuExpanded = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (option != currentPref) {
                            controller.setPreference(centerInRoot, option)
                            onPrefSelected(option)
                        }
                    }
                )
            }
        }
    }
}
