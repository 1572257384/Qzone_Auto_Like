#!/system/bin/sh
# 开机启动守护进程
MODDIR=${0%/*}
DATA=/data/adb/qzoneauto
mkdir -p "$DATA"

i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 180 ]; do
  sleep 5
  i=$((i + 1))
done
sleep 20

chmod 755 "$MODDIR/bin/curl" "$MODDIR/engine.sh" 2>/dev/null

# 没装登录器就装上
if ! /system/bin/pm path com.dsh.qzonelogin >/dev/null 2>&1; then
  /system/bin/pm install -r "$MODDIR/login.apk" >> "$DATA/install.log" 2>&1
fi

if [ -f "$DATA/pid" ]; then
  kill "$(cat "$DATA/pid")" 2>/dev/null
fi
nohup "$MODDIR/engine.sh" daemon >/dev/null 2>&1 &
echo "$(date '+%m-%d %H:%M:%S') service.sh: daemon started" >> "$DATA/run.log"
