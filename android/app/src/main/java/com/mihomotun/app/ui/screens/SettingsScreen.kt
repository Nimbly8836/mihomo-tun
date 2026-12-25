package com.mihomotun.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mihomotun.app.data.InstalledApp
import com.mihomotun.app.data.PerAppMode
import com.mihomotun.app.data.RuntimeOverrides
import com.mihomotun.app.ui.MainUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: MainUiState,
    onLoadOverrides: () -> Unit,
    onUpdateDraft: ((RuntimeOverrides) -> RuntimeOverrides) -> Unit,
    onApplyBankingPreset: () -> Unit,
    onApplyPowerSavePreset: () -> Unit,
    onSaveOverrides: () -> Unit,
    onLoadApps: (Boolean) -> Unit,
    onSetPerAppMode: (PerAppMode) -> Unit,
    onTogglePackage: (String) -> Unit,
    onClearPackages: () -> Unit,
    onSnapshotPinnedOrder: () -> Unit,
    onSavePerApp: () -> Unit
) {
    var section by rememberSaveable { mutableIntStateOf(0) } // 0 = 行为覆盖, 1 = 分应用代理

    LaunchedEffect(section) {
        if (section == 0) onLoadOverrides()
        else onLoadApps(false)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Section Switcher
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = section == 0,
                onClick = { section = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) {
                val c = state.draftOverrides.activeCount()
                Text(if (c > 0) "行为覆盖 ($c)" else "行为覆盖")
            }
            SegmentedButton(
                selected = section == 1,
                onClick = { section = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) {
                val c = state.selectedPackages.size
                Text(if (state.perAppMode != PerAppMode.OFF) "分应用代理 ($c)" else "分应用代理")
            }
        }

        AnimatedContent(
            targetState = section,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(animationSpec = tween(180), initialScale = 0.985f)) togetherWith
                    fadeOut(tween(120))
            },
            label = "settingsSection"
        ) { sec ->
            if (sec == 0) {
                OverridesSection(
                    state = state,
                    onUpdateDraft = onUpdateDraft,
                    onApplyBankingPreset = onApplyBankingPreset,
                    onApplyPowerSavePreset = onApplyPowerSavePreset,
                    onSaveOverrides = onSaveOverrides
                )
            } else {
                PerAppSection(
                    state = state,
                    onLoadApps = onLoadApps,
                    onSetMode = onSetPerAppMode,
                    onTogglePkg = onTogglePackage,
                    onClear = onClearPackages,
                    onSnapshotOrder = onSnapshotPinnedOrder,
                    onSave = onSavePerApp,
                    onJumpStealth = { section = 0 }
                )
            }
        }
    }
}

@Composable
private fun OverridesSection(
    state: MainUiState,
    onUpdateDraft: ((RuntimeOverrides) -> RuntimeOverrides) -> Unit,
    onApplyBankingPreset: () -> Unit,
    onApplyPowerSavePreset: () -> Unit,
    onSaveOverrides: () -> Unit
) {
    val ov = state.draftOverrides
    val isDirty = ov != state.savedOverrides
    val activeCount = ov.activeCount()

    // All three groups start collapsed by default so the screen stays calm and uncluttered
    var stealthExpanded by rememberSaveable { mutableStateOf(false) }
    var powerExpanded by rememberSaveable { mutableStateOf(false) }
    var networkExpanded by rememberSaveable { mutableStateOf(false) }

    val stealthCount = listOf(ov.tunDevice, ov.dnsMode, ov.disableMixedPort).count { it != "config" }
    val stealthSummary = if (stealthCount == 0) {
        "未启用 · 点击右侧一键填入或展开微调"
    } else {
        buildList {
            if (ov.tunDevice != "config") add(ov.tunDevice)
            if (ov.dnsMode != "config") add(ov.dnsMode)
            if (ov.disableMixedPort != "config") add("闭端口")
        }.joinToString(" · ")
    }

    val powerCount = listOf(ov.powerSave, ov.lowMemory, ov.findProcessMode, ov.logLevel).count { it != "config" }
    val powerSummary = if (powerCount == 0) {
        "默认策略 · 点击右侧一键省电或展开微调"
    } else {
        buildList {
            if (ov.powerSave != "config") add("防唤醒")
            if (ov.lowMemory == "balanced") add("48MB")
            else if (ov.lowMemory == "strict") add("32MB")
            if (ov.findProcessMode != "config") add("进程:${ov.findProcessMode}")
            if (ov.logLevel != "config") add("日志:${ov.logLevel}")
        }.joinToString(" · ")
    }

    val networkCount = listOf(
        ov.ipv6, ov.tunStack, ov.strictRoute, ov.tunMtu,
        ov.allowLan, ov.tcpConcurrent, ov.unifiedDelay
    ).count { it != "config" }
    val networkSummary = if (networkCount == 0) {
        "全部跟随原配置 · 点击展开高级项"
    } else {
        "已自定义 $networkCount 项 · 点击展开查看"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Banking Anti-Detection Stealth (Default Collapsed)
            item(key = "ov_stealth") {
                CollapsibleOverrideCard(
                    icon = Icons.Outlined.Shield,
                    title = "银行 App 防检测",
                    summary = stealthSummary,
                    activeCount = stealthCount,
                    expanded = stealthExpanded,
                    onToggle = { stealthExpanded = !stealthExpanded },
                    presetLabel = "一键预设",
                    onPresetClick = onApplyBankingPreset
                ) {
                    OverrideRow(
                        title = "隐匿 TUN 网卡名",
                        desc = "避开含 utun/mihomo 字样（银行 App 重点扫描项）",
                        value = ov.tunDevice,
                        options = listOf("config" to "跟随", "eth9" to "eth9", "ccmni9" to "ccmni9"),
                        onChange = { v -> onUpdateDraft { it.copy(tunDevice = v) } }
                    )

                    OverrideRow(
                        title = "DNS 增强模式",
                        desc = "黑名单模式下改为 redir-host，杜绝 198.18 假 IP 泄漏",
                        value = ov.dnsMode,
                        options = listOf("config" to "跟随", "redir-host" to "redir-host", "fake-ip" to "fake-ip"),
                        onChange = { v -> onUpdateDraft { it.copy(dnsMode = v) } }
                    )

                    OverrideRow(
                        title = "本地代理端口",
                        desc = "纯 TUN 模式下关闭 7890/7897 端口防扫描",
                        value = ov.disableMixedPort,
                        options = listOf("config" to "跟随配置", "true" to "强制关闭 (0)"),
                        onChange = { v -> onUpdateDraft { it.copy(disableMixedPort = v) } }
                    )
                }
            }

            // Card 2: Deep-Sleep Power Save & Low Memory (Default Collapsed)
            item(key = "ov_power") {
                CollapsibleOverrideCard(
                    icon = Icons.Outlined.BatterySaver,
                    title = "息屏省电与低内存",
                    summary = powerSummary,
                    activeCount = powerCount,
                    expanded = powerExpanded,
                    onToggle = { powerExpanded = !powerExpanded },
                    presetLabel = "一键省电",
                    onPresetClick = onApplyPowerSavePreset
                ) {
                    OverrideRow(
                        title = "防基带唤醒 (KeepAlive + 测速)",
                        desc = "关闭空闲 TCP 心跳，强制 lazy: true 且健康检查间隔 ≥ 1800s",
                        value = ov.powerSave,
                        options = listOf("config" to "跟随配置", "true" to "开启防唤醒"),
                        onChange = { v -> onUpdateDraft { it.copy(powerSave = v) } }
                    )

                    OverrideRow(
                        title = "低内存限制 (Go GC + 2 核)",
                        desc = "通过 GOMEMLIMIT + memconservative 压低内存，限 2 核减少唤醒",
                        value = ov.lowMemory,
                        options = listOf("config" to "跟随", "balanced" to "均衡 48MB", "strict" to "极限 32MB"),
                        onChange = { v -> onUpdateDraft { it.copy(lowMemory = v) } }
                    )

                    OverrideRow(
                        title = "进程匹配 (find-process-mode)",
                        desc = "无进程规则时设为 off 更省电",
                        value = ov.findProcessMode,
                        options = listOf("config" to "跟随", "strict" to "strict", "always" to "always", "off" to "off"),
                        onChange = { v -> onUpdateDraft { it.copy(findProcessMode = v) } }
                    )

                    OverrideRow(
                        title = "日志级别 (log-level)",
                        desc = "降低日志等级减少磁盘唤醒，排障时可临时改 debug",
                        value = ov.logLevel,
                        options = listOf("config" to "跟随", "error" to "err", "warning" to "warn", "info" to "info", "debug" to "debug"),
                        onChange = { v -> onUpdateDraft { it.copy(logLevel = v) } }
                    )
                }
            }

            // Card 3: Advanced Network Parameters (Default Collapsed)
            item(key = "ov_network") {
                CollapsibleOverrideCard(
                    icon = Icons.Outlined.Tune,
                    title = "高级网络参数",
                    summary = networkSummary,
                    activeCount = networkCount,
                    expanded = networkExpanded,
                    onToggle = { networkExpanded = !networkExpanded }
                ) {
                    OverrideRow(
                        title = "IPv6 策略",
                        desc = "强制关闭将同步拦截 TUN IPv6 防泄漏",
                        value = ov.ipv6,
                        options = listOf("config" to "跟随", "true" to "开启", "false" to "关闭"),
                        onChange = { v -> onUpdateDraft { it.copy(ipv6 = v) } }
                    )

                    OverrideRow(
                        title = "TUN 协议栈",
                        desc = "mixed 均衡，system 省电，gvisor 兼容强",
                        value = ov.tunStack,
                        options = listOf("config" to "跟随", "mixed" to "mixed", "system" to "sys", "gvisor" to "gvisor", "mips" to "mips"),
                        onChange = { v -> onUpdateDraft { it.copy(tunStack = v) } }
                    )

                    OverrideRow(
                        title = "严格路由 (strict-route)",
                        desc = "局域网互访或热点异常时可关闭",
                        value = ov.strictRoute,
                        options = listOf("config" to "跟随", "true" to "开启", "false" to "关闭"),
                        onChange = { v -> onUpdateDraft { it.copy(strictRoute = v) } }
                    )

                    OverrideRow(
                        title = "TUN MTU",
                        desc = "部分运营商大 MTU 断流可改为 1500/1400",
                        value = ov.tunMtu,
                        options = listOf("config" to "跟随", "9000" to "9000", "1500" to "1500", "1400" to "1400", "1280" to "1280"),
                        onChange = { v -> onUpdateDraft { it.copy(tunMtu = v) } }
                    )

                    OverrideRow(
                        title = "允许局域网 (allow-lan)",
                        desc = "防银行 App 检测时建议关闭",
                        value = ov.allowLan,
                        options = listOf("config" to "跟随", "true" to "开启", "false" to "关闭"),
                        onChange = { v -> onUpdateDraft { it.copy(allowLan = v) } }
                    )

                    OverrideRow(
                        title = "TCP 并发 (tcp-concurrent)",
                        desc = "并行尝试多 IP 加快首包响应",
                        value = ov.tcpConcurrent,
                        options = listOf("config" to "跟随", "true" to "开启", "false" to "关闭"),
                        onChange = { v -> onUpdateDraft { it.copy(tcpConcurrent = v) } }
                    )

                    OverrideRow(
                        title = "统一延迟 (unified-delay)",
                        desc = "二次握手测速更贴近真实延迟",
                        value = ov.unifiedDelay,
                        options = listOf("config" to "跟随", "true" to "开启", "false" to "关闭"),
                        onChange = { v -> onUpdateDraft { it.copy(unifiedDelay = v) } }
                    )
                }
            }
        }

        // Floating Sticky Save Bar (Slides in smoothly only when active or dirty)
        AnimatedVisibility(
            visible = isDirty || activeCount > 0,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(160)) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("已覆盖 $activeCount 项", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (isDirty) "有未保存更改" else "原始配置文件保持不变",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeCount > 0) {
                            OutlinedButton(
                                onClick = { onUpdateDraft { RuntimeOverrides() } },
                                enabled = !state.overridesSaving,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.RotateLeft, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                        Button(
                            onClick = onSaveOverrides,
                            enabled = !state.overridesSaving && isDirty,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (state.overridesSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("保存并应用")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsibleOverrideCard(
    icon: ImageVector,
    title: String,
    summary: String,
    activeCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    presetLabel: String? = null,
    onPresetClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val arrowRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "overrideChevron"
    )
    val borderColor by animateColorAsState(
        targetValue = if (expanded || activeCount > 0) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (expanded) 0.48f else 0.28f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(220),
        label = "overrideBorder"
    )

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggle()
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (activeCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activeCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "$activeCount",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (presetLabel != null && onPresetClick != null) {
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPresetClick()
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(presetLabel, style = MaterialTheme.typography.labelSmall)
                    }
                }

                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(arrowRot)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverrideRow(
    title: String,
    desc: String,
    value: String,
    options: List<Pair<String, String>>,
    onChange: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { idx, (wire, label) ->
                SegmentedButton(
                    selected = value == wire,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onChange(wire)
                    },
                    shape = SegmentedButtonDefaults.itemShape(idx, options.size),
                    icon = {}
                ) {
                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PerAppSection(
    state: MainUiState,
    onLoadApps: (Boolean) -> Unit,
    onSetMode: (PerAppMode) -> Unit,
    onTogglePkg: (String) -> Unit,
    onClear: () -> Unit,
    onSnapshotOrder: () -> Unit,
    onSave: () -> Unit,
    onJumpStealth: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("user") } // user | sys | sel | all

    val counts = remember(state.installedApps, state.selectedPackages.size) {
        val user = state.installedApps.count { !it.isSystem }
        val sys = state.installedApps.size - user
        Triple(user, sys, state.selectedPackages.size)
    }

    val filtered = remember(state.installedApps, filter, query, state.pinnedSelectedOrder, state.selectedPackages) {
        val q = query.trim().lowercase()
        state.installedApps
            .filter { app ->
                when (filter) {
                    "user" -> if (app.isSystem) return@filter false
                    "sys" -> if (!app.isSystem) return@filter false
                    "sel" -> if (app.pkg !in state.selectedPackages) return@filter false
                }
                if (q.isEmpty()) true
                else app.label.lowercase().contains(q) || app.pkg.lowercase().contains(q) || app.uid.toString().contains(q)
            }
            .sortedWith(
                compareBy<InstalledApp> { if (it.pkg in state.pinnedSelectedOrder) 0 else 1 }
                    .thenBy { it.label.lowercase() }
            )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            PerAppMode.entries.forEachIndexed { idx, m ->
                                SegmentedButton(
                                    selected = state.perAppMode == m,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSetMode(m)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(idx, PerAppMode.entries.size),
                                    icon = {}
                                ) {
                                    Text(m.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = state.perAppMode == PerAppMode.BLACKLIST,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "银行 App 还会检网卡名与 198.18 假 IP，建议同步开启防检测",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = onJumpStealth,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("去开启", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("搜索应用名、包名或 UID…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "清空")
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val chips = listOf(
                            "user" to "用户 ${counts.first}",
                            "sys" to "系统 ${counts.second}",
                            "sel" to "已选 ${counts.third}",
                            "all" to "全部 ${state.installedApps.size}"
                        )
                        chips.forEach { (k, label) ->
                            val selected = filter == k
                            val chipBg by animateColorAsState(
                                targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                animationSpec = tween(160),
                                label = "chipBg"
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = chipBg,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        filter = k
                                        onSnapshotOrder()
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.appsLoading && state.installedApps.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                items(filtered, key = { it.pkg }) { app ->
                    val isSelected = app.pkg in state.selectedPackages
                    AppPickerRow(
                        app = app,
                        isSelected = isSelected,
                        onToggle = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePkg(app.pkg)
                        }
                    )
                }
            }
        }

        // Sticky Save Bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("已选 ${state.selectedPackages.size} 个应用", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "模式：${state.perAppMode.label} · 毫秒级热更新",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onClear,
                        enabled = state.selectedPackages.isNotEmpty() && !state.appsSaving,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("清空")
                    }
                    Button(
                        onClick = onSave,
                        enabled = !state.appsSaving,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (state.appsSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("保存并应用")
                    }
                }
            }
        }
    }
}

@Composable
private fun AppPickerRow(
    app: InstalledApp,
    isSelected: Boolean,
    onToggle: () -> Unit
) {
    val iconBitmap = remember(app.pkg, app.icon) {
        app.icon?.let { drawableToBitmap(it, 84) }?.asImageBitmap()
    }
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(160),
        label = "appRowBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(160),
        label = "appRowBorder"
    )
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            app.label.firstOrNull()?.uppercase() ?: "?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    app.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${app.pkg} · UID ${app.uid}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Checkbox(checked = isSelected, onCheckedChange = { onToggle() })
        }
    }
}

private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, sizePx, sizePx)
    drawable.draw(canvas)
    return bmp
}
