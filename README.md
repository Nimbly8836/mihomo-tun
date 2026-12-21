# Mihomo TUN

面向 **已 Root 安卓设备**（KernelSU / SukiSU / APatch / Magisk）的极简 **mihomo（Clash.Meta）透明代理模块**——专为**自己写好 `config.yaml`、喜欢用第三方 Dashboard（Zashboard / MetaCubeXD / Yacd）**的用户设计。

## 核心特点

- **零改写你的 `config.yaml`**：原文件位于 `/data/adb/mihomo_tun/config.yaml`，完整保留你写好的 `dns`、`sniffer`、`rules`、`proxy-groups`、`proxy-providers`、`rule-providers`、`geodata-mode`、`geox-url`、`external-ui`、`ports`、YAML 锚点等；模块绝不覆写、绝不塞内置分组和规则。
- **极简运行时直通**：启动/重载时只在临时 `run/runtime.yaml` 中补齐缺失的最小必需项（`tun` 开启 + `auto-route: true` + `auto-detect-interface: false`、`routing-mark`、可选分应用 `include-uid`/`exclude-uid`），并用 `mihomo -t` 校验通过后再加载。
- **预置离线 Zashboard（不抢占你的 UI）**：构建时自动打包最新 Zashboard 离线版到 `data/ui/zashboard`；如果你的 `config.yaml` 写了 `external-ui`，完全优先使用你自己的。
- **零轮询、零卡顿 WebUI**：彻底摒弃后台 `su + curl` 死循环轮询，所有选项（模式、热点、分应用、外部面板）均为**直选按钮**；节点/测速/连接/规则/日志直接交给 Zashboard / MetaCubeXD / Yacd 浏览器或页内直连 `127.0.0.1:<port>`。
- **可视化分应用（黑白名单）**：在模块 WebUI 的「分应用」页搜索勾选应用，通过 TUN 层 UID 生效，不污染你的 `config.yaml`。
- **热点 / USB / 蓝牙共享**：支持「共享代理 / 绕过直连 / 关闭」三档直选，即时生效。
- **脚本与一键启停**：
  - 模块卡片点 **运行 / Action**（`action.sh`）一键开关；
  - 命令行 / Tasker：
    ```bash
    su -c 'sh /data/adb/mihomo_tun/ctl.sh start|stop|restart|toggle|pause|resume|reload|status'
    su -c 'sh /data/adb/mihomo_tun/ctl.sh mode rule|global|direct'
    ```
- **零延迟切网与防断网兜底**：基于 `routing-mark` + `pref 8920` 零延迟跟随 Android Netd 默认路由（自动回退显式绑网卡），切网清理旧连接与 DNS 缓存，有状态协议（Hysteria2 / TUIC / AnyTLS / WireGuard）自动软重载，内核意外退出自动清理策略路由恢复直连。

## 快速上手

1. **无需登录 GitHub 直接下载** `mihomo-tun.zip`：
   - 正式版直链：[mihomo-tun.zip (Latest Release)](https://github.com/Nimbly8836/mihomo-tun/releases/latest/download/mihomo-tun.zip)
   - 最新 `main` 自动构建：[mihomo-tun.zip (Nightly)](https://github.com/Nimbly8836/mihomo-tun/releases/download/nightly/mihomo-tun.zip)
   - 所有版本列表：[Releases 页面](https://github.com/Nimbly8836/mihomo-tun/releases)
   
   下载后直接刷入 KernelSU / SukiSU / APatch / Magisk，**重启手机**。
2. 将你写好的配置文件放到 `/data/adb/mihomo_tun/config.yaml`（或在管理器点「打开」进入 WebUI →「配置」页粘贴保存）。
3. 点击模块卡片「运行 / Action」或 WebUI 首页大开关启动内核。
4. 点击 WebUI「浏览器打开面板」或「页内直开面板」，即可畅用你喜欢的 Zashboard / MetaCubeXD / Yacd！

## 本地构建与测试

```bash
bash scripts/test.sh         # 语法 + WebUI VM + ctl.sh 沙盒功能测试
bash scripts/fetch-deps.sh   # 拉取最新 mihomo + geo + 离线 Zashboard
(cd module && zip -qr ../mihomo-tun.zip .)
```
