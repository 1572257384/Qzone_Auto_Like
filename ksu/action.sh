#!/system/bin/sh
# KernelSU 管理器点「执行」：立即跑一轮
MODDIR=${0%/*}
"$MODDIR/engine.sh" once
