#!/system/bin/sh
MODDIR=${0%/*}
PKG=com.dsh.qzoneauto
APK="$MODDIR/qzone-auto.apk"
VER="1.0.13"
DATA=/data/adb/qzoneauto
LOG=$DATA/keepalive.log

mkdir -p "$DATA"
log() { echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG"; tail -n 300 "$LOG" > "$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG"; }

i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 180 ]; do
  sleep 5
  i=$((i + 1))
done
sleep 25

# 安装 / 升级
CUR=""
if /system/bin/pm path "$PKG" >/dev/null 2>&1; then
  CUR=$(/system/bin/dumpsys package "$PKG" 2>/dev/null | grep -m1 -o 'versionName=[^ ]*' | cut -d= -f2)
fi
if [ "$CUR" != "$VER" ]; then
  log "install/upgrade: ${CUR:-none} -> $VER"
  /system/bin/pm install -r -d "$APK" >> "$LOG" 2>&1
  sleep 3
fi

# 保活：白名单 + 活跃待机桶
/system/bin/dumpsys deviceidle whitelist +"$PKG" >/dev/null 2>&1
/system/bin/am set-standby-bucket "$PKG" active >/dev/null 2>&1

/system/bin/am start-foreground-service --user 0 -n "$PKG/.LikeService" >> "$LOG" 2>&1
log "service start requested"

# 看门狗：进程没了就重新拉起
mkdir -p "$DATA"
WATCH_PID=$DATA/watch.pid
if [ -f "$WATCH_PID" ]; then
  kill "$(cat "$WATCH_PID" 2>/dev/null)" 2>/dev/null
fi
(
  while true; do
    sleep 240
    if ! pidof "$PKG" >/dev/null 2>&1; then
      log "process gone, restarting"
      /system/bin/dumpsys deviceidle whitelist +"$PKG" >/dev/null 2>&1
      /system/bin/am start-foreground-service --user 0 -n "$PKG/.LikeService" >/dev/null 2>&1
    fi
  done
) &
echo $! > "$WATCH_PID"
log "watchdog started pid=$(cat "$WATCH_PID")"
