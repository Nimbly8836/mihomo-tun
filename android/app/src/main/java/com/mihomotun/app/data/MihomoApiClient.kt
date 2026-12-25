package com.mihomotun.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Direct local HTTP & WebSocket client to Mihomo RESTful API (127.0.0.1:<port>).
 * Zero Root shell overhead for nodes, latency testing, live speeds, and mode switching.
 */
object MihomoApiClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val emptyBody = "".toRequestBody(null)

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val wsClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private fun encPath(seg: String): String =
        URLEncoder.encode(seg, "UTF-8").replace("+", "%20")

    private fun baseUrl(port: Int) = "http://127.0.0.1:$port"

    private fun reqBuilder(port: Int, secret: String, path: String): Request.Builder {
        val b = Request.Builder().url("${baseUrl(port)}$path")
        if (secret.isNotEmpty()) b.header("Authorization", "Bearer $secret")
        return b
    }

    fun buildFlDashUrl(info: SystemInfo): String {
        val port = info.port.takeIf { it > 0 } ?: 9090
        val localPath = info.extUiName.trim('/').let { if (it.isNotEmpty()) "/ui/$it/" else "/ui/" }
        val qs = buildString {
            append("?hostname=127.0.0.1&port=").append(port)
            if (info.secret.isNotEmpty()) {
                append("&secret=").append(URLEncoder.encode(info.secret, "UTF-8"))
            }
        }
        return "http://127.0.0.1:$port$localPath$qs"
    }

    suspend fun patchMode(port: Int, secret: String, mode: ProxyMode): Boolean = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("mode", mode.wire).toString().toRequestBody(jsonMediaType)
            val req = reqBuilder(port, secret, "/configs").patch(body).build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun fetchProxiesSnapshot(port: Int, secret: String): ProxiesSnapshot = withContext(Dispatchers.IO) {
        val proxiesJson = httpClient.newCall(reqBuilder(port, secret, "/proxies").get().build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val providersJson = runCatching {
            httpClient.newCall(reqBuilder(port, secret, "/providers/proxies").get().build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
        }.getOrDefault("")
        parseProxiesSnapshot(proxiesJson, providersJson)
    }

    fun parseProxiesSnapshot(proxiesJson: String, providersJson: String): ProxiesSnapshot {
        val root = JSONObject(proxiesJson)
        val entries = root.optJSONObject("proxies") ?: JSONObject()

        val nodes = LinkedHashMap<String, ProxyNode>()
        val rawGroups = LinkedHashMap<String, ProxyGroup>()

        val keys = entries.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val obj = entries.optJSONObject(name) ?: continue
            val type = obj.optString("type", "")
            val allArr = obj.optJSONArray("all")
            val history = obj.optJSONArray("history")
            val lastDelay = parseLastDelay(history, obj.optBoolean("alive", true))

            nodes[name] = ProxyNode(
                name = name,
                type = type,
                alive = obj.optBoolean("alive", true),
                delay = lastDelay,
                isGroup = allArr != null
            )

            if (allArr != null) {
                val members = ArrayList<String>(allArr.length())
                for (i in 0 until allArr.length()) {
                    allArr.optString(i)?.takeIf { it.isNotEmpty() }?.let { members += it }
                }
                rawGroups[name] = ProxyGroup(
                    name = name,
                    type = type,
                    now = obj.optString("now", ""),
                    fixed = obj.optString("fixed", ""),
                    hidden = obj.optBoolean("hidden", false),
                    all = members
                )
            }
        }

        // Order proxy groups using GLOBAL.all first (matching FlDash & Clash conventions)
        val ordered = mutableListOf<ProxyGroup>()
        val added = HashSet<String>()
        rawGroups["GLOBAL"]?.all?.forEach { member ->
            if (member != "GLOBAL" && rawGroups.containsKey(member) && added.add(member)) {
                ordered += rawGroups[member]!!
            }
        }
        for ((k, g) in rawGroups) {
            if (k != "GLOBAL" && added.add(k)) ordered += g
        }
        rawGroups["GLOBAL"]?.let { ordered += it }

        val providers = mutableListOf<ProxyProviderInfo>()
        if (providersJson.isNotBlank()) {
            val pObj = runCatching { JSONObject(providersJson).optJSONObject("providers") }.getOrNull()
            val pKeys = pObj?.keys()
            while (pKeys != null && pKeys.hasNext()) {
                val pName = pKeys.next()
                val item = pObj.optJSONObject(pName) ?: continue
                val vType = item.optString("vehicleType", "")
                if (!vType.equals("HTTP", ignoreCase = true) && !vType.equals("File", ignoreCase = true)) {
                    continue
                }
                val pArr = item.optJSONArray("proxies")
                val pNames = ArrayList<String>(pArr?.length() ?: 0)
                if (pArr != null) {
                    for (i in 0 until pArr.length()) {
                        val pn = pArr.optJSONObject(i)?.optString("name", "").orEmpty()
                        if (pn.isNotEmpty()) pNames += pn
                    }
                }
                val subInfoObj = item.optJSONObject("subscriptionInfo")
                val traffic = if (subInfoObj != null) {
                    TrafficInfo(
                        upload = subInfoObj.optLong("Upload", 0L),
                        download = subInfoObj.optLong("Download", 0L),
                        total = subInfoObj.optLong("Total", 0L),
                        expire = subInfoObj.optLong("Expire", 0L)
                    ).takeIf { it.total > 0L || it.used > 0L }
                } else null
                providers += ProxyProviderInfo(
                    name = pName,
                    vehicleType = vType,
                    count = pArr?.length() ?: 0,
                    updatedAt = item.optString("updatedAt", ""),
                    traffic = traffic,
                    proxyNames = pNames
                )
            }
        }

        return ProxiesSnapshot(
            groups = ordered,
            nodes = nodes,
            providers = providers.sortedBy { it.name.lowercase() }
        )
    }

    private fun parseLastDelay(history: JSONArray?, alive: Boolean): Int? {
        if (history == null || history.length() == 0) return if (!alive) -1 else null
        val last = history.optJSONObject(history.length() - 1) ?: return null
        val d = last.optInt("delay", 0)
        return if (d > 0) d else -1
    }

    suspend fun selectProxy(port: Int, secret: String, group: String, proxyName: String): Boolean =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("name", proxyName).toString().toRequestBody(jsonMediaType)
            val req = reqBuilder(port, secret, "/proxies/${encPath(group)}").put(body).build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }

    suspend fun unfixGroup(port: Int, secret: String, group: String): Boolean =
        withContext(Dispatchers.IO) {
            val req = reqBuilder(port, secret, "/proxies/${encPath(group)}").delete().build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }

    suspend fun testProxyDelay(
        port: Int,
        secret: String,
        proxyName: String,
        testUrl: String = "https://www.gstatic.com/generate_204",
        timeoutMs: Int = 5000
    ): Int = withContext(Dispatchers.IO) {
        try {
            val qUrl = URLEncoder.encode(testUrl, "UTF-8")
            val req = reqBuilder(
                port,
                secret,
                "/proxies/${encPath(proxyName)}/delay?timeout=$timeoutMs&url=$qUrl"
            ).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext -1
                val obj = JSONObject(resp.body?.string().orEmpty())
                obj.optInt("delay", -1).takeIf { it > 0 } ?: -1
            }
        } catch (_: Throwable) {
            -1
        }
    }

    suspend fun testGroupDelay(
        port: Int,
        secret: String,
        group: String,
        testUrl: String = "https://www.gstatic.com/generate_204",
        timeoutMs: Int = 5000
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        try {
            val qUrl = URLEncoder.encode(testUrl, "UTF-8")
            val req = reqBuilder(
                port,
                secret,
                "/group/${encPath(group)}/delay?timeout=$timeoutMs&url=$qUrl"
            ).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyMap()
                val obj = JSONObject(resp.body?.string().orEmpty())
                val out = HashMap<String, Int>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optInt(k, -1)
                    out[k] = if (v > 0) v else -1
                }
                out
            }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    suspend fun updateProxyProvider(port: Int, secret: String, providerName: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val req = reqBuilder(port, secret, "/providers/proxies/${encPath(providerName)}")
                    .put(emptyBody)
                    .build()
                httpClient.newCall(req).execute().use { it.isSuccessful }
            } catch (_: Throwable) {
                false
            }
        }

    fun observeTraffic(port: Int, secret: String): Flow<Pair<Long, Long>> = callbackFlow {
        val q = if (secret.isNotEmpty()) "?token=${URLEncoder.encode(secret, "UTF-8")}" else ""
        val req = Request.Builder().url("ws://127.0.0.1:$port/traffic$q").build()
        val ws = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val j = JSONObject(text)
                    trySend(j.optLong("up", 0L) to j.optLong("down", 0L))
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                trySend(0L to 0L)
                close()
            }
        })
        awaitClose { ws.close(1000, null) }
    }

    fun observeMemory(port: Int, secret: String): Flow<Long> = callbackFlow {
        val q = if (secret.isNotEmpty()) "?token=${URLEncoder.encode(secret, "UTF-8")}" else ""
        val req = Request.Builder().url("ws://127.0.0.1:$port/memory$q").build()
        val ws = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val j = JSONObject(text)
                    val inuse = j.optLong("inuse", 0L)
                    if (inuse > 0L) trySend(inuse)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close()
            }
        })
        awaitClose { ws.close(1000, null) }
    }
}
