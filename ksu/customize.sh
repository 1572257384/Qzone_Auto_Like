#!/system/bin/sh
# 模块安装时执行：检查并安装登录器
MODDIR=${MODPATH:-$(dirname "$0")}
PKG=com.dsh.qzonelogin

ui_print "- 空间秒赞：检查登录器"

if /system/bin/pm path "$PKG" >/dev/null 2>&1; then
  ui_print "- 登录器已安装，跳过"
else
  ui_print "- 检测到未安装，正在安装登录器…"
  OUT=$(/system/bin/pm install -r "$MODDIR/login.apk" 2>&1)
  ui_print "- $(printf '%s' "$OUT" | tail -n 1)"
  if /system/bin/pm path "$PKG" >/dev/null 2>&1; then
    ui_print "- 登录器安装成功"
  else
    ui_print "! 登录器安装失败，可稍后在 WebUI 里点「打开登录器」重试，或手动安装 login.apk"
  fi
fi

ui_print "- 安装完成，重启后生效"
