package com.mihomotun.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mihomotun.app.BuildConfig
import com.mihomotun.app.data.Formatters
import com.mihomotun.app.data.PowerAnalytics
import com.mihomotun.app.data.PowerReport
import com.mihomotun.app.data.PowerSample
import com.mihomotun.app.data.ReleaseUpdateInfo
import com.mihomotun.app.ui.MainUiState
import com.mihomotun.app.ui.theme.StatusOkDark
import com.mihomotun.app.ui.theme.StatusOkLight
import com.mihomotun.app.ui.theme.StatusWarnDark
import com.mihomotun.app.ui.theme.StatusWarnLight
import java.util.Locale

private const val TOGGLE_CMD = "su -c 'sh /data/adb/mihomo_tun/ctl.sh toggle'"

@Composable
fun OpsScreen(
    state: MainUiState,
    isDark: Boolean,
    onRefresh: (Boolean) -> Unit,
    onStartPowerSession: () -> Unit,
    onFinishPowerSession: () -> Unit,
    onCancelPowerSession: () -> Unit,
    onClearPowerHistory: () -> Unit,
    onCheckAppUpdate: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onUpdateCore: () -> Unit,
    onCleanupRoutes: () -> Unit,
    onClearLogs: () -> Unit,
    onCopied: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showCleanupConfirm by remember { mutableStateOf(false) }
    var showClearLogsConfirm by remember { mutableStateOf(false) }
    val okColor = if (isDark) StatusOkDark else StatusOkLight
    val warnColor = if (isDark) StatusWarnDark else StatusWarnLight

    LaunchedEffect(Unit) {
        onRefresh(true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. App Version & In-App Update Card
        item {
            AppUpdateCard(
                updateInfo = state.updateInfo,
                checking = state.updateChecking,
                downloading = state.updateDownloading,
                progress = state.updateProgress,
                okColor = okColor,
                onCheck = onCheckAppUpdate,
                onDownloadInstall = onDownloadAndInstallUpdate,
                onOpenUrl = onOpenUrl
            )
        }

        // 2. Power & Resource Telemetry Monitor (single Refresh stays in TopAppBar)
        item {
            PowerMonitorCard(
                current = state.powerCurrent,
                baseline = state.powerBaseline,
                history = state.powerHistory,
                sampling = state.powerSampling,
                okColor = okColor,
                warnColor = warnColor,
                onStartSession = onStartPowerSession,
                onFinishSession = onFinishPowerSession,
                onCancelSession = onCancelPowerSession,
                onClearHistory = onClearPowerHistory,
                onCopyReport = { report ->
                    clipboard.setText(AnnotatedString(report.toShareText()))
                    onCopied("已复制功耗报告")
                }
            )
        }

        // 3. Core Update & Emergency Maintenance
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "内核维护与工具",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onUpdateCore,
                            enabled = !state.coreUpdating,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (state.coreUpdating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    Icons.Outlined.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.coreUpdating) "检查中…" else "更新内核", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { showCleanupConfirm = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CleaningServices,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("清理路由", maxLines = 1)
                        }
                    }

                    if (state.coreUpdateMsg.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.coreUpdateMsg,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.Terminal,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "终端快捷切换命令",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = TOGGLE_CMD,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(TOGGLE_CMD))
                                    onCopied("已复制切换命令")
                                }
                            ) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = "复制命令",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. System Diagnostics
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "系统诊断",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "内核、TUN、策略路由与分应用状态",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                if (state.diagText.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(state.diagText))
                                    onCopied("已复制诊断信息")
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "复制诊断", modifier = Modifier.size(19.dp))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 320.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = state.diagText.ifBlank { "暂无诊断输出，点击右上角刷新" },
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 5. Core Logs
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "内核日志",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "最近 180 行核心运行日志",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                if (state.logsText.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(state.logsText))
                                    onCopied("已复制内核日志")
                                }
                            }
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = "复制日志", modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { showClearLogsConfirm = true }) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "清空日志", modifier = Modifier.size(20.dp))
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 380.dp)
                    ) {
                        SelectionContainer {
                            Text(
                                text = state.logsText.ifBlank { "日志为空" },
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCleanupConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanupConfirm = false },
            title = { Text("清理残留策略路由？") },
            text = { Text("将移除所有 mihomo-tun 相关的 ip rule 与 table 2022 路由并恢复系统默认直连，用于异常断网时急救。") },
            confirmButton = {
                Button(
                    onClick = {
                        showCleanupConfirm = false
                        onCleanupRoutes()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("确认清理")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCleanupConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    if (showClearLogsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearLogsConfirm = false },
            title = { Text("清空内核日志？") },
            text = { Text("此操作会截断 /data/adb/mihomo_tun/logs/core.log，不影响当前代理运行。") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearLogsConfirm = false
                        onClearLogs()
                    }
                ) {
                    Text("清空")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun AppUpdateCard(
    updateInfo: ReleaseUpdateInfo?,
    checking: Boolean,
    downloading: Boolean,
    progress: Float,
    okColor: Color,
    onCheck: () -> Unit,
    onDownloadInstall: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val hasUpdate = updateInfo?.hasUpdate == true

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (hasUpdate) 1.5.dp else 1.dp,
            color = if (hasUpdate) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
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
                    Icon(
                        imageVector = Icons.Outlined.NewReleases,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (hasUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    Column {
                        Text(
                            text = "应用版本与更新",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val sub = when {
                            hasUpdate -> "当前 v${BuildConfig.VERSION_NAME} → 最新 ${updateInfo!!.latestTag}"
                            updateInfo != null -> "当前 v${BuildConfig.VERSION_NAME} · 已是最新"
                            else -> "当前版本 v${BuildConfig.VERSION_NAME}"
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasUpdate) okColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onCheck,
                    enabled = !checking && !downloading,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (checking) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(if (checking) "检查中" else "检查更新", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (updateInfo != null && updateInfo.hasUpdate) {
                if (updateInfo.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = updateInfo.notes.take(260),
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (downloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "正在下载安装包… ${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (updateInfo.apkUrl.isNotBlank()) {
                        Button(
                            onClick = onDownloadInstall,
                            enabled = !downloading,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            val sz = if (updateInfo.apkSize > 0L) " (${Formatters.formatBytes(updateInfo.apkSize)})" else ""
                            Text("下载并安装$sz", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(
                        onClick = { onOpenUrl(updateInfo.releaseUrl) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("发布页", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerMonitorCard(
    current: PowerSample?,
    baseline: PowerSample?,
    history: List<PowerReport>,
    sampling: Boolean,
    okColor: Color,
    warnColor: Color,
    onStartSession: () -> Unit,
    onFinishSession: () -> Unit,
    onCancelSession: () -> Unit,
    onClearHistory: () -> Unit,
    onCopyReport: (PowerReport) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (baseline != null) 1.5.dp else 1.dp,
            color = if (baseline != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (current?.isCharging == true) Icons.Outlined.BatteryChargingFull else Icons.Outlined.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (baseline != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "功耗与资源监测",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "测算待机 mAh / 均流、深睡占比与 mihomo CPU 唤醒",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (current != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val curText = String.format(Locale.US, "%.0f mA", current.currentMa)
                    val powText = buildString {
                        if (current.powerWatts > 0.0) {
                            append(String.format(Locale.US, "%.2f W", current.powerWatts))
                        }
                        if (current.tempC > 0.0) {
                            if (isNotEmpty()) append(" · ")
                            append(String.format(Locale.US, "%.1f°C", current.tempC))
                        }
                    }.ifBlank { current.batteryStatus.ifBlank { "-" } }

                    PowerMetricTile(
                        title = if (current.isCharging) "整机电流 (充电)" else "整机电流",
                        value = curText,
                        sub = powText,
                        modifier = Modifier.weight(1f)
                    )

                    val capText = if (current.batteryPct >= 0) "${current.batteryPct}%" else "-"
                    val ccText = if (current.chargeCounterUah > 0L) {
                        String.format(Locale.US, "%.0f mAh", current.chargeMah)
                    } else {
                        "无电量计"
                    }
                    PowerMetricTile(
                        title = "电池电量计",
                        value = capText,
                        sub = ccText,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (current.pid > 0) "mihomo (PID ${current.pid})" else "mihomo 未运行",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (current.pid > 0) {
                                String.format(
                                    Locale.US,
                                    "%.1f MB · %d 线程 · CPU %.1fs",
                                    current.rssMb,
                                    current.threads,
                                    current.totalCpuSec
                                )
                            } else {
                                "可测关机对照基线"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (baseline != null) {
                val livePreview = remember(baseline, current) {
                    if (current != null && current.elapsedRealtimeMs >= baseline.elapsedRealtimeMs) {
                        PowerAnalytics.computeReport(baseline, current)
                    } else null
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "正在记录功耗（杀后台不丢失）",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (livePreview != null) {
                                Text(
                                    text = "已记录 ${Formatters.formatDuration(livePreview.durationMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (livePreview != null) {
                            val drainPreview = when {
                                livePreview.wasCharging -> "充电中"
                                livePreview.drainMah != null -> String.format(
                                    Locale.US,
                                    "已耗 %.1f mAh · 均流 %.0f mA · 深睡 %.0f%%",
                                    livePreview.drainMah,
                                    livePreview.avgCurrentMa ?: 0.0,
                                    livePreview.deepSleepPct
                                )
                                else -> String.format(
                                    Locale.US,
                                    "电量 -%d%% · 深睡 %.0f%%",
                                    livePreview.batteryPctDelta,
                                    livePreview.deepSleepPct
                                )
                            }
                            Text(
                                text = drainPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = "现在可以锁屏静置 30~120 分钟，回来点「结束并计算」查看结果。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onFinishSession,
                                enabled = !sampling,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("结束并计算")
                            }
                            OutlinedButton(
                                onClick = onCancelSession,
                                enabled = !sampling,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("取消")
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(
                        onClick = onStartSession,
                        enabled = !sampling,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("开始息屏/续航测耗")
                    }
                    Text(
                        text = "测法：拔掉充电线点开始 → 锁屏静置 30~120 分钟 → 回来点结束；分别测一次「开启模块」和「关闭模块」即可直接对比差值。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
            }

            if (history.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "历史测算对比（最近 ${history.size} 次）",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = onClearHistory,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("清空", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    history.forEach { report ->
                        PowerReportItem(
                            report = report,
                            okColor = okColor,
                            warnColor = warnColor,
                            onCopy = { onCopyReport(report) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PowerMetricTile(
    title: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PowerReportItem(
    report: PowerReport,
    okColor: Color,
    warnColor: Color,
    onCopy: () -> Unit
) {
    val avgMaColor = when {
        report.wasCharging -> MaterialTheme.colorScheme.onSurfaceVariant
        report.avgCurrentMa == null -> MaterialTheme.colorScheme.onSurface
        report.avgCurrentMa <= 45.0 -> okColor
        report.avgCurrentMa <= 90.0 -> warnColor
        else -> MaterialTheme.colorScheme.error
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (report.proxyActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ) {
                        Text(
                            text = if (report.proxyActive) "开启 · ${report.proxyModeLabel}" else "模块关闭",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = Formatters.formatDuration(report.durationMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "复制报告", modifier = Modifier.size(16.dp))
                }
            }

            val headline = when {
                report.wasCharging -> "充电中 · 深睡 ${String.format(Locale.US, "%.0f%%", report.deepSleepPct)}"
                report.avgCurrentMa != null && report.drainMah != null -> String.format(
                    Locale.US,
                    "均流 %.1f mA · 耗电 %.1f mAh (-%d%%) · 深睡 %.0f%%",
                    report.avgCurrentMa,
                    report.drainMah,
                    report.batteryPctDelta,
                    report.deepSleepPct
                )
                else -> String.format(
                    Locale.US,
                    "耗电 -%d%% (%.1f%%/h) · 深睡 %.0f%%",
                    report.batteryPctDelta,
                    report.pctPerHour,
                    report.deepSleepPct
                )
            }
            Text(
                text = headline,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = avgMaColor
            )

            if (report.coreCpuPct != null) {
                val wakeText = report.coreWakeupsPerSec?.let { String.format(Locale.US, "%.1f 次/秒", it) } ?: "-"
                Text(
                    text = String.format(
                        Locale.US,
                        "mihomo：CPU %.2f%% · 唤醒 %s · 内存 %.1f MB",
                        report.coreCpuPct,
                        wakeText,
                        report.coreRssMb
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (report.hint.isNotBlank()) {
                Text(
                    text = report.hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
            }
        }
    }
}
