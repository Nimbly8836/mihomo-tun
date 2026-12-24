package com.mihomotun.app.data

import android.graphics.drawable.Drawable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val allowLan: String = "config",
    val tcpConcurrent: String = "config",
    val unifiedDelay: String = "config",
    val findProcessMode: String = "config",
    val logLevel: String = "config"
) {
    fun activeCount(): Int = listOf(
        ipv6, tunStack, strictRoute, tunMtu, tunDevice, dnsMode,
        disableMixedPort, allowLan, tcpConcurrent, unifiedDelay,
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
}
