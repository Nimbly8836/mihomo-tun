package com.mihomotun.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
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
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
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
    onSwitchEngine: (String) -> Unit,
    onInstallMeow: () -> Unit,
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
    var section by remember { mutableIntStateOf(0) } // 0 = 行为覆盖, 1 = 分应用代理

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

        if (section == 0) {
            OverridesSection(
                state = state,
                onSwitchEngine = onSwitchEngine,
                onInstallMeow = onInstallMeow,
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

@Composable
private fun OverridesSection(
    state: MainUiState,
    onSwitchEngine: (String) -> Unit,
    onInstallMeow: () -> Unit,
    onUpdateDraft: ((RuntimeOverrides) -> RuntimeOverrides) -> Unit,
    onApplyBankingPreset: () -> Unit,
    onApplyPowerSavePreset: () -> Unit,
    onSaveOverrides: () -> Unit
) {
    val ov = state.draftOverrides
    val isDirty = ov != state.savedOverrides
    val activeCount = ov.activeCount()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 0: Core Engine Switcher (Mihomo Go vs Experimental Meow-rs Rust)
            item {
                val info = state.info
                val isMeow = info.engine == "meow"
                val engineBusy = state.engineSwitching || state.meowInstalling
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (isMeow) 1.5.dp else 1.dp,
                        color = if (isMeow) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("代理内核引擎", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        text = "实验性 Rust",
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            if (state.engineSwitching) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            }
                        }

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = !isMeow,
                                enabled = !engineBusy,
                                onClick = { if (isMeow) onSwitchEngine("mihomo") },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                                icon = {}
                            ) {
                                Text("Mihomo (Go · 稳定)", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                            SegmentedButton(
                                selected = isMeow,
                                enabled = !engineBusy && info.meowInstalled,
                                onClick = { if (!isMeow) onSwitchEngine("meow") },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                                icon = {}
                            ) {
                                Text("Meow-rs (Rust · 实验)", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }

                        Text(
                            text = "Meow-rs 为纯 Rust 实现的 mihomo 兼容内核（实验性质）：常驻内存更低（通常 15~30 MB），无 GC 抖动；切换时会自动过滤暂不支持的静态节点（mieru / tuic / ssr / ssh / hysteria v1，不改动原配置），校验或启动失败会自动回退至 Mihomo。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (info.meowInstalled) {
                                    "Meow-rs 已安装 (${info.meowVersion.ifBlank { "arm64" }})"
                                } else {
                                    "尚未下载 Meow-rs 二进制（约 9.4 MB，不占用模块安装包体积）"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = onInstallMeow,
                                enabled = !engineBusy,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                if (state.meowInstalling) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    when {
                                        state.meowInstalling -> "下载中…"
                                        info.meowInstalled -> "更新 Meow"
                                        else -> "下载 Meow-rs"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        if (state.meowInstallMsg.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = state.meowInstallMsg,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Card 1: Banking Anti-Detection Stealth
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("银行 App / 防代理检测", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = onApplyBankingPreset,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("一键填入推荐", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        OverrideRow(
                            title = "隐匿 TUN 网卡名",
                            desc = "避开含 utun/mihomo 字样（银行 App 重点扫描项）",
                            value = ov.tunDevice,
                            options = listOf("config" to "跟随", "eth9" to "eth9", "ccmni9" to "ccmni9"),
                            onChange = { v -> onUpdateDraft { it.copy(tunDevice = v) } }
                        )

                        OverrideRow(
                            title = "DNS 增强模式",
                            desc = "黑名单模式下改为 redir-host，杜绝 198.18 假 IP 泄漏给银行 App",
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
            }

            // Card 1.5: Standby Deep-Sleep Power Save
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.BatterySaver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("息屏省电 / 低内存优化", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(
                                onClick = onApplyPowerSavePreset,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("一键填入省电", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        OverrideRow(
                            title = "防基带唤醒 (KeepAlive + 测速)",
                            desc = "关闭空闲 TCP 心跳（disable-keep-alive），强制 lazy: true 且健康检查间隔 ≥ 1800s",
                            value = ov.powerSave,
                            options = listOf("config" to "跟随配置", "true" to "开启防唤醒"),
                            onChange = { v -> onUpdateDraft { it.copy(powerSave = v) } }
                        )

                        OverrideRow(
                            title = "低内存限制 (Go GC + 2 核)",
                            desc = "通过 GOMEMLIMIT + memconservative 压低常驻内存，限 2 核减少超大核唤醒（切换会自动重启内核）",
                            value = ov.lowMemory,
                            options = listOf("config" to "跟随", "balanced" to "均衡 48MB", "strict" to "极限 32MB"),
                            onChange = { v -> onUpdateDraft { it.copy(lowMemory = v) } }
                        )
                    }
                }
            }

            // Card 2: TUN & Network
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("TUN 与网络覆盖", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                        OverrideRow(
                            title = "IPv6 策略",
                            desc = "强制关闭将同步拦截 TUN IPv6 防泄漏",
                            value = ov.ipv6,
                            options = listOf("config" to "跟随", "true" to "开启", "false" to "关闭"),
                            onChange = { v -> onUpdateDraft { it.copy(ipv6 = v) } }
                        )

                        OverrideRow(
                            title = "TUN 协议栈",
                            desc = "mixed 均衡，system 省电，gvisor 兼容强，mips 为新版协议栈",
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
                    }
                }
            }

            // Card 3: Core Performance
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("内核性能与调试", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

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

                        OverrideRow(
                            title = "进程匹配 (find-process-mode)",
                            desc = "无进程规则时设为 off 更省电",
                            value = ov.findProcessMode,
                            options = listOf("config" to "跟随", "strict" to "strict", "always" to "always", "off" to "off"),
                            onChange = { v -> onUpdateDraft { it.copy(findProcessMode = v) } }
                        )

                        OverrideRow(
                            title = "日志级别 (log-level)",
                            desc = "排障可临时改 debug",
                            value = ov.logLevel,
                            options = listOf("config" to "跟随", "error" to "err", "warning" to "warn", "info" to "info", "debug" to "debug"),
                            onChange = { v -> onUpdateDraft { it.copy(logLevel = v) } }
                        )
                    }
                }
            }
        }

        // Floating Sticky Save Bar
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

                        if (state.perAppMode == PerAppMode.BLACKLIST) {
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
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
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
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        ),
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
