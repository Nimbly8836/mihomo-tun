#!/system/bin/sh
SKIPUNZIP=0
MOD_VER=$(sed -n 's/^version=//p' "$MODPATH/module.prop" 2>/dev/null | head -n 1 | tr -d '\r')
[ -z "$MOD_VER" ] && MOD_VER="v1.0.0"

ui_print "****************************************"
ui_print "  Mihomo TUN $MOD_VER"
ui_print "  自写配置直通 · 离线 FlDash · Root TUN"
ui_print "****************************************"

DIR=/data/adb/mihomo_tun
CORE_VER=$(cat "$MODPATH/core.version" 2>/dev/null | tr -d '\r')
[ -z "$CORE_VER" ] && CORE_VER="1.19.35"

ver_lt() {
  a=$(printf '%s' "$1" | sed 's/^v//; s/[^0-9.].*//')
  b=$(printf '%s' "$2" | sed 's/^v//; s/[^0-9.].*//')
  [ -z "$a" ] && return 0
  [ -z "$b" ] && return 1
  a1=$(printf '%s' "$a" | cut -d. -f1); a2=$(printf '%s' "$a" | cut -d. -f2); a3=$(printf '%s' "$a" | cut -d. -f3)
  b1=$(printf '%s' "$b" | cut -d. -f1); b2=$(printf '%s' "$b" | cut -d. -f2); b3=$(printf '%s' "$b" | cut -d. -f3)
  a1=${a1:-0}; a2=${a2:-0}; a3=${a3:-0}; b1=${b1:-0}; b2=${b2:-0}; b3=${b3:-0}
  [ "$a1" -lt "$b1" ] && return 0; [ "$a1" -gt "$b1" ] && return 1
  [ "$a2" -lt "$b2" ] && return 0; [ "$a2" -gt "$b2" ] && return 1
  [ "$a3" -lt "$b3" ] && return 0
  return 1
}

mkdir -p "$DIR/bin" "$DIR/data" "$DIR/logs" "$DIR/run" "$DIR/profiles"

if [ -f "$MODPATH/bin/mihomo" ]; then
  INSTALLED_VER=$(cat "$DIR/.version" 2>/dev/null | tr -d '\r\n ')
  if [ -x "$DIR/bin/mihomo" ] && [ -n "$INSTALLED_VER" ] && ! ver_lt "$INSTALLED_VER" "$CORE_VER"; then
    ui_print "- 保留已安装的更高/同版本内核 v$INSTALLED_VER"
  else
    ui_print "- 安装 mihomo 内核 v$CORE_VER"
    cp -f "$MODPATH/bin/mihomo" "$DIR/bin/mihomo.new"
    chmod 755 "$DIR/bin/mihomo.new"
    mv -f "$DIR/bin/mihomo.new" "$DIR/bin/mihomo"
    printf '%s' "$CORE_VER" > "$DIR/.version"
  fi
fi

if [ -d "$MODPATH/geo" ]; then
  ui_print "- 安装精简版 geoip 数据库（保留已有 geosite）"
  [ -f "$MODPATH/geo/geoip.metadb" ] && cp -f "$MODPATH/geo/geoip.metadb" "$DIR/data/geoip.metadb" 2>/dev/null
  [ -f "$MODPATH/geo/geosite.dat" ] && cp -f "$MODPATH/geo/geosite.dat" "$DIR/data/geosite.dat" 2>/dev/null
fi

if [ -d "$MODPATH/ui/fldash" ]; then
  ui_print "- 安装离线 FlDash 面板（仅作默认兜底，不覆盖你的 external-ui）"
  rm -rf "$DIR/data/ui/fldash"
  mkdir -p "$DIR/data/ui/fldash"
  cp -af "$MODPATH/ui/fldash/." "$DIR/data/ui/fldash/"
fi

# Clean up any leftover experimental Rust binary/state from earlier builds
rm -f "$DIR/bin/meow" "$DIR/core_engine" "$DIR/.meow_version" "$DIR/logs/meow_install.log" 2>/dev/null || true

ui_print "- 安装控制脚本"
cp -f "$MODPATH/ctl.sh" "$DIR/ctl.sh"
cp -f "$MODPATH/update_core.sh" "$DIR/update_core.sh"
cp -f "$MODPATH/config.example.yaml" "$DIR/config.example.yaml"
chmod 755 "$DIR/ctl.sh" "$DIR/update_core.sh" "$MODPATH/action.sh" "$MODPATH/service.sh" "$MODPATH/uninstall.sh" 2>/dev/null

# Never overwrite the user's config.yaml! Create from example only on brand-new install.
BRAND_NEW=0
if [ ! -f "$DIR/data/config.yaml" ]; then
  if [ -f "$DIR/config.yaml" ] && [ ! -L "$DIR/config.yaml" ]; then
    mv -f "$DIR/config.yaml" "$DIR/data/config.yaml"
    ui_print "- 已迁移现有 config.yaml -> data/config.yaml"
  else
    BRAND_NEW=1
    cp -f "$MODPATH/config.example.yaml" "$DIR/data/config.yaml"
    ui_print "- 已生成示例配置：$DIR/config.yaml（请在 WebUI 添加订阅或替换为你的配置）"
  fi
else
  ui_print "- 保留你的自写配置：$DIR/config.yaml"
fi

# Symlink /data/adb/mihomo_tun/config.yaml -> data/config.yaml so relative paths in
# config.yaml (./providers, ./rules, ./ui) resolve cleanly inside -d $DIR/data.
ln -sf "$DIR/data/config.yaml" "$DIR/config.yaml" 2>/dev/null

[ -f "$DIR/tether_mode" ] || printf 'proxy\n' > "$DIR/tether_mode"
[ -f "$DIR/perapp_mode" ] || printf 'off\n' > "$DIR/perapp_mode"
[ -f "$DIR/perapp_packages" ] || : > "$DIR/perapp_packages"
# Do NOT hijack networking on first reboot before user configures a subscription/config.
if [ "$BRAND_NEW" -eq 0 ] && [ ! -f "$DIR/auto_start" ]; then
  : # preserve user's existing auto_start choice
fi

ui_print "- 完成！重启后进入 WebUI 添加订阅/配置并点击启动"
ui_print "- 配置文件位置：$DIR/config.yaml"
ui_print "- 命令行启停：su -c 'sh $DIR/ctl.sh start|stop|toggle'"
