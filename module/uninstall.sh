#!/system/bin/sh
DIR=/data/adb/mihomo_tun
if [ -f "$DIR/ctl.sh" ]; then
  sh "$DIR/ctl.sh" stop >/dev/null 2>&1
fi
# Preserve user's config.yaml as a backup before removing runtime binaries/scripts.
if [ -f "$DIR/data/config.yaml" ]; then
  cp -f "$DIR/data/config.yaml" /data/adb/mihomo_tun.config.bak.yaml 2>/dev/null
fi
rm -rf "$DIR"
