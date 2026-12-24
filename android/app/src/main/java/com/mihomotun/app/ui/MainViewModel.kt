package com.mihomotun.app.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mihomotun.app.data.InstalledApp
import com.mihomotun.app.data.LiveTelemetry
import com.mihomotun.app.data.MihomoApiClient
import com.mihomotun.app.data.PerAppMode
import com.mihomotun.app.data.PowerAnalytics
import com.mihomotun.app.data.PowerReport
import com.mihomotun.app.data.PowerSample
import com.mihomotun.app.data.ProfileItem
import com.mihomotun.app.data.ProxiesSnapshot
import com.mihomotun.app.data.ProxyMode
import com.mihomotun.app.data.RootBridge
import com.mihomotun.app.data.RuntimeOverrides
import com.mihomotun.app.data.SystemInfo
import com.mihomotun.app.data.TetherMode
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BannerType { LOADING, SUCCESS, INFO, WARNING, ERROR }

data class StatusBanner(
    val id: Long = System.nanoTime(),
    val title: String,
    val subtitle: String? = null,
    val type: BannerType = BannerType.INFO
)

data class MainUiState(
    val checkingEnv: Boolean = true,
    val hasRoot: Boolean = true,
    val moduleInstalled: Boolean = true,
    val info: SystemInfo = SystemInfo(),
    val telemetry: LiveTelemetry = LiveTelemetry(),
    val busyAction: String? = null,
    val refreshing: Boolean = false,
    val banner: StatusBanner? = null,

    // Proxies
    val proxiesLoading: Boolean = false,
    val proxiesError: String? = null,
    val proxies: ProxiesSnapshot = ProxiesSnapshot(),
    val selectedGroupName: String? = null,
    val testingGroups: Set<String> = emptySet(),
    val testingNodes: Set<String> = emptySet(),
    val updatingProviders: Set<String> = emptySet(),
    val measuredDelays: Map<String, Int> = emptyMap(),

    // Profiles
    val profilesLoading: Boolean = false,
    val activeProfileId: String = "default",
    val profiles: List<ProfileItem> = emptyList(),
    val updatingProfileId: String? = null,
    val updatingAllProfiles: Boolean = false,
    val switchingProfileId: String? = null,

    // Overrides & Per-App
    val overridesLoading: Boolean = false,
    val overridesSaving: Boolean = false,
    val savedOverrides: RuntimeOverrides = RuntimeOverrides(),
    val draftOverrides: RuntimeOverrides = RuntimeOverrides(),

    val appsLoading: Boolean = false,
    val appsSaving: Boolean = false,
    val installedApps: List<InstalledApp> = emptyList(),
    val perAppMode: PerAppMode = PerAppMode.OFF,
    val selectedPackages: Set<String> = emptySet(),
    val pinnedSelectedOrder: Set<String> = emptySet(),

    // Ops & Power Telemetry
    val opsLoading: Boolean = false,
    val diagText: String = "",
    val logsText: String = "",
    val coreUpdating: Boolean = false,
    val coreUpdateMsg: String = "",
    val powerSampling: Boolean = false,
    val powerCurrent: PowerSample? = null,
    val powerBaseline: PowerSample? = null,
    val powerHistory: List<PowerReport> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private var bannerAutoDismissJob: Job? = null
    private var trafficJob: Job? = null
    private var memoryJob: Job? = null
    private var telemetryTarget: Pair<Int, String>? = null

    private val powerPrefs by lazy {
        getApplication<Application>().getSharedPreferences("mihomo_power_prefs", Context.MODE_PRIVATE)
    }

    init {
        loadPersistedPowerState()
        bootstrap()
    }

    fun showBanner(title: String, subtitle: String? = null, type: BannerType = BannerType.INFO, autoDismissMs: Long = 2600L) {
        bannerAutoDismissJob?.cancel()
        val b = StatusBanner(title = title, subtitle = subtitle, type = type)
        _state.update { it.copy(banner = b) }
        if (type != BannerType.LOADING && autoDismissMs > 0L) {
            bannerAutoDismissJob = viewModelScope.launch {
                delay(autoDismissMs)
                _state.update { if (it.banner?.id == b.id) it.copy(banner = null) else it }
            }
        }
    }

    fun dismissBanner() {
        bannerAutoDismissJob?.cancel()
        _state.update { it.copy(banner = null) }
    }

    fun bootstrap() {
        viewModelScope.launch {
            _state.update { it.copy(checkingEnv = true) }
            val env = RootBridge.checkEnvironment()
            _state.update {
                it.copy(
                    checkingEnv = false,
                    hasRoot = env.hasRoot,
                    moduleInstalled = env.moduleInstalled
                )
            }
            if (env.hasRoot && env.moduleInstalled) {
                refreshInfo(silent = true)
            }
        }
    }

    fun refreshInfo(silent: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(refreshing = true) }
            try {
                val info = RootBridge.getInfo()
                _state.update {
                    it.copy(
                        info = info,
                        perAppMode = info.perappMode,
                        refreshing = false
                    )
                }
                syncTelemetryStream(info)
                if (!silent) showBanner("状态已刷新", type = BannerType.SUCCESS, autoDismissMs = 1800L)
            } catch (e: Throwable) {
                _state.update { it.copy(refreshing = false) }
                if (!silent) showBanner("读取状态失败", e.message, BannerType.ERROR)
            }
        }
    }

    private fun syncTelemetryStream(info: SystemInfo) {
        if (!info.running) {
            trafficJob?.cancel()
            memoryJob?.cancel()
            telemetryTarget = null
            _state.update { it.copy(telemetry = LiveTelemetry()) }
            return
        }
        val target = info.port to info.secret
        if (telemetryTarget == target && trafficJob?.isActive == true) return
        telemetryTarget = target
        trafficJob?.cancel()
        memoryJob?.cancel()
        trafficJob = viewModelScope.launch {
            MihomoApiClient.observeTraffic(info.port, info.secret).collect { (up, down) ->
                _state.update { it.copy(telemetry = it.telemetry.copy(upBytesPerSec = up, downBytesPerSec = down)) }
            }
        }
        memoryJob = viewModelScope.launch {
            MihomoApiClient.observeMemory(info.port, info.secret).collect { mem ->
                _state.update { it.copy(telemetry = it.telemetry.copy(memoryBytes = mem)) }
            }
        }
    }

    // ---------- Core Lifecycle ----------

    fun togglePower() {
        if (_state.value.busyAction != null) return
        val starting = !_state.value.info.running
        viewModelScope.launch {
            _state.update { it.copy(busyAction = "power") }
            showBanner(if (starting) "正在启动内核…" else "正在停止内核…", type = BannerType.LOADING)
            try {
                if (starting) {
                    val out = RootBridge.start()
                    when {
                        out.contains("started") -> showBanner("内核已启动", type = BannerType.SUCCESS)
                        out.contains("already running") -> showBanner("内核已在运行", type = BannerType.INFO)
                        else -> showBanner("启动失败", out.take(120), BannerType.ERROR, 4500L)
                    }
                } else {
                    RootBridge.stop()
                    showBanner("内核已停止", type = BannerType.INFO)
                }
            } catch (e: Throwable) {
                showBanner("操作失败", e.message, BannerType.ERROR)
            } finally {
                _state.update { it.copy(busyAction = null) }
                refreshInfo(silent = true)
                if (_state.value.info.running) loadProxies(silent = true)
            }
        }
    }

    fun togglePause() {
        if (_state.value.busyAction != null) return
        val resuming = _state.value.info.paused
        viewModelScope.launch {
            _state.update { it.copy(busyAction = "pause") }
            showBanner(if (resuming) "正在恢复代理…" else "正在暂停代理…", type = BannerType.LOADING)
            try {
                if (resuming) {
                    RootBridge.resume()
                    showBanner("代理已恢复", type = BannerType.SUCCESS)
                } else {
                    RootBridge.pause()
                    showBanner("已暂停为直连", type = BannerType.INFO)
                }
            } catch (e: Throwable) {
                showBanner("操作失败", e.message, BannerType.ERROR)
            } finally {
                _state.update { it.copy(busyAction = null) }
                refreshInfo(silent = true)
            }
        }
    }

    fun reloadCore() {
        if (_state.value.busyAction != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyAction = "reload") }
            showBanner("正在热重载配置…", type = BannerType.LOADING)
            try {
                val out = RootBridge.reload()
                if (out.contains("reloaded") || out.contains("validated") || out.contains("started")) {
                    showBanner("配置已热重载", type = BannerType.SUCCESS)
                } else {
                    showBanner("重载失败", out.take(120), BannerType.ERROR, 4500L)
                }
            } finally {
                _state.update { it.copy(busyAction = null) }
                refreshInfo(silent = true)
                if (_state.value.info.running) loadProxies(silent = true)
            }
        }
    }

    fun restartCore() {
        if (_state.value.busyAction != null) return
        viewModelScope.launch {
            _state.update { it.copy(busyAction = "restart") }
            showBanner("正在重启内核…", type = BannerType.LOADING)
            try {
                val out = RootBridge.restart()
                if (out.contains("started")) showBanner("内核已重启", type = BannerType.SUCCESS)
                else showBanner("重启失败", out.take(120), BannerType.ERROR, 4500L)
            } finally {
                _state.update { it.copy(busyAction = null) }
                refreshInfo(silent = true)
                if (_state.value.info.running) loadProxies(silent = true)
            }
        }
    }

    fun setProxyMode(mode: ProxyMode) {
        val info = _state.value.info
        val prev = info.mode
        _state.update { it.copy(info = it.info.copy(mode = mode, paused = false)) }
        viewModelScope.launch {
            // Instant direct HTTP PATCH when core is running (~10ms), fallback to ctl.sh
            val directOk = info.running && MihomoApiClient.patchMode(info.port, info.secret, mode)
            if (directOk) {
                RootBridge.exec("rm -f ${RootBridge.DIR}/run/paused")
                showBanner("已切换为${mode.label}模式", type = BannerType.SUCCESS, autoDismissMs = 1800L)
            } else {
                val out = RootBridge.setMode(mode)
                if (out.startsWith("error:", ignoreCase = true)) {
                    _state.update { it.copy(info = it.info.copy(mode = prev)) }
                    showBanner("切换模式失败", out.removePrefix("error:").trim(), BannerType.ERROR)
                } else {
                    showBanner("已切换为${mode.label}模式", type = BannerType.SUCCESS, autoDismissMs = 1800L)
                }
            }
        }
    }

    fun setTetherMode(mode: TetherMode) {
        _state.update { it.copy(info = it.info.copy(tether = mode)) }
        viewModelScope.launch {
            showBanner("正在应用热点设置：${mode.label}…", type = BannerType.LOADING)
            RootBridge.setTether(mode)
            showBanner("热点共享：${mode.label}", type = BannerType.SUCCESS, autoDismissMs = 2000L)
        }
    }

    fun setAutoStart(enabled: Boolean) {
        _state.update { it.copy(info = it.info.copy(autoStart = enabled)) }
        viewModelScope.launch {
            RootBridge.setAutoStart(enabled)
            showBanner(if (enabled) "已开启开机自启" else "已关闭开机自启", type = BannerType.SUCCESS, autoDismissMs = 1800L)
        }
    }

    fun clearValErr() {
        viewModelScope.launch {
            RootBridge.clearValErr()
            _state.update { it.copy(info = it.info.copy(valErr = "")) }
        }
    }

    // ---------- Native Proxies & Latency ----------

    fun loadProxies(silent: Boolean = false) {
        val info = _state.value.info
        if (!info.running) {
            _state.update {
                it.copy(
                    proxiesLoading = false,
                    proxiesError = "内核未运行，请先在概览页启动",
                    proxies = ProxiesSnapshot()
                )
            }
            return
        }
        viewModelScope.launch {
            if (!silent) _state.update { it.copy(proxiesLoading = true, proxiesError = null) }
            try {
                val snap = MihomoApiClient.fetchProxiesSnapshot(info.port, info.secret)
                _state.update { cur ->
                    val currentSel = cur.selectedGroupName
                    val nextSel = if (currentSel != null && snap.groups.any { it.name == currentSel }) {
                        currentSel
                    } else {
                        snap.groups.firstOrNull { !it.hidden }?.name ?: snap.groups.firstOrNull()?.name
                    }
                    cur.copy(
                        proxiesLoading = false,
                        proxiesError = null,
                        proxies = snap,
                        selectedGroupName = nextSel
                    )
                }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        proxiesLoading = false,
                        proxiesError = "连接控制器失败 (127.0.0.1:${info.port})：${e.message}"
                    )
                }
            }
        }
    }

    fun selectGroupTab(name: String) {
        _state.update { it.copy(selectedGroupName = name) }
    }

    fun selectProxyNode(group: String, nodeName: String) {
        val info = _state.value.info
        if (!info.running) return
        viewModelScope.launch {
            // Optimistic UI update
            _state.update { cur ->
                val updated = cur.proxies.groups.map { g ->
                    if (g.name == group) g.copy(now = nodeName) else g
                }
                cur.copy(proxies = cur.proxies.copy(groups = updated))
            }
            val ok = runCatching { MihomoApiClient.selectProxy(info.port, info.secret, group, nodeName) }.getOrDefault(false)
            if (ok) {
                showBanner("$group → $nodeName", type = BannerType.SUCCESS, autoDismissMs = 1600L)
                loadProxies(silent = true)
            } else {
                showBanner("切换节点失败", "$group → $nodeName", BannerType.ERROR)
                loadProxies(silent = true)
            }
        }
    }

    fun testGroupDelay(group: String) {
        val info = _state.value.info
        if (!info.running || group in _state.value.testingGroups) return
        viewModelScope.launch {
            _state.update { it.copy(testingGroups = it.testingGroups + group) }
            showBanner("正在测速「$group」…", type = BannerType.LOADING)
            try {
                val res = MihomoApiClient.testGroupDelay(info.port, info.secret, group)
                _state.update { it.copy(measuredDelays = it.measuredDelays + res) }
                val aliveCnt = res.values.count { it > 0 }
                showBanner("测速完成", "$group：$aliveCnt / ${res.size} 可用", BannerType.SUCCESS)
                loadProxies(silent = true)
            } finally {
                _state.update { it.copy(testingGroups = it.testingGroups - group) }
            }
        }
    }

    fun testSingleNodeDelay(nodeName: String) {
        val info = _state.value.info
        if (!info.running || nodeName in _state.value.testingNodes) return
        viewModelScope.launch {
            _state.update { it.copy(testingNodes = it.testingNodes + nodeName) }
            try {
                val delayMs = MihomoApiClient.testProxyDelay(info.port, info.secret, nodeName)
                _state.update { it.copy(measuredDelays = it.measuredDelays + (nodeName to delayMs)) }
            } finally {
                _state.update { it.copy(testingNodes = it.testingNodes - nodeName) }
            }
        }
    }

    fun unfixGroup(group: String) {
        val info = _state.value.info
        if (!info.running) return
        viewModelScope.launch {
            val ok = runCatching { MihomoApiClient.unfixGroup(info.port, info.secret, group) }.getOrDefault(false)
            if (ok) {
                showBanner("「$group」已恢复自动选择", type = BannerType.SUCCESS, autoDismissMs = 1600L)
                loadProxies(silent = true)
            } else {
                showBanner("恢复自动失败", group, BannerType.ERROR)
            }
        }
    }

    fun updateProxyProvider(providerName: String) {
        val info = _state.value.info
        if (!info.running || providerName in _state.value.updatingProviders) return
        viewModelScope.launch {
            _state.update { it.copy(updatingProviders = it.updatingProviders + providerName) }
            showBanner("正在更新订阅提供者「$providerName」…", type = BannerType.LOADING)
            try {
                val ok = MihomoApiClient.updateProxyProvider(info.port, info.secret, providerName)
                if (ok) {
                    showBanner("「$providerName」节点已更新", type = BannerType.SUCCESS)
                    loadProxies(silent = true)
                } else {
                    showBanner("更新「$providerName」失败", "请检查网络或订阅链接", BannerType.ERROR)
                }
            } finally {
                _state.update { it.copy(updatingProviders = it.updatingProviders - providerName) }
            }
        }
    }

    fun updateAllProxyProviders() {
        val info = _state.value.info
        val providers = _state.value.proxies.providers.filter { it.vehicleType.equals("HTTP", ignoreCase = true) }
        if (!info.running || providers.isEmpty()) return
        viewModelScope.launch {
            val names = providers.map { it.name }.toSet()
            _state.update { it.copy(updatingProviders = it.updatingProviders + names) }
            showBanner("正在更新全部 ${providers.size} 个提供者…", type = BannerType.LOADING)
            var okCnt = 0
            try {
                for (pv in providers) {
                    if (MihomoApiClient.updateProxyProvider(info.port, info.secret, pv.name)) {
                        okCnt++
                    }
                    _state.update { it.copy(updatingProviders = it.updatingProviders - pv.name) }
                }
                showBanner("提供者更新完成", "成功 $okCnt / ${providers.size}", BannerType.SUCCESS)
                loadProxies(silent = true)
            } finally {
                _state.update { it.copy(updatingProviders = it.updatingProviders - names) }
            }
        }
    }

    // ---------- Profiles ----------

    fun loadProfiles(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) _state.update { it.copy(profilesLoading = true) }
            try {
                val (active, list) = RootBridge.listProfiles()
                _state.update { it.copy(profilesLoading = false, activeProfileId = active, profiles = list) }
            } catch (_: Throwable) {
                _state.update { it.copy(profilesLoading = false) }
            }
        }
    }

    fun saveProfile(
        id: String,
        type: String,
        name: String,
        url: String,
        ua: String,
        fetchMode: String,
        fetchNow: Boolean,
        activateNow: Boolean,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            showBanner(if (type == "remote" && fetchNow) "正在保存并拉取订阅…" else "正在保存配置…", type = BannerType.LOADING)
            val saveOut = RootBridge.saveProfileMeta(id, type, name, url, ua, fetchMode, 0)
            if (saveOut.startsWith("error:", ignoreCase = true)) {
                showBanner("保存失败", saveOut.removePrefix("error:").trim(), BannerType.ERROR, 4000L)
                return@launch
            }
            if (type == "remote" && fetchNow) {
                val upOut = RootBridge.updateProfile(id)
                if (upOut.startsWith("error:", ignoreCase = true)) {
                    showBanner("订阅已保存但拉取失败", upOut.removePrefix("error:").trim(), BannerType.WARNING, 4500L)
                    loadProfiles(silent = true)
                    onDone()
                    return@launch
                }
            }
            if (activateNow) {
                val useOut = RootBridge.useProfile(id)
                if (useOut.startsWith("error:", ignoreCase = true)) {
                    showBanner("已保存，切换校验失败", useOut.removePrefix("error:").trim(), BannerType.WARNING, 4500L)
                } else {
                    showBanner("已启用「$name」", type = BannerType.SUCCESS)
                }
            } else {
                showBanner("已保存「$name」", type = BannerType.SUCCESS)
            }
            loadProfiles(silent = true)
            refreshInfo(silent = true)
            onDone()
        }
    }

    fun updateProfile(item: ProfileItem) {
        viewModelScope.launch {
            _state.update { it.copy(updatingProfileId = item.id) }
            showBanner("正在拉取「${item.name}」…", type = BannerType.LOADING)
            try {
                val out = RootBridge.updateProfile(item.id)
                if (out.startsWith("error:", ignoreCase = true)) {
                    showBanner("更新失败", out.removePrefix("error:").trim(), BannerType.ERROR, 4500L)
                } else {
                    showBanner("「${item.name}」已更新", type = BannerType.SUCCESS)
                }
                loadProfiles(silent = true)
                refreshInfo(silent = true)
            } finally {
                _state.update { it.copy(updatingProfileId = null) }
            }
        }
    }

    fun updateAllProfiles() {
        viewModelScope.launch {
            _state.update { it.copy(updatingAllProfiles = true) }
            showBanner("正在批量更新全部订阅…", type = BannerType.LOADING)
            try {
                val out = RootBridge.updateAllProfiles()
                showBanner("批量更新完成", out.removePrefix("updated_all:"), BannerType.SUCCESS)
                loadProfiles(silent = true)
                refreshInfo(silent = true)
            } finally {
                _state.update { it.copy(updatingAllProfiles = false) }
            }
        }
    }

    fun switchProfile(item: ProfileItem) {
        if (item.id == _state.value.activeProfileId) return
        viewModelScope.launch {
            _state.update { it.copy(switchingProfileId = item.id) }
            showBanner("正在切换至「${item.name}」…", type = BannerType.LOADING)
            try {
                val out = RootBridge.useProfile(item.id)
                if (out.startsWith("error:", ignoreCase = true) || out.contains("fatal", ignoreCase = true)) {
                    showBanner("切换失败（原配置已保留）", out.removePrefix("error:").trim().take(120), BannerType.ERROR, 4500L)
                } else {
                    showBanner("已切换至「${item.name}」", type = BannerType.SUCCESS)
                }
                loadProfiles(silent = true)
                refreshInfo(silent = true)
                if (_state.value.info.running) loadProxies(silent = true)
            } finally {
                _state.update { it.copy(switchingProfileId = null) }
            }
        }
    }

    fun deleteProfile(item: ProfileItem) {
        viewModelScope.launch {
            val out = RootBridge.deleteProfile(item.id)
            if (out.startsWith("error:", ignoreCase = true)) {
                showBanner("删除失败", out.removePrefix("error:").trim(), BannerType.ERROR)
            } else {
                showBanner("已删除「${item.name}」", type = BannerType.SUCCESS)
                loadProfiles(silent = true)
                refreshInfo(silent = true)
            }
        }
    }

    suspend fun readProfileYaml(id: String): String = RootBridge.readProfileYaml(id)

    fun saveProfileYaml(item: ProfileItem, yaml: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            showBanner("正在校验并保存 YAML…", type = BannerType.LOADING)
            val out = RootBridge.saveProfileYaml(item.id, yaml)
            if (out.contains("reloaded") || out.contains("applied") || out.contains("validated") || out.contains("started")) {
                showBanner("配置校验通过并已保存", type = BannerType.SUCCESS)
                loadProfiles(silent = true)
                refreshInfo(silent = true)
                onSuccess()
            } else {
                showBanner("校验未通过（未覆盖原配置）", out.removePrefix("error:").trim().take(140), BannerType.ERROR, 5000L)
            }
        }
    }

    // ---------- Settings: Overrides & Native Per-App ----------

    fun loadOverrides() {
        viewModelScope.launch {
            _state.update { it.copy(overridesLoading = true) }
            try {
                val ov = RootBridge.getOverrides()
                _state.update { it.copy(overridesLoading = false, savedOverrides = ov, draftOverrides = ov) }
            } catch (_: Throwable) {
                _state.update { it.copy(overridesLoading = false) }
            }
        }
    }

    fun updateDraftOverrides(transform: (RuntimeOverrides) -> RuntimeOverrides) {
        _state.update { it.copy(draftOverrides = transform(it.draftOverrides)) }
    }

    fun applyBankingStealthPreset() {
        _state.update {
            it.copy(
                draftOverrides = it.draftOverrides.copy(
                    tunDevice = "eth9",
                    dnsMode = "redir-host",
                    allowLan = "false",
                    disableMixedPort = "true"
                )
            )
        }
        showBanner("已填入「银行防检测」预设", "点击下方「保存并应用」即刻生效", BannerType.INFO)
    }

    fun saveOverrides() {
        val target = _state.value.draftOverrides
        viewModelScope.launch {
            _state.update { it.copy(overridesSaving = true) }
            showBanner("正在应用覆写设置…", type = BannerType.LOADING)
            try {
                val out = RootBridge.saveOverrides(target)
                if (out.contains("reloaded") || out.contains("validated") || out.contains("started") || out.contains("applied")) {
                    _state.update { it.copy(savedOverrides = target, draftOverrides = target) }
                    showBanner("运行时覆写已保存并生效", type = BannerType.SUCCESS)
                } else {
                    showBanner("保存失败（已自动回滚）", out.take(120), BannerType.ERROR, 4500L)
                }
                refreshInfo(silent = true)
            } finally {
                _state.update { it.copy(overridesSaving = false) }
            }
        }
    }

    fun loadInstalledApps(forceReload: Boolean = false) {
        if (!forceReload && _state.value.installedApps.isNotEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(appsLoading = true) }
            try {
                val selected = RootBridge.loadSelectedPackages()
                val apps = withContext(Dispatchers.IO) {
                    val pm = getApplication<Application>().packageManager
                    val rawList = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    rawList.mapNotNull { ai ->
                        val pkg = ai.packageName ?: return@mapNotNull null
                        val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg)
                        val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                            (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                        val icon = runCatching { pm.getApplicationIcon(ai) }.getOrNull()
                        InstalledApp(
                            pkg = pkg,
                            label = label,
                            uid = ai.uid,
                            isSystem = isSys,
                            icon = icon
                        )
                    }.sortedBy { it.label.lowercase() }
                }
                _state.update {
                    it.copy(
                        appsLoading = false,
                        installedApps = apps,
                        selectedPackages = selected,
                        pinnedSelectedOrder = selected
                    )
                }
            } catch (e: Throwable) {
                _state.update { it.copy(appsLoading = false) }
                showBanner("读取应用列表失败", e.message, BannerType.ERROR)
            }
        }
    }

    fun setPerAppMode(mode: PerAppMode) {
        _state.update { it.copy(perAppMode = mode) }
    }

    fun togglePackageSelection(pkg: String) {
        _state.update { cur ->
            val next = if (pkg in cur.selectedPackages) cur.selectedPackages - pkg else cur.selectedPackages + pkg
            cur.copy(selectedPackages = next)
        }
    }

    fun clearSelectedPackages() {
        _state.update { it.copy(selectedPackages = emptySet()) }
    }

    fun snapshotPinnedOrder() {
        _state.update { it.copy(pinnedSelectedOrder = it.selectedPackages) }
    }

    fun savePerApp() {
        val mode = _state.value.perAppMode
        val pkgs = _state.value.selectedPackages
        viewModelScope.launch {
            _state.update { it.copy(appsSaving = true) }
            showBanner("正在应用分应用规则…", type = BannerType.LOADING)
            try {
                val out = RootBridge.savePerApp(mode, pkgs)
                if (out.contains("error", ignoreCase = true) || out.contains("fatal", ignoreCase = true)) {
                    showBanner("保存失败", out.take(120), BannerType.ERROR, 4000L)
                } else {
                    _state.update { it.copy(pinnedSelectedOrder = pkgs) }
                    showBanner("分应用规则已即时生效", type = BannerType.SUCCESS)
                }
                refreshInfo(silent = true)
            } finally {
                _state.update { it.copy(appsSaving = false) }
            }
        }
    }

    // ---------- Ops ----------

    fun loadOps(silent: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(opsLoading = true) }
            try {
                val info = _state.value.info
                val diag = RootBridge.getDiag()
                val logs = RootBridge.getLogs()
                val sample = runCatching {
                    RootBridge.readPowerSample(info.running, if (info.running) info.mode.wire else "off")
                }.getOrNull()
                _state.update {
                    it.copy(
                        opsLoading = false,
                        diagText = diag,
                        logsText = logs,
                        powerCurrent = sample ?: it.powerCurrent
                    )
                }
                if (sample != null) reconcileBaselineReboot(sample)
                if (!silent) showBanner("运维数据已刷新", type = BannerType.SUCCESS, autoDismissMs = 1600L)
            } catch (_: Throwable) {
                _state.update { it.copy(opsLoading = false) }
            }
        }
    }

    private fun loadPersistedPowerState() {
        val baseRaw = powerPrefs.getString("baseline", null)
        val base = baseRaw?.let { runCatching { PowerSample.fromJson(JSONObject(it)) }.getOrNull() }
        val histRaw = powerPrefs.getString("history", null)
        val hist = histRaw?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(PowerReport.fromJson(it)) }
                    }
                }
            }.getOrDefault(emptyList())
        }.orEmpty()
        _state.update { it.copy(powerBaseline = base, powerHistory = hist) }
    }

    private fun persistPowerBaseline(sample: PowerSample?) {
        powerPrefs.edit().apply {
            if (sample == null) remove("baseline") else putString("baseline", sample.toJson().toString())
        }.apply()
    }

    private fun persistPowerHistory(list: List<PowerReport>) {
        val arr = JSONArray()
        list.take(5).forEach { arr.put(it.toJson()) }
        powerPrefs.edit().putString("history", arr.toString()).apply()
    }

    private fun reconcileBaselineReboot(current: PowerSample) {
        val base = _state.value.powerBaseline ?: return
        if (current.elapsedRealtimeMs < base.elapsedRealtimeMs) {
            persistPowerBaseline(null)
            _state.update { it.copy(powerBaseline = null) }
            showBanner("检测到手机重启", "已清除上次未完成的功耗测算基线", BannerType.INFO)
        }
    }

    fun refreshPowerSample(silent: Boolean = false) {
        viewModelScope.launch {
            _state.update { it.copy(powerSampling = true) }
            try {
                val info = _state.value.info
                val sample = RootBridge.readPowerSample(info.running, if (info.running) info.mode.wire else "off")
                _state.update { it.copy(powerSampling = false, powerCurrent = sample) }
                reconcileBaselineReboot(sample)
                if (!silent) showBanner("实时功耗已采样", type = BannerType.SUCCESS, autoDismissMs = 1500L)
            } catch (e: Throwable) {
                _state.update { it.copy(powerSampling = false) }
                if (!silent) showBanner("采样失败", e.message, BannerType.ERROR)
            }
        }
    }

    fun startPowerSession() {
        viewModelScope.launch {
            _state.update { it.copy(powerSampling = true) }
            try {
                val info = RootBridge.getInfo()
                val sample = RootBridge.readPowerSample(info.running, if (info.running) info.mode.wire else "off")
                persistPowerBaseline(sample)
                _state.update {
                    it.copy(
                        info = info,
                        powerSampling = false,
                        powerCurrent = sample,
                        powerBaseline = sample
                    )
                }
                if (sample.isCharging) {
                    showBanner("已开始记录（当前充电中）", "拔掉充电线后测待机耗电最准确", BannerType.WARNING, 3500L)
                } else {
                    showBanner("功耗记录已开始", "锁屏静置 30~120 分钟后回来点「结束并计算」即可", BannerType.SUCCESS, 3500L)
                }
            } catch (e: Throwable) {
                _state.update { it.copy(powerSampling = false) }
                showBanner("开始记录失败", e.message, BannerType.ERROR)
            }
        }
    }

    fun finishPowerSession() {
        val base = _state.value.powerBaseline ?: return
        viewModelScope.launch {
            _state.update { it.copy(powerSampling = true) }
            try {
                val info = RootBridge.getInfo()
                val end = RootBridge.readPowerSample(info.running, if (info.running) info.mode.wire else "off")
                if (end.elapsedRealtimeMs < base.elapsedRealtimeMs) {
                    persistPowerBaseline(null)
                    _state.update { it.copy(powerSampling = false, powerBaseline = null, powerCurrent = end) }
                    showBanner("期间手机重启过，无法生成报告", type = BannerType.WARNING)
                    return@launch
                }
                val report = PowerAnalytics.computeReport(base, end)
                val nextHistory = (listOf(report) + _state.value.powerHistory).take(5)
                persistPowerBaseline(null)
                persistPowerHistory(nextHistory)
                _state.update {
                    it.copy(
                        info = info,
                        powerSampling = false,
                        powerCurrent = end,
                        powerBaseline = null,
                        powerHistory = nextHistory
                    )
                }
                showBanner("功耗测算报告已生成", report.hint, BannerType.SUCCESS, 3500L)
            } catch (e: Throwable) {
                _state.update { it.copy(powerSampling = false) }
                showBanner("结束测算失败", e.message, BannerType.ERROR)
            }
        }
    }

    fun cancelPowerSession() {
        persistPowerBaseline(null)
        _state.update { it.copy(powerBaseline = null) }
        showBanner("已取消本次功耗记录", type = BannerType.INFO, autoDismissMs = 1800L)
    }

    fun clearPowerHistory() {
        persistPowerHistory(emptyList())
        _state.update { it.copy(powerHistory = emptyList()) }
        showBanner("已清空历史测算记录", type = BannerType.SUCCESS, autoDismissMs = 1600L)
    }

    fun clearLogs() {
        viewModelScope.launch {
            RootBridge.clearLogs()
            _state.update { it.copy(logsText = "") }
            showBanner("内核日志已清空", type = BannerType.SUCCESS)
        }
    }

    fun cleanupRoutes() {
        viewModelScope.launch {
            showBanner("正在清理残留策略路由…", type = BannerType.LOADING)
            RootBridge.cleanupRoutes()
            showBanner("已清理残留路由并恢复直连", type = BannerType.SUCCESS)
            refreshInfo(silent = true)
            loadOps(silent = true)
        }
    }

    fun updateCoreOnline() {
        if (_state.value.coreUpdating) return
        viewModelScope.launch {
            _state.update { it.copy(coreUpdating = true, coreUpdateMsg = "正在检查最新内核版本…") }
            RootBridge.startCoreUpdate()
            repeat(40) {
                delay(2500)
                val tail = RootBridge.readCoreUpdateTail()
                if (tail.isNotBlank()) {
                    val lastLine = tail.lines().lastOrNull { it.isNotBlank() }.orEmpty()
                    _state.update { it.copy(coreUpdateMsg = lastLine) }
                    if (tail.contains("updated to") || tail.contains("already latest") ||
                        tail.contains("failed") || tail.contains("rolled back")
                    ) {
                        _state.update { it.copy(coreUpdating = false) }
                        showBanner("内核更新检查结束", lastLine, BannerType.INFO, 3500L)
                        refreshInfo(silent = true)
                        return@launch
                    }
                }
            }
            _state.update { it.copy(coreUpdating = false) }
        }
    }
}
