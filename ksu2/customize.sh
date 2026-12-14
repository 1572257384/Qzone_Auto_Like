#!/system/bin/sh
MODDIR=${MODPATH:-$(dirname "$0")}
PKG=com.dsh.qzoneauto

ui_print "- 空间秒赞：检查 App"
if /system/bin/pm path "$PKG" >/dev/null 2>&1; then
  ui_print "- App 已安装，重启后由模块接管保活"
else
  ui_print "- 未安装，正在安装 App…"
  OUT=$(/system/bin/pm install -r "$MODDIR/qzone-auto.apk" 2>&1)
  ui_print "- $(printf '%s' "$OUT" | tail -n 1)"
fi
ui_print "- 完成，重启生效"
