#!/system/bin/sh
# Mihomo TUN runtime controller — zero-modification passthrough for user config.yaml.
# All runtime patching (minimal TUN/mark/controller + optional per-app UIDs) is written
# exclusively to $DIR/run/runtime.yaml; $DIR/data/config.yaml is NEVER modified by ctl.sh.
# Always keep /system/bin ahead of root manager BusyBox bins so Android's /system/bin/ip
# (which understands /data/misc/net/rt_tables and fwmark mask/goto) is NEVER shadowed by BusyBox ip.
for _d in /data/adb/ksu/bin /data/adb/ap/bin /data/adb/magisk; do
  [ -d "$_d" ] && PATH="$PATH:$_d"
done
export PATH

if [ -x /system/bin/ip ]; then
  ip() { /system/bin/ip "$@"; }
fi
if [ -x /system/bin/iptables ]; then
  iptables() { /system/bin/iptables "$@"; }
fi
if [ -x /system/bin/ip6tables ]; then
  ip6tables() { /system/bin/ip6tables "$@"; }
fi

# Android 14+ moved system CA certificates into Conscrypt APEX; export SSL_CERT_DIR
# so Go's crypto/x509 inside mihomo can verify HTTPS proxy-providers, rule-providers, and DoH.
if [ -z "${SSL_CERT_DIR:-}" ]; then
  if [ -d /apex/com.android.conscrypt/cacerts ]; then
    export SSL_CERT_DIR=/apex/com.android.conscrypt/cacerts
  elif [ -d /system/etc/security/cacerts ]; then
    export SSL_CERT_DIR=/system/etc/security/cacerts
  fi
fi

DIR=/data/adb/mihomo_tun
BIN=$DIR/bin/mihomo
BIN_MIHOMO=$DIR/bin/mihomo
BIN_MEOW=$DIR/bin/meow
ENGINE_FILE=$DIR/core_engine
MEOW_VER_FILE=$DIR/.meow_version
MEOW_LOG=$DIR/logs/meow_install.log
DATA=$DIR/data
CFG=$DATA/config.yaml
RUN_DIR=$DIR/run
RUN_CFG=$RUN_DIR/runtime.yaml
START_CFG=$RUN_DIR/start.yaml
RELOAD_CFG=$RUN_DIR/reload.yaml
LOGF=$DIR/logs/core.log
VAL_LOG=$DIR/logs/validate.log
PIDF=$RUN_DIR/core.pid
SUP_PIDF=$RUN_DIR/supervise.pid
WATCH_PIDF=$RUN_DIR/netwatch.pid
NETMON_PIDF=$RUN_DIR/netmon.pid
NETMON_FIFO=$RUN_DIR/netmon.fifo
NETMON_MODE_FILE=$RUN_DIR/netmon.mode
STOPPING_FILE=$RUN_DIR/stopping
LAST_UPLINK_FILE=$RUN_DIR/last_uplink
TETHER_MODE_FILE=$DIR/tether_mode
PERAPP_MODE_FILE=$DIR/perapp_mode
PERAPP_PKGS_FILE=$DIR/perapp_packages
OVERRIDES_FILE=$DIR/overrides.conf
PROFILES_DIR=$DIR/profiles
ACTIVE_PROFILE_FILE=$DIR/active_profile

active_cfg_file() {
  if [ -s "$RUN_CFG" ]; then echo "$RUN_CFG"; else echo "$CFG"; fi
}

cfg_tun_device() {
  f="${1:-$(active_cfg_file)}"
  [ -f "$f" ] || { echo "mihomo0"; return 0; }
  d=$(sed -n '/^tun:[[:space:]]*\(#.*\)\{0,1\}$/,/^[^[:space:]#]/{
    /^[[:space:]][[:space:]]*device:[[:space:]]*/{
      s/^[[:space:]][[:space:]]*device:[[:space:]]*//
      s/[[:space:]]*#.*$//
      s/["'\''\r ]//g
      p
      q
    }
  }' "$f" 2>/dev/null)
  case "$d" in
    ""|*[!A-Za-z0-9_.-]*) echo "mihomo0" ;;
    *) echo "$d" ;;
  esac
}

cfg_routing_mark() {
  f="${1:-$(active_cfg_file)}"
  [ -f "$f" ] || { echo "16777216"; return 0; }
  m=$(sed -n 's/^routing-mark:[[:space:]]*//p' "$f" 2>/dev/null | head -n 1 | sed 's/[[:space:]]*#.*$//' | tr -d "\"'\r ")
  case "$m" in
    0x*|0X*) m=$((m)) 2>/dev/null || m="" ;;
  esac
  case "$m" in
    ''|*[!0-9]*|0) echo "16777216" ;;
    *) echo "$m" ;;
  esac
}

cfg_port() {
  f="${1:-$(active_cfg_file)}"
  p=$(sed -n 's/^external-controller:[[:space:]]*//p' "$f" 2>/dev/null | head -n 1 | sed 's/[[:space:]]*#.*$//' | tr -d "\"'\r " | sed -n 's/.*:\([0-9][0-9]*\)$/\1/p')
  [ -n "$p" ] && echo "$p" || echo "9090"
}

cfg_secret() {
  f="${1:-$(active_cfg_file)}"
  raw=$(sed -n 's/^secret:[[:space:]]*//p' "$f" 2>/dev/null | head -n 1 | tr -d '\r')
  case "$raw" in
    \"*\"*) printf '%s' "$raw" | sed 's/^"//; s/".*$//' ;;
    \'*\'*) printf '%s' "$raw" | sed "s/^'//; s/'.*$//" ;;
    *) printf '%s' "$raw" | sed 's/[[:space:]]*#.*$//; s/[[:space:]]*$//' ;;
  esac
}

cfg_external_ui() {
  f="${1:-$(active_cfg_file)}"
  raw=$(sed -n 's/^external-ui:[[:space:]]*//p' "$f" 2>/dev/null | head -n 1 | tr -d '\r')
  case "$raw" in
    \"*\"*) printf '%s' "$raw" | sed 's/^"//; s/".*$//' ;;
    \'*\'*) printf '%s' "$raw" | sed "s/^'//; s/'.*$//" ;;
    *) printf '%s' "$raw" | sed 's/[[:space:]]*#.*$//; s/[[:space:]]*$//' ;;
  esac
}

cfg_external_ui_name() {
  f="${1:-$(active_cfg_file)}"
  raw=$(sed -n 's/^external-ui-name:[[:space:]]*//p' "$f" 2>/dev/null | head -n 1 | tr -d '\r')
  case "$raw" in
    \"*\"*) printf '%s' "$raw" | sed 's/^"//; s/".*$//' ;;
    \'*\'*) printf '%s' "$raw" | sed "s/^'//; s/'.*$//" ;;
    *) printf '%s' "$raw" | sed 's/[[:space:]]*#.*$//; s/[[:space:]]*$//' ;;
  esac
}

cfg_external_ui_url() {
  f="${1:-$(active_cfg_file)}"
  raw=$(sed -n 's/^external-ui-url:[[:space:]]*//p' "$f" 2>/dev/null | head -n 1 | tr -d '\r')
  case "$raw" in
    \"*\"*) printf '%s' "$raw" | sed 's/^"//; s/".*$//' ;;
    \'*\'*) printf '%s' "$raw" | sed "s/^'//; s/'.*$//" ;;
    *) printf '%s' "$raw" | sed 's/[[:space:]]*#.*$//; s/[[:space:]]*$//' ;;
  esac
}

refresh_runtime_vars() {
  SELF_MARK_DEC="$(cfg_routing_mark)"
  SELF_MARK="$(printf '0x%x' "$SELF_MARK_DEC" 2>/dev/null || echo '0x1000000')"
  TUN="$(cfg_tun_device)"
}

refresh_runtime_vars

active_engine() {
  _eng="$(cat "$ENGINE_FILE" 2>/dev/null | tr -d '\r\n ')"
  if [ "$_eng" = "meow" ] && [ -x "$BIN_MEOW" ]; then
    echo "meow"
  else
    echo "mihomo"
  fi
}

active_bin() {
  if [ "$(active_engine)" = "meow" ]; then
    echo "$BIN_MEOW"
  else
    echo "$BIN_MIHOMO"
  fi
}

is_running() {
  [ -f "$PIDF" ] || return 1
  P=$(cat "$PIDF" 2>/dev/null)
  [ -n "$P" ] || return 1
  kill -0 "$P" 2>/dev/null || return 1
  tr '\0' ' ' < "/proc/$P/cmdline" 2>/dev/null | grep -Eq 'mihomo|meow' || return 1
  return 0
}

tether_mode() {
  m=$(cat "$TETHER_MODE_FILE" 2>/dev/null | tr -d '\r\n ')
  case "$m" in
    proxy|bypass|off) echo "$m" ;;
    *) echo "proxy" ;;
  esac
}

perapp_mode() {
  m=$(cat "$PERAPP_MODE_FILE" 2>/dev/null | tr -d '\r\n ')
  case "$m" in
    blacklist|whitelist|off) echo "$m" ;;
    *) echo "off" ;;
  esac
}

count_nonempty_lines() {
  _cn_c=0
  if [ -f "$1" ]; then
    _cn_c=$(grep -c '[^[:space:]]' "$1" 2>/dev/null) || _cn_c=0
  fi
  echo "${_cn_c:-0}"
}

ov_get() {
  _ov_k="$1"
  _ov_v=""
  if [ -f "$OVERRIDES_FILE" ]; then
    _ov_v=$(sed -n "s/^${_ov_k}=//p" "$OVERRIDES_FILE" 2>/dev/null | head -n 1 | tr -d '\r\n ')
  fi
  case "$_ov_k" in
    ipv6|strict_route|allow_lan|tcp_concurrent|unified_delay)
      case "$_ov_v" in true|false) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    tun_stack)
      case "$_ov_v" in mixed|system|gvisor|mips) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    tun_mtu)
      case "$_ov_v" in 9000|1500|1400|1280) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    tun_device)
      case "$_ov_v" in eth9|ccmni9) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    dns_mode)
      case "$_ov_v" in redir-host|fake-ip) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    disable_mixed_port|power_save)
      case "$_ov_v" in true) echo "true" ;; *) echo "config" ;; esac ;;
    low_memory)
      case "$_ov_v" in balanced|strict) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    find_process_mode)
      case "$_ov_v" in strict|always|off) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    log_level)
      case "$_ov_v" in silent|error|warning|info|debug) echo "$_ov_v" ;; *) echo "config" ;; esac ;;
    *) echo "config" ;;
  esac
}

overrides_get() {
  for _ok in ipv6 tun_stack strict_route tun_mtu tun_device dns_mode disable_mixed_port power_save low_memory allow_lan tcp_concurrent unified_delay find_process_mode log_level; do
    echo "${_ok}=$(ov_get "$_ok")"
  done
}

overrides_active_count() {
  [ -f "$OVERRIDES_FILE" ] || { echo 0; return 0; }
  if command -v awk >/dev/null 2>&1; then
    awk -F= '
      {
        k=$1; v=$2; gsub(/\r|[[:space:]]/, "", k); gsub(/\r|[[:space:]]/, "", v)
        if ((k=="ipv6"||k=="strict_route"||k=="allow_lan"||k=="tcp_concurrent"||k=="unified_delay") && (v=="true"||v=="false")) seen[k]=1
        else if (k=="tun_stack" && (v=="mixed"||v=="system"||v=="gvisor"||v=="mips")) seen[k]=1
        else if (k=="tun_mtu" && (v=="9000"||v=="1500"||v=="1400"||v=="1280")) seen[k]=1
        else if (k=="tun_device" && (v=="eth9"||v=="ccmni9")) seen[k]=1
        else if (k=="dns_mode" && (v=="redir-host"||v=="fake-ip")) seen[k]=1
        else if ((k=="disable_mixed_port"||k=="power_save") && v=="true") seen[k]=1
        else if (k=="low_memory" && (v=="balanced"||v=="strict")) seen[k]=1
        else if (k=="find_process_mode" && (v=="strict"||v=="always"||v=="off")) seen[k]=1
        else if (k=="log_level" && (v=="silent"||v=="error"||v=="warning"||v=="info"||v=="debug")) seen[k]=1
      }
      END { c=0; for (k in seen) c++; print c }
    ' "$OVERRIDES_FILE" 2>/dev/null || echo 0
    return 0
  fi
  echo 0
}

overrides_apply() {
  _old_dns="$(ov_get dns_mode)"
  _old_ud="$(ov_get unified_delay)"
  _old_dmp="$(ov_get disable_mixed_port)"
  _old_dev="$(ov_get tun_device)"
  _old_ps="$(ov_get power_save)"
  _old_lm="$(ov_get low_memory)"
  if [ -f "$OVERRIDES_FILE.new" ]; then
    if [ -f "$OVERRIDES_FILE" ]; then cp -f "$OVERRIDES_FILE" "$OVERRIDES_FILE.bak"; fi
    mv -f "$OVERRIDES_FILE.new" "$OVERRIDES_FILE"
  fi
  _new_dns="$(ov_get dns_mode)"
  _new_ud="$(ov_get unified_delay)"
  _new_dmp="$(ov_get disable_mixed_port)"
  _new_dev="$(ov_get tun_device)"
  _new_ps="$(ov_get power_save)"
  _new_lm="$(ov_get low_memory)"

  # Process-level Go GC/memory env vars require a clean restart when changed while running.
  if is_running && [ "$_old_lm" != "$_new_lm" ]; then
    CAND="$RUN_DIR/runtime.lm.yaml"
    if ! build_runtime_cfg "$CAND" || ! validate_runtime_cfg "$CAND"; then
      rm -f "$CAND"
      if [ -f "$OVERRIDES_FILE.bak" ]; then mv -f "$OVERRIDES_FILE.bak" "$OVERRIDES_FILE"; else rm -f "$OVERRIDES_FILE"; fi
      return 1
    fi
    rm -f "$CAND"
    stop >/dev/null
    sleep 0.3
    if ! start; then
      if [ -f "$OVERRIDES_FILE.bak" ]; then mv -f "$OVERRIDES_FILE.bak" "$OVERRIDES_FILE"; else rm -f "$OVERRIDES_FILE"; fi
      return 1
    fi
    rm -f "$OVERRIDES_FILE.bak"
    return 0
  fi

  # Fast path: if core is running and none of the reload-only keys changed (dns_mode / unified_delay /
  # disable_mixed_port / tun_device / power_save / low_memory), apply concrete overrides directly via
  # PATCH /configs in ~100ms (zero provider re-downloads!).
  if is_running && [ "$_old_dns" = "$_new_dns" ] && [ "$_old_ud" = "$_new_ud" ] && [ "$_old_dmp" = "$_new_dmp" ] && [ "$_old_dev" = "$_new_dev" ] && [ "$_old_ps" = "$_new_ps" ] && [ "$_old_lm" = "$_new_lm" ]; then
    CAND="$RUN_DIR/runtime.ov.yaml"
    if build_runtime_cfg "$CAND" >/dev/null 2>&1; then
      _pj="$(awk '
        BEGIN { in_tun=0; sep="" }
        function add(k, v) { out = out sep "\"" k "\":" v; sep="," }
        function addt(k, v) { tout = tout tsep "\"" k "\":" v; tsep="," }
        /^tun:/ { in_tun=1; next }
        in_tun && /^[^[:space:]#]/ { in_tun=0 }
        !in_tun {
          if (/^ipv6:[[:space:]]*(true|false)/) { v=$2; gsub(/[^a-z]/,"",v); ipv6=v }
          else if (/^allow-lan:[[:space:]]*(true|false)/) { v=$2; gsub(/[^a-z]/,"",v); lan=v }
          else if (/^tcp-concurrent:[[:space:]]*(true|false)/) { v=$2; gsub(/[^a-z]/,"",v); tcpc=v }
          else if (/^find-process-mode:[[:space:]]*/) { v=$2; gsub(/["'\''[:space:]]/,"",v); if (v=="strict"||v=="always"||v=="off") fpm=v }
          else if (/^log-level:[[:space:]]*/) { v=$2; gsub(/["'\''[:space:]]/,"",v); if (v=="silent"||v=="error"||v=="warning"||v=="info"||v=="debug") ll=v }
        }
        in_tun {
          if (/^[[:space:]]+stack:[[:space:]]*/) { v=$2; gsub(/["'\''[:space:]]/,"",v); if (v=="mixed"||v=="system"||v=="gvisor"||v=="mips") stk=v }
          else if (/^[[:space:]]+strict-route:[[:space:]]*(true|false)/) { v=$2; gsub(/[^a-z]/,"",v); sr=v }
          else if (/^[[:space:]]+mtu:[[:space:]]*[0-9]+/) { v=$2; gsub(/[^0-9]/,"",v); mtu=v }
        }
        END {
          if (ipv6 != "") add("ipv6", ipv6)
          if (lan != "") add("allow-lan", lan)
          if (tcpc != "") add("tcp-concurrent", tcpc)
          if (fpm != "") add("find-process-mode", "\"" fpm "\"")
          if (ll != "") add("log-level", "\"" ll "\"")
          tsep=""; tout=""
          addt("enable", "true")
          if (stk != "") addt("stack", "\"" stk "\"")
          if (sr != "") addt("strict-route", sr)
          if (mtu != "") addt("mtu", mtu)
          add("tun", "{" tout "}")
          print "{" out "}"
        }
      ' "$CAND" 2>/dev/null)"
      if [ -n "$_pj" ]; then
        _pcode="$(raw_http_status PATCH /configs "$_pj" 8)"
        case "$_pcode" in
          200|204)
            mv -f "$CAND" "$RUN_CFG"
            refresh_runtime_vars
            sync_self_bypass
            sync_ipv6
            sync_tether
            raw_http DELETE /connections "" 3 >/dev/null 2>&1 || true
            rm -f "$OVERRIDES_FILE.bak"
            echo "reloaded"
            return 0
            ;;
        esac
      fi
    fi
    rm -f "$CAND"
  fi

  if ! reload_cfg; then
    if [ -f "$OVERRIDES_FILE.bak" ]; then
      mv -f "$OVERRIDES_FILE.bak" "$OVERRIDES_FILE"
    else
      rm -f "$OVERRIDES_FILE"
    fi
    return 1
  fi
  rm -f "$OVERRIDES_FILE.bak"
  return 0
}

# Resolve configured package names -> deduplicated numeric UIDs.
# Single-pass awk over /data/system/packages.list (5ms even for hundreds of apps),
# falling back to `pm list packages -U`.
resolve_perapp_uids() {
  pmode="$(perapp_mode)"
  [ "$pmode" = "off" ] && return 0
  [ -s "$PERAPP_PKGS_FILE" ] || return 0
  _pkg_file="${PACKAGES_LIST_FILE:-/data/system/packages.list}"
  _uids=""
  if [ -r "$_pkg_file" ] && command -v awk >/dev/null 2>&1; then
    _uids="$(awk '
      NR == FNR {
        gsub(/\r/, "")
        sub(/^[[:space:]]+/, "")
        sub(/[[:space:]]+$/, "")
        if ($0 != "" && substr($0, 1, 1) != "#") want[$0] = 1
        next
      }
      ($1 in want) && $2 ~ /^[0-9]+$/ { print $2 }
    ' "$PERAPP_PKGS_FILE" "$_pkg_file" 2>/dev/null)"
  elif command -v pm >/dev/null 2>&1 && command -v awk >/dev/null 2>&1; then
    _uids="$(pm list packages -U 2>/dev/null | awk '
      NR == FNR {
        gsub(/\r/, "")
        sub(/^[[:space:]]+/, "")
        sub(/[[:space:]]+$/, "")
        if ($0 != "" && substr($0, 1, 1) != "#") want[$0] = 1
        next
      }
      {
        sub(/^package:/, "", $1)
        if ($1 in want) {
          for (i = 2; i <= NF; i++) {
            if (index($i, "uid:") == 1) {
              u = substr($i, 5)
              gsub(/[^0-9]/, "", u)
              if (u != "") print u
            }
          }
        }
      }
    ' "$PERAPP_PKGS_FILE" - 2>/dev/null)"
  fi
  # In whitelist + tether proxy mode, allow Android dnsmasq (UID 1052) into TUN dns-hijack.
  if [ "$pmode" = "whitelist" ] && [ "$(tether_mode)" = "proxy" ] && [ -n "$_uids" ]; then
    _uids="$(printf '%s\n1052\n' "$_uids")"
  fi
  if [ -n "$_uids" ]; then
    printf '%s\n' "$_uids" | sort -nu
  fi
  return 0
}

perapp_patch_json() {
  _pm="$(perapp_mode)"
  _uid_csv="$(resolve_perapp_uids | paste -sd, - 2>/dev/null || resolve_perapp_uids | tr '\n' ',' | sed 's/,$//')"
  case "$_pm" in
    blacklist)
      printf '{"tun":{"enable":true,"include-uid":[],"exclude-uid":[%s]}}' "$_uid_csv"
      ;;
    whitelist)
      printf '{"tun":{"enable":true,"include-uid":[%s],"exclude-uid":[]}}' "$_uid_csv"
      ;;
    *)
      printf '{"tun":{"enable":true,"include-uid":[],"exclude-uid":[]}}'
      ;;
  esac
}

perapp_apply() {
  if ! is_running; then
    build_runtime_cfg "$RUN_CFG.tmp" >/dev/null 2>&1 && mv -f "$RUN_CFG.tmp" "$RUN_CFG"
    echo "applied"
    return 0
  fi
  if [ "$(active_engine)" = "meow" ]; then
    sync_meow_perapp_rules
    raw_http DELETE /connections "" 3 >/dev/null 2>&1 || true
    echo "applied"
    return 0
  fi
  # If turning per-app off and the user's own config.yaml explicitly defines include-uid/exclude-uid,
  # fall back to full reload so user's original UID rules are restored.
  if [ "$(perapp_mode)" = "off" ] && grep -qE '^[[:space:]]+(include|exclude)-uid:' "$CFG" 2>/dev/null; then
    reload_cfg
    return $?
  fi
  _pj="$(perapp_patch_json)"
  _pcode="$(raw_http_status PATCH /configs "$_pj" 8)"
  case "$_pcode" in
    200|204)
      sync_self_bypass
      sync_meow_perapp_rules
      sync_ipv6
      sync_tether
      raw_http DELETE /connections "" 3 >/dev/null 2>&1 || true
      # Sync ephemeral runtime.yaml in background so UI returns in < 300ms
      (build_runtime_cfg "$RUN_CFG.tmp" >/dev/null 2>&1 && mv -f "$RUN_CFG.tmp" "$RUN_CFG") >/dev/null 2>&1 &
      echo "applied"
      return 0
      ;;
    *)
      reload_cfg
      return $?
      ;;
  esac
}

# Build ephemeral $RUN_CFG from user's $CFG (or optional source YAML) without ever modifying it.
build_runtime_cfg() {
  OUT="${1:-$RUN_CFG}"
  SRC="${2:-$CFG}"
  mkdir -p "$RUN_DIR" "$DATA" "$DIR/logs" 2>/dev/null
  if [ ! -s "$SRC" ]; then
    echo "error: config file missing or empty: $SRC" >&2
    return 1
  fi
  CLEAN="$RUN_DIR/.clean.tmp"
  # Strip optional UTF-8 BOM, CRLF, and YAML document markers (--- / ...) using pure POSIX
  # shell + tr + grep (NEVER GNU sed \xef\xbb\xbf, which fails on Android toybox sed and
  # produces an empty file!).
  _bom="$(printf '\357\273\277')"
  {
    IFS= read -r _first_line || true
    _first_line="${_first_line#"$_bom"}"
    printf '%s\n' "$_first_line"
    cat
  } < "$SRC" | tr -d '\r' | grep -Ev '^[[:space:]]*(---|\.\.\.)[[:space:]]*$' > "$CLEAN" || true

  if [ ! -s "$CLEAN" ]; then
    echo "error: failed to preprocess config (empty clean output from $SRC)" >&2
    rm -f "$CLEAN"
    return 1
  fi
  _src_sz=$(wc -c < "$SRC" 2>/dev/null | tr -d ' ')
  _cln_sz=$(wc -c < "$CLEAN" 2>/dev/null | tr -d ' ')
  if [ "${_src_sz:-0}" -gt 200 ] && [ "${_cln_sz:-0}" -lt 20 ]; then
    echo "error: config preprocessing unexpectedly truncated $SRC (${_src_sz}B -> ${_cln_sz}B)" >&2
    rm -f "$CLEAN"
    return 1
  fi

  HAS_CTRL=0
  CTRL_VAL=$(sed -n 's/^external-controller:[[:space:]]*//p' "$CLEAN" 2>/dev/null | head -n 1 | sed 's/[[:space:]]*#.*$//' | tr -d "\"'\r ")
  case "$CTRL_VAL" in *:*) HAS_CTRL=1 ;; esac

  HAS_CORS=0
  grep -q '^external-controller-cors:' "$CLEAN" 2>/dev/null && HAS_CORS=1

  HAS_MARK=0
  grep -q '^routing-mark:' "$CLEAN" 2>/dev/null && HAS_MARK=1

  HAS_UI=0
  grep -q '^external-ui:' "$CLEAN" 2>/dev/null && HAS_UI=1
  HAS_UI_URL=0
  grep -q '^external-ui-url:' "$CLEAN" 2>/dev/null && HAS_UI_URL=1
  BUNDLED_UI=0
  [ -f "$DATA/ui/fldash/index.html" ] && BUNDLED_UI=1

  # If user's config specifies an external-ui directory (e.g. "./FlDash/") pointing to FlDash
  # that hasn't been populated yet, seed it from the offline bundled FlDash so /ui/ works
  # immediately without waiting for or failing on a GitHub download.
  if [ "$HAS_UI" -eq 1 ] && [ "$BUNDLED_UI" -eq 1 ]; then
    _cfg_ui="$(cfg_external_ui "$CLEAN")"
    _cfg_ui_url="$(cfg_external_ui_url "$CLEAN")"
    _ui_rel=$(printf '%s' "$_cfg_ui" | sed 's#^\./##; s#/*$##')
    case "$_ui_rel" in
      ""|/*|*..*|ui/fldash) ;;
      *)
        _ui_lower=$(printf '%s %s' "$_ui_rel" "$_cfg_ui_url" | tr 'A-Z' 'a-z')
        case "$_ui_lower" in
          *fldash*)
            if [ ! -f "$DATA/$_ui_rel/index.html" ]; then
              mkdir -p "$DATA/$_ui_rel" 2>/dev/null && cp -af "$DATA/ui/fldash/." "$DATA/$_ui_rel/" 2>/dev/null || true
            fi
            ;;
        esac
        ;;
    esac
  fi

  HAS_TUN=0
  grep -qE '^tun:[[:space:]]*(#.*)?$|^tun:[[:space:]]*\{[[:space:]]*\}' "$CLEAN" 2>/dev/null && HAS_TUN=1

  HAS_DNS=0
  grep -qE '^dns:[[:space:]]*(#.*)?$|^dns:[[:space:]]*\{[[:space:]]*\}' "$CLEAN" 2>/dev/null && HAS_DNS=1

  OV_IPV6="$(ov_get ipv6)"
  OV_TUN_STACK="$(ov_get tun_stack)"
  OV_STRICT_ROUTE="$(ov_get strict_route)"
  OV_TUN_MTU="$(ov_get tun_mtu)"
  OV_TUN_DEVICE="$(ov_get tun_device)"
  OV_DNS_MODE="$(ov_get dns_mode)"
  OV_DISABLE_MIXED="$(ov_get disable_mixed_port)"
  OV_POWER_SAVE="$(ov_get power_save)"
  OV_LOW_MEM="$(ov_get low_memory)"
  OV_ALLOW_LAN="$(ov_get allow_lan)"
  OV_TCP_CONC="$(ov_get tcp_concurrent)"
  OV_UNIFIED_DELAY="$(ov_get unified_delay)"
  OV_FIND_PROC="$(ov_get find_process_mode)"
  OV_LOG_LEVEL="$(ov_get log_level)"

  PMODE="$(perapp_mode)"
  PUIDS_CSV="$(resolve_perapp_uids | paste -sd, - 2>/dev/null || resolve_perapp_uids | tr '\n' ',' | sed 's/,$//')"
  IS_MEOW=0
  MEOW_UPLINK=""
  if [ "$(active_engine)" = "meow" ]; then
    IS_MEOW=1
    MEOW_UPLINK="${3:-$(default_uplink_iface 2>/dev/null || true)}"
  fi
  APPLY_UIDS=0
  UID_KEY=""
  if [ "$IS_MEOW" -eq 1 ]; then
    # meow-rs uses kernel ip rule pref 9190/9195 for per-app UID routing; strip mihomo UID keys
    APPLY_UIDS=1
    UID_KEY=""
    PUIDS_CSV=""
  elif [ "$PMODE" = "blacklist" ] && [ -n "$PUIDS_CSV" ]; then
    APPLY_UIDS=1
    UID_KEY="exclude-uid"
  elif [ "$PMODE" = "whitelist" ] && [ -n "$PUIDS_CSV" ]; then
    APPLY_UIDS=1
    UID_KEY="include-uid"
  fi

  # Single-pass awk runtime config generator (~15ms on 2000-line YAML vs ~2500ms in mksh while-read).
  # NOTE: Never pass multi-line strings in -v (BusyBox/Android awk rejects newlines in -v).
  awk \
    -v has_ctrl="$HAS_CTRL" \
    -v has_cors="$HAS_CORS" \
    -v has_mark="$HAS_MARK" \
    -v has_ui="$HAS_UI" \
    -v has_ui_url="$HAS_UI_URL" \
    -v bundled_ui="$BUNDLED_UI" \
    -v has_tun="$HAS_TUN" \
    -v has_dns="$HAS_DNS" \
    -v ov_ipv6="$OV_IPV6" \
    -v ov_tun_stack="$OV_TUN_STACK" \
    -v ov_strict_route="$OV_STRICT_ROUTE" \
    -v ov_tun_mtu="$OV_TUN_MTU" \
    -v ov_tun_device="$OV_TUN_DEVICE" \
    -v ov_dns_mode="$OV_DNS_MODE" \
    -v ov_disable_mixed="$OV_DISABLE_MIXED" \
    -v ov_power_save="$OV_POWER_SAVE" \
    -v ov_low_mem="$OV_LOW_MEM" \
    -v ov_allow_lan="$OV_ALLOW_LAN" \
    -v ov_tcp_conc="$OV_TCP_CONC" \
    -v ov_unified_delay="$OV_UNIFIED_DELAY" \
    -v ov_find_proc="$OV_FIND_PROC" \
    -v ov_log_level="$OV_LOG_LEVEL" \
    -v apply_uids="$APPLY_UIDS" \
    -v uid_key="$UID_KEY" \
    -v puids_csv="$PUIDS_CSV" \
    -v is_meow="$IS_MEOW" \
    -v meow_uplink="$MEOW_UPLINK" \
  '
    function emit_uids(ind,    n, arr, i) {
      if (apply_uids != 1 || puids_csv == "" || uid_key == "") return
      printf "%s%s:\n", ind, uid_key
      n = split(puids_csv, arr, ",")
      for (i = 1; i <= n; i++) if (arr[i] != "") printf "%s  - %s\n", ind, arr[i]
    }
    function flush_tun_tail() {
      if (!t_en) printf "%senable: true\n", t_ind
      if (!t_dev) printf "%sdevice: %s\n", t_ind, (ov_tun_device != "config" ? ov_tun_device : "mihomo0")
      if (!t_ar) printf "%sauto-route: true\n", t_ind
      if (is_meow == 1 && meow_uplink != "" && !t_obif) printf "%soutbound-interface: %s\n", t_ind, meow_uplink
      if (is_meow != 1 && !t_ad) printf "%sauto-detect-interface: false\n", t_ind
      if (!t_dns) {
        if (is_meow == 1) printf "%sdns-hijack:\n%s  - any:53\n", t_ind, t_ind
        else printf "%sdns-hijack:\n%s  - any:53\n%s  - tcp://any:53\n", t_ind, t_ind, t_ind
      }
      if (ov_tun_stack != "config" && !t_stk) printf "%sstack: %s\n", t_ind, ov_tun_stack
      if (is_meow != 1 && ov_strict_route != "config" && !t_sr) printf "%sstrict-route: %s\n", t_ind, ov_strict_route
      if (ov_tun_mtu != "config" && !t_mtu) printf "%smtu: %s\n", t_ind, ov_tun_mtu
      emit_uids(t_ind)
    }
    function flush_dns_tail() {
      if (!d_en) printf "%senable: true\n", d_ind
      if (ov_dns_mode != "config" && !d_mode) printf "%senhanced-mode: %s\n", d_ind, ov_dns_mode
      if (!d_ns) {
        printf "%snameserver:\n%s  - 223.5.5.5\n%s  - 119.29.29.29\n", d_ind, d_ind, d_ind
      }
    }
    BEGIN {
      if (has_ctrl == 0) print "external-controller: 127.0.0.1:9090"
      if (has_cors == 0) {
        print "external-controller-cors:"
        print "  allow-origins:"
        print "    - '\''*'\''"
        print "  allow-private-network: true"
      }
      if (has_mark == 0) print "routing-mark: 16777216"
      if (has_ui == 0 && bundled_ui == 1) {
        print "external-ui: ui/fldash"
        if (has_ui_url == 0) print "external-ui-url: https://github.com/Nimbly8836/FlDash/releases/latest/download/dist.zip"
      }
      if (ov_ipv6 != "config") print "ipv6: " ov_ipv6
      if (ov_allow_lan != "config") print "allow-lan: " ov_allow_lan
      if (ov_tcp_conc != "config") print "tcp-concurrent: " ov_tcp_conc
      if (ov_unified_delay != "config") print "unified-delay: " ov_unified_delay
      if (ov_find_proc != "config") print "find-process-mode: " ov_find_proc
      if (ov_log_level != "config") print "log-level: " ov_log_level
      if (ov_disable_mixed == "true") {
        print "mixed-port: 0"
        print "port: 0"
        print "socks-port: 0"
      }
      if (ov_power_save == "true") {
        print "disable-keep-alive: true"
      }
      if (ov_low_mem != "config") {
        print "geodata-loader: memconservative"
      }
      in_tun = 0; in_dns = 0; in_ps_sec = 0; in_proxies = 0; skip_uid = 0
      p_buf_n = 0; p_item_ind_len = -1; p_item_bad = 0
      t_en=0; t_ar=0; t_ad=0; t_dev=0; t_dns=0; t_stk=0; t_sr=0; t_mtu=0; t_obif=0; t_ind="  "; t_ind_set=0
      d_en=0; d_ns=0; d_mode=0; d_ind="  "; d_ind_set=0
    }
    function is_meow_unsupported_type(s,    ls) {
      ls = tolower(s)
      if (ls ~ /(^|[[:space:],{-])["'\'']?type["'\'']?[[:space:]]*:[[:space:]]*["'\'']?(mieru|tuic|hysteria|ssr|ssh|sudoku)["'\'']?([[:space:],}#]|$)/) return 1
      return 0
    }
    function flush_proxy_item(    i) {
      if (p_buf_n > 0 && p_item_bad == 0) {
        for (i = 1; i <= p_buf_n; i++) print p_buf[i]
      }
      p_buf_n = 0
      p_item_bad = 0
    }
    # Sanitize mihomo-specific DNS URL #fragment params (e.g. #ai&disable-ipv6=true&disable-qtype-65=true)
    # for meow-rs, which rejects & inside #SNI fragments on encrypted DNS upstreams.
    function sanitize_meow_dns_line(s,    out_s, pre, tok, rest, hash_pos, base, frag, tag, is_enc, is_quic, sep) {
      if (index(s, "#") == 0) return s
      out_s = ""
      while (match(s, /(https?|tls|quic|h3|tcp|udp):\/\/[^[:space:]"'\'',\]]+#[^[:space:]"'\'',\]]+|[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+(:[0-9]+)?#[^[:space:]"'\'',\]]+/)) {
        pre = substr(s, 1, RSTART - 1)
        tok = substr(s, RSTART, RLENGTH)
        rest = substr(s, RSTART + RLENGTH)
        hash_pos = index(tok, "#")
        base = substr(tok, 1, hash_pos - 1)
        frag = substr(tok, hash_pos + 1)
        tag = frag
        sub(/&.*$/, "", tag)
        is_enc = (base ~ /^(https?|tls|quic|h3):\/\//)
        is_quic = (base ~ /^(quic|h3):\/\// || base ~ /[?&]h3=/)
        if (is_enc) {
          # For https:// and tls://, convert clean ASCII proxy group tag (e.g. #ai&...) -> ?proxy=ai;
          # drop &params and skip ?proxy= on quic/h3 or DIRECT or key=val fragments.
          if (!is_quic && tag != "" && toupper(tag) != "DIRECT" && tag ~ /^[A-Za-z0-9._-]+$/ && index(tag, "=") == 0) {
            sep = (index(base, "?") > 0 ? "&" : "?")
            tok = base sep "proxy=" tag
          } else {
            tok = base
          }
        } else {
          # Plain UDP/IP DNS: keep clean #tag, strip mihomo &params (e.g. #DIRECT&disable-ipv6=true -> #DIRECT)
          if (tag != "" && index(tag, "=") == 0) tok = base "#" tag
          else tok = base
        }
        out_s = out_s pre tok
        s = rest
      }
      return out_s s
    }
    function apply_power_save_line(s,    pre, rest, num_s, num_v, out_s) {
      gsub(/lazy:[[:space:]]*false/, "lazy: true", s)
      # Clamp short health-check / provider intervals (< 1800s) to 1800s without touching keep-alive-interval
      out_s = ""
      while (match(s, /(^|[[:space:],{])interval:[[:space:]]*[0-9]+/)) {
        pre = substr(s, 1, RSTART - 1)
        tok = substr(s, RSTART, RLENGTH)
        rest = substr(s, RSTART + RLENGTH)
        num_s = tok
        sub(/^.*interval:[[:space:]]*/, "", num_s)
        num_v = num_s + 0
        if (num_v > 0 && num_v < 1800) {
          sub(/[0-9]+$/, "1800", tok)
        }
        out_s = out_s pre tok
        s = rest
      }
      return out_s s
    }
    {
      line = $0
      if (in_tun) {
        if (line == "" || line ~ /^[[:space:]#]/) {
          if (line ~ /^[[:space:]]/) {
            if (!t_ind_set && match(line, /^[[:space:]]+[A-Za-z0-9_<-]/)) {
              match(line, /^[[:space:]]+/)
              t_ind = substr(line, 1, RLENGTH)
              t_ind_set = 1
            }
            if (skip_uid) {
              if (index(line, t_ind " ") == 1 || index(line, t_ind "\t") == 1 || line ~ /^[[:space:]]*- /) next
              skip_uid = 0
            }
            if (apply_uids == 1 && (index(line, t_ind "include-uid:") == 1 || index(line, t_ind "exclude-uid:") == 1)) {
              skip_uid = 1; next
            }
            if (index(line, t_ind "enable:") == 1) { t_en=1; print t_ind "enable: true"; next }
            if (index(line, t_ind "auto-route:") == 1) { t_ar=1; print t_ind "auto-route: true"; next }
            if (index(line, t_ind "outbound-interface:") == 1) {
              if (is_meow == 1 && meow_uplink != "") { t_obif=1; print t_ind "outbound-interface: " meow_uplink; next }
              t_obif=1; print line; next
            }
            if (index(line, t_ind "auto-detect-interface:") == 1) {
              t_ad=1
              if (is_meow == 1) next
              print t_ind "auto-detect-interface: false"; next
            }
            if (index(line, t_ind "device:") == 1) {
              t_dev=1
              print (ov_tun_device != "config" ? t_ind "device: " ov_tun_device : line)
              next
            }
            if (index(line, t_ind "dns-hijack:") == 1) { t_dns=1; print line; next }
            if (index(line, t_ind "stack:") == 1) {
              t_stk=1
              print (ov_tun_stack != "config" ? t_ind "stack: " ov_tun_stack : line)
              next
            }
            if (index(line, t_ind "strict-route:") == 1) {
              t_sr=1
              print (ov_strict_route != "config" ? t_ind "strict-route: " ov_strict_route : line)
              next
            }
            if (index(line, t_ind "mtu:") == 1) {
              t_mtu=1
              print (ov_tun_mtu != "config" ? t_ind "mtu: " ov_tun_mtu : line)
              next
            }
          } else if (line == "" && skip_uid) {
            next
          }
          print line
          next
        } else {
          skip_uid = 0
          flush_tun_tail()
          in_tun = 0
        }
      } else if (in_dns) {
        if (line == "" || line ~ /^[[:space:]#]/) {
          if (line ~ /^[[:space:]]/) {
            if (!d_ind_set && match(line, /^[[:space:]]+[A-Za-z0-9_<-]/)) {
              match(line, /^[[:space:]]+/)
              d_ind = substr(line, 1, RLENGTH)
              d_ind_set = 1
            }
            if (index(line, d_ind "enable:") == 1) { d_en=1; print d_ind "enable: true"; next }
            if (index(line, d_ind "enhanced-mode:") == 1) {
              d_mode=1
              print (ov_dns_mode != "config" ? d_ind "enhanced-mode: " ov_dns_mode : line)
              next
            }
            if (index(line, d_ind "nameserver:") == 1) { d_ns=1; print line; next }
          }
          if (is_meow == 1) line = sanitize_meow_dns_line(line)
          print line
          next
        } else {
          flush_dns_tail()
          in_dns = 0
        }
      } else if (in_proxies) {
        if (line ~ /^[^[:space:]#-]/ || (line ~ /^-/ && line !~ /^-[[:space:]]/)) {
          flush_proxy_item()
          in_proxies = 0
        } else {
          if (line ~ /^[[:space:]]*-[[:space:]]/) {
            match(line, /^[[:space:]]*/)
            cur_ind_len = RLENGTH
            if (p_item_ind_len < 0) p_item_ind_len = cur_ind_len
            if (cur_ind_len <= p_item_ind_len) {
              p_item_ind_len = cur_ind_len
              flush_proxy_item()
              p_buf[++p_buf_n] = line
              if (is_meow_unsupported_type(line)) p_item_bad = 1
              next
            }
          }
          if (p_buf_n > 0) {
            p_buf[++p_buf_n] = line
            if (is_meow_unsupported_type(line)) p_item_bad = 1
          } else {
            print line
          }
          next
        }
      }

      if (has_ctrl == 0 && line ~ /^external-controller:/) next
      if (ov_ipv6 != "config" && line ~ /^ipv6:/) next
      if (ov_allow_lan != "config" && line ~ /^allow-lan:/) next
      if (ov_tcp_conc != "config" && line ~ /^tcp-concurrent:/) next
      if (ov_unified_delay != "config" && line ~ /^unified-delay:/) next
      if (ov_find_proc != "config" && line ~ /^find-process-mode:/) next
      if (ov_log_level != "config" && line ~ /^log-level:/) next
      if (ov_disable_mixed == "true" && line ~ /^(mixed-port|port|socks-port):/) next
      if (ov_power_save == "true" && line ~ /^disable-keep-alive:/) next
      if (ov_low_mem != "config" && line ~ /^geodata-loader:/) next

      if (has_tun == 1 && line ~ /^tun:/) {
        print (line ~ /\{\}/ ? "tun:" : line)
        in_tun = 1; in_ps_sec = 0; next
      }
      if (has_dns == 1 && line ~ /^dns:/) {
        print (line ~ /\{\}/ ? "dns:" : line)
        in_dns = 1; in_ps_sec = 0; next
      }
      if (is_meow == 1 && line ~ /^proxies:[[:space:]]*(#.*)?$/) {
        in_proxies = 1; in_ps_sec = 0; p_buf_n = 0; p_item_ind_len = -1; p_item_bad = 0
        print line; next
      }
      if (line ~ /^(proxy-groups|proxy-providers|rule-providers):[[:space:]]*(#.*)?$/) {
        in_ps_sec = 1
        print line; next
      }
      if (line ~ /^[^[:space:]#]/) {
        in_ps_sec = 0
      }
      if (ov_power_save == "true" && in_ps_sec == 1) {
        line = apply_power_save_line(line)
      }
      if (is_meow == 1 && in_ps_sec == 0 && index(line, "#") > 0 && line ~ /(dns-query|disable-ipv6=|disable-qtype-|ecs=|[[:space:]"'\''](tls|quic|h3):\/\/)/) {
        line = sanitize_meow_dns_line(line)
      }
      print line
    }
    END {
      if (in_tun) flush_tun_tail()
      if (in_dns) flush_dns_tail()
      if (in_proxies) flush_proxy_item()
      if (has_tun == 0) {
        eff_stack = (ov_tun_stack != "config" ? ov_tun_stack : "mixed")
        eff_mtu = (ov_tun_mtu != "config" ? ov_tun_mtu : "9000")
        eff_dev = (ov_tun_device != "config" ? ov_tun_device : "mihomo0")
        print ""
        print "tun:"
        print "  enable: true"
        print "  stack: " eff_stack
        print "  device: " eff_dev
        print "  auto-route: true"
        if (is_meow == 1 && meow_uplink != "") print "  outbound-interface: " meow_uplink
        if (is_meow != 1) print "  auto-detect-interface: false"
        if (is_meow != 1 && ov_strict_route != "config") print "  strict-route: " ov_strict_route
        print "  dns-hijack:"
        print "    - any:53"
        if (is_meow != 1) print "    - tcp://any:53"
        print "  mtu: " eff_mtu
        emit_uids("  ")
      }
      if (has_dns == 0) {
        eff_dmode = (ov_dns_mode != "config" ? ov_dns_mode : "fake-ip")
        print ""
        print "dns:"
        print "  enable: true"
        print "  listen: 127.0.0.1:1053"
        print "  enhanced-mode: " eff_dmode
        print "  fake-ip-range: 198.18.0.1/16"
        print "  fake-ip-filter:"
        print "    - '\''*.lan'\''"
        print "    - '\''*.local'\''"
        print "    - '\''localhost.ptlogin2.qq.com'\''"
        print "    - '\''+.msftconnecttest.com'\''"
        print "    - '\''+.msftncsi.com'\''"
        print "    - '\''connectivitycheck.gstatic.com'\''"
        print "    - '\''connectivitycheck.android.com'\''"
        print "    - '\''connect.rom.miui.com'\''"
        print "    - '\''captive.apple.com'\''"
        print "    - '\''time.*.com'\''"
        print "    - '\''ntp.*.com'\''"
        print "    - '\''dns.alidns.com'\''"
        print "    - '\''doh.pub'\''"
        print "    - '\''dns.google'\''"
        print "    - '\''cloudflare-dns.com'\''"
        print "  default-nameserver:"
        print "    - 223.5.5.5"
        print "    - 119.29.29.29"
        print "  nameserver:"
        print "    - 223.5.5.5"
        print "    - 119.29.29.29"
        print "    - https://dns.alidns.com/dns-query"
        print "    - https://doh.pub/dns-query"
      }
    }
  ' "$CLEAN" > "$OUT"
  rm -f "$CLEAN"
  chmod 644 "$OUT" 2>/dev/null
  return 0
}

validate_runtime_cfg() {
  CAND="${1:-$RUN_CFG}"
  _vbin="$(active_bin)"
  [ -x "$_vbin" ] || { echo "error: binary missing: $_vbin" >&2; return 1; }
  VOUT=$("$_vbin" -t -d "$DATA" -f "$CAND" 2>&1)
  VRC=$?
  if [ "$VRC" -ne 0 ] || ! printf '%s\n' "$VOUT" | grep -Eq "test is successful|Configuration test passed"; then
    VCLEAN=$(printf '%s\n' "$VOUT" | sed -E 's#https?://[^[:space:]"'\'']+#<url>#g')
    VSUM=$(printf '%s\n' "$VCLEAN" | grep -iE 'fatal|error' | head -n 1 | tr '\r\n' ' ')
    [ -z "$VSUM" ] && VSUM="config validation failed (rc=$VRC)"
    mkdir -p "$DIR/logs" 2>/dev/null
    printf '[%s] %s\n%s\n' "$(date '+%Y-%m-%d %H:%M:%S' 2>/dev/null)" "$VSUM" "$VCLEAN" > "$VAL_LOG" 2>/dev/null
    printf '%s\n' "$VSUM" >&2
    return 1
  fi
  rm -f "$VAL_LOG" 2>/dev/null
  return 0
}

# ---------- routing / anti-loopback / IPv6 / tethering ----------

cleanup_netprobe() {
  while ip rule del pref 8930 2>/dev/null; do :; done
  while ip -6 rule del pref 8930 2>/dev/null; do :; done
  return 0
}

cleanup_meow_perapp_rules() {
  for p in 9190 9195; do
    while ip rule del pref "$p" 2>/dev/null; do :; done
    while ip -6 rule del pref "$p" 2>/dev/null; do :; done
  done
  return 0
}

sync_meow_perapp_rules() {
  cleanup_meow_perapp_rules
  [ "$(active_engine)" = "meow" ] || return 0
  is_running || return 0
  _pm="$(perapp_mode)"
  [ "$_pm" = "off" ] && return 0
  _uids="$(resolve_perapp_uids)"
  [ -n "$_uids" ] || return 0
  ip rule show 2>/dev/null | grep -q '^9206:' || ip rule add pref 9206 nop 2>/dev/null || true
  ip -6 rule show 2>/dev/null | grep -q '^9206:' || ip -6 rule add pref 9206 nop 2>/dev/null || true
  if [ "$_pm" = "blacklist" ]; then
    for _u in $_uids; do
      ip rule add pref 9190 uidrange "${_u}-${_u}" goto 9206 2>/dev/null || true
      ip -6 rule add pref 9190 uidrange "${_u}-${_u}" goto 9206 2>/dev/null || true
    done
  elif [ "$_pm" = "whitelist" ]; then
    for _u in $_uids; do
      ip rule add pref 9190 uidrange "${_u}-${_u}" goto 9200 2>/dev/null || true
      ip -6 rule add pref 9190 uidrange "${_u}-${_u}" goto 9200 2>/dev/null || true
    done
    ip rule add pref 9195 from all goto 9206 2>/dev/null || true
    ip -6 rule add pref 9195 from all goto 9206 2>/dev/null || true
  fi
  return 0
}

cleanup_rules() {
  guard=0
  while [ $guard -lt 80 ]; do
    guard=$((guard+1))
    pref=$(ip rule show 2>/dev/null | sed -n 's/^\([0-9][0-9]*\):.*lookup \(2022\|1835364215\).*/\1/p' | head -n 1)
    [ -n "$pref" ] || break
    ip rule del pref "$pref" 2>/dev/null || break
  done
  for p in 8920 9000 9001 9010 9020 9190 9195 9199 9200 9201 9202 9203 9204 9205 9206; do
    while ip rule del pref "$p" 2>/dev/null; do :; done
  done
  ip route flush table 2022 2>/dev/null
  ip route flush table 1835364215 2>/dev/null

  guard=0
  while [ $guard -lt 80 ]; do
    guard=$((guard+1))
    pref=$(ip -6 rule show 2>/dev/null | sed -n 's/^\([0-9][0-9]*\):.*lookup \(2022\|1835364215\).*/\1/p' | head -n 1)
    [ -n "$pref" ] || break
    ip -6 rule del pref "$pref" 2>/dev/null || break
  done
  for p in 8920 9000 9001 9010 9020 9190 9195 9199 9200 9201 9202 9203 9204 9205 9206; do
    while ip -6 rule del pref "$p" 2>/dev/null; do :; done
  done
  ip -6 route flush table 2022 2>/dev/null
  ip -6 route flush table 1835364215 2>/dev/null

  ip link set "$TUN" down 2>/dev/null
  ip link del "$TUN" 2>/dev/null
  for _td in mihomo0 eth9 ccmni9 meow-tun; do
    if [ "$TUN" != "$_td" ]; then
      ip -d link show "$_td" 2>/dev/null | grep -q 'tun' && {
        ip link set "$_td" down 2>/dev/null
        ip link del "$_td" 2>/dev/null
      }
    fi
  done
  cleanup_netprobe
  rm -f "$LAST_UPLINK_FILE" "$START_CFG" "$RELOAD_CFG" 2>/dev/null
  return 0
}

tun_nop_pref() {
  _r="${1:-$(ip rule show 2>/dev/null)}"
  if printf '%s\n' "$_r" | grep -q '^9020:'; then
    echo "9020"
    return 0
  fi
  _p=$(printf '%s\n' "$_r" | sed -n 's/^\([0-9][0-9]*\):[[:space:]]*from all nop.*/\1/p' | head -n 1)
  echo "${_p:-9010}"
}

# Pre-install pref 9020 nop + pref 8920 fwmark goto 9020 BEFORE spawning mihomo.
# sing-tun only manages prefs 9000..9010, so pref 8920->9020 remains untouched across
# updateTun() and eliminates the startup race where proxy-providers / rule-providers /
# DoH DNS queries hit 9000: lookup 2022 and fail with ENETUNREACH.
preinstall_self_bypass() {
  _nop_p=9020
  [ "$(active_engine)" = "meow" ] && _nop_p=9206
  while ip rule del pref 8920 2>/dev/null; do :; done
  while ip rule del pref "$_nop_p" 2>/dev/null; do :; done
  if ip rule add pref "$_nop_p" nop 2>/dev/null; then
    ip rule add pref 8920 fwmark "$SELF_MARK/$SELF_MARK" goto "$_nop_p" 2>/dev/null || true
  fi
  while ip -6 rule del pref 8920 2>/dev/null; do :; done
  while ip -6 rule del pref "$_nop_p" 2>/dev/null; do :; done
  if ip -6 rule add pref "$_nop_p" nop 2>/dev/null; then
    ip -6 rule add pref 8920 fwmark "$SELF_MARK/$SELF_MARK" goto "$_nop_p" 2>/dev/null || true
  fi
  return 0
}

sync_self_bypass() {
  is_running || {
    while ip rule del pref 8920 2>/dev/null; do :; done
    while ip rule del pref 9020 2>/dev/null; do :; done
    while ip -6 rule del pref 8920 2>/dev/null; do :; done
    while ip -6 rule del pref 9020 2>/dev/null; do :; done
    return 0
  }
  sb_r4="$(ip rule show 2>/dev/null)"
  if ! printf '%s\n' "$sb_r4" | grep -q '^8920:'; then
    if ! printf '%s\n' "$sb_r4" | grep -q '^9020:'; then
      ip rule add pref 9020 nop 2>/dev/null || true
      sb_r4="$(ip rule show 2>/dev/null)"
    fi
    sb_nop4="$(tun_nop_pref "$sb_r4")"
    if printf '%s\n' "$sb_r4" | grep -q "^${sb_nop4}:"; then
      ip rule add pref 8920 fwmark "$SELF_MARK/$SELF_MARK" goto "$sb_nop4" 2>/dev/null || true
    fi
  fi
  sb_r6="$(ip -6 rule show 2>/dev/null)"
  if ! printf '%s\n' "$sb_r6" | grep -q '^8920:'; then
    if ! printf '%s\n' "$sb_r6" | grep -q '^9020:'; then
      ip -6 rule add pref 9020 nop 2>/dev/null || true
      sb_r6="$(ip -6 rule show 2>/dev/null)"
    fi
    sb_nop6="$(tun_nop_pref "$sb_r6")"
    if printf '%s\n' "$sb_r6" | grep -q "^${sb_nop6}:"; then
      ip -6 rule add pref 8920 fwmark "$SELF_MARK/$SELF_MARK" goto "$sb_nop6" 2>/dev/null || true
    fi
  fi
  return 0
}

has_self_bypass() {
  hb_r4="${1:-$(ip rule show 2>/dev/null)}"
  hb_r6="$2"
  printf '%s\n' "$hb_r4" | grep -q '^8920:' || return 1
  if [ -n "$hb_r6" ]; then
    hb_nop6="$(tun_nop_pref "$hb_r6")"
    if printf '%s\n' "$hb_r6" | grep -q "^${hb_nop6}:"; then
      printf '%s\n' "$hb_r6" | grep -q '^8920:' || return 1
    fi
  fi
  return 0
}

has_kernel_default_routing() {
  kd_r4="$1"
  kd_r6="$2"
  if printf '%s\n%s\n' "$kd_r4" "$kd_r6" | grep -Eq '^(31000|22000|19000):.*fwmark 0x0/0xffff.*lookup'; then
    return 0
  fi
  ip -4 route show table main 2>/dev/null | grep -q '^default ' && return 0
  ip -6 route show table main 2>/dev/null | grep -q '^default ' && return 0
  return 1
}

mark_routing_ready() {
  mr_cfg="$1"; mr_r4="$2"; mr_r6="$3"
  # Android netd matches fwmark 0x0/0xffff for default network; lower 16 bits MUST be 0.
  [ $((SELF_MARK_DEC % 65536)) -eq 0 ] || return 1
  printf '%s' "$mr_cfg" | grep -Eq "\"routing-mark\":[[:space:]]*$SELF_MARK_DEC([^0-9]|$)" || return 1
  has_self_bypass "$mr_r4" "$mr_r6" || return 1
  has_kernel_default_routing "$mr_r4" "$mr_r6" || return 1
  return 0
}

ipv6_disabled() {
  [ "$(ov_get ipv6)" = "false" ] && return 0
  grep -q 'IP-CIDR6,::/0,REJECT' "$(active_cfg_file)" 2>/dev/null
}

block_tun_ipv6() {
  command -v ip6tables >/dev/null 2>&1 || return 0
  ipv6_disabled || return 0
  ip6tables -w 3 -C OUTPUT -o "$TUN" -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null ||
    ip6tables -w 3 -I OUTPUT 1 -o "$TUN" -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null
}

cleanup_ipv6() {
  command -v ip6tables >/dev/null 2>&1 || return 0
  while ip6tables -w 3 -D OUTPUT -o "$TUN" -j REJECT 2>/dev/null; do :; done
  while ip6tables -w 3 -D OUTPUT -o "$TUN" -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null; do :; done
  if [ "$TUN" != "mihomo0" ]; then
    while ip6tables -w 3 -D OUTPUT -o mihomo0 -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null; do :; done
  fi
}

sync_ipv6() { cleanup_ipv6; block_tun_ipv6; return 0; }

tether_ifaces_from_rules() {
  { printf '%s\n' "$1"; printf '%s\n' "$2"; } |
    grep -E '^(1[89][0-9]{3}|2[01][0-9]{3}):' |
    sed -n 's/.* iif \([^ ]*\).*/\1/p' |
    grep -Ev "^(lo|${TUN}|mihomo0|tun|utun|dummy|abd_)" |
    sort -u
}

tether_ifaces() {
  tether_ifaces_from_rules "$(ip rule show 2>/dev/null)" "$(ip -6 rule show 2>/dev/null)"
}

tether_upstream_table() {
  ip rule show 2>/dev/null |
    grep -E '^(1[89][0-9]{3}|2[01][0-9]{3}):' |
    grep " iif $1 " |
    sed -n 's/.* lookup \([^ ]*\).*/\1/p' |
    grep -vx 'local_network' |
    head -n 1
}

tether_iface_cidrs() {
  {
    ip -4 route show table main dev "$1" scope link 2>/dev/null
    ip -4 route show table local_network dev "$1" 2>/dev/null
    ip -4 route show table "$1" dev "$1" 2>/dev/null
  } | sed -n 's/^\([0-9][0-9]*\.[0-9][0-9]*\.[0-9][0-9]*\.[0-9][0-9]*\/[0-9][0-9]*\).*/\1/p' | sort -u
}

cleanup_tether() {
  for p in 8940 8941 8950 8960; do
    while ip rule del pref "$p" 2>/dev/null; do :; done
    while ip -6 rule del pref "$p" 2>/dev/null; do :; done
  done
  if command -v iptables >/dev/null 2>&1; then
    while iptables -w 3 -D FORWARD -j MIHOMO_TETHER_FWD 2>/dev/null; do :; done
    iptables -w 3 -F MIHOMO_TETHER_FWD 2>/dev/null; iptables -w 3 -X MIHOMO_TETHER_FWD 2>/dev/null
    while iptables -w 3 -t nat -D PREROUTING -j MIHOMO_TETHER_DNS 2>/dev/null; do :; done
    iptables -w 3 -t nat -F MIHOMO_TETHER_DNS 2>/dev/null; iptables -w 3 -t nat -X MIHOMO_TETHER_DNS 2>/dev/null
    while iptables -w 3 -t nat -D POSTROUTING -j MIHOMO_TETHER_NAT 2>/dev/null; do :; done
    iptables -w 3 -t nat -F MIHOMO_TETHER_NAT 2>/dev/null; iptables -w 3 -t nat -X MIHOMO_TETHER_NAT 2>/dev/null
    while iptables -w 3 -t mangle -D FORWARD -j MIHOMO_TETHER_MANGLE 2>/dev/null; do :; done
    iptables -w 3 -t mangle -F MIHOMO_TETHER_MANGLE 2>/dev/null; iptables -w 3 -t mangle -X MIHOMO_TETHER_MANGLE 2>/dev/null
  fi
  if command -v ip6tables >/dev/null 2>&1; then
    while ip6tables -w 3 -D FORWARD -j MIHOMO_TETHER_FWD6 2>/dev/null; do :; done
    ip6tables -w 3 -F MIHOMO_TETHER_FWD6 2>/dev/null; ip6tables -w 3 -X MIHOMO_TETHER_FWD6 2>/dev/null
    while ip6tables -w 3 -D INPUT -j MIHOMO_TETHER_IN6 2>/dev/null; do :; done
    ip6tables -w 3 -F MIHOMO_TETHER_IN6 2>/dev/null; ip6tables -w 3 -X MIHOMO_TETHER_IN6 2>/dev/null
  fi
  return 0
}

sync_tether() {
  cleanup_tether
  mode="$(tether_mode)"
  [ "$mode" = "off" ] && return 0
  is_running || return 0
  ifaces="$(tether_ifaces)"
  [ -n "$ifaces" ] || return 0

  ip rule add pref 8940 lookup local_network suppress_prefixlength 0 2>/dev/null ||
    ip rule add pref 8940 lookup 97 suppress_prefixlength 0 2>/dev/null
  ip -6 rule add pref 8940 lookup local_network suppress_prefixlength 0 2>/dev/null ||
    ip -6 rule add pref 8940 lookup 97 suppress_prefixlength 0 2>/dev/null
  for tif in $ifaces; do
    ip rule add pref 8941 lookup "$tif" suppress_prefixlength 0 2>/dev/null
    ip -6 rule add pref 8941 lookup "$tif" suppress_prefixlength 0 2>/dev/null
    for cidr in $(tether_iface_cidrs "$tif"); do
      ip rule add pref 8941 to "$cidr" lookup main 2>/dev/null
    done
  done

  if [ "$mode" = "bypass" ]; then
    has_9010_v4=0; ip rule show 2>/dev/null | grep -q '^9010:' && has_9010_v4=1
    has_9010_v6=0; ip -6 rule show 2>/dev/null | grep -q '^9010:' && has_9010_v6=1
    [ "$has_9010_v4" -eq 1 ] && ip rule add pref 8950 uidrange 1052-1052 goto 9010 2>/dev/null
    [ "$has_9010_v6" -eq 1 ] && ip -6 rule add pref 8950 uidrange 1052-1052 goto 9010 2>/dev/null
    for tif in $ifaces; do
      if [ "$has_9010_v4" -eq 1 ]; then
        ip rule add pref 8950 iif "$tif" goto 9010 2>/dev/null
      else
        utbl="$(tether_upstream_table "$tif")"
        [ -n "$utbl" ] && ip rule add pref 8950 iif "$tif" lookup "$utbl" 2>/dev/null
      fi
      [ "$has_9010_v6" -eq 1 ] && ip -6 rule add pref 8950 iif "$tif" goto 9010 2>/dev/null
    done
    echo "level=info msg=\"[tether] mode=bypass applied for: $(echo $ifaces)\"" >> "$LOGF"
    return 0
  fi

  ip link show "$TUN" >/dev/null 2>&1 || return 0
  echo 1 > /proc/sys/net/ipv4/ip_forward 2>/dev/null

  if command -v iptables >/dev/null 2>&1; then
    iptables -w 3 -N MIHOMO_TETHER_FWD 2>/dev/null; iptables -w 3 -F MIHOMO_TETHER_FWD 2>/dev/null
    iptables -w 3 -t nat -N MIHOMO_TETHER_DNS 2>/dev/null; iptables -w 3 -t nat -F MIHOMO_TETHER_DNS 2>/dev/null
    iptables -w 3 -t nat -N MIHOMO_TETHER_NAT 2>/dev/null; iptables -w 3 -t nat -F MIHOMO_TETHER_NAT 2>/dev/null
    iptables -w 3 -t mangle -N MIHOMO_TETHER_MANGLE 2>/dev/null; iptables -w 3 -t mangle -F MIHOMO_TETHER_MANGLE 2>/dev/null
  fi
  if command -v ip6tables >/dev/null 2>&1; then
    ip6tables -w 3 -N MIHOMO_TETHER_FWD6 2>/dev/null; ip6tables -w 3 -F MIHOMO_TETHER_FWD6 2>/dev/null
    ip6tables -w 3 -N MIHOMO_TETHER_IN6 2>/dev/null; ip6tables -w 3 -F MIHOMO_TETHER_IN6 2>/dev/null
  fi

  added_nat=0
  for tif in $ifaces; do
    ip rule add pref 8960 iif "$tif" lookup 2022 2>/dev/null
    ip -6 rule add pref 8960 iif "$tif" lookup 2022 2>/dev/null
    if command -v iptables >/dev/null 2>&1; then
      iptables -w 3 -t nat -A MIHOMO_TETHER_DNS -i "$tif" -p udp --dport 53 -j DNAT --to-destination 198.18.0.2:53 2>/dev/null
      iptables -w 3 -t nat -A MIHOMO_TETHER_DNS -i "$tif" -p tcp --dport 53 -j DNAT --to-destination 198.18.0.2:53 2>/dev/null
      iptables -w 3 -A MIHOMO_TETHER_FWD -i "$tif" -o "$TUN" -j ACCEPT 2>/dev/null
      iptables -w 3 -A MIHOMO_TETHER_FWD -i "$TUN" -o "$tif" -m conntrack --ctstate ESTABLISHED,RELATED -j ACCEPT 2>/dev/null ||
        iptables -w 3 -A MIHOMO_TETHER_FWD -i "$TUN" -o "$tif" -j ACCEPT 2>/dev/null
      for cidr in $(tether_iface_cidrs "$tif"); do
        iptables -w 3 -t nat -A MIHOMO_TETHER_NAT -s "$cidr" -o "$TUN" -j MASQUERADE 2>/dev/null && added_nat=1
      done
      iptables -w 3 -t mangle -A MIHOMO_TETHER_MANGLE -i "$tif" -o "$TUN" -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --clamp-mss-to-pmtu 2>/dev/null
    fi
    if command -v ip6tables >/dev/null 2>&1; then
      ip6tables -w 3 -A MIHOMO_TETHER_FWD6 -i "$tif" -o "$TUN" -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null
      ip6tables -w 3 -A MIHOMO_TETHER_IN6 -i "$tif" -p udp --dport 53 -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null
      ip6tables -w 3 -A MIHOMO_TETHER_IN6 -i "$tif" -p tcp --dport 53 -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null
    fi
  done

  if command -v iptables >/dev/null 2>&1; then
    [ "$added_nat" -eq 0 ] && iptables -w 3 -t nat -A MIHOMO_TETHER_NAT ! -s 198.18.0.0/30 -o "$TUN" -j MASQUERADE 2>/dev/null
    iptables -w 3 -I FORWARD 1 -j MIHOMO_TETHER_FWD 2>/dev/null
    iptables -w 3 -t nat -I PREROUTING 1 -j MIHOMO_TETHER_DNS 2>/dev/null
    iptables -w 3 -t nat -I POSTROUTING 1 -j MIHOMO_TETHER_NAT 2>/dev/null
    iptables -w 3 -t mangle -I FORWARD 1 -j MIHOMO_TETHER_MANGLE 2>/dev/null
  fi
  if command -v ip6tables >/dev/null 2>&1; then
    ip6tables -w 3 -I FORWARD 1 -j MIHOMO_TETHER_FWD6 2>/dev/null
    ip6tables -w 3 -I INPUT 1 -j MIHOMO_TETHER_IN6 2>/dev/null
  fi
  echo "level=info msg=\"[tether] mode=proxy applied for: $(echo $ifaces)\"" >> "$LOGF"
  return 0
}

# ---------- HTTP controller helper & uplink detection ----------

find_nc_cmd() {
  for _bb in /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /data/adb/magisk/busybox; do
    if [ -x "$_bb" ] && "$_bb" nc --help >/dev/null 2>&1; then
      echo "$_bb nc"
      return 0
    fi
  done
  if command -v nc >/dev/null 2>&1; then
    echo "nc"
    return 0
  fi
  return 1
}

raw_http_exchange() {
  method="$1"; path="$2"; body="$3"; timeout="${4:-4}"
  port="$(cfg_port)"
  sec="$(cfg_secret)"
  blen=$(printf '%s' "$body" | wc -c | tr -d ' ')
  if command -v curl >/dev/null 2>&1; then
    if [ -n "$sec" ]; then
      if [ "$blen" -gt 0 ]; then
        curl -sS -i -m "$timeout" -X "$method" -H "Authorization: Bearer $sec" -H "Content-Type: application/json" -d "$body" "http://127.0.0.1:$port$path" 2>/dev/null
      else
        curl -sS -i -m "$timeout" -X "$method" -H "Authorization: Bearer $sec" "http://127.0.0.1:$port$path" 2>/dev/null
      fi
    else
      if [ "$blen" -gt 0 ]; then
        curl -sS -i -m "$timeout" -X "$method" -H "Content-Type: application/json" -d "$body" "http://127.0.0.1:$port$path" 2>/dev/null
      else
        curl -sS -i -m "$timeout" -X "$method" "http://127.0.0.1:$port$path" 2>/dev/null
      fi
    fi
    return $?
  fi
  _nc="$(find_nc_cmd 2>/dev/null || true)"
  if [ -n "$_nc" ]; then
    _hold=1
    [ "$timeout" -ge 10 ] 2>/dev/null && _hold=3
    if [ -n "$sec" ]; then
      (printf '%s %s HTTP/1.1\r\nHost: 127.0.0.1:%s\r\nAuthorization: Bearer %s\r\nContent-Type: application/json\r\nContent-Length: %s\r\nConnection: close\r\n\r\n%s' \
        "$method" "$path" "$port" "$sec" "$blen" "$body"; sleep "$_hold") | $_nc -w "$timeout" 127.0.0.1 "$port" 2>/dev/null
    else
      (printf '%s %s HTTP/1.1\r\nHost: 127.0.0.1:%s\r\nContent-Type: application/json\r\nContent-Length: %s\r\nConnection: close\r\n\r\n%s' \
        "$method" "$path" "$port" "$blen" "$body"; sleep "$_hold") | $_nc -w "$timeout" 127.0.0.1 "$port" 2>/dev/null
    fi
    return $?
  fi
  if [ "$method" = "GET" ] && command -v wget >/dev/null 2>&1; then
    _wbody=""
    if [ -n "$sec" ]; then
      _wbody="$(wget -q -T "$timeout" --header="Authorization: Bearer $sec" -O - "http://127.0.0.1:$port$path" 2>/dev/null)" || return 1
    else
      _wbody="$(wget -q -T "$timeout" -O - "http://127.0.0.1:$port$path" 2>/dev/null)" || return 1
    fi
    printf 'HTTP/1.1 200 OK\r\n\r\n%s' "$_wbody"
    return 0
  fi
  return 1
}

raw_http() {
  _resp="$(raw_http_exchange "$1" "$2" "$3" "${4:-4}")" || return 1
  printf '%s\n' "$_resp" | tr -d '\r' | sed '1,/^$/d'
}

raw_http_status() {
  _resp="$(raw_http_exchange "$1" "$2" "$3" "${4:-4}")" || { echo "000"; return 1; }
  _code="$(printf '%s\n' "$_resp" | tr -d '\r' | sed -n 's#^HTTP/[0-9.]*[[:space:]]*\([0-9][0-9][0-9]\).*#\1#p' | head -n 1)"
  echo "${_code:-000}"
}

extract_json_mode() {
  printf '%s' "$1" | grep -oE '"mode"[[:space:]]*:[[:space:]]*"(rule|global|direct|Rule|Global|Direct)"' | head -n 1 | sed -n 's/.*"\([^"]*\)"$/\1/p' | tr 'A-Z' 'a-z'
}

is_valid_uplink_name() {
  [ "$1" = "$TUN" ] && return 1
  case "$1" in
    ""|local|main|default|local_network|mihomo0|lo|tun*|utun*|dummy*|abd_*|*_local|rndis*|ncm*|swlan*|ap[0-9]*|ap_*|softap*|bt-pan) return 1 ;;
  esac
  case "$1" in *[!0-9]*) ;; *) return 1 ;; esac
  case "$1" in *[!A-Za-z0-9_.-]*) return 1 ;; esac
  [ -d "/sys/class/net/$1" ] || return 1
  return 0
}

iface_addr_token() {
  [ -n "$1" ] || return 0
  ip4=$(ip -4 addr show dev "$1" scope global 2>/dev/null | sed -n 's/.*inet \([^/ ]*\).*/\1/p' | head -n 1)
  if [ -n "$ip4" ]; then echo "$ip4"; return 0; fi
  ip6=$(ip -6 addr show dev "$1" scope global 2>/dev/null | grep -v 'temporary' | grep -v 'deprecated' | sed -n 's/.*inet6 \([^/ ]*\).*/\1/p' | head -n 1)
  [ -z "$ip6" ] && ip6=$(ip -6 addr show dev "$1" scope global 2>/dev/null | grep -v 'deprecated' | sed -n 's/.*inet6 \([^/ ]*\).*/\1/p' | head -n 1)
  echo "$ip6"
}

resolve_table_uplink() {
  tbl="$1"
  [ -n "$tbl" ] || return 1
  case "$tbl" in local|main|default|local_network|2022|233|234) return 1 ;; esac
  dev=$(ip -4 route show table "$tbl" 2>/dev/null | sed -n '/^default /s/.* dev \([^ ]*\).*/\1/p' | head -n 1)
  [ -z "$dev" ] && dev=$(ip -6 route show table "$tbl" 2>/dev/null | sed -n '/^default /s/.* dev \([^ ]*\).*/\1/p' | head -n 1)
  [ -n "$dev" ] || return 1
  is_valid_uplink_name "$dev" || return 1
  [ -n "$(iface_addr_token "$dev")" ] || return 1
  echo "$dev"
  return 0
}

default_uplink_from_rules() {
  du_r4="$1"; du_r6="$2"
  for pref in 31000 22000 19000; do
    for tbl in $(printf '%s\n' "$du_r4" | sed -n "s/^${pref}:.*lookup \([^ ]*\).*/\1/p"); do
      if dev="$(resolve_table_uplink "$tbl")"; then echo "$dev"; return 0; fi
    done
    if [ -n "$du_r6" ]; then
      for tbl in $(printf '%s\n' "$du_r6" | sed -n "s/^${pref}:.*lookup \([^ ]*\).*/\1/p"); do
        if dev="$(resolve_table_uplink "$tbl")"; then echo "$dev"; return 0; fi
      done
    fi
  done
  dev=$(ip -4 route show table main 2>/dev/null | sed -n '/^default /s/.* dev \([^ ]*\).*/\1/p' | head -n 1)
  [ -z "$dev" ] && dev=$(ip -6 route show table main 2>/dev/null | sed -n '/^default /s/.* dev \([^ ]*\).*/\1/p' | head -n 1)
  if is_valid_uplink_name "$dev" && [ -n "$(iface_addr_token "$dev")" ]; then echo "$dev"; return 0; fi
  echo ""
}

default_uplink_iface() {
  r4="$(ip rule show 2>/dev/null)"
  dev="$(default_uplink_from_rules "$r4" "")"
  [ -n "$dev" ] && { echo "$dev"; return 0; }
  default_uplink_from_rules "$r4" "$(ip -6 rule show 2>/dev/null)"
}

standby_probe_marks_from_rules() {
  sp_cur="$1"; sp_r4="$2"; sp_r6="$3"
  [ -n "$sp_cur" ] || return 0
  { printf '%s\n' "$sp_r4"; printf '%s\n' "$sp_r6"; } |
    grep -E '^(13000|16000):' |
    sed -n 's/^[0-9]*:.*fwmark \(0x1[0-9a-fA-F][0-9a-fA-F][0-9a-fA-F][0-9a-fA-F]\)\/0x1ffff.* lookup \([^ ]*\).*/\1 \2/p' |
    sort -u |
    while read -r mark tbl; do
      [ -n "$mark" ] && [ -n "$tbl" ] || continue
      dev="$(resolve_table_uplink "$tbl")" || continue
      [ "$dev" != "$sp_cur" ] && echo "$mark"
    done | sort -u
}

sync_netprobe() {
  sn_cur="$1"
  sn_r4="${2:-$(ip rule show 2>/dev/null)}"
  sn_r6="${3:-$(ip -6 rule show 2>/dev/null)}"
  cleanup_netprobe
  is_running || return 0
  [ -n "$sn_cur" ] || return 0
  marks="$(standby_probe_marks_from_rules "$sn_cur" "$sn_r4" "$sn_r6")"
  [ -n "$marks" ] || return 0
  has_9010_v4=0; printf '%s\n' "$sn_r4" | grep -q '^9010:' && has_9010_v4=1
  has_9010_v6=0; printf '%s\n' "$sn_r6" | grep -q '^9010:' && has_9010_v6=1
  for m in $marks; do
    if [ "$has_9010_v4" -eq 1 ]; then
      ip rule add pref 8930 fwmark "${m}/0x1ffff" uidrange 1073-1073 goto 9010 2>/dev/null
      ip rule add pref 8930 fwmark "${m}/0x1ffff" uidrange 1051-1051 goto 9010 2>/dev/null
    fi
    if [ "$has_9010_v6" -eq 1 ]; then
      ip -6 rule add pref 8930 fwmark "${m}/0x1ffff" uidrange 1073-1073 goto 9010 2>/dev/null
      ip -6 rule add pref 8930 fwmark "${m}/0x1ffff" uidrange 1051-1051 goto 9010 2>/dev/null
    fi
  done
  return 0
}

soft_reload_with_uplink() {
  up_if="$1"; use_mark="${2:-0}"
  if [ "$use_mark" -eq 1 ]; then
    raw_http PUT "/configs?force=false" "{\"path\":\"$RUN_CFG\"}" >/dev/null
    sync_self_bypass
    return 0
  fi
  if is_valid_uplink_name "$up_if"; then
    {
      printf 'interface-name: "%s"\n' "$up_if"
      grep -v '^interface-name:' "$RUN_CFG"
    } > "$RELOAD_CFG" 2>/dev/null
    if [ -s "$RELOAD_CFG" ]; then
      chmod 644 "$RELOAD_CFG" 2>/dev/null
      raw_http PUT "/configs?force=false" "{\"path\":\"$RELOAD_CFG\"}" >/dev/null
      rm -f "$RELOAD_CFG"
      sync_self_bypass
      return 0
    fi
  fi
  raw_http PUT "/configs?force=false" "{\"path\":\"$RUN_CFG\"}" >/dev/null
  sync_self_bypass
}

rebind_uplink() {
  cur_if="$1"; cur_ip="$2"; live_cfg="$3"; reason="$4"; use_mark="${5:-0}"
  is_valid_uplink_name "$cur_if" || return 1
  [ -n "$cur_ip" ] || return 1
  if [ "$(active_engine)" = "meow" ]; then
    build_runtime_cfg "$RUN_CFG.tmp" "$CFG" "$cur_if" >/dev/null 2>&1 && mv -f "$RUN_CFG.tmp" "$RUN_CFG"
    raw_http PUT "/configs?force=true" "{\"path\":\"$RUN_CFG\"}" 12 >/dev/null 2>&1 || true
    sync_self_bypass
    sync_meow_perapp_rules
    raw_http DELETE /connections "" >/dev/null 2>&1 || true
    printf '%s' "${cur_if}|${cur_ip}" > "$LAST_UPLINK_FILE" 2>/dev/null
    echo "level=info msg=\"[netwatch] meow $reason on $cur_if ($cur_ip)\"" >> "$LOGF"
    return 0
  fi
  live_mode="$(extract_json_mode "$live_cfg")"
  live_if="$(printf '%s' "$live_cfg" | sed -n 's/.*"interface-name":"\([^"]*\)".*/\1/p')"
  if [ "$live_mode" != "direct" ] && [ "$reason" = "handoff" ] &&
    grep -qiE 'type:[[:space:]]*(hysteria2?|tuic|anytls|wireguard)' "$RUN_CFG" 2>/dev/null; then
    soft_reload_with_uplink "$cur_if" "$use_mark"
  fi
  if [ "$use_mark" -eq 1 ]; then
    if [ -n "$live_if" ]; then
      case "$live_mode" in
        rule|global|direct) raw_http PATCH /configs "{\"interface-name\":\"\",\"mode\":\"$live_mode\"}" >/dev/null ;;
        *) raw_http PATCH /configs '{"interface-name":""}' >/dev/null ;;
      esac
    fi
  else
    case "$live_mode" in
      rule|global|direct) raw_http PATCH /configs "{\"interface-name\":\"$cur_if\",\"mode\":\"$live_mode\"}" >/dev/null ;;
      *) raw_http PATCH /configs "{\"interface-name\":\"$cur_if\"}" >/dev/null ;;
    esac
  fi
  raw_http DELETE /connections "" >/dev/null
  raw_http POST /cache/dns/flush "" >/dev/null
  printf '%s' "${cur_if}|${cur_ip}" > "$LAST_UPLINK_FILE" 2>/dev/null
  echo "level=info msg=\"[netwatch] $reason on $cur_if ($cur_ip) mark=$use_mark\"" >> "$LOGF"
  return 0
}

stop_netwatch() {
  if [ -f "$NETMON_PIDF" ]; then
    NP=$(cat "$NETMON_PIDF" 2>/dev/null)
    [ -n "$NP" ] && kill -TERM "$NP" 2>/dev/null
    rm -f "$NETMON_PIDF"
  fi
  if [ -f "$WATCH_PIDF" ]; then
    WP=$(cat "$WATCH_PIDF" 2>/dev/null)
    [ -n "$WP" ] && kill -TERM "$WP" 2>/dev/null
    rm -f "$WATCH_PIDF"
  fi
  rm -f "$NETMON_FIFO" "$NETMON_MODE_FILE"
}

rotate_log_if_large() {
  log_size=$(wc -c < "$LOGF" 2>/dev/null | tr -d ' ')
  case "$log_size" in ''|*[!0-9]*) log_size=0 ;; esac
  if [ "$log_size" -gt 10485760 ]; then
    cp -f "$LOGF" "$LOGF.old" 2>/dev/null
    : > "$LOGF"
  fi
}

netwatch_check_once() {
  is_running || return 1
  rotate_log_if_large
  r4="$(ip rule show 2>/dev/null)"
  r6="$(ip -6 rule show 2>/dev/null)"
  cur_if="$(default_uplink_from_rules "$r4" "$r6")"

  cur_tether="$(tether_mode)|$(tether_ifaces_from_rules "$r4" "$r6" | tr '\n' ',')"
  if [ "$cur_tether" != "$prev_tether" ]; then
    prev_tether="$cur_tether"
    sync_tether
  fi

  cur_probe="${cur_if}|$(standby_probe_marks_from_rules "$cur_if" "$r4" "$r6" | tr '\n' ',')"
  if [ "$cur_probe" != "$prev_probe" ]; then
    prev_probe="$cur_probe"
    sync_netprobe "$cur_if" "$r4" "$r6"
  fi

  cur_ip="$(iface_addr_token "$cur_if")"
  if [ -z "$cur_if" ] || [ -z "$cur_ip" ]; then
    link_dropped=1
    return 0
  fi

  if [ "$cur_if" != "$prev_if" ] || [ "$cur_ip" != "$prev_ip" ] || [ "$link_dropped" -eq 1 ]; then
    sleep 0.5
    r4="$(ip rule show 2>/dev/null)"
    r6="$(ip -6 rule show 2>/dev/null)"
    cur_if="$(default_uplink_from_rules "$r4" "$r6")"
    cur_ip="$(iface_addr_token "$cur_if")"
    [ -n "$cur_if" ] && [ -n "$cur_ip" ] || return 0
    link_dropped=0; prev_if="$cur_if"; prev_ip="$cur_ip"
    has_self_bypass "$r4" "$r6" || { sync_self_bypass; r4="$(ip rule show 2>/dev/null)"; r6="$(ip -6 rule show 2>/dev/null)"; }
    sync_netprobe "$cur_if" "$r4" "$r6"
    live_cfg="$(raw_http GET /configs "")"
    use_mark=0
    mark_routing_ready "$live_cfg" "$r4" "$r6" && use_mark=1
    rebind_uplink "$cur_if" "$cur_ip" "$live_cfg" "handoff" "$use_mark"
  fi
  return 0
}

# Zero-wakeup event-driven Netlink watcher (`ip monitor rule addr route`).
# Blocks silently in kernel recvmsg() with 0 CPU, 0 forks, and 0 wakeups when idle,
# letting Android enter full Deep Sleep while reacting in <10ms on real network changes.
netwatch_loop() {
  sleep 1
  r4="$(ip rule show 2>/dev/null)"
  r6="$(ip -6 rule show 2>/dev/null)"
  prev_if="$(default_uplink_from_rules "$r4" "$r6")"
  prev_ip="$(iface_addr_token "$prev_if")"
  [ -n "$prev_if" ] && [ -n "$prev_ip" ] && printf '%s' "${prev_if}|${prev_ip}" > "$LAST_UPLINK_FILE" 2>/dev/null
  prev_tether="$(tether_mode)|$(tether_ifaces_from_rules "$r4" "$r6" | tr '\n' ',')"
  sync_tether
  prev_probe="${prev_if}|$(standby_probe_marks_from_rules "$prev_if" "$r4" "$r6" | tr '\n' ',')"
  sync_netprobe "$prev_if" "$r4" "$r6"
  link_dropped=0

  # Prefer kernel Netlink event stream over polling
  if command -v mkfifo >/dev/null 2>&1; then
    rm -f "$NETMON_FIFO"
    if mkfifo "$NETMON_FIFO" 2>/dev/null; then
      printf 'netlink\n' > "$NETMON_MODE_FILE"
      _mon_start="$(date +%s 2>/dev/null || echo 0)"
      (
        ip monitor rule addr 2>/dev/null
      ) > "$NETMON_FIFO" &
      echo $! > "$NETMON_PIDF"
      _last_ev_sec=0
      while IFS= read -r _ev; do
        is_running || break
        # Ignore self-generated rules/routes on TUN or table 2022 to avoid feedback loops
        case "$_ev" in
          *"table 2022"*|*"lookup 2022"*|*"198.18."*|"fdfe:dcba:"*|*"fdfe:dcba:"*|*"$TUN"*|*"8920:"*|*"8930:"*|*"8940:"*|*"8941:"*|*"8950:"*|*"8960:"*|*"9000:"*|*"9001:"*|*"9010:"*|*"9020:"*)
            continue
            ;;
        esac
        _now_sec="$(date +%s 2>/dev/null || echo 0)"
        if [ "$link_dropped" -eq 0 ] && [ "$_now_sec" -gt 0 ] && [ $((_now_sec - _last_ev_sec)) -lt 1 ]; then
          continue
        fi
        _last_ev_sec="$_now_sec"
        netwatch_check_once || break
      done < "$NETMON_FIFO"
      _mon_end="$(date +%s 2>/dev/null || echo 0)"
      if [ -f "$NETMON_PIDF" ]; then
        kill -TERM "$(cat "$NETMON_PIDF" 2>/dev/null)" 2>/dev/null || true
        rm -f "$NETMON_PIDF"
      fi
      rm -f "$NETMON_FIFO"
      # If core stopped normally, exit cleanly without entering fallback poll
      is_running || { rm -f "$WATCH_PIDF" "$NETMON_MODE_FILE"; return 0; }
      # Only fall back to low-power poll if ip monitor exited prematurely
      if [ $((_mon_end - _mon_start)) -ge 5 ]; then
        # Restart netlink watcher if it unexpectedly EOF'd after running fine
        exec sh "$0" netwatch
      fi
    fi
  fi

  # Low-power fallback (only if device ip binary lacks `ip monitor`): 20s interval, zero idle curl
  printf 'poll-20s\n' > "$NETMON_MODE_FILE"
  echo "level=info msg=\"[netwatch] ip monitor unavailable; using 20s low-power fallback\"" >> "$LOGF"
  while is_running; do
    sleep 20
    netwatch_check_once || break
  done
  rm -f "$WATCH_PIDF" "$NETMON_MODE_FILE"
}

# Zero-CPU crash guard: blocks inside kernel wait4() until mihomo exits.
# Restores direct networking immediately if mihomo crashes unexpectedly.
supervise_core() {
  _sc_cfg="$1"
  cd "$DATA" || exit 1
  if [ "$(active_engine)" = "meow" ]; then
    "$BIN_MEOW" -d "$DATA" -f "$_sc_cfg" --pin-routing-mark >> "$LOGF" 2>&1 &
  else
    case "$(ov_get low_memory)" in
      balanced)
        export GOGC=30 GOMEMLIMIT=48MiB GOMAXPROCS=2
        ;;
      strict)
        export GOGC=20 GOMEMLIMIT=32MiB GOMAXPROCS=2
        ;;
    esac
    "$BIN_MIHOMO" -d "$DATA" -f "$_sc_cfg" >> "$LOGF" 2>&1 &
  fi
  _cpid=$!
  echo "$_cpid" > "$PIDF"
  wait "$_cpid"
  _rc=$?
  if [ ! -f "$STOPPING_FILE" ]; then
    stop_netwatch
    cleanup_tether
    cleanup_ipv6
    cleanup_rules
    echo "level=warning msg=\"[supervise] core exited unexpectedly (rc=$_rc); restored direct networking\"" >> "$LOGF"
  fi
  rm -f "$PIDF" "$SUP_PIDF"
}

start_netwatch() {
  stop_netwatch
  nohup sh "$0" netwatch >/dev/null 2>&1 &
  echo $! > "$WATCH_PIDF"
}

pin_uplink() {
  [ "$(active_engine)" = "meow" ] && return 0
  _initial="${1:-0}"
  r4="$(ip rule show 2>/dev/null)"
  r6="$(ip -6 rule show 2>/dev/null)"
  up_if="$(default_uplink_from_rules "$r4" "$r6")"
  up_ip="$(iface_addr_token "$up_if")"
  live_cfg="$(raw_http GET /configs "")"
  live_if="$(printf '%s' "$live_cfg" | sed -n 's/.*"interface-name":[[:space:]]*"\([^"]*\)".*/\1/p')"
  if mark_routing_ready "$live_cfg" "$r4" "$r6"; then
    if [ -n "$live_if" ]; then
      raw_http PATCH /configs '{"interface-name":""}' >/dev/null
      if [ "$_initial" -ne 1 ]; then
        raw_http DELETE /connections "" >/dev/null
        raw_http POST /cache/dns/flush "" >/dev/null
      fi
    fi
    is_valid_uplink_name "$up_if" && [ -n "$up_ip" ] && printf '%s' "${up_if}|${up_ip}" > "$LAST_UPLINK_FILE" 2>/dev/null
    return 0
  fi
  if is_valid_uplink_name "$up_if" && [ -n "$up_ip" ]; then
    if [ "$live_if" != "$up_if" ]; then
      raw_http PATCH /configs "{\"interface-name\":\"$up_if\"}" >/dev/null
      if [ "$_initial" -ne 1 ]; then
        raw_http DELETE /connections "" >/dev/null
        raw_http POST /cache/dns/flush "" >/dev/null
      fi
    fi
    printf '%s' "${up_if}|${up_ip}" > "$LAST_UPLINK_FILE" 2>/dev/null
  fi
  return 0
}

wait_tun_rules() {
  wt=0
  while [ $wt -lt 30 ]; do
    ip rule show 2>/dev/null | grep -qE 'from all nop|^9010:|^920[1-5]:|1835364215' && return 0
    sleep 0.1
    wt=$((wt+1))
  done
  return 1
}

# ---------- lifecycle commands ----------

retry_failed_providers_bg() {
  (
    sleep 4
    is_running || exit 0
    _failed=$(sed -n 's/.*initial proxy provider \([^ ]*\) error:.*/\1/p' "$LOGF" 2>/dev/null | sort -u)
    [ -n "$_failed" ] || exit 0
    for _fp in $_failed; do
      is_running || exit 0
      raw_http PUT "/providers/proxies/$_fp" "" 15 >/dev/null 2>&1 || true
    done
  ) >/dev/null 2>&1 &
}

start() {
  if is_running; then echo "already running"; return 0; fi
  rm -f "$PIDF" "$SUP_PIDF" "$STOPPING_FILE" "$RUN_DIR/paused"
  stop_netwatch
  refresh_runtime_vars
  cleanup_tether
  cleanup_ipv6
  cleanup_rules
  mkdir -p "$RUN_DIR" "$DIR/logs" "$DATA"

  build_runtime_cfg "$RUN_CFG" || return 1
  validate_runtime_cfg "$RUN_CFG" || return 1
  refresh_runtime_vars
  # Clean custom TUN device name (e.g. utun-mihomo) if it differed from previous config.
  ip link set "$TUN" down 2>/dev/null || true
  ip link del "$TUN" 2>/dev/null || true

  [ -f "$LOGF" ] && mv -f "$LOGF" "$LOGF.old"
  cd "$DATA" || return 1

  # Pre-install pref 8920 -> 9020 BEFORE spawning mihomo so proxy-providers,
  # rule-providers, and DoH DNS queries NEVER hit 9000: lookup 2022 during startup.
  preinstall_self_bypass
  _r4_pre="$(ip rule show 2>/dev/null)"
  _r6_pre="$(ip -6 rule show 2>/dev/null)"

  LAUNCH_CFG="$RUN_CFG"
  # Only pin interface-name at launch if mark-based bypass routing is NOT ready on this kernel.
  if ! { [ $((SELF_MARK_DEC % 65536)) -eq 0 ] && has_self_bypass "$_r4_pre" "" && has_kernel_default_routing "$_r4_pre" "$_r6_pre"; }; then
    init_if="$(default_uplink_iface)"
    if is_valid_uplink_name "$init_if"; then
      {
        printf 'interface-name: "%s"\n' "$init_if"
        grep -v '^interface-name:' "$RUN_CFG"
      } > "$START_CFG" 2>/dev/null
      if [ -s "$START_CFG" ]; then
        chmod 644 "$START_CFG" 2>/dev/null
        LAUNCH_CFG="$START_CFG"
      fi
    fi
  fi

  nohup sh "$0" supervise "$LAUNCH_CFG" >/dev/null 2>&1 &
  echo $! > "$SUP_PIDF"
  _pw=0
  while [ ! -s "$PIDF" ] && [ $_pw -lt 30 ]; do sleep 0.05; _pw=$((_pw+1)); done

  i=0
  while [ $i -lt 100 ]; do
    if grep -q "RESTful API listening" "$LOGF" 2>/dev/null || { [ $((i % 4)) -eq 3 ] && raw_http GET /version "" | grep -q '"version"'; }; then
      wait_tun_rules
      sync_self_bypass
      sync_meow_perapp_rules
      block_tun_ipv6
      pin_uplink 1
      sync_tether
      sync_netprobe "$(default_uplink_iface)" "" ""
      start_netwatch
      retry_failed_providers_bg
      echo "started"
      return 0
    fi
    if ! kill -0 "$(cat "$PIDF" 2>/dev/null)" 2>/dev/null; then
      cleanup_tether
      cleanup_ipv6
      cleanup_rules
      echo "exit early" >&2
      return 1
    fi
    sleep 0.1
    i=$((i+1))
  done
  wait_tun_rules
  sync_self_bypass
  sync_meow_perapp_rules
  block_tun_ipv6
  pin_uplink 1
  sync_tether
  sync_netprobe "$(default_uplink_iface)" "" ""
  start_netwatch
  retry_failed_providers_bg
  echo "started"
  return 0
}

stop() {
  mkdir -p "$RUN_DIR" 2>/dev/null
  : > "$STOPPING_FILE"
  stop_netwatch
  rm -f "$RUN_DIR/paused"
  if [ -f "$PIDF" ]; then
    P=$(cat "$PIDF" 2>/dev/null)
    kill -TERM "$P" 2>/dev/null
    i=0
    while kill -0 "$P" 2>/dev/null && [ $i -lt 40 ]; do sleep 0.1; i=$((i+1)); done
    kill -9 "$P" 2>/dev/null
    rm -f "$PIDF"
  fi
  if [ -f "$SUP_PIDF" ]; then
    kill -TERM "$(cat "$SUP_PIDF" 2>/dev/null)" 2>/dev/null || true
    rm -f "$SUP_PIDF"
  fi
  pkill -TERM -f "$BIN_MIHOMO" 2>/dev/null
  pkill -TERM -f "$BIN_MEOW" 2>/dev/null
  sleep 0.2
  cleanup_tether
  cleanup_ipv6
  cleanup_rules
  rm -f "$STOPPING_FILE"
  echo "stopped"
}

reload_cfg() {
  CAND="$RUN_DIR/runtime.next.yaml"
  build_runtime_cfg "$CAND" || { rm -f "$CAND"; return 1; }
  validate_runtime_cfg "$CAND" || { rm -f "$CAND"; return 1; }

  old_port="$(cfg_port "$RUN_CFG")"
  old_sec="$(cfg_secret "$RUN_CFG")"
  new_port="$(cfg_port "$CAND")"
  new_sec="$(cfg_secret "$CAND")"

  mv -f "$CAND" "$RUN_CFG"
  refresh_runtime_vars

  if ! is_running; then
    echo "validated"
    return 0
  fi

  if [ "$old_port" != "$new_port" ] || [ "$old_sec" != "$new_sec" ]; then
    stop >/dev/null
    sleep 0.4
    start
    return $?
  fi

  _rc_code="$(raw_http_status PUT "/configs?force=true" "{\"path\":\"$RUN_CFG\"}" 25)"
  case "$_rc_code" in
    200|204)
      sync_self_bypass
      sync_meow_perapp_rules
      sync_ipv6
      pin_uplink
      sync_tether
      raw_http DELETE /connections "" >/dev/null
      raw_http POST /cache/dns/flush "" >/dev/null
      retry_failed_providers_bg
      echo "reloaded"
      return 0
      ;;
    *)
      # If hot-reload API call failed (e.g. device lacks curl/nc or controller changed),
      # fall back to clean restart so the new profile/config ALWAYS takes effect.
      stop >/dev/null
      sleep 0.4
      start
      return $?
      ;;
  esac
}

pause_core() {
  is_running || { echo "stopped"; return 1; }
  live_cfg="$(raw_http GET /configs "")"
  cur_mode="$(extract_json_mode "$live_cfg")"
  [ -z "$cur_mode" ] && cur_mode="rule"
  mkdir -p "$RUN_DIR" 2>/dev/null
  printf '%s' "$cur_mode" > "$RUN_DIR/paused"
  raw_http PATCH /configs '{"mode":"direct"}' >/dev/null
  echo "paused"
}

resume_core() {
  is_running || { start; return $?; }
  prev="$(cat "$RUN_DIR/paused" 2>/dev/null | tr -d '\r\n ')"
  rm -f "$RUN_DIR/paused"
  case "$prev" in rule|global|direct) ;; *) prev="rule" ;; esac
  raw_http PATCH /configs "{\"mode\":\"$prev\"}" >/dev/null
  echo "resumed"
}

set_mode() {
  case "$1" in
    rule|global|direct)
      rm -f "$RUN_DIR/paused"
      if is_running; then
        raw_http PATCH /configs "{\"mode\":\"$1\"}" >/dev/null
        _chk_cfg="$(raw_http GET /configs "")"
        _chk_m="$(extract_json_mode "$_chk_cfg")"
        if [ -n "$_chk_m" ] && [ "$_chk_m" != "$1" ]; then
          echo "error: 控制器模式未更新 (当前仍为 $_chk_m)" >&2
          return 1
        elif [ -z "$_chk_m" ]; then
          echo "error: 无法连接 mihomo 控制器 (127.0.0.1:$(cfg_port))" >&2
          return 1
        fi
      fi
      echo "mode=$1"
      ;;
    *) echo "invalid mode: $1" >&2; return 1 ;;
  esac
}

set_engine() {
  _target="$1"
  case "$_target" in
    mihomo|meow) ;;
    *) echo "error: invalid engine: $_target" >&2; return 1 ;;
  esac
  if [ "$_target" = "meow" ] && [ ! -x "$BIN_MEOW" ]; then
    echo "error: 请先下载安装 Meow-rs (Rust) 实验性内核" >&2
    return 1
  fi
  if [ "$_target" = "mihomo" ] && [ ! -x "$BIN_MIHOMO" ]; then
    echo "error: mihomo 内核文件缺失" >&2
    return 1
  fi

  _prev="$(active_engine)"
  _was_running=0
  is_running && _was_running=1
  printf '%s\n' "$_target" > "$ENGINE_FILE"

  CAND="$RUN_DIR/runtime.eng.yaml"
  if ! build_runtime_cfg "$CAND" || ! validate_runtime_cfg "$CAND"; then
    rm -f "$CAND"
    printf '%s\n' "$_prev" > "$ENGINE_FILE"
    echo "error: 配置未通过 $_target 校验，已自动保留 $_prev" >&2
    return 1
  fi
  rm -f "$CAND"

  if [ "$_was_running" -eq 1 ]; then
    stop >/dev/null
    sleep 0.3
    if ! start >/dev/null; then
      printf '%s\n' "$_prev" > "$ENGINE_FILE"
      stop >/dev/null 2>&1 || true
      start >/dev/null 2>&1 || true
      echo "error: $_target 启动失败，已自动回退至 $_prev" >&2
      return 1
    fi
  fi
  echo "engine=$_target"
  return 0
}

install_meow_cmd() {
  mkdir -p "$DIR/bin" "$DIR/logs" "$RUN_DIR" 2>/dev/null
  : > "$MEOW_LOG"
  _log() { printf '[%s] %s\n' "$(date '+%H:%M:%S' 2>/dev/null)" "$1" >> "$MEOW_LOG"; }
  _log "正在查询 meow-rs 最新版本…"
  _tag=""
  if command -v curl >/dev/null 2>&1; then
    _tag="$(curl -fsSL -m 12 "https://api.github.com/repos/meow-rs/meow-rs/releases/latest" 2>/dev/null | sed -n 's/.*"tag_name":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
  elif command -v wget >/dev/null 2>&1; then
    _tag="$(wget -q -T 12 -O - "https://api.github.com/repos/meow-rs/meow-rs/releases/latest" 2>/dev/null | sed -n 's/.*"tag_name":[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)"
  fi
  [ -n "$_tag" ] || _tag="v0.33.3"
  _url="https://github.com/meow-rs/meow-rs/releases/download/${_tag}/meow-${_tag}-aarch64-unknown-linux-musl.tar.gz"
  _tmp="$RUN_DIR/meow_dl"
  rm -rf "$_tmp" && mkdir -p "$_tmp"
  _log "正在下载 meow-rs ${_tag} (~9.4 MB)…"
  _dl_ok=0
  if command -v curl >/dev/null 2>&1; then
    curl -fL --retry 2 -m 180 -o "$_tmp/meow.tar.gz" "$_url" 2>>"$MEOW_LOG" && _dl_ok=1
  elif command -v wget >/dev/null 2>&1; then
    wget -q -T 180 -O "$_tmp/meow.tar.gz" "$_url" 2>>"$MEOW_LOG" && _dl_ok=1
  fi
  if [ "$_dl_ok" -ne 1 ] || [ ! -s "$_tmp/meow.tar.gz" ]; then
    rm -rf "$_tmp"
    _log "failed: 下载失败，请检查网络连接（需访问 GitHub）"
    return 1
  fi
  _log "正在解压并校验二进制…"
  if ! tar -xzf "$_tmp/meow.tar.gz" -C "$_tmp" 2>>"$MEOW_LOG"; then
    rm -rf "$_tmp"
    _log "failed: 解压 tar.gz 失败"
    return 1
  fi
  _found="$(find "$_tmp" -type f -name 'meow' 2>/dev/null | head -n 1)"
  if [ -z "$_found" ] || [ ! -s "$_found" ]; then
    rm -rf "$_tmp"
    _log "failed: 压缩包中未找到 meow 可执行文件"
    return 1
  fi
  chmod 755 "$_found"
  _ver_out="$("$_found" -V 2>&1 || true)"
  if ! printf '%s' "$_ver_out" | grep -qi 'meow'; then
    rm -rf "$_tmp"
    _log "failed: 二进制架构不兼容或校验失败 ($_ver_out)"
    return 1
  fi
  mv -f "$_found" "$BIN_MEOW.new"
  chmod 755 "$BIN_MEOW.new"
  mv -f "$BIN_MEOW.new" "$BIN_MEOW"
  printf '%s' "${_tag#v}" > "$MEOW_VER_FILE"
  rm -rf "$_tmp"
  _log "installed: meow-rs ${_tag} 已就绪"
  return 0
}

# Single ultra-fast status snapshot for WebUI (avoids dozens of su+curl calls).
print_info() {
  running=0
  is_running && running=1
  paused=0
  [ "$running" -eq 1 ] && [ -f "$RUN_DIR/paused" ] && paused=1
  mode="$(sed -n 's/^mode:[[:space:]]*//p' "$CFG" 2>/dev/null | head -n 1 | sed 's/[[:space:]]*#.*$//' | tr -d "\"'\r " | tr 'A-Z' 'a-z')"
  case "$mode" in rule|global|direct) ;; *) mode="rule" ;; esac
  _eng="$(active_engine)"
  if [ "$_eng" = "meow" ]; then
    ver="$(cat "$MEOW_VER_FILE" 2>/dev/null | tr -d '\r\n ')"
  else
    ver="$(cat "$DIR/.version" 2>/dev/null | tr -d '\r\n ')"
  fi
  stack="mixed"
  routing="未运行"
  if [ "$running" -eq 1 ]; then
    live_cfg="$(raw_http GET /configs "")"
    m="$(extract_json_mode "$live_cfg")"
    [ -n "$m" ] && mode="$m"
    [ "$paused" -eq 1 ] && [ "$mode" != "direct" ] && { rm -f "$RUN_DIR/paused"; paused=0; }
    st="$(printf '%s' "$live_cfg" | sed -n 's/.*"stack":[[:space:]]*"\([^"]*\)".*/\1/p')"
    [ -n "$st" ] && stack="$st"
    live_if="$(printf '%s' "$live_cfg" | sed -n 's/.*"interface-name":[[:space:]]*"\([^"]*\)".*/\1/p')"
    r4="$(ip rule show 2>/dev/null)"
    if [ "$_eng" = "meow" ]; then
      routing="Rust TUN (实验性)"
    elif has_self_bypass "$r4" "" && [ -z "$live_if" ]; then
      routing="标记零延迟跟随"
    elif [ -n "$live_if" ]; then
      routing="显式绑定 $live_if"
    else
      routing="已运行"
    fi
  fi
  echo "running=$running"
  echo "paused=$paused"
  echo "mode=$mode"
  echo "engine=$_eng"
  echo "meow_installed=$([ -x "$BIN_MEOW" ] && echo 1 || echo 0)"
  echo "meow_version=$(cat "$MEOW_VER_FILE" 2>/dev/null | tr -d '\r\n ')"
  echo "version=$ver"
  echo "port=$(cfg_port)"
  echo "secret=$(cfg_secret)"
  echo "ext_ui=$(cfg_external_ui "$CFG")"
  echo "ext_ui_name=$(cfg_external_ui_name "$CFG")"
  echo "ext_ui_url=$(cfg_external_ui_url "$CFG")"
  echo "bundled_ui=$([ -f "$DATA/ui/fldash/index.html" ] && echo 1 || echo 0)"
  echo "tun_dev=$TUN"
  echo "tun_stack=$stack"
  echo "routing=$routing"
  echo "tether=$(tether_mode)"
  echo "perapp_mode=$(perapp_mode)"
  echo "perapp_count=$(count_nonempty_lines "$PERAPP_PKGS_FILE")"
  echo "auto_start=$([ -f "$DIR/auto_start" ] && echo 1 || echo 0)"
  echo "val_err=$(head -n 1 "$VAL_LOG" 2>/dev/null | tr -d '\r')"
  echo "has_bak=$([ -s "$CFG.bak" ] && echo 1 || echo 0)"
  profiles_init
  ap_id="$(active_profile_id)"
  ap_meta="$PROFILES_DIR/${ap_id}.meta"
  ap_name="$(meta_get "$ap_meta" name)"
  ap_type="$(meta_get "$ap_meta" type)"
  pcount=0
  for _mf in "$PROFILES_DIR"/*.meta; do
    [ -f "$_mf" ] && pcount=$((pcount+1))
  done
  echo "active_profile_id=$ap_id"
  echo "active_profile_name=${ap_name:-默认配置}"
  echo "active_profile_type=${ap_type:-local}"
  echo "profile_count=$pcount"
  echo "override_count=$(overrides_active_count)"
}

# ---------- multi-profile & subscription management ----------

is_valid_profile_id() {
  case "$1" in
    ""|*/*|*..*|*[!A-Za-z0-9_.-]*) return 1 ;;
    *) return 0 ;;
  esac
}

meta_get() {
  [ -f "$1" ] || return 0
  sed -n "s/^${2}=//p" "$1" 2>/dev/null | head -n 1 | tr -d '\r'
}

clean_line() {
  printf '%s' "$1" | tr '\r\n' '  '
}

meta_write() {
  _id="$1"; _type="$2"; _name="$3"; _url="$4"; _ua="$5"
  _fmode="$6"; _upd="$7"; _uinfo="$8"; _intv="$9"; _err="${10}"
  mkdir -p "$PROFILES_DIR" 2>/dev/null
  _mf="$PROFILES_DIR/${_id}.meta"
  {
    printf 'id=%s\n' "$(clean_line "$_id")"
    printf 'type=%s\n' "$(clean_line "$_type")"
    printf 'name=%s\n' "$(clean_line "$_name")"
    printf 'url=%s\n' "$(clean_line "$_url")"
    printf 'ua=%s\n' "$(clean_line "$_ua")"
    printf 'fetch_mode=%s\n' "$(clean_line "$_fmode")"
    printf 'updated_at=%s\n' "$(clean_line "$_upd")"
    printf 'userinfo=%s\n' "$(clean_line "$_uinfo")"
    printf 'interval=%s\n' "$(clean_line "$_intv")"
    printf 'last_err=%s\n' "$(clean_line "$_err")"
  } > "${_mf}.tmp" && mv -f "${_mf}.tmp" "$_mf"
}

active_profile_id() {
  _aid=$(cat "$ACTIVE_PROFILE_FILE" 2>/dev/null | tr -d '\r\n ')
  if is_valid_profile_id "$_aid" && [ -f "$PROFILES_DIR/${_aid}.meta" ]; then
    echo "$_aid"
    return 0
  fi
  for _mf in "$PROFILES_DIR"/*.meta; do
    if [ -f "$_mf" ]; then
      _first=$(basename "$_mf" .meta)
      echo "$_first"
      return 0
    fi
  done
  echo "default"
}

profiles_init() {
  mkdir -p "$PROFILES_DIR" "$DATA" "$RUN_DIR" "$DIR/logs" 2>/dev/null
  _has_any=0
  for _mf in "$PROFILES_DIR"/*.meta; do
    [ -f "$_mf" ] && { _has_any=1; break; }
  done
  if [ "$_has_any" -eq 0 ]; then
    if [ -s "$CFG" ]; then
      cp -f "$CFG" "$PROFILES_DIR/default.yaml"
    elif [ -s "$DIR/config.example.yaml" ]; then
      cp -f "$DIR/config.example.yaml" "$PROFILES_DIR/default.yaml"
      cp -f "$DIR/config.example.yaml" "$CFG"
    else
      : > "$PROFILES_DIR/default.yaml"
    fi
    meta_write "default" "local" "默认配置" "" "mihomo" "auto" "$(date +%s 2>/dev/null || echo 0)" "" "0" ""
    printf 'default\n' > "$ACTIVE_PROFILE_FILE"
    return 0
  fi
  # If user edited $CFG externally (e.g. via MT Manager / ADB), sync it back to active profile.
  _aid="$(active_profile_id)"
  if [ -s "$CFG" ] && [ -f "$PROFILES_DIR/${_aid}.yaml" ] && [ "$CFG" -nt "$PROFILES_DIR/${_aid}.yaml" ]; then
    cp -f "$CFG" "$PROFILES_DIR/${_aid}.yaml"
  fi
}

profiles_list() {
  profiles_init
  echo "active=$(active_profile_id)"
  for _mf in "$PROFILES_DIR"/*.meta; do
    [ -f "$_mf" ] || continue
    _id="$(meta_get "$_mf" id)"
    [ -n "$_id" ] || _id="$(basename "$_mf" .meta)"
    _yf="$PROFILES_DIR/${_id}.yaml"
    _sz=0
    [ -f "$_yf" ] && _sz=$(wc -c < "$_yf" 2>/dev/null | tr -d ' ')
    echo "---PROFILE---"
    echo "id=$_id"
    echo "type=$(meta_get "$_mf" type)"
    echo "name=$(meta_get "$_mf" name)"
    echo "url=$(meta_get "$_mf" url)"
    echo "ua=$(meta_get "$_mf" ua)"
    echo "fetch_mode=$(meta_get "$_mf" fetch_mode)"
    echo "updated_at=$(meta_get "$_mf" updated_at)"
    echo "userinfo=$(meta_get "$_mf" userinfo)"
    echo "interval=$(meta_get "$_mf" interval)"
    echo "last_err=$(meta_get "$_mf" last_err)"
    echo "size=${_sz:-0}"
  done
}

b64_decode_str() {
  [ -n "$1" ] || return 0
  printf '%s' "$1" | base64 -d 2>/dev/null | tr '\r\n' '  '
}

profile_save_meta() {
  profiles_init
  _id="$1"; _type="$2"; _name_b64="$3"; _url_b64="$4"; _ua_b64="$5"; _fmode="${6:-auto}"; _intv="${7:-0}"
  is_valid_profile_id "$_id" || { echo "error: invalid profile id" >&2; return 1; }
  case "$_type" in local|remote) ;; *) _type="local" ;; esac
  case "$_fmode" in auto|direct|proxy) ;; *) _fmode="auto" ;; esac
  case "$_intv" in ''|*[!0-9]*) _intv="0" ;; esac

  _name="$(b64_decode_str "$_name_b64")"
  [ -n "$_name" ] || _name="$_id"
  _url="$(b64_decode_str "$_url_b64")"
  _ua="$(b64_decode_str "$_ua_b64")"
  [ -n "$_ua" ] || _ua="mihomo"

  _mf="$PROFILES_DIR/${_id}.meta"
  _upd="$(meta_get "$_mf" updated_at)"
  [ -n "$_upd" ] || _upd="$(date +%s 2>/dev/null || echo 0)"
  _uinfo="$(meta_get "$_mf" userinfo)"
  _err="$(meta_get "$_mf" last_err)"

  if [ ! -f "$PROFILES_DIR/${_id}.yaml" ]; then
    if [ "$_type" = "local" ] && [ -s "$DIR/config.example.yaml" ]; then
      cp -f "$DIR/config.example.yaml" "$PROFILES_DIR/${_id}.yaml"
    else
      : > "$PROFILES_DIR/${_id}.yaml"
    fi
  fi

  meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_upd" "$_uinfo" "$_intv" "$_err"
  echo "saved:$_id"
}

cfg_mixed_port() {
  f="${1:-$(active_cfg_file)}"
  p=$(sed -n 's/^mixed-port:[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$f" 2>/dev/null | head -n 1)
  [ -z "$p" ] && p=$(sed -n 's/^port:[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$f" 2>/dev/null | head -n 1)
  echo "$p"
}

profile_update() {
  profiles_init
  _id="$1"
  is_valid_profile_id "$_id" || { echo "error: invalid profile id" >&2; return 1; }
  _mf="$PROFILES_DIR/${_id}.meta"
  [ -f "$_mf" ] || { echo "error: profile not found: $_id" >&2; return 1; }
  _type="$(meta_get "$_mf" type)"
  _name="$(meta_get "$_mf" name)"
  _url="$(meta_get "$_mf" url)"
  _ua="$(meta_get "$_mf" ua)"
  _fmode="$(meta_get "$_mf" fetch_mode)"
  _intv="$(meta_get "$_mf" interval)"
  _old_uinfo="$(meta_get "$_mf" userinfo)"
  _old_upd="$(meta_get "$_mf" updated_at)"
  [ -n "$_ua" ] || _ua="mihomo"
  [ -n "$_fmode" ] || _fmode="auto"

  case "$_url" in
    http://*|https://*) ;;
    *)
      _msg="无效订阅地址（需 http:// 或 https://）"
      meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_old_upd" "$_old_uinfo" "$_intv" "$_msg"
      echo "error: $_msg" >&2
      return 1
      ;;
  esac

  _has_curl=0; command -v curl >/dev/null 2>&1 && _has_curl=1
  _has_wget=0; command -v wget >/dev/null 2>&1 && _has_wget=1
  if [ "$_has_curl" -eq 0 ] && [ "$_has_wget" -eq 0 ]; then
    _msg="系统缺少 curl/wget，无法拉取订阅"
    meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_old_upd" "$_old_uinfo" "$_intv" "$_msg"
    echo "error: $_msg" >&2
    return 1
  fi

  _dl="$RUN_DIR/sub_${_id}.tmp"
  _hdr="$RUN_DIR/sub_${_id}.hdr"
  _cand="$RUN_DIR/sub_${_id}.rt.yaml"
  rm -f "$_dl" "$_hdr" "$_cand"

  _fetch_url() {
    _fu_proxy="$1"
    if [ "$_has_curl" -eq 1 ]; then
      if [ -n "$_fu_proxy" ]; then
        curl -fsSL --max-time 45 -x "$_fu_proxy" -A "$_ua" -D "$_hdr" -o "$_dl" "$_url" 2>/dev/null
      else
        curl -fsSL --max-time 35 -A "$_ua" -D "$_hdr" -o "$_dl" "$_url" 2>/dev/null
      fi
    else
      if [ -n "$_fu_proxy" ]; then
        http_proxy="$_fu_proxy" https_proxy="$_fu_proxy" HTTP_PROXY="$_fu_proxy" HTTPS_PROXY="$_fu_proxy" \
          wget -q -T 45 -U "$_ua" -S -O "$_dl" "$_url" 2>"$_hdr"
      else
        wget -q -T 35 -U "$_ua" -S -O "$_dl" "$_url" 2>"$_hdr"
      fi
    fi
  }

  _mp="$(cfg_mixed_port)"
  _ok=0
  if [ "$_fmode" = "proxy" ]; then
    if [ -n "$_mp" ] && is_running && _fetch_url "http://127.0.0.1:$_mp"; then
      _ok=1
    fi
  elif [ "$_fmode" = "direct" ]; then
    if _fetch_url ""; then
      _ok=1
    fi
  else
    if _fetch_url ""; then
      _ok=1
    elif [ -n "$_mp" ] && is_running && _fetch_url "http://127.0.0.1:$_mp"; then
      _ok=1
    fi
  fi

  if [ "$_ok" -ne 1 ] || [ ! -s "$_dl" ]; then
    rm -f "$_dl" "$_hdr" "$_cand"
    _msg="下载订阅失败（请检查网络、代理模式或链接）"
    meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_old_upd" "$_old_uinfo" "$_intv" "$_msg"
    echo "error: $_msg" >&2
    return 1
  fi

  if head -n 8 "$_dl" 2>/dev/null | grep -qiE '<!doctype html|<html'; then
    rm -f "$_dl" "$_hdr" "$_cand"
    _msg="订阅返回了 HTML 网页而非 YAML 配置（请检查链接或 User-Agent）"
    meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_old_upd" "$_old_uinfo" "$_intv" "$_msg"
    echo "error: $_msg" >&2
    return 1
  fi

  # Support base64-wrapped YAML subscriptions cleanly.
  if ! head -n 30 "$_dl" 2>/dev/null | grep -q ':'; then
    _dec="$RUN_DIR/sub_${_id}.dec"
    if tr -d '\r\n ' < "$_dl" | base64 -d > "$_dec" 2>/dev/null && head -n 40 "$_dec" 2>/dev/null | grep -qE '^(proxies|proxy-groups|rules|port|mixed-port|dns|tun):'; then
      mv -f "$_dec" "$_dl"
    else
      rm -f "$_dec"
    fi
  fi

  # Validate with mihomo -t before replacing existing working YAML.
  if ! build_runtime_cfg "$_cand" "$_dl"; then
    rm -f "$_dl" "$_hdr" "$_cand"
    _msg="生成临时校验配置失败"
    meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_old_upd" "$_old_uinfo" "$_intv" "$_msg"
    echo "error: $_msg" >&2
    return 1
  fi
  if [ -x "$BIN" ]; then
    _verr=$(validate_runtime_cfg "$_cand" 2>&1) || {
      rm -f "$_dl" "$_hdr" "$_cand"
      _msg="校验失败: $(printf '%s' "$_verr" | head -n 1 | cut -c1-120)"
      meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_old_upd" "$_old_uinfo" "$_intv" "$_msg"
      echo "error: $_msg" >&2
      return 1
    }
  fi
  rm -f "$_cand"

  _new_uinfo=$(grep -i '^[[:space:]]*subscription-userinfo:' "$_hdr" 2>/dev/null | tail -n 1 | sed 's/^[^:]*:[[:space:]]*//' | tr -d '\r\n')
  [ -z "$_new_uinfo" ] && _new_uinfo="$_old_uinfo"
  _now="$(date +%s 2>/dev/null || echo 0)"

  if [ -s "$PROFILES_DIR/${_id}.yaml" ]; then
    cp -f "$PROFILES_DIR/${_id}.yaml" "$PROFILES_DIR/${_id}.yaml.bak"
  fi
  mv -f "$_dl" "$PROFILES_DIR/${_id}.yaml"
  chmod 644 "$PROFILES_DIR/${_id}.yaml" 2>/dev/null
  rm -f "$_hdr"

  meta_write "$_id" "$_type" "$_name" "$_url" "$_ua" "$_fmode" "$_now" "$_new_uinfo" "$_intv" ""

  if [ "$(active_profile_id)" = "$_id" ]; then
    if [ -s "$CFG" ]; then cp -f "$CFG" "$CFG.bak"; fi
    cp -f "$PROFILES_DIR/${_id}.yaml" "$CFG"
    if is_running; then
      reload_cfg >/dev/null 2>&1 || true
    fi
  fi
  echo "updated:$_id"
}

profile_update_all() {
  profiles_init
  _ua_ok=0; _ua_fail=0
  for _ua_mf in "$PROFILES_DIR"/*.meta; do
    [ -f "$_ua_mf" ] || continue
    [ "$(meta_get "$_ua_mf" type)" = "remote" ] || continue
    _ua_id="$(meta_get "$_ua_mf" id)"
    if profile_update "$_ua_id" >/dev/null 2>&1; then
      _ua_ok=$((_ua_ok+1))
    else
      _ua_fail=$((_ua_fail+1))
    fi
  done
  echo "updated_all:ok=${_ua_ok},fail=${_ua_fail}"
}

profile_use() {
  profiles_init
  _use_id="$1"
  is_valid_profile_id "$_use_id" || { echo "error: invalid profile id" >&2; return 1; }
  _use_yf="$PROFILES_DIR/${_use_id}.yaml"
  [ -s "$_use_yf" ] || { echo "error: 配置文件为空，请先更新订阅或编辑内容" >&2; return 1; }

  _use_cand="$RUN_DIR/use_${_use_id}.rt.yaml"
  build_runtime_cfg "$_use_cand" "$_use_yf" || { rm -f "$_use_cand"; return 1; }
  if [ -x "$BIN" ]; then
    validate_runtime_cfg "$_use_cand" || { rm -f "$_use_cand"; return 1; }
  fi
  rm -f "$_use_cand"

  if [ -s "$CFG" ]; then cp -f "$CFG" "$CFG.bak"; fi
  cp -f "$_use_yf" "$CFG"
  printf '%s\n' "$_use_id" > "$ACTIVE_PROFILE_FILE"
  if is_running; then
    reload_cfg
  else
    echo "switched:$_use_id"
  fi
}

profile_apply_yaml() {
  profiles_init
  _ap_id="$1"
  is_valid_profile_id "$_ap_id" || { echo "error: invalid profile id" >&2; return 1; }
  _ap_newf="$PROFILES_DIR/${_ap_id}.yaml.new"
  [ -s "$_ap_newf" ] || { echo "error: 配置内容不能为空" >&2; return 1; }

  _ap_cand="$RUN_DIR/edit_${_ap_id}.rt.yaml"
  build_runtime_cfg "$_ap_cand" "$_ap_newf" || { rm -f "$_ap_newf" "$_ap_cand"; return 1; }
  if [ -x "$BIN" ]; then
    validate_runtime_cfg "$_ap_cand" || { rm -f "$_ap_newf" "$_ap_cand"; return 1; }
  fi
  rm -f "$_ap_cand"

  if [ -s "$PROFILES_DIR/${_ap_id}.yaml" ]; then
    cp -f "$PROFILES_DIR/${_ap_id}.yaml" "$PROFILES_DIR/${_ap_id}.yaml.bak"
  fi
  mv -f "$_ap_newf" "$PROFILES_DIR/${_ap_id}.yaml"
  chmod 644 "$PROFILES_DIR/${_ap_id}.yaml" 2>/dev/null

  _ap_mf="$PROFILES_DIR/${_ap_id}.meta"
  if [ -f "$_ap_mf" ]; then
    meta_write "$_ap_id" "$(meta_get "$_ap_mf" type)" "$(meta_get "$_ap_mf" name)" "$(meta_get "$_ap_mf" url)" \
      "$(meta_get "$_ap_mf" ua)" "$(meta_get "$_ap_mf" fetch_mode)" "$(date +%s 2>/dev/null || echo 0)" \
      "$(meta_get "$_ap_mf" userinfo)" "$(meta_get "$_ap_mf" interval)" ""
  fi

  if [ "$(active_profile_id)" = "$_ap_id" ]; then
    if [ -s "$CFG" ]; then cp -f "$CFG" "$CFG.bak"; fi
    cp -f "$PROFILES_DIR/${_ap_id}.yaml" "$CFG"
    if is_running; then
      reload_cfg
      return $?
    fi
  fi
  echo "applied:$_ap_id"
}

profile_delete() {
  profiles_init
  _del_id="$1"
  is_valid_profile_id "$_del_id" || { echo "error: invalid profile id" >&2; return 1; }
  _del_cnt=0
  for _del_mf in "$PROFILES_DIR"/*.meta; do
    [ -f "$_del_mf" ] && _del_cnt=$((_del_cnt+1))
  done
  if [ "$_del_cnt" -le 1 ]; then
    echo "error: 至少保留一个配置文件" >&2
    return 1
  fi
  _del_was_active=0
  [ "$(active_profile_id)" = "$_del_id" ] && _del_was_active=1
  rm -f "$PROFILES_DIR/${_del_id}.meta" "$PROFILES_DIR/${_del_id}.yaml" "$PROFILES_DIR/${_del_id}.yaml.bak"
  if [ "$_del_was_active" -eq 1 ]; then
    _del_next="$(active_profile_id)"
    profile_use "$_del_next" >/dev/null 2>&1 || printf '%s\n' "$_del_next" > "$ACTIVE_PROFILE_FILE"
  fi
  echo "deleted:$_del_id"
}

# List installed packages with UID and user/system flag (pkg|uid|is_user).
# NOTE: Never pass raw multi-line strings to `awk -v` — BusyBox/Android awk rejects
# literal newlines in `-v` assignments. Flatten to space-separated tokens first.
list_apps() {
  user_pkgs_sp=""
  if command -v pm >/dev/null 2>&1; then
    user_pkgs_sp="$(pm list packages -3 2>/dev/null | sed 's/^package://' | tr '\r\n' '  ')"
  fi
  _pkg_file="${PACKAGES_LIST_FILE:-/data/system/packages.list}"
  if [ -r "$_pkg_file" ] && command -v awk >/dev/null 2>&1; then
    awk -v up="$user_pkgs_sp" '
      BEGIN {
        n = split(up, arr, /[[:space:]]+/)
        for (i = 1; i <= n; i++) if (arr[i] != "") isUser[arr[i]] = 1
        hasList = (n > 0 && up ~ /[^[:space:]]/)
      }
      NF >= 2 && $2 ~ /^[0-9]+$/ {
        pkg = $1; uid = $2
        if (pkg in seen) next
        seen[pkg] = 1
        u = hasList ? ((pkg in isUser) ? 1 : 0) : (uid >= 10000 ? 1 : 0)
        print pkg "|" uid "|" u
      }
    ' "$_pkg_file" 2>/dev/null | sort
  elif command -v pm >/dev/null 2>&1; then
    pm list packages -U 2>/dev/null | sed 's/^package://; s/ uid:/|/' | tr -d '\r' |
      while IFS='|' read -r pkg uid; do
        [ -n "$pkg" ] || continue
        u=0
        case " $user_pkgs_sp " in
          *" $pkg "*) u=1 ;;
        esac
        echo "$pkg|$uid|$u"
      done | sort
  fi
}

print_diag() {
  uplink="$(default_uplink_iface)"
  rules="$(ip rule show 2>/dev/null | grep -c 'lookup 2022')"
  routes="$(ip route show table 2022 2>/dev/null | wc -l | tr -d ' ')"
  selfbypass="$(ip rule show 2>/dev/null | grep -q '^8920:' && echo active || echo off)"
  foreign_tun="$(ip -o link show 2>/dev/null | cut -d: -f2 | cut -d@ -f1 | tr -d ' ' | grep -E '^(tun|utun|wg|sing)' | grep -vx 'tunl0' | grep -vx "$TUN" | tr '\n' ',' | sed 's/,$//')"
  tifs="$(tether_ifaces | tr '\n' ',' | sed 's/,$//')"
  ipv6blk="$(ip6tables -C OUTPUT -o "$TUN" -j REJECT --reject-with icmp6-port-unreachable 2>/dev/null && echo active || echo off)"
  logkb="$(( $(wc -c < "$LOGF" 2>/dev/null || echo 0) / 1024 ))"
  echo "内核引擎: $(active_engine) (mihomo: $(cat "$DIR/.version" 2>/dev/null || echo '-') · meow-rs: $([ -x "$BIN_MEOW" ] && cat "$MEOW_VER_FILE" 2>/dev/null || echo '未安装'))"
  echo "运行状态: $(is_running && ([ -f "$RUN_DIR/paused" ] && echo '已暂停' || echo '运行中') || echo '已停止')"
  echo "配置文件: $CFG ($(wc -c < "$CFG" 2>/dev/null | tr -d ' ') B) · runtime: $([ -f "$RUN_CFG" ] && wc -c < "$RUN_CFG" 2>/dev/null | tr -d ' ' || echo 0) B"
  echo "控制器: 127.0.0.1:$(cfg_port) (external-ui: $(cfg_external_ui | sed 's/^$/无/'))"
  echo "TUN 设备: $TUN"
  echo "防回环标记: $SELF_MARK_DEC ($SELF_MARK) · pref 8920: $selfbypass"
  echo "HTTP 客户端: $(command -v curl 2>/dev/null || find_nc_cmd 2>/dev/null || command -v wget 2>/dev/null || echo '无')"
  if is_running; then
    _prov_err=$(grep -E 'initial proxy provider .* error' "$LOGF" 2>/dev/null | tail -n 3 | tr '\n' '; ')
    [ -n "$_prov_err" ] && echo "最近 Provider 异常: $_prov_err"
  fi
  echo "默认出口网卡: ${uplink:-无}"
  echo "网络监听: $(cat "$NETMON_MODE_FILE" 2>/dev/null || echo '未启动')"
  echo "低内存模式: $(ov_get low_memory) · 省电模式: $(ov_get power_save)"
  echo "策略规则数 (table 2022): ${rules:-0} · 路由数: ${routes:-0}"
  echo "分应用模式: $(perapp_mode) ($(count_nonempty_lines "$PERAPP_PKGS_FILE") 个应用)"
  echo "热点共享: $(tether_mode) · 活动共享网卡: ${tifs:-无}"
  echo "IPv6 隧道拦截: $ipv6blk"
  echo "其它 TUN 设备: ${foreign_tun:-无}"
  echo "开机自启: $([ -f "$DIR/auto_start" ] && echo '开启' || echo '关闭')"
  echo "日志大小: ${logkb} KB"
  _val_line="$(head -n 1 "$VAL_LOG" 2>/dev/null | tr -d '\r')"
  echo "最近校验异常: ${_val_line:-正常}"
  echo "ip 命令: $([ -x /system/bin/ip ] && echo '/system/bin/ip (Android)' || command -v ip 2>/dev/null || echo '未找到')"
  if command -v settings >/dev/null 2>&1; then
    echo "系统私人 DNS: $(settings get global private_dns_mode 2>/dev/null || echo '-') ($(settings get global private_dns_specifier 2>/dev/null || echo '-'))"
  fi
  echo "策略规则摘要:"
  ip rule show 2>/dev/null | grep -E '^(0|89[0-9]{2}|90[0-9]{2}|19000|22000|31000|32000):' | head -n 20
}

case "$1" in
  start) start ;;
  stop) stop ;;
  restart) stop; sleep 0.4; start ;;
  toggle)
    if is_running; then
      stop
    else
      start
    fi
    ;;
  pause) pause_core ;;
  resume) resume_core ;;
  reload) reload_cfg ;;
  mode) set_mode "$2" ;;
  check)
    CAND="$RUN_DIR/check.yaml"
    build_runtime_cfg "$CAND" && validate_runtime_cfg "$CAND" && { rm -f "$CAND"; echo "ok"; } || { rm -f "$CAND"; exit 1; }
    ;;
  status)
    if is_running; then
      [ -f "$RUN_DIR/paused" ] && echo "paused" || echo "running"
    else
      echo "stopped"
    fi
    ;;
  info) print_info ;;
  engine) set_engine "$2" ;;
  install_meow) install_meow_cmd ;;
  overrides_get) overrides_get ;;
  overrides_apply) overrides_apply ;;
  perapp_apply) perapp_apply ;;
  profiles_list) profiles_list ;;
  profile_save_meta) profile_save_meta "$2" "$3" "$4" "$5" "$6" "$7" "$8" ;;
  profile_update) profile_update "$2" ;;
  profile_update_all) profile_update_all ;;
  profile_use) profile_use "$2" ;;
  profile_apply_yaml) profile_apply_yaml "$2" ;;
  profile_delete) profile_delete "$2" ;;
  apps) list_apps ;;
  diag) print_diag ;;
  sync_tether) sync_tether; echo "synced" ;;
  sync_ipv6) sync_ipv6; echo "synced" ;;
  sync_self_bypass) sync_self_bypass; echo "synced" ;;
  cleanup) stop_netwatch; cleanup_tether; cleanup_ipv6; cleanup_rules; echo "cleaned" ;;
  netwatch) netwatch_loop ;;
  supervise) supervise_core "$2" ;;
  *)
    echo "usage: $0 {start|stop|restart|toggle|pause|resume|reload|mode <rule|global|direct>|check|status|info|profiles_list|profile_save_meta|profile_update|profile_update_all|profile_use|profile_apply_yaml|profile_delete|apps|diag|sync_tether|sync_ipv6|cleanup}"
    exit 1
    ;;
esac
