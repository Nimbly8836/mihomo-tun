package com.mihomotun.app.data

import android.graphics.drawable.Drawable
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class ProxyMode(val wire: String, val label: String) {
    RULE("rule", "规则"),
    GLOBAL("global", "全局"),
    DIRECT("direct", "直连");

    companion object {
        fun fromWire(raw: String?): ProxyMode =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: RULE
    }
}

enum class TetherMode(val wire: String, val label: String) {
    PROXY("proxy", "共享代理"),
    BYPASS("bypass", "绕过直连"),
    OFF("off", "关闭");

    companion object {
        fun fromWire(raw: String?): TetherMode =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: PROXY
    }
}

enum class PerAppMode(val wire: String, val label: String) {
    OFF("off", "关闭"),
    BLACKLIST("blacklist", "黑名单直连"),
    WHITELIST("whitelist", "白名单代理");

    companion object {
        fun fromWire(raw: String?): PerAppMode =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: OFF
    }
}

data class SystemInfo(
    val running: Boolean = false,
    val paused: Boolean = false,
    val mode: ProxyMode = ProxyMode.RULE,
    val engine: String = "mihomo", // "mihomo" | "meow"
    val meowInstalled: Boolean = false,
    val meowVersion: String = "",
    val version: String = "",
    val port: Int = 9090,
    val secret: String = "",
    val extUi: String = "",
    val extUiName: String = "",
    val extUiUrl: String = "",
    val bundledUi: Boolean = false,
    val tunDev: String = "mihomo0",
    val tunStack: String = "mixed",
    val routing: String = "未运行",
    val tether: TetherMode = TetherMode.PROXY,
    val perappMode: PerAppMode = PerAppMode.OFF,
    val perappCount: Int = 0,
    val autoStart: Boolean = false,
    val valErr: String = "",
    val hasBak: Boolean = false,
    val activeProfileId: String = "default",
    val activeProfileName: String = "默认配置",
    val activeProfileType: String = "local",
    val profileCount: Int = 1,
    val overrideCount: Int = 0
)

data class TrafficInfo(
    val upload: Long = 0L,
    val download: Long = 0L,
    val total: Long = 0L,
    val expire: Long = 0L
) {
    val used: Long get() = upload + download
    val progress: Float get() = if (total > 0L) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ProfileItem(
    val id: String,
    val type: String, // "remote" | "local"
    val name: String,
    val url: String = "",
    val ua: String = "mihomo",
    val fetchMode: String = "auto",
    val updatedAt: Long = 0L,
    val userinfo: String = "",
    val traffic: TrafficInfo? = null,
    val interval: Int = 0,
    val lastErr: String = "",
    val size: Long = 0L
)

data class RuntimeOverrides(
    val ipv6: String = "config",
    val tunStack: String = "config",
    val strictRoute: String = "config",
    val tunMtu: String = "config",
    val tunDevice: String = "config",
    val dnsMode: String = "config",
    val disableMixedPort: String = "config",
    val powerSave: String = "config",
    val lowMemory: String = "config",
    val allowLan: String = "config",
    val tcpConcurrent: String = "config",
    val unifiedDelay: String = "config",
    val findProcessMode: String = "config",
    val logLevel: String = "config"
) {
    fun activeCount(): Int = listOf(
        ipv6, tunStack, strictRoute, tunMtu, tunDevice, dnsMode,
        disableMixedPort, powerSave, lowMemory, allowLan, tcpConcurrent, unifiedDelay,
        findProcessMode, logLevel
    ).count { it != "config" }

    fun toConfString(): String = buildString {
        appendLine("ipv6=$ipv6")
        appendLine("tun_stack=$tunStack")
        appendLine("strict_route=$strictRoute")
        appendLine("tun_mtu=$tunMtu")
        appendLine("tun_device=$tunDevice")
        appendLine("dns_mode=$dnsMode")
        appendLine("disable_mixed_port=$disableMixedPort")
        appendLine("power_save=$powerSave")
        appendLine("low_memory=$lowMemory")
        appendLine("allow_lan=$allowLan")
        appendLine("tcp_concurrent=$tcpConcurrent")
        appendLine("unified_delay=$unifiedDelay")
        appendLine("find_process_mode=$findProcessMode")
        appendLine("log_level=$logLevel")
    }
}

data class ProxyNode(
    val name: String,
    val type: String,
    val alive: Boolean = true,
    val delay: Int? = null, // null = untested, -1 = timeout/failed, >0 = ms
    val isGroup: Boolean = false
)

data class ProxyGroup(
    val name: String,
    val type: String,
    val now: String,
    val fixed: String = "",
    val hidden: Boolean = false,
    val all: List<String> = emptyList()
) {
    val isSelectable: Boolean
        get() = type == "Selector" || type == "URLTest" || type == "Fallback"
}

data class ProxyProviderInfo(
    val name: String,
    val vehicleType: String,
    val count: Int,
    val updatedAt: String = "",
    val traffic: TrafficInfo? = null,
    val proxyNames: List<String> = emptyList()
)

data class ProxiesSnapshot(
    val groups: List<ProxyGroup> = emptyList(),
    val nodes: Map<String, ProxyNode> = emptyMap(),
    val providers: List<ProxyProviderInfo> = emptyList()
)

data class LiveTelemetry(
    val upBytesPerSec: Long = 0L,
    val downBytesPerSec: Long = 0L,
    val memoryBytes: Long = 0L
)

data class InstalledApp(
    val pkg: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
    val icon: Drawable? = null
)

data class PowerSample(
    val wallTimeMs: Long = 0L,
    val elapsedRealtimeMs: Long = 0L,
    val uptimeMs: Long = 0L,
    val batteryPct: Int = -1,
    val batteryStatus: String = "",
    val chargeCounterUah: Long = 0L,
    val currentMa: Double = 0.0,
    val voltageMv: Int = 0,
    val tempC: Double = 0.0,
    val coreRunning: Boolean = false,
    val coreMode: String = "off",
    val pid: Int = 0,
    val rssKb: Long = 0L,
    val threads: Int = 0,
    val procCpuTicks: Long = 0L,
    val clkTck: Int = 100,
    val volCtxtSwitches: Long = 0L,
    val nonVolCtxtSwitches: Long = 0L
) {
    val isCharging: Boolean
        get() = batteryStatus.equals("Charging", ignoreCase = true) ||
            batteryStatus.equals("Full", ignoreCase = true)

    val chargeMah: Double
        get() = if (chargeCounterUah > 0L) chargeCounterUah / 1000.0 else 0.0

    val powerWatts: Double
        get() = if (voltageMv > 0) (abs(currentMa) * voltageMv) / 1_000_000.0 else 0.0

    val rssMb: Double
        get() = rssKb / 1024.0

    val totalCpuSec: Double
        get() = if (clkTck > 0) procCpuTicks.toDouble() / clkTck.toDouble() else 0.0

    fun toJson(): JSONObject = JSONObject()
        .put("wallTimeMs", wallTimeMs)
        .put("elapsedRealtimeMs", elapsedRealtimeMs)
        .put("uptimeMs", uptimeMs)
        .put("batteryPct", batteryPct)
        .put("batteryStatus", batteryStatus)
        .put("chargeCounterUah", chargeCounterUah)
        .put("currentMa", currentMa)
        .put("voltageMv", voltageMv)
        .put("tempC", tempC)
        .put("coreRunning", coreRunning)
        .put("coreMode", coreMode)
        .put("pid", pid)
        .put("rssKb", rssKb)
        .put("threads", threads)
        .put("procCpuTicks", procCpuTicks)
        .put("clkTck", clkTck)
        .put("volCtxtSwitches", volCtxtSwitches)
        .put("nonVolCtxtSwitches", nonVolCtxtSwitches)

    companion object {
        fun fromJson(j: JSONObject): PowerSample = PowerSample(
            wallTimeMs = j.optLong("wallTimeMs", 0L),
            elapsedRealtimeMs = j.optLong("elapsedRealtimeMs", 0L),
            uptimeMs = j.optLong("uptimeMs", 0L),
            batteryPct = j.optInt("batteryPct", -1),
            batteryStatus = j.optString("batteryStatus", ""),
            chargeCounterUah = j.optLong("chargeCounterUah", 0L),
            currentMa = j.optDouble("currentMa", 0.0),
            voltageMv = j.optInt("voltageMv", 0),
            tempC = j.optDouble("tempC", 0.0),
            coreRunning = j.optBoolean("coreRunning", false),
            coreMode = j.optString("coreMode", "off"),
            pid = j.optInt("pid", 0),
            rssKb = j.optLong("rssKb", 0L),
            threads = j.optInt("threads", 0),
            procCpuTicks = j.optLong("procCpuTicks", 0L),
            clkTck = j.optInt("clkTck", 100).coerceAtLeast(1),
            volCtxtSwitches = j.optLong("volCtxtSwitches", 0L),
            nonVolCtxtSwitches = j.optLong("nonVolCtxtSwitches", 0L)
        )
    }
}

data class PowerReport(
    val id: Long,
    val createdAtMs: Long,
    val proxyActive: Boolean,
    val proxyModeLabel: String,
    val durationMs: Long,
    val deepSleepMs: Long,
    val deepSleepPct: Double,
    val batteryPctDelta: Int,
    val drainMah: Double?,
    val avgCurrentMa: Double?,
    val pctPerHour: Double,
    val coreCpuPct: Double?,
    val coreWakeupsPerSec: Double?,
    val coreRssMb: Double,
    val wasCharging: Boolean,
    val hint: String
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("createdAtMs", createdAtMs)
        .put("proxyActive", proxyActive)
        .put("proxyModeLabel", proxyModeLabel)
        .put("durationMs", durationMs)
        .put("deepSleepMs", deepSleepMs)
        .put("deepSleepPct", deepSleepPct)
        .put("batteryPctDelta", batteryPctDelta)
        .put("drainMah", drainMah ?: JSONObject.NULL)
        .put("avgCurrentMa", avgCurrentMa ?: JSONObject.NULL)
        .put("pctPerHour", pctPerHour)
        .put("coreCpuPct", coreCpuPct ?: JSONObject.NULL)
        .put("coreWakeupsPerSec", coreWakeupsPerSec ?: JSONObject.NULL)
        .put("coreRssMb", coreRssMb)
        .put("wasCharging", wasCharging)
        .put("hint", hint)

    fun toShareText(): String = buildString {
        appendLine("【Mihomo TUN 功耗测算报告】")
        appendLine("状态: ${if (proxyActive) "代理运行中 ($proxyModeLabel)" else "模块已关闭"}")
        appendLine("时长: ${Formatters.formatDuration(durationMs)}")
        if (wasCharging) {
            appendLine("电量变化: 期间处于充电状态（仅供参考）")
        } else {
            val mahStr = drainMah?.let { String.format(Locale.US, "%.1f mAh", it) } ?: "不支持电量计"
            val maStr = avgCurrentMa?.let { String.format(Locale.US, "%.1f mA", it) } ?: "-"
            appendLine("整机耗电: $mahStr (平均 $maStr · 电量 -${batteryPctDelta}% · ${String.format(Locale.US, "%.1f%%/h", pctPerHour)})")
        }
        appendLine("深度休眠: ${Formatters.formatDuration(deepSleepMs)} (${String.format(Locale.US, "%.0f%%", deepSleepPct)})")
        if (coreCpuPct != null) {
            val wakeStr = coreWakeupsPerSec?.let { String.format(Locale.US, "%.1f 次/秒", it) } ?: "-"
            appendLine("Mihomo 进程: 平均 CPU ${String.format(Locale.US, "%.2f%%", coreCpuPct)} · 唤醒 $wakeStr · 内存 ${String.format(Locale.US, "%.1f MB", coreRssMb)}")
        }
        if (hint.isNotBlank()) appendLine("建议: $hint")
    }.trimEnd()

    companion object {
        fun fromJson(j: JSONObject): PowerReport = PowerReport(
            id = j.optLong("id", 0L),
            createdAtMs = j.optLong("createdAtMs", 0L),
            proxyActive = j.optBoolean("proxyActive", false),
            proxyModeLabel = j.optString("proxyModeLabel", ""),
            durationMs = j.optLong("durationMs", 0L),
            deepSleepMs = j.optLong("deepSleepMs", 0L),
            deepSleepPct = j.optDouble("deepSleepPct", 0.0),
            batteryPctDelta = j.optInt("batteryPctDelta", 0),
            drainMah = if (j.isNull("drainMah")) null else j.optDouble("drainMah"),
            avgCurrentMa = if (j.isNull("avgCurrentMa")) null else j.optDouble("avgCurrentMa"),
            pctPerHour = j.optDouble("pctPerHour", 0.0),
            coreCpuPct = if (j.isNull("coreCpuPct")) null else j.optDouble("coreCpuPct"),
            coreWakeupsPerSec = if (j.isNull("coreWakeupsPerSec")) null else j.optDouble("coreWakeupsPerSec"),
            coreRssMb = j.optDouble("coreRssMb", 0.0),
            wasCharging = j.optBoolean("wasCharging", false),
            hint = j.optString("hint", "")
        )
    }
}

object PowerAnalytics {
    fun computeReport(start: PowerSample, end: PowerSample): PowerReport {
        val elapsedMs = (end.elapsedRealtimeMs - start.elapsedRealtimeMs).coerceAtLeast(1000L)
        val awakeMs = (end.uptimeMs - start.uptimeMs).coerceIn(0L, elapsedMs)
        val deepSleepMs = (elapsedMs - awakeMs).coerceAtLeast(0L)
        val deepSleepPct = (deepSleepMs.toDouble() / elapsedMs.toDouble()) * 100.0

        val elapsedHours = elapsedMs.toDouble() / 3_600_000.0
        val elapsedSec = elapsedMs.toDouble() / 1000.0

        val wasCharging = start.isCharging || end.isCharging ||
            (start.chargeCounterUah > 0L && end.chargeCounterUah > start.chargeCounterUah + 5000L)

        val pctDelta = if (start.batteryPct >= 0 && end.batteryPct >= 0) {
            (start.batteryPct - end.batteryPct).coerceAtLeast(0)
        } else 0
        val pctPerHour = if (!wasCharging && elapsedHours > 0.0) pctDelta / elapsedHours else 0.0

        val drainMah: Double? = if (!wasCharging && start.chargeCounterUah > 0L && end.chargeCounterUah > 0L) {
            ((start.chargeCounterUah - end.chargeCounterUah).coerceAtLeast(0L)) / 1000.0
        } else null
        val avgCurrentMa: Double? = drainMah?.let { if (elapsedHours > 0.0) it / elapsedHours else 0.0 }

        val samePid = start.pid > 0 && start.pid == end.pid && end.coreRunning
        val coreCpuPct: Double? = if (samePid && end.procCpuTicks >= start.procCpuTicks) {
            val cpuSec = (end.procCpuTicks - start.procCpuTicks).toDouble() / end.clkTck.coerceAtLeast(1)
            (cpuSec / elapsedSec) * 100.0
        } else null

        val coreWakeupsPerSec: Double? = if (samePid && end.volCtxtSwitches >= start.volCtxtSwitches) {
            val deltaSw = (end.volCtxtSwitches - start.volCtxtSwitches) +
                (end.nonVolCtxtSwitches - start.nonVolCtxtSwitches).coerceAtLeast(0L)
            deltaSw.toDouble() / elapsedSec
        } else null

        val proxyActive = start.coreRunning || end.coreRunning
        val modeLabel = when (if (end.coreRunning) end.coreMode else start.coreMode) {
            "rule" -> "规则"
            "global" -> "全局"
            "direct" -> "直连"
            else -> if (proxyActive) "运行中" else "已关闭"
        }

        val hint = when {
            wasCharging -> "测量期间连接过电源，请拔掉充电线后重新测量待机耗电。"
            elapsedMs < 60_000L -> "采样时长较短（不足 1 分钟），建议锁屏静置 30~120 分钟以获得更准确的均值。"
            proxyActive && coreCpuPct != null && coreCpuPct > 3.0 ->
                "mihomo CPU 占用偏高，建议在「设置 → 行为覆盖」关闭 find-process-mode 并将 log-level 设为 warning。"
            proxyActive && elapsedMs >= 600_000L && deepSleepPct < 55.0 ->
                "息屏深睡占比较低，建议拉长订阅 health-check 间隔（如 600~1800s）或排查后台唤醒应用。"
            avgCurrentMa != null && avgCurrentMa <= 45.0 ->
                "待机功耗表现优秀（≤ 45 mA），模块几乎没有额外耗电负担。"
            avgCurrentMa != null && avgCurrentMa <= 90.0 ->
                "功耗处于正常范围；可再测一次「关闭模块」做 A/B 差值对比。"
            else ->
                "功耗偏高，建议与「关闭模块」对比排除屏幕/其他后台 App 的影响。"
        }

        return PowerReport(
            id = end.wallTimeMs,
            createdAtMs = end.wallTimeMs,
            proxyActive = proxyActive,
            proxyModeLabel = modeLabel,
            durationMs = elapsedMs,
            deepSleepMs = deepSleepMs,
            deepSleepPct = deepSleepPct,
            batteryPctDelta = pctDelta,
            drainMah = drainMah,
            avgCurrentMa = avgCurrentMa,
            pctPerHour = pctPerHour,
            coreCpuPct = coreCpuPct,
            coreWakeupsPerSec = coreWakeupsPerSec,
            coreRssMb = end.rssMb,
            wasCharging = wasCharging,
            hint = hint
        )
    }
}

object Formatters {
    fun parseUserInfo(raw: String?): TrafficInfo? {
        if (raw.isNullOrBlank()) return null
        var up = 0L
        var down = 0L
        var total = 0L
        var expire = 0L
        var matched = false
        for (part in raw.split(";")) {
            val idx = part.indexOf('=')
            if (idx <= 0) continue
            val k = part.substring(0, idx).trim().lowercase(Locale.US)
            val v = part.substring(idx + 1).trim().toLongOrNull() ?: continue
            when (k) {
                "upload" -> { up = v; matched = true }
                "download" -> { down = v; matched = true }
                "total" -> { total = v; matched = true }
                "expire" -> { expire = v; matched = true }
            }
        }
        return if (matched) TrafficInfo(up, down, total, expire) else null
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var idx = 0
        while (v >= 1024.0 && idx < units.lastIndex) {
            v /= 1024.0
            idx++
        }
        return if (idx == 0 || v >= 100.0) {
            String.format(Locale.US, "%.0f %s", v, units[idx])
        } else {
            String.format(Locale.US, "%.1f %s", v, units[idx])
        }
    }

    fun formatSpeed(bytesPerSec: Long): String = "${formatBytes(bytesPerSec)}/s"

    fun formatRelativeTime(unixSeconds: Long): String {
        if (unixSeconds <= 0L) return "未更新"
        val diff = ((System.currentTimeMillis() / 1000L) - unixSeconds).coerceAtLeast(0L)
        return when {
            diff < 60L -> "刚刚"
            diff < 3600L -> "${diff / 60L} 分钟前"
            diff < 86400L -> "${diff / 3600L} 小时前"
            else -> "${diff / 86400L} 天前"
        }
    }

    fun formatExpireDate(unixSeconds: Long): String {
        if (unixSeconds <= 0L) return "长期有效"
        return try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(unixSeconds * 1000L))
        } catch (_: Throwable) {
            "长期有效"
        }
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0L -> "${h}h ${m}m"
            m > 0L -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }
}
