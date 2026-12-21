#!/system/bin/sh
# KernelSU / SukiSU / APatch / Magisk 28+ module card Action button:
# One tap toggles Mihomo TUN start / stop.
DIR=/data/adb/mihomo_tun
if [ ! -f "$DIR/ctl.sh" ]; then
  echo "error: $DIR/ctl.sh not found"
  exit 1
fi
sh "$DIR/ctl.sh" toggle
