#!/system/bin/sh
PKG=com.dsh.qzoneauto
if /system/bin/pm path "$PKG" >/dev/null 2>&1; then
  /system/bin/am start-foreground-service --user 0 -n "$PKG/.LikeService"
  /system/bin/dumpsys deviceidle whitelist +"$PKG" >/dev/null 2>&1
  echo "已拉起后台服务"
  echo "App 里没点过「开始后台点赞」的话，服务会自己停"
else
  echo "还没安装 $PKG，重启一次让模块自动安装"
fi
