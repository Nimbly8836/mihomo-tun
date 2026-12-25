package com.mihomotun.app.data

import android.os.SystemClock
import android.util.Base64
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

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
            engine = if (kv["engine"] == "meow") "meow" else "mihomo",
            meowInstalled = kv["meow_installed"] == "1",
            meowVersion = kv["meow_version"].orEmpty(),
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
            powerSave = kv["power_save"].orEmpty().ifBlank { "config" },
            lowMemory = kv["low_memory"].orEmpty().ifBlank { "config" },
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

    suspend fun setEngine(engine: String): String = exec("sh $CTL engine ${quote(engine)} 2>&1")
    suspend fun startInstallMeow() { exec("nohup sh $CTL install_meow >/dev/null 2>&1 &") }
    suspend fun readMeowInstallTail(): String = exec("tail -n 3 $DIR/logs/meow_install.log 2>/dev/null")

    // ---------- Power & Resource Telemetry ----------

    suspend fun readPowerSample(coreRunning: Boolean, coreMode: String): PowerSample {
        val script = """
            B=""
            for d in /sys/class/power_supply/battery /sys/class/power_supply/bms /sys/class/power_supply/*; do
              [ -d "${'$'}d" ] || continue
              if [ -f "${'$'}d/capacity" ] && [ -f "${'$'}d/status" ]; then
                B="${'$'}d"
                break
              fi
            done
            if [ -n "${'$'}B" ]; then
              printf 'capacity=%s\n' "$(cat "${'$'}B/capacity" 2>/dev/null)"
              printf 'status=%s\n' "$(cat "${'$'}B/status" 2>/dev/null)"
              printf 'charge_counter=%s\n' "$(cat "${'$'}B/charge_counter" 2>/dev/null)"
              printf 'current_now=%s\n' "$(cat "${'$'}B/current_now" 2>/dev/null)"
              printf 'voltage_now=%s\n' "$(cat "${'$'}B/voltage_now" 2>/dev/null)"
              printf 'temp=%s\n' "$(cat "${'$'}B/temp" 2>/dev/null)"
            fi
            printf 'clk_tck=%s\n' "$(getconf CLK_TCK 2>/dev/null || echo 100)"
            P="$(cat $DIR/run/core.pid 2>/dev/null)"
            if [ -z "${'$'}P" ] || [ ! -d "/proc/${'$'}P" ]; then
              P="$(pidof mihomo 2>/dev/null | awk '{print ${'$'}1}')"
            fi
            if [ -z "${'$'}P" ] || [ ! -d "/proc/${'$'}P" ]; then
              P="$(pidof meow 2>/dev/null | awk '{print ${'$'}1}')"
            fi
            printf 'pid=%s\n' "${'$'}P"
            if [ -n "${'$'}P" ] && [ -r "/proc/${'$'}P/stat" ]; then
              printf 'proc_stat=%s\n' "$(cat "/proc/${'$'}P/stat" 2>/dev/null)"
              awk '/^(VmRSS|Threads|voluntary_ctxt_switches|nonvoluntary_ctxt_switches):/{gsub(/:/,"",${'$'}1); print ${'$'}1"=" ${'$'}2}' "/proc/${'$'}P/status" 2>/dev/null
            fi
        """.trimIndent()
        val raw = exec(script)
        return parsePowerSample(
            raw = raw,
            wallTimeMs = System.currentTimeMillis(),
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            uptimeMs = SystemClock.uptimeMillis(),
            coreRunning = coreRunning,
            coreMode = coreMode
        )
    }

    fun parsePowerSample(
        raw: String,
        wallTimeMs: Long,
        elapsedRealtimeMs: Long,
        uptimeMs: Long,
        coreRunning: Boolean,
        coreMode: String
    ): PowerSample {
        val kv = HashMap<String, String>()
        for (line in raw.lineSequence()) {
            val idx = line.indexOf('=')
            if (idx > 0) kv[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
        }

        val capacity = kv["capacity"]?.toIntOrNull() ?: -1
        val status = kv["status"].orEmpty()

        // Normalize charge_counter to microAmp-hours (uAh):
        // Android kernels report uAh (e.g. 4250000 for 4250 mAh), rare kernels report mAh (e.g. 4250).
        val rawCc = kv["charge_counter"]?.toLongOrNull() ?: 0L
        val chargeCounterUah = when {
            rawCc <= 0L -> 0L
            rawCc < 30_000L -> rawCc * 1000L
            else -> rawCc
        }

        // Normalize current_now to mA magnitude:
        // Most Qualcomm/MTK kernels report uA (e.g. -350000 or 350000 = 350 mA), some report mA (e.g. -350).
        val rawCur = kv["current_now"]?.toLongOrNull() ?: 0L
        val currentMa = if (abs(rawCur) > 20_000L) abs(rawCur) / 1000.0 else abs(rawCur).toDouble()

        // Normalize voltage_now to mV (uV > 100_000, mV ~3500..4500)
        val rawVol = kv["voltage_now"]?.toLongOrNull() ?: 0L
        val voltageMv = when {
            rawVol > 100_000L -> (rawVol / 1000L).toInt()
            rawVol > 0L -> rawVol.toInt()
            else -> 0
        }

        val rawTemp = kv["temp"]?.toDoubleOrNull() ?: 0.0
        val tempC = if (rawTemp > 100.0) rawTemp / 10.0 else rawTemp

        val pid = kv["pid"]?.toIntOrNull() ?: 0
        val clkTck = (kv["clk_tck"]?.toIntOrNull() ?: 100).coerceAtLeast(1)

        // Parse utime (field 14) + stime (field 15) safely after the last ") " in /proc/<pid>/stat
        var procCpuTicks = 0L
        val statLine = kv["proc_stat"].orEmpty()
        val rparen = statLine.lastIndexOf(") ")
        if (rparen >= 0) {
            val fields = statLine.substring(rparen + 2).trim().split(Regex("\\s+"))
            // fields[0] = state (orig 3) => orig 14 = index 11, orig 15 = index 12
            if (fields.size > 12) {
                val utime = fields[11].toLongOrNull() ?: 0L
                val stime = fields[12].toLongOrNull() ?: 0L
                procCpuTicks = utime + stime
            }
        }

        val rssKb = kv["VmRSS"]?.toLongOrNull() ?: 0L
        val threads = kv["Threads"]?.toIntOrNull() ?: 0
        val volCtxt = kv["voluntary_ctxt_switches"]?.toLongOrNull() ?: 0L
        val nonVolCtxt = kv["nonvoluntary_ctxt_switches"]?.toLongOrNull() ?: 0L

        return PowerSample(
            wallTimeMs = wallTimeMs,
            elapsedRealtimeMs = elapsedRealtimeMs,
            uptimeMs = uptimeMs,
            batteryPct = capacity,
            batteryStatus = status,
            chargeCounterUah = chargeCounterUah,
            currentMa = currentMa,
            voltageMv = voltageMv,
            tempC = tempC,
            coreRunning = coreRunning || pid > 0,
            coreMode = coreMode,
            pid = pid,
            rssKb = rssKb,
            threads = threads,
            procCpuTicks = procCpuTicks,
            clkTck = clkTck,
            volCtxtSwitches = volCtxt,
            nonVolCtxtSwitches = nonVolCtxt
        )
    }
}
