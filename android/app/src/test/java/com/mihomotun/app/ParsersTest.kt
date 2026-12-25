package com.mihomotun.app

import com.mihomotun.app.data.AppUpdater
import com.mihomotun.app.data.Formatters
import com.mihomotun.app.data.MihomoApiClient
import com.mihomotun.app.data.PerAppMode
import com.mihomotun.app.data.PowerAnalytics
import com.mihomotun.app.data.PowerReport
import com.mihomotun.app.data.PowerSample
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
            engine=meow
            meow_installed=1
            meow_version=0.33.3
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
        assertEquals("meow", info.engine)
        assertTrue(info.meowInstalled)
        assertEquals("0.33.3", info.meowVersion)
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
            power_save=true
            low_memory=balanced
            allow_lan=false
            tcp_concurrent=true
            unified_delay=true
            find_process_mode=off
            log_level=warning
        """.trimIndent()

        val ov = RootBridge.parseOverrides(raw)
        assertEquals(13, ov.activeCount())
        assertEquals("eth9", ov.tunDevice)
        assertEquals("redir-host", ov.dnsMode)
        assertEquals("true", ov.disableMixedPort)
        assertEquals("true", ov.powerSave)
        assertEquals("balanced", ov.lowMemory)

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
        assertEquals("1h 20m", Formatters.formatDuration(4_800_000L))
        assertNull(Formatters.parseUserInfo(""))
    }

    @Test
    fun parsePowerSample_andComputeReport_calculatesDrainSleepAndCpu() {
        val rawStart = """
            capacity=80
            status=Discharging
            charge_counter=4000000
            current_now=-250000
            voltage_now=4100000
            temp=305
            clk_tck=100
            pid=12345
            proc_stat=12345 (mihomo) S 1 12345 12345 0 -1 4194560 100 0 0 0 500 100 0 0 20 0 12 0 1000 0 0
            VmRSS=32768
            Threads=12
            voluntary_ctxt_switches=1000
            nonvoluntary_ctxt_switches=200
        """.trimIndent()
        val rawEnd = """
            capacity=78
            status=Discharging
            charge_counter=3920000
            current_now=-180000
            voltage_now=4080000
            temp=295
            clk_tck=100
            pid=12345
            proc_stat=12345 (mihomo) S 1 12345 12345 0 -1 4194560 100 0 0 0 1100 220 0 0 20 0 12 0 1000 0 0
            VmRSS=36864
            Threads=12
            voluntary_ctxt_switches=8200
            nonvoluntary_ctxt_switches=200
        """.trimIndent()

        // 2 hours elapsed (7_200_000 ms), 20 minutes awake (1_200_000 ms) => 100 minutes deep sleep (83.3%)
        val s1 = RootBridge.parsePowerSample(rawStart, 1_000_000L, 10_000L, 5_000L, true, "rule")
        val s2 = RootBridge.parsePowerSample(rawEnd, 8_200_000L, 7_210_000L, 1_205_000L, true, "rule")

        assertEquals(80, s1.batteryPct)
        assertEquals(250.0, s1.currentMa, 0.1)
        assertEquals(4100, s1.voltageMv)
        assertEquals(30.5, s1.tempC, 0.01)
        assertEquals(600L, s1.procCpuTicks)
        assertEquals(s1, PowerSample.fromJson(s1.toJson()))

        val report = PowerAnalytics.computeReport(s1, s2)
        assertFalse(report.wasCharging)
        assertEquals(80.0, report.drainMah!!, 0.1) // 4000 - 3920 mAh
        assertEquals(40.0, report.avgCurrentMa!!, 0.1) // 80 mAh / 2 h = 40 mA
        assertEquals(83.33, report.deepSleepPct, 0.1)
        assertEquals(0.1, report.coreCpuPct!!, 0.01) // 720 ticks / 100 = 7.2s over 7200s = 0.1%
        assertEquals(1.0, report.coreWakeupsPerSec!!, 0.05) // 7200 switches / 7200s = 1.0/s
        assertEquals(report, PowerReport.fromJson(report.toJson()))
    }

    @Test
    fun appUpdater_comparesSemverAndParsesRelease() {
        assertTrue(AppUpdater.isNewerVersion("v2.1.0", "2.0.2"))
        assertTrue(AppUpdater.isNewerVersion("v2.0.10", "2.0.2"))
        assertFalse(AppUpdater.isNewerVersion("v2.0.2", "2.0.2"))
        assertFalse(AppUpdater.isNewerVersion("v2.0.1", "2.0.2"))

        val json = """
            {
              "tag_name": "v2.1.0",
              "name": "Mihomo TUN v2.1.0",
              "body": "新增检测更新与签名固化",
              "html_url": "https://github.com/Nimbly8836/mihomo-tun/releases/tag/v2.1.0",
              "assets": [
                {"name": "mihomo-tun-app-v2.1.0.apk", "size": 1500000, "browser_download_url": "https://example.com/app.apk"},
                {"name": "mihomo-tun-v2.1.0.zip", "size": 32000000, "browser_download_url": "https://example.com/mod.zip"}
              ]
            }
        """.trimIndent()
        val info = AppUpdater.parseLatestRelease(json, "2.0.2")
        assertTrue(info.hasUpdate)
        assertEquals("v2.1.0", info.latestTag)
        assertEquals("https://example.com/app.apk", info.apkUrl)
        assertEquals("https://example.com/mod.zip", info.moduleZipUrl)
    }
}
