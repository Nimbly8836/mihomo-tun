package com.mihomotun.app

import com.mihomotun.app.data.Formatters
import com.mihomotun.app.data.MihomoApiClient
import com.mihomotun.app.data.PerAppMode
import com.mihomotun.app.data.ProxyMode
import com.mihomotun.app.data.RootBridge
import com.mihomotun.app.data.SystemInfo
import com.mihomotun.app.data.TetherMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {

    @Test
    fun parseInfo_parsesFullCtlOutput() {
        val raw = """
            running=1
            paused=0
            mode=rule
            version=v1.19.35
            port=29090
            secret=s3cr3t!@&key
            ext_ui=./FlDash/
            ext_ui_name=fldash
            bundled_ui=1
            tun_dev=eth9
            tun_stack=mixed
            routing=运行中 · wlan0
            tether=proxy
            perapp_mode=blacklist
            perapp_count=4
            auto_start=1
            val_err=
            has_bak=1
            active_profile_id=sub_1
            active_profile_name=主力订阅
            active_profile_type=remote
            profile_count=3
            override_count=4
        """.trimIndent()

        val info = RootBridge.parseInfo(raw)
        assertTrue(info.running)
        assertFalse(info.paused)
        assertEquals(ProxyMode.RULE, info.mode)
        assertEquals("v1.19.35", info.version)
        assertEquals(29090, info.port)
        assertEquals("s3cr3t!@&key", info.secret)
        assertEquals("fldash", info.extUiName)
        assertTrue(info.bundledUi)
        assertEquals("eth9", info.tunDev)
        assertEquals(TetherMode.PROXY, info.tether)
        assertEquals(PerAppMode.BLACKLIST, info.perappMode)
        assertEquals(4, info.perappCount)
        assertTrue(info.autoStart)
        assertEquals("sub_1", info.activeProfileId)
        assertEquals("主力订阅", info.activeProfileName)
        assertEquals(3, info.profileCount)
        assertEquals(4, info.overrideCount)
    }

    @Test
    fun parseProfiles_parsesMultipleProfilesAndTraffic() {
        val raw = """
            active=sub_1
            ---PROFILE---
            id=default
            type=local
            name=默认配置
            size=4096
            ---PROFILE---
            id=sub_1
            type=remote
            name=示例订阅
            url=https://example.com/sub
            ua=clash.meta
            fetch_mode=direct
            updated_at=1735000000
            userinfo=upload=1073741824; download=2147483648; total=10737418240; expire=1798761600
            size=46543
        """.trimIndent()

        val (active, list) = RootBridge.parseProfiles(raw)
        assertEquals("sub_1", active)
        assertEquals(2, list.size)
        assertEquals("local", list[0].type)
        assertEquals("remote", list[1].type)
        assertEquals("clash.meta", list[1].ua)
        assertEquals("direct", list[1].fetchMode)
        assertNotNull(list[1].traffic)
        assertEquals(3L * 1024L * 1024L * 1024L, list[1].traffic!!.used)
        assertEquals(0.3f, list[1].traffic!!.progress, 0.01f)
    }

    @Test
    fun parseOverrides_roundTripsConfFormat() {
        val raw = """
            ipv6=false
            tun_stack=mixed
            strict_route=config
            tun_mtu=1400
            tun_device=eth9
            dns_mode=redir-host
            disable_mixed_port=true
            allow_lan=false
            tcp_concurrent=true
            unified_delay=true
            find_process_mode=off
            log_level=warning
        """.trimIndent()

        val ov = RootBridge.parseOverrides(raw)
        assertEquals(11, ov.activeCount())
        assertEquals("eth9", ov.tunDevice)
        assertEquals("redir-host", ov.dnsMode)
        assertEquals("true", ov.disableMixedPort)

        val reparsed = RootBridge.parseOverrides(ov.toConfString())
        assertEquals(ov, reparsed)
    }

    @Test
    fun parseProxiesSnapshot_ordersGroupsByGlobalAndParsesProviders() {
        val proxiesJson = """
            {
              "proxies": {
                "GLOBAL": { "type": "Selector", "now": "Proxy", "all": ["Proxy", "Auto", "DIRECT"] },
                "Auto": { "type": "URLTest", "now": "HK-01", "hidden": true, "all": ["HK-01", "JP-01"] },
                "Proxy": { "type": "Selector", "now": "Auto", "all": ["Auto", "HK-01", "JP-01"] },
                "HK-01": { "type": "Trojan", "alive": true, "history": [{"delay": 42}] },
                "JP-01": { "type": "VLESS", "alive": false, "history": [{"delay": 0}] }
              }
            }
        """.trimIndent()
        val providersJson = """
            {
              "providers": {
                "ProviderA": {
                  "vehicleType": "HTTP",
                  "proxies": [{"name": "HK-01"}, {"name": "JP-01"}],
                  "updatedAt": "2026-01-01T00:00:00Z",
                  "subscriptionInfo": {"Upload": 100, "Download": 200, "Total": 1000, "Expire": 1800000000}
                },
                "default": { "vehicleType": "Compatible", "proxies": [] }
              }
            }
        """.trimIndent()

        val snap = MihomoApiClient.parseProxiesSnapshot(proxiesJson, providersJson)
        assertEquals(listOf("Proxy", "Auto", "GLOBAL"), snap.groups.map { it.name })
        assertTrue(snap.groups[1].hidden)
        assertEquals(42, snap.nodes["HK-01"]?.delay)
        assertEquals(-1, snap.nodes["JP-01"]?.delay)
        assertEquals(1, snap.providers.size)
        assertEquals("ProviderA", snap.providers[0].name)
        assertEquals(2, snap.providers[0].count)
        assertEquals(listOf("HK-01", "JP-01"), snap.providers[0].proxyNames)
        assertEquals(300L, snap.providers[0].traffic?.used)
    }

    @Test
    fun buildFlDashUrl_encodesSpecialSecretCharacters() {
        val info = SystemInfo(port = 29090, secret = "a!b@c&d=e", extUiName = "fldash")
        val url = MihomoApiClient.buildFlDashUrl(info)
        assertEquals(
            "http://127.0.0.1:29090/ui/fldash/?hostname=127.0.0.1&port=29090&secret=a%21b%40c%26d%3De",
            url
        )
    }

    @Test
    fun formatters_handlesZeroAndUnits() {
        assertEquals("0 B", Formatters.formatBytes(0))
        assertEquals("512 B", Formatters.formatBytes(512))
        assertEquals("1.5 KB", Formatters.formatBytes(1536))
        assertEquals("2.0 MB/s", Formatters.formatSpeed(2L * 1024L * 1024L))
        assertNull(Formatters.parseUserInfo(""))
    }
}
