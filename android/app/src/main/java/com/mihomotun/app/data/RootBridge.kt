package com.mihomotun.app.data

import android.util.Base64
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persistent Root shell controller powered by libsu.
 * Keeps a single root session alive across the entire app lifecycle so commands run in ~10-30ms.
 */
object RootBridge {
    const val DIR = "/data/adb/mihomo_tun"
    private const val CTL = "$DIR/ctl.sh"

    data class EnvironmentStatus(
        val hasRoot: Boolean,
        val moduleInstalled: Boolean
    )

    private fun b64(text: String): String =
        Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun quote(s: String): String = "'${s.replace("'", "'\\''")}'"

    suspend fun exec(cmd: String): String = withContext(Dispatchers.IO) {
        val result = Shell.cmd(cmd).exec()
        val out = result.out.joinToString("\n").trimEnd()
        val err = result.err.joinToString("\n").trimEnd()
        if (out.isNotEmpty()) out else err
    }

    suspend fun checkEnvironment(): EnvironmentStatus = withContext(Dispatchers.IO) {
        val shell = Shell.getShell()
        val hasRoot = shell.isRoot
        if (!hasRoot) return@withContext EnvironmentStatus(hasRoot = false, moduleInstalled = false)
        val installed = Shell.cmd("[ -f $CTL ] && echo 1 || echo 0").exec().out.firstOrNull()?.trim() == "1"
        EnvironmentStatus(hasRoot = true, moduleInstalled = installed)
    }

    suspend fun writeFile(path: String, content: String) = withContext(Dispatchers.IO) {
        val encoded = b64(content)
        val chunkSize = 24576
        if (encoded.length <= chunkSize) {
            Shell.cmd("printf '%s' ${quote(encoded)} | base64 -d > ${quote("$path.tmp")} && mv -f ${quote("$path.tmp")} ${quote(path)}").exec()
            return@withContext
        }
        Shell.cmd(": > ${quote("$path.tmp")}").exec()
        var i = 0
        while (i < encoded.length) {
            val end = (i + chunkSize).coerceAtMost(encoded.length)
            Shell.cmd("printf '%s' ${quote(encoded.substring(i, end))} >> ${quote("$path.tmp")}").exec()
            i = end
        }
        Shell.cmd("base64 -d ${quote("$path.tmp")} > ${quote(path)} && rm -f ${quote("$path.tmp")}").exec()
    }

    suspend fun getInfo(): SystemInfo {
        val raw = exec("sh $CTL info 2>/dev/null")
        return parseInfo(raw)
    }

    fun parseInfo(raw: String): SystemInfo {
        val kv = HashMap<String, String>()
        for (line in raw.lineSequence()) {
            val idx = line.indexOf('=')
            if (idx > 0) kv[line.substring(0, idx)] = line.substring(idx + 1).trimEnd('\r')
        }
        return SystemInfo(
            running = kv["running"] == "1",
            paused = kv["paused"] == "1",
            mode = ProxyMode.fromWire(kv["mode"]),
            version = kv["version"].orEmpty(),
            port = kv["port"]?.toIntOrNull() ?: 9090,
            secret = kv["secret"].orEmpty(),
            extUi = kv["ext_ui"].orEmpty(),
            extUiName = kv["ext_ui_name"].orEmpty(),
            extUiUrl = kv["ext_ui_url"].orEmpty(),
            bundledUi = kv["bundled_ui"] == "1",
            tunDev = kv["tun_dev"].orEmpty().ifBlank { "mihomo0" },
            tunStack = kv["tun_stack"].orEmpty().ifBlank { "mixed" },
            routing = kv["routing"].orEmpty().ifBlank { "未运行" },
            tether = TetherMode.fromWire(kv["tether"]),
            perappMode = PerAppMode.fromWire(kv["perapp_mode"]),
            perappCount = kv["perapp_count"]?.toIntOrNull() ?: 0,
            autoStart = kv["auto_start"] == "1",
            valErr = kv["val_err"].orEmpty(),
            hasBak = kv["has_bak"] == "1",
            activeProfileId = kv["active_profile_id"].orEmpty().ifBlank { "default" },
            activeProfileName = kv["active_profile_name"].orEmpty().ifBlank { "默认配置" },
            activeProfileType = kv["active_profile_type"].orEmpty().ifBlank { "local" },
            profileCount = kv["profile_count"]?.toIntOrNull() ?: 1,
            overrideCount = kv["override_count"]?.toIntOrNull() ?: 0
        )
    }

    suspend fun start(): String = exec("sh $CTL start 2>&1")
    suspend fun stop(): String = exec("sh $CTL stop 2>&1")
    suspend fun restart(): String = exec("sh $CTL restart 2>&1")
    suspend fun toggle(): String = exec("sh $CTL toggle 2>&1")
    suspend fun pause(): String = exec("sh $CTL pause 2>&1")
    suspend fun resume(): String = exec("sh $CTL resume 2>&1")
    suspend fun reload(): String = exec("sh $CTL reload 2>&1")
    suspend fun setMode(mode: ProxyMode): String = exec("sh $CTL mode ${mode.wire} 2>&1")
    suspend fun clearValErr() { exec("rm -f $DIR/logs/validate.log") }

    suspend fun setTether(mode: TetherMode): String {
        writeFile("$DIR/tether_mode", "${mode.wire}\n")
        return exec("sh $CTL sync_tether 2>&1")
    }

    suspend fun setAutoStart(enabled: Boolean) {
        if (enabled) exec("printf '1\\n' > $DIR/auto_start")
        else exec("rm -f $DIR/auto_start")
    }

    // ---------- Profiles ----------

    suspend fun listProfiles(): Pair<String, List<ProfileItem>> {
        val raw = exec("sh $CTL profiles_list 2>/dev/null")
        return parseProfiles(raw)
    }

    fun parseProfiles(raw: String): Pair<String, List<ProfileItem>> {
        var activeId = "default"
        val items = mutableListOf<ProfileItem>()
        var cur: MutableMap<String, String>? = null

        fun flush() {
            val m = cur ?: return
            val id = m["id"]?.takeIf { it.isNotBlank() } ?: return
            val uinfo = m["userinfo"].orEmpty()
            items += ProfileItem(
                id = id,
                type = if (m["type"] == "remote") "remote" else "local",
                name = m["name"].orEmpty().ifBlank { id },
                url = m["url"].orEmpty(),
                ua = m["ua"].orEmpty().ifBlank { "mihomo" },
                fetchMode = m["fetch_mode"].orEmpty().ifBlank { "auto" },
                updatedAt = m["updated_at"]?.toLongOrNull() ?: 0L,
                userinfo = uinfo,
                traffic = Formatters.parseUserInfo(uinfo),
                interval = m["interval"]?.toIntOrNull() ?: 0,
                lastErr = m["last_err"].orEmpty(),
                size = m["size"]?.toLongOrNull() ?: 0L
            )
        }

        for (line in raw.lineSequence()) {
            if (line == "---PROFILE---") {
                flush()
                cur = LinkedHashMap()
                continue
            }
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            val k = line.substring(0, idx)
            val v = line.substring(idx + 1).trimEnd('\r')
            if (cur == null && k == "active") {
                activeId = v.trim()
            } else {
                cur?.set(k, v)
            }
        }
        flush()
        return activeId to items
    }

    suspend fun saveProfileMeta(
        id: String,
        type: String,
        name: String,
        url: String,
        ua: String,
        fetchMode: String,
        interval: Int = 0
    ): String = exec(
        "sh $CTL profile_save_meta ${quote(id)} ${quote(type)} ${quote(b64(name))} ${quote(b64(url))} ${quote(b64(ua.ifBlank { "mihomo" }))} ${quote(fetchMode)} ${quote(interval.toString())} 2>&1"
    )

    suspend fun updateProfile(id: String): String = exec("sh $CTL profile_update ${quote(id)} 2>&1")
    suspend fun updateAllProfiles(): String = exec("sh $CTL profile_update_all 2>&1")
    suspend fun useProfile(id: String): String = exec("sh $CTL profile_use ${quote(id)} 2>&1")
    suspend fun deleteProfile(id: String): String = exec("sh $CTL profile_delete ${quote(id)} 2>&1")
    suspend fun readProfileYaml(id: String): String = exec("cat ${quote("$DIR/profiles/$id.yaml")} 2>/dev/null")

    suspend fun saveProfileYaml(id: String, yaml: String): String {
        writeFile("$DIR/profiles/$id.yaml.new", yaml)
        return exec("sh $CTL profile_apply_yaml ${quote(id)} 2>&1")
    }

    suspend fun checkConfig(): String = exec("sh $CTL check 2>&1")

    // ---------- Overrides ----------

    suspend fun getOverrides(): RuntimeOverrides {
        val raw = exec("sh $CTL overrides_get 2>/dev/null")
        return parseOverrides(raw)
    }

    fun parseOverrides(raw: String): RuntimeOverrides {
        val kv = HashMap<String, String>()
        for (line in raw.lineSequence()) {
            val idx = line.indexOf('=')
            if (idx > 0) kv[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
        }
        return RuntimeOverrides(
            ipv6 = kv["ipv6"].orEmpty().ifBlank { "config" },
            tunStack = kv["tun_stack"].orEmpty().ifBlank { "config" },
            strictRoute = kv["strict_route"].orEmpty().ifBlank { "config" },
            tunMtu = kv["tun_mtu"].orEmpty().ifBlank { "config" },
            tunDevice = kv["tun_device"].orEmpty().ifBlank { "config" },
            dnsMode = kv["dns_mode"].orEmpty().ifBlank { "config" },
            disableMixedPort = kv["disable_mixed_port"].orEmpty().ifBlank { "config" },
            allowLan = kv["allow_lan"].orEmpty().ifBlank { "config" },
            tcpConcurrent = kv["tcp_concurrent"].orEmpty().ifBlank { "config" },
            unifiedDelay = kv["unified_delay"].orEmpty().ifBlank { "config" },
            findProcessMode = kv["find_process_mode"].orEmpty().ifBlank { "config" },
            logLevel = kv["log_level"].orEmpty().ifBlank { "config" }
        )
    }

    suspend fun saveOverrides(ov: RuntimeOverrides): String {
        writeFile("$DIR/overrides.conf.new", ov.toConfString())
        return exec("sh $CTL overrides_apply 2>&1")
    }

    // ---------- Per-App ----------

    suspend fun loadSelectedPackages(): Set<String> {
        val raw = exec("cat $DIR/perapp_packages 2>/dev/null")
        return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
    }

    suspend fun savePerApp(mode: PerAppMode, pkgs: Set<String>): String {
        writeFile("$DIR/perapp_mode", "${mode.wire}\n")
        val sorted = pkgs.sorted().joinToString("\n")
        writeFile("$DIR/perapp_packages", if (sorted.isEmpty()) "" else "$sorted\n")
        return exec("sh $CTL perapp_apply 2>&1")
    }

    // ---------- Ops ----------

    suspend fun getDiag(): String = exec("sh $CTL diag 2>/dev/null")
    suspend fun getLogs(lines: Int = 180): String = exec("tail -n $lines $DIR/logs/core.log 2>/dev/null")
    suspend fun clearLogs() { exec(": > $DIR/logs/core.log") }
    suspend fun cleanupRoutes(): String = exec("sh $CTL cleanup 2>&1")
    suspend fun startCoreUpdate() { exec("nohup sh $DIR/update_core.sh >/dev/null 2>&1 &") }
    suspend fun readCoreUpdateTail(): String = exec("tail -n 3 $DIR/logs/update.log 2>/dev/null")
}
