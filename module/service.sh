#!/system/bin/sh
# Magisk / KernelSU / APatch late-start boot hook.
# Waits for Android Netd default route, then starts mihomo if auto_start is enabled.
DIR=/data/adb/mihomo_tun
[ -f "$DIR/auto_start" ] || exit 0
sleep 15
[ -f "$DIR/auto_start" ] || exit 0
[ -x "$DIR/ctl.sh" ] || [ -f "$DIR/ctl.sh" ] || exit 0

IP_BIN=ip
[ -x /system/bin/ip ] && IP_BIN=/system/bin/ip

n=0
while [ $n -lt 30 ]; do
  if "$IP_BIN" rule show 2>/dev/null | grep -Eq '^(31000|22000|19000):.*lookup'; then
    break
  fi
  sleep 2
  n=$((n+1))
done

n=0
while [ $n -lt 3 ]; do
  sh "$DIR/ctl.sh" start >/dev/null 2>&1
  sleep 2
  if sh "$DIR/ctl.sh" status 2>/dev/null | grep -q running; then
    exit 0
  fi
  sleep $((4 * (n + 1)))
  n=$((n+1))
done
exit 1
