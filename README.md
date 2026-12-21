# Mihomo TUN

面向 **已 Root 安卓设备**（KernelSU / SukiSU / APatch / Magisk）的极简 **mihomo（Clash.Meta）透明代理模块**——专为**自建订阅 / 手写 `config.yaml`、搭配 [FlDash](https://github.com/Nimbly8836/FlDash) / Zashboard / MetaCubeXD / Yacd 面板**的用户设计。

## 核心特点

- **多订阅 + 本地手写配置统一管理**：支持添加自建订阅链接、机场订阅（自定义 User-Agent、自动兜底/直连/走代理拉取、`subscription-userinfo` 流量与到期解析）以及本地手写 YAML 配置，一键切换并经 `mihomo -t` 校验通过后才生效；所有配置原样保留，绝不覆写。
- **零改写你的 `config.yaml`**：原文件位于 `/data/adb/mihomo_tun/config.yaml`，完整保留你写好的 `dns`、`sniffer`、`rules`、`proxy-groups`、`proxy-providers`、`rule-providers`、`geodata-mode`、`geox-url`、`external-ui`、`ports`、YAML 锚点等；模块绝不覆写、绝不塞内置分组和规则。
- **优先使用配置内 `external-ui`（离线 [FlDash](https://github.com/Nimbly8836/FlDash) 兜底）**：WebUI 默认「跟随配置文件」直接打开你配置中声明的 `external-ui`；未配置时自动回退到构建预置的离线 FlDash（同时补齐 `external-ui-url`，支持在 FlDash 内直接点击「更新 UI」）。
- **全新 shadcn/ui 响应式 WebUI**：零轮询、支持 Telegram / VitePress 风格圆形波纹深浅色切换、宽屏/移动端自适应布局，以及完整订阅管理、YAML 编辑器、可视化分应用与运维诊断。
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
4. 点击 WebUI「浏览器打开面板」或「页内打开」，即可直接使用内置的 [FlDash](https://github.com/Nimbly8836/FlDash) 或你配置中的自定义面板！

## 本地构建与预览

```bash
(cd webui && npm ci && npm run dev)   # 桌面浏览器交互预览（内置 Mock 数据）
(cd webui && npm ci && npm run build) # 构建 shadcn/ui WebUI 到 module/webroot/
bash scripts/test.sh                  # 语法 + TypeScript + ctl.sh 沙盒功能测试
bash scripts/fetch-deps.sh            # 拉取最新 mihomo + geo + 离线 FlDash
(cd module && zip -qr ../mihomo-tun.zip .)
```
