package com.mihomotun.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.mihomotun.app.data.AppUpdater
import com.mihomotun.app.data.MihomoApiClient
import com.mihomotun.app.ui.BannerType
import com.mihomotun.app.ui.MainUiState
import com.mihomotun.app.ui.MainViewModel
import com.mihomotun.app.ui.StatusBanner
import com.mihomotun.app.ui.screens.HomeScreen
import com.mihomotun.app.ui.screens.OpsScreen
import com.mihomotun.app.ui.screens.ProfilesScreen
import com.mihomotun.app.ui.screens.ProxiesScreen
import com.mihomotun.app.ui.screens.SettingsScreen
import com.mihomotun.app.ui.theme.CircularRippleThemeRoot
import com.mihomotun.app.ui.theme.StatusOkDark
import com.mihomotun.app.ui.theme.StatusOkLight
import com.mihomotun.app.ui.theme.StatusWarnDark
import com.mihomotun.app.ui.theme.StatusWarnLight
import com.mihomotun.app.ui.theme.ThemeToggleIconButton

private enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("概览", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    PROXIES("代理", Icons.Filled.Public, Icons.Outlined.Public),
    PROFILES("配置", Icons.Filled.Description, Icons.Outlined.Description),
    SETTINGS("设置", Icons.Filled.Tune, Icons.Outlined.Tune),
    OPS("运维", Icons.Filled.Terminal, Icons.Outlined.Terminal)
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("demo_mode", false) == true) {
            viewModel.enableDemoPreview()
        }

        setContent {
            CircularRippleThemeRoot(
                onDarkChanged = { isDark ->
                    val style = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
            ) { themeController, isDark ->
                val state by viewModel.state.collectAsState()
                val initialTab = rememberSaveable {
                    when (intent?.getStringExtra("initial_tab")?.lowercase()) {
                        "proxies" -> AppTab.PROXIES
                        "profiles" -> AppTab.PROFILES
                        "settings" -> AppTab.SETTINGS
                        "ops" -> AppTab.OPS
                        else -> AppTab.HOME
                    }
                }
                var currentTab by rememberSaveable { mutableStateOf(initialTab) }

                MihomoAppShell(
                    state = state,
                    isDark = isDark,
                    currentTab = currentTab,
                    onSelectTab = { currentTab = it },
                    onRefresh = {
                        viewModel.refreshInfo(silent = false)
                        when (currentTab) {
                            AppTab.PROXIES -> viewModel.loadProxies()
                            AppTab.PROFILES -> viewModel.loadProfiles()
                            AppTab.SETTINGS -> {
                                viewModel.loadOverrides()
                                viewModel.loadInstalledApps(forceReload = true)
                            }
                            AppTab.OPS -> viewModel.loadOps()
                            AppTab.HOME -> Unit
                        }
                    },
                    themeToggle = {
                        ThemeToggleIconButton(
                            isDark = isDark,
                            controller = themeController,
                            onPrefSelected = { pref ->
                                viewModel.showBanner("外观主题：${pref.label}", type = BannerType.INFO, autoDismissMs = 1500L)
                            }
                        )
                    },
                    onOpenUrl = { url ->
                        val ok = runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.isSuccess
                        if (!ok) {
                            viewModel.showBanner("无法打开浏览器", url, BannerType.ERROR)
                        }
                    },
                    onDownloadAndInstallUpdate = {
                        viewModel.downloadAndInstallUpdate { apkFile ->
                            val ok = runCatching {
                                startActivity(AppUpdater.buildInstallIntent(this@MainActivity, apkFile))
                            }.isSuccess
                            if (!ok) {
                                viewModel.showBanner("无法拉起安装器", "请点击「浏览器下载」手动安装", BannerType.ERROR, 4000L)
                            }
                        }
                    },
                    onOpenFlDash = {
                        val url = MihomoApiClient.buildFlDashUrl(state.info)
                        val ok = runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.isSuccess
                        if (!ok) {
                            viewModel.showBanner("无法打开浏览器", url, BannerType.ERROR)
                        }
                    },
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val s = viewModel.state.value
        if (!s.checkingEnv && s.hasRoot && s.moduleInstalled) {
            viewModel.refreshInfo(silent = true)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MihomoAppShell(
    state: MainUiState,
    isDark: Boolean,
    currentTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    onRefresh: () -> Unit,
    themeToggle: @Composable () -> Unit,
    onOpenUrl: (String) -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onOpenFlDash: () -> Unit,
    viewModel: MainViewModel
) {
    val okColor = if (isDark) StatusOkDark else StatusOkLight
    val warnColor = if (isDark) StatusWarnDark else StatusWarnLight
    val statusDotColor = when {
        state.info.running && !state.info.paused -> okColor
        state.info.running && state.info.paused -> warnColor
        else -> MaterialTheme.colorScheme.outline
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor)
                            )
                            Text(
                                text = "Mihomo TUN",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (state.info.version.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = state.info.version,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (state.updateInfo?.hasUpdate == true) {
                            IconButton(onClick = { onSelectTab(AppTab.OPS) }) {
                                Icon(
                                    Icons.Outlined.NewReleases,
                                    contentDescription = "发现新版本",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (state.hasRoot && state.moduleInstalled) {
                            val isRefreshing = state.refreshing ||
                                (currentTab == AppTab.PROXIES && state.proxiesLoading) ||
                                (currentTab == AppTab.PROFILES && state.profilesLoading) ||
                                (currentTab == AppTab.SETTINGS && (state.overridesLoading || state.appsLoading)) ||
                                (currentTab == AppTab.OPS && (state.opsLoading || state.powerSampling))
                            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                                }
                            }
                        }
                        themeToggle()
                    }
                )
            },
            bottomBar = {
                if (state.hasRoot && state.moduleInstalled) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { onSelectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    state.checkingEnv -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "正在检查 Root 与模块环境…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    !state.hasRoot || !state.moduleInstalled -> {
                        EnvironmentGuideScreen(
                            hasRoot = state.hasRoot,
                            moduleInstalled = state.moduleInstalled,
                            onRetry = { viewModel.bootstrap() }
                        )
                    }

                    else -> {
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = {
                                (fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = tween(200))) togetherWith
                                    fadeOut(tween(140))
                            },
                            label = "mainTabTransition"
                        ) { tab ->
                            when (tab) {
                                AppTab.HOME -> HomeScreen(
                                    state = state,
                                    isDark = isDark,
                                    onTogglePower = { viewModel.togglePower() },
                                    onTogglePause = { viewModel.togglePause() },
                                    onReload = { viewModel.reloadCore() },
                                    onRestart = { viewModel.restartCore() },
                                    onSetMode = { viewModel.setProxyMode(it) },
                                    onSetTether = { viewModel.setTetherMode(it) },
                                    onToggleAutoStart = { viewModel.setAutoStart(it) },
                                    onClearValErr = { viewModel.clearValErr() },
                                    onJumpProfiles = { onSelectTab(AppTab.PROFILES) },
                                    onOpenFlDash = onOpenFlDash
                                )

                                AppTab.PROXIES -> ProxiesScreen(
                                    state = state,
                                    isDark = isDark,
                                    onRefresh = { viewModel.loadProxies() },
                                    onSelectNode = { g, n -> viewModel.selectProxyNode(g, n) },
                                    onUnfixGroup = { viewModel.unfixGroup(it) },
                                    onTestGroup = { viewModel.testGroupDelay(it) },
                                    onTestNode = { viewModel.testSingleNodeDelay(it) },
                                    onUpdateProvider = { viewModel.updateProxyProvider(it) },
                                    onUpdateAllProviders = { viewModel.updateAllProxyProviders() }
                                )

                                AppTab.PROFILES -> ProfilesScreen(
                                    state = state,
                                    onRefresh = { viewModel.loadProfiles() },
                                    onSaveProfile = { id, type, name, url, ua, fetchMode, fetchNow, activateNow, onDone ->
                                        viewModel.saveProfile(
                                            id, type, name, url, ua, fetchMode, fetchNow, activateNow, onDone
                                        )
                                    },
                                    onUpdateProfile = { viewModel.updateProfile(it) },
                                    onUpdateAll = { viewModel.updateAllProfiles() },
                                    onSwitchProfile = { viewModel.switchProfile(it) },
                                    onDeleteProfile = { viewModel.deleteProfile(it) },
                                    onReadYaml = { viewModel.readProfileYaml(it) },
                                    onSaveYaml = { item, yaml, onOk -> viewModel.saveProfileYaml(item, yaml, onOk) },
                                    onCopied = { msg -> viewModel.showBanner(msg, type = BannerType.SUCCESS, autoDismissMs = 1500L) }
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onLoadOverrides = { viewModel.loadOverrides() },
                                    onUpdateDraft = { viewModel.updateDraftOverrides(it) },
                                    onApplyBankingPreset = { viewModel.applyBankingStealthPreset() },
                                    onApplyPowerSavePreset = { viewModel.applyPowerSavePreset() },
                                    onSaveOverrides = { viewModel.saveOverrides() },
                                    onLoadApps = { viewModel.loadInstalledApps(it) },
                                    onSetPerAppMode = { viewModel.setPerAppMode(it) },
                                    onTogglePackage = { viewModel.togglePackageSelection(it) },
                                    onClearPackages = { viewModel.clearSelectedPackages() },
                                    onSnapshotPinnedOrder = { viewModel.snapshotPinnedOrder() },
                                    onSavePerApp = { viewModel.savePerApp() }
                                )

                                AppTab.OPS -> OpsScreen(
                                    state = state,
                                    isDark = isDark,
                                    onRefresh = { silent -> viewModel.loadOps(silent) },
                                    onStartPowerSession = { viewModel.startPowerSession() },
                                    onFinishPowerSession = { viewModel.finishPowerSession() },
                                    onCancelPowerSession = { viewModel.cancelPowerSession() },
                                    onClearPowerHistory = { viewModel.clearPowerHistory() },
                                    onCheckAppUpdate = { viewModel.checkForAppUpdate(silent = false) },
                                    onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
                                    onOpenUrl = onOpenUrl,
                                    onUpdateCore = { viewModel.updateCoreOnline() },
                                    onCleanupRoutes = { viewModel.cleanupRoutes() },
                                    onClearLogs = { viewModel.clearLogs() },
                                    onCopied = { msg -> viewModel.showBanner(msg, type = BannerType.SUCCESS, autoDismissMs = 1500L) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top floating status banner (always visible above cards & sheets, never blocks bottom actions)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .zIndex(100f),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = state.banner != null,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it }
            ) {
                state.banner?.let { banner ->
                    FloatingStatusBanner(
                        banner = banner,
                        isDark = isDark,
                        onDismiss = { viewModel.dismissBanner() }
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingStatusBanner(
    banner: StatusBanner,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    val okColor = if (isDark) StatusOkDark else StatusOkLight
    val warnColor = if (isDark) StatusWarnDark else StatusWarnLight
    val accent = when (banner.type) {
        BannerType.SUCCESS -> okColor
        BannerType.WARNING -> warnColor
        BannerType.ERROR -> MaterialTheme.colorScheme.error
        BannerType.LOADING, BannerType.INFO -> MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onDismiss)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (banner.type) {
                BannerType.LOADING -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                    color = accent
                )
                BannerType.SUCCESS -> Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                BannerType.WARNING -> Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                BannerType.ERROR -> Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                BannerType.INFO -> Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!banner.subtitle.isNullOrBlank()) {
                    Text(
                        text = banner.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EnvironmentGuideScreen(
    hasRoot: Boolean,
    moduleInstalled: Boolean,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (!hasRoot) "需要 Root 授权" else "未检测到 Mihomo TUN 模块",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (!hasRoot) {
                        "请在 KernelSU / SukiSU / APatch / Magisk 中为 Mihomo TUN 授予 Root 权限，然后点击下方重新检测。"
                    } else {
                        "请先在 KernelSU / APatch / Magisk 中刷入配套的 mihomo-tun.zip 模块并重启手机，再打开本应用控制。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("重新检测")
                }
            }
        }
    }
}
