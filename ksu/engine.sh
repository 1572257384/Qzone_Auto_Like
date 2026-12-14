#!/system/bin/sh
# 空间秒赞引擎（不依赖 App）
# 用法：
#   engine.sh daemon              后台循环
#   engine.sh once                立即跑一轮
#   engine.sh set <key> <value>   改配置
#   engine.sh cookies <uin> <skey> <p_skey>
#   engine.sh status              输出状态

MODDIR=$(dirname "$0")
DATA=/data/adb/qzoneauto
CONF=$DATA/config
STATS=$DATA/stats
RECS=$DATA/records.tsv
LIKED=$DATA/liked.txt
LOG=$DATA/run.log
PIDF=$DATA/pid
CURL="$MODDIR/bin/curl"
CA="$MODDIR/cacert.pem"
UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Safari/537.36"

mkdir -p "$DATA"
[ -f "$CONF" ] || : > "$CONF"
[ -f "$STATS" ] || : > "$STATS"
[ -f "$RECS" ] || : > "$RECS"
[ -f "$LIKED" ] || : > "$LIKED"
[ -f "$LOG" ] || : > "$LOG"

# ---------- 配置 ----------
cfg() {
  grep -m1 "^$1=" "$CONF" 2>/dev/null | cut -d= -f2-
}

setcfg() {
  k=$1
  v=$2
  grep -v "^$k=" "$CONF" > "$CONF.tmp" 2>/dev/null
  printf '%s=%s\n' "$k" "$v" >> "$CONF.tmp"
  mv "$CONF.tmp" "$CONF"
}

stat() {
  grep -m1 "^$1=" "$STATS" 2>/dev/null | cut -d= -f2-
}

setstat() {
  k=$1
  v=$2
  grep -v "^$k=" "$STATS" > "$STATS.tmp" 2>/dev/null
  printf '%s=%s\n' "$k" "$v" >> "$STATS.tmp"
  mv "$STATS.tmp" "$STATS"
}

log() {
  echo "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG"
  tail -n 300 "$LOG" > "$LOG.tmp" 2>/dev/null && mv "$LOG.tmp" "$LOG"
}

gtk_of() {
  printf '%s' "$1" | awk '
    BEGIN { for (i = 32; i < 127; i++) O[sprintf("%c", i)] = i }
    {
      h = 5381
      for (i = 1; i <= length($0); i++) {
        c = substr($0, i, 1)
        o = O[c]
        if (o == "") continue
        h = (33 * h + o) % 2147483648
      }
      printf "%d", h
    }'
}

COOKIEFILE=/storage/emulated/0/Android/data/com.dsh.qzonelogin/files/cookie.txt

import_cookie() {
  [ -f "$COOKIEFILE" ] || return 0
  iu=$(grep -m1 '^uin=' "$COOKIEFILE" 2>/dev/null | cut -d= -f2-)
  is=$(grep -m1 '^skey=' "$COOKIEFILE" 2>/dev/null | cut -d= -f2-)
  ip=$(grep -m1 '^p_skey=' "$COOKIEFILE" 2>/dev/null | cut -d= -f2-)
  if [ -n "$iu" ] && [ -n "$ip" ]; then
    setcfg uin "$iu"
    setcfg skey "$is"
    setcfg pskey "$ip"
    setcfg gtk "$(gtk_of "$ip")"
    log "已从登录器导入 cookie（$iu）"
    echo "已导入 cookie"
  fi
  rm -f "$COOKIEFILE" 2>/dev/null
}

add_record() {
  ruin=$1; rname=$2; rav=$3; rtid=$4; rauto=$5
  [ -z "$rtid" ] && return
  if awk -F'\t' -v t="$rtid" '$4 == t { found = 1 } END { exit !found }' "$RECS"; then
    return
  fi
  printf '%s\t%s\t%s\t%s\t%s\t%s\n' \
    "$ruin" "$rname" "$rav" "$rtid" "$(date +%s)" "$rauto" >> "$RECS"
  tail -n 300 "$RECS" > "$RECS.tmp" && mv "$RECS.tmp" "$RECS"
}

bump() {
  d=$(date +%Y-%m-%d)
  [ "$(stat date)" != "$d" ] && { setstat date "$d"; setstat today 0; }
  t=$(stat today); [ -z "$t" ] && t=0
  a=$(stat total); [ -z "$a" ] && a=0
  setstat today $((t + 1))
  setstat total $((a + 1))
}

# ---------- 核心 ----------
run_once() {
  import_cookie
  uin=$(cfg uin)
  skey=$(cfg skey)
  pskey=$(cfg pskey)
  gtk=$(cfg gtk)

  if [ -z "$uin" ] || [ -z "$pskey" ]; then
    log "未配置 cookie"
    echo "未配置 cookie"
    return 1
  fi
  if [ -z "$gtk" ]; then
    gtk=$(gtk_of "$pskey")
    setcfg gtk "$gtk"
  fi

  now=$(date +%s)
  URL="https://user.qzone.qq.com/proxy/domain/ic2.qzone.qq.com/cgi-bin/feeds/feeds3_html_more"
  URL="$URL?uin=$uin&scope=0&view=1&daylist=&uinlist=&gid=&flag=1&filter=all&applist=all"
  URL="$URL&refresh=1&aisortEndTime=0&aisortOffset=0&getAisort=0&aisortBeginTime=0"
  URL="$URL&pagenum=1&firstGetGroup=0&icServerTime=0&mixnocache=0&scene=0&begintime=0&dayspac=5"
  URL="$URL&sidomain=qzonestyle.gtimg.cn&useutf8=1&outputhtmlfeed=1&rd=$now&usertime=$now"
  URL="$URL&windowId=$now&g_tk=$gtk&format=json&count=20&callback=_cb"

  RAW=$("$CURL" -s --max-time 25 --cacert "$CA" -A "$UA" \
    -H "Referer: https://user.qzone.qq.com/$uin" \
    -H "Cookie: uin=o$uin; p_uin=o$uin; skey=$skey; p_skey=$pskey" \
    "$URL")

  if [ -z "$RAW" ]; then
    log "拉取失败：空响应"
    echo "拉取失败：空响应"
    return 1
  fi

  CLEAN=$DATA/clean.tmp
  printf '%s' "$RAW" | sed -e 's/\\x22/"/g' -e 's/\\x3C/</g' -e 's/\\x3E/>/g' -e 's|\\/|/|g' > "$CLEAN"

  awk '
    function grab(s, k,   t) {
      if (match(s, "data-" k "=\"[^\"]*\"")) {
        t = substr(s, RSTART, RLENGTH)
        sub(/^data-[a-z_]+="/, "", t)
        sub(/"$/, "", t)
        return t
      }
      return ""
    }
    BEGIN { RS = "id=\"feed_" }
    NR == 1 { next }
    {
      if (!match($0, /^[0-9]+_[0-9]+_[0-9]+_[0-9]+_/)) next
      head = substr($0, 1, RLENGTH - 1)
      split(head, a, "_")
      appid = a[2]; typeid = a[3]
      tid = grab($0, "tid")
      if (tid == "") tid = grab($0, "origtid")
      if (tid == "") next
      islike = grab($0, "islike")
      unikey = grab($0, "unikey")
      curkey = grab($0, "curkey")
      nick = ""
      if (match($0, /class="f-name[^"]*"[^>]*>[^<]*/)) {
        nick = substr($0, RSTART, RLENGTH)
        sub(/.*>/, "", nick)
      }
      av = ""
      if (match($0, /src="https?:\/\/qlogo[^"]*"/)) {
        av = substr($0, RSTART, RLENGTH)
        sub(/^src="/, "", av)
        sub(/"$/, "", av)
      }
      printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", a[1], appid, typeid, a[4], tid, islike, unikey, curkey, nick, av
    }' "$CLEAN" > "$DATA/feeds.tmp"

  total=$(wc -l < "$DATA/feeds.tmp" | tr -d ' ')
  log "拉取 $total 条动态"

  max=$(cfg max)
  [ -z "$max" ] && max=3
  done_n=0
  skipped=0

  TAB=$(printf '\t')
  while IFS="$TAB" read -r fuin appid typeid abstime tid islike unikey curkey nick av; do
    [ -z "$tid" ] && continue
    [ "$done_n" -ge "$max" ] && break

    if [ "$islike" = "1" ] || grep -qxF "$tid" "$LIKED"; then
      add_record "$fuin" "${nick:-$fuin}" "${av:-https://qlogo4.store.qq.com/qzone/$fuin/$fuin/50}" "$tid" 0
      skipped=$((skipped + 1))
      continue
    fi

    [ -z "$unikey" ] && unikey="http://user.qzone.qq.com/$fuin/mood/$tid"
    [ -z "$curkey" ] && curkey="$unikey"

    RESP=$("$CURL" -s --max-time 25 --cacert "$CA" -A "$UA" \
      -H "Referer: https://user.qzone.qq.com/$uin" \
      -H "Cookie: uin=o$uin; p_uin=o$uin; skey=$skey; p_skey=$pskey" \
      --data-urlencode "qzreferrer=https://user.qzone.qq.com/$uin" \
      --data-urlencode "opuin=$uin" \
      --data-urlencode "unikey=$unikey" \
      --data-urlencode "curkey=$curkey" \
      -d "appid=$appid&typeid=$typeid&from=1&active=0&fupdate=1&format=json" \
      --data-urlencode "fid=$tid" \
      --data-urlencode "abstime=$abstime" \
      "https://user.qzone.qq.com/proxy/domain/w.qzone.qq.com/cgi-bin/likes/internal_dolike_app?g_tk=$gtk")

    if printf '%s' "$RESP" | grep -qE '"ret":[[:space:]]*0|"code":[[:space:]]*0'; then
      echo "$tid" >> "$LIKED"
      add_record "$fuin" "${nick:-$fuin}" "${av:-https://qlogo4.store.qq.com/qzone/$fuin/$fuin/50}" "$tid" 1
      bump
      done_n=$((done_n + 1))
      log "已赞 ${nick:-$fuin}（$fuin）"
      sleep 2
    else
      log "点赞失败：$(printf '%s' "$RESP" | head -c 160)"
      break
    fi
  done < "$DATA/feeds.tmp"

  msg="拉取 $total 条，跳过 $skipped 条，本轮点赞 $done_n 条"
  log "$msg"
  echo "$msg"
  rm -f "$CLEAN" "$DATA/feeds.tmp"
}

daemon() {
  if [ -f "$PIDF" ]; then
    old=$(cat "$PIDF" 2>/dev/null)
    [ -n "$old" ] && kill "$old" 2>/dev/null
  fi
  echo $$ > "$PIDF"
  log "守护进程启动 pid=$$"
  while true; do
    if [ "$(cfg enabled)" = "1" ]; then
      run_once >/dev/null 2>&1
    fi
    iv=$(cfg interval)
    [ -z "$iv" ] && iv=300
    [ "$iv" -lt 5 ] && iv=5
    jit=$((iv / 4))
    if [ "$jit" -gt 0 ] && [ "$(cfg jitter)" != "0" ]; then
      r=$(awk -v j="$jit" 'BEGIN { srand(); printf "%d", int(rand() * (2 * j + 1)) - j }')
      iv=$((iv + r))
    fi
    [ "$iv" -lt 5 ] && iv=5
    sleep "$iv"
  done
}

case "$1" in
  daemon) daemon ;;
  once)
    log "手动执行一轮"
    run_once
    ;;
  set)
    setcfg "$2" "$3"
    echo "ok"
    ;;
  cookies)
    uin=$2
    skey=$3
    pskey=$4
    [ -z "$uin" ] || [ -z "$pskey" ] && { echo "参数不足"; exit 1; }
    case "$uin" in o*) uin=${uin#o} ;; esac
    setcfg uin "$uin"
    setcfg skey "$skey"
    setcfg pskey "$pskey"
    setcfg gtk "$(gtk_of "$pskey")"
    echo "ok"
    ;;
  start)
    setcfg enabled 1
    pid=$(cat "$PIDF" 2>/dev/null)
    if [ -z "$pid" ] || ! kill -0 "$pid" 2>/dev/null; then
      nohup "$MODDIR/engine.sh" daemon >/dev/null 2>&1 &
    fi
    echo "ok"
    ;;
  stop)
    setcfg enabled 0
    echo "ok"
    ;;
  status)
    echo "uin=$(cfg uin)"
    echo "enabled=$(cfg enabled)"
    echo "interval=$(cfg interval)"
    echo "max=$(cfg max)"
    echo "today=$(stat today)"
    echo "total=$(stat total)"
    echo "pid=$(cat "$PIDF" 2>/dev/null)"
    ;;
  *)
    echo "usage: engine.sh {daemon|once|set|status}"
    ;;
esac
