package com.dsh.qzoneauto;

import android.webkit.CookieManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 复用 WebView 里已登录 QQ 空间的 cookie，轮询好友动态并点赞。
 *
 * 两个关键点（参考社区逆向实现）：
 *   1. g_tk 必须用 p_skey 计算，且哈希初值是 5381；
 *   2. feeds3_html_more 返回的是「JSONP 包里塞 HTML」，动态要从 HTML 的
 *      name="feed_data" 节点里解析。
 */
public class QzoneClient {

    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/121.0.0.0 Safari/537.36";

    public String cookie;
    public String skey;
    public String pskey;
    public String uin;
    public long gtk;
    public String lastRaw = "";
    public String lastCode = "";
    public String lastMsg = "";
    /** 本次是否因登录失效失败（用于暂停后台并提示）。 */
    public boolean authFailed = false;

    /** 从 WebView 的 cookie 里恢复登录态。 */
    public boolean loadSession() {
        try {
            CookieManager cm = CookieManager.getInstance();
            String c = cm.getCookie("https://user.qzone.qq.com");
            if (c == null || !c.contains("skey=")) c = cm.getCookie("https://qzone.qq.com");
            if (c == null || !c.contains("skey=")) c = cm.getCookie("https://qq.com");
            if (c == null || !c.contains("skey=")) return false;
            cookie = c;

            skey = decode(get(c, "skey"));
            pskey = decode(get(c, "p_skey"));
            String u = get(c, "uin");
            if (u == null) u = get(c, "p_uin");
            if (u == null) return false;
            if (u.startsWith("o")) u = u.substring(1);
            uin = u;

            String source = (pskey != null && !pskey.isEmpty()) ? pskey : skey;
            if (source == null || source.isEmpty()) return false;
            gtk = calcGtk(source);
            return pskey != null && !pskey.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 拉一次好友动态。 */
    public List<JSONObject> feeds() throws Exception {
        String url = "https://user.qzone.qq.com/proxy/domain/ic2.qzone.qq.com/cgi-bin/feeds/feeds3_html_more"
                + "?uin=" + uin
                + "&scope=0&view=1&daylist=&uinlist=&gid=&flag=1&filter=all&applist=all"
                + "&refresh=1&aisortEndTime=0&aisortOffset=0&getAisort=0&aisortBeginTime=0"
                + "&pagenum=1&firstGetGroup=0&icServerTime=0&mixnocache=0&scene=0"
                + "&begintime=0&dayspac=5&sidomain=qzonestyle.gtimg.cn&useutf8=1"
                + "&outputhtmlfeed=1"
                + "&rd=" + Math.random() + "&usertime=" + System.currentTimeMillis()
                + "&windowId=" + Math.random()
                + "&g_tk=" + gtk + "&format=json&count=20&callback=_cb";

        String raw = http(url, null);
        lastRaw = raw;
        if (raw == null || raw.trim().isEmpty()) return new ArrayList<>();

        JSONObject root = new JSONObject(unwrap(raw));
        lastCode = root.optString("code", "");
        lastMsg = root.optString("message", "");
        JSONObject data = root.optJSONObject("data");
        JSONArray arr = data == null ? null : data.optJSONArray("data");

        List<JSONObject> out = new ArrayList<>();
        Map<String, String> nicks = new HashMap<>();
        Map<String, String> avatars = new HashMap<>();
        Map<String, String> uins = new HashMap<>();
        if (arr == null) return out;

        StringBuilder html = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null) continue;
            String key = it.optString("key");
            if (!key.isEmpty()) {
                if (it.has("nickname")) nicks.put(key, it.optString("nickname"));
                if (it.has("logimg")) avatars.put(key, it.optString("logimg"));
                if (it.has("uin")) uins.put(key, it.optString("uin"));
            }
            String h = it.optString("html", "");
            if (!h.isEmpty()) {
                html.append(unescapeJs(h));
            } else if (it.has("unikey")) {
                out.add(it);
            }
        }
        if (out.isEmpty()) {
            out = parseFeedsHtml(html.toString());
            if (out.isEmpty() && raw != null) {
                // 兜底：直接从原始响应里抓 HTML 片段
                out = parseFeedsHtml(unescapeJs(raw));
            }
        }
        for (JSONObject f : out) {
            String fid = f.optString("fid");
            if (nicks.containsKey(fid)) f.put("nickname", nicks.get(fid));
            if (avatars.containsKey(fid)) f.put("avatar", avatars.get(fid));
            if (uins.containsKey(fid)) f.put("uin", uins.get(fid));
        }
        return out;
    }

    /** 从 feeds3 的 HTML 里解析出每条动态的点赞参数。 */
    private List<JSONObject> parseFeedsHtml(String html) {
        List<JSONObject> out = new ArrayList<>();
        if (html.isEmpty()) return out;

        // id="feed_<opuin>_<appid>_<typeid>_<time>_..."
        Pattern blockPat = Pattern.compile("id=\"feed_(\\d+)_(\\d+)_(\\d+)_(\\d+)_\\d+_\\d+\"");
        Matcher bm = blockPat.matcher(html);
        List<Integer> blockPos = new ArrayList<>();
        List<String[]> blockInfo = new ArrayList<>();
        while (bm.find()) {
            blockPos.add(bm.start());
            blockInfo.add(new String[]{bm.group(2), bm.group(3)});
        }

        Pattern fdPat = Pattern.compile("name=\"feed_data\"\\s*([^>]*)>");
        Matcher m = fdPat.matcher(html);
        List<Integer> starts = new ArrayList<>();
        List<String> attrsList = new ArrayList<>();
        while (m.find()) {
            starts.add(m.start());
            attrsList.add(m.group(1));
        }

        Set<String> seen = new HashSet<>();
        for (int idx = 0; idx < starts.size(); idx++) {
            int start = starts.get(idx);
            int end = idx + 1 < starts.size() ? starts.get(idx + 1) : html.length();
            String attrs = attrsList.get(idx);
            String seg = html.substring(start, Math.min(end, start + 12000));

            String tid = attr(attrs, "tid");
            if (tid.isEmpty()) tid = attr(attrs, "origtid");
            String ouin = attr(attrs, "uin");
            String abstime = attr(attrs, "abstime");
            if (tid.isEmpty() || "advertisement_app".equals(tid)) continue;
            if (ouin.isEmpty() || "0".equals(ouin)) continue;
            if (!seen.add(tid)) continue;

            String appid = "311";
            String typeid = "0";
            int best = -1;
            int bestPos = -1;
            for (int i = 0; i < blockPos.size(); i++) {
                int p = blockPos.get(i);
                if (p < start && p > bestPos) {
                    bestPos = p;
                    best = i;
                }
            }
            if (best >= 0) {
                appid = blockInfo.get(best)[0];
                typeid = blockInfo.get(best)[1];
            }

            // 真正的点赞参数在条目里的点赞按钮上：data-unikey / data-curkey / data-islike
            String unikey = attr(seg, "unikey");
            String curkey = attr(seg, "curkey");
            String islike = attr(seg, "islike");
            if (unikey.isEmpty()) unikey = "http://user.qzone.qq.com/" + ouin + "/mood/" + tid;
            if (curkey.isEmpty()) curkey = unikey;

            try {
                JSONObject f = new JSONObject();
                f.put("fid", tid);
                f.put("unikey", unikey);
                f.put("curkey", curkey);
                f.put("appid", appid);
                f.put("typeid", typeid);
                f.put("abstime", abstime);
                f.put("uin", ouin);
                f.put("isliked", "1".equals(islike));
                out.add(f);
            } catch (Exception ignore) {
            }
        }
        return out;
    }

    /** 给一条动态点赞。 */
    public String like(JSONObject f) throws Exception {
        String url = "https://user.qzone.qq.com/proxy/domain/w.qzone.qq.com/cgi-bin/likes/internal_dolike_app"
                + "?g_tk=" + gtk;
        String body = "qzreferrer=" + enc("https://user.qzone.qq.com/" + uin)
                + "&opuin=" + enc(uin)
                + "&unikey=" + enc(f.optString("unikey"))
                + "&curkey=" + enc(f.optString("curkey"))
                + "&appid=" + enc(f.optString("appid", "311"))
                + "&typeid=" + enc(f.optString("typeid", "0"))
                + "&fid=" + enc(f.optString("fid"))
                + "&from=1"
                + "&active=0"
                + "&fupdate=1"
                + "&abstime=" + enc(f.optString("abstime"))
                + "&format=json";
        return http(url, body);
    }

    /** 跑一轮：拉动态、跳过已赞、点赞最多 maxLike 条。 */
    public String checkOnce(Prefs p, int maxLike) {
        authFailed = false;
        if (!loadSession()) {
            authFailed = true;
            return "未登录：请先点「登录 QQ 空间」";
        }
        StringBuilder sb = new StringBuilder();
        try {
            List<JSONObject> list = feeds();
            p.setLastRaw(lastRaw);
            sb.append("拉取 ").append(list.size()).append(" 条动态\n");
            if (list.isEmpty() && (!lastCode.isEmpty() || !lastMsg.isEmpty())) {
                sb.append("code=").append(lastCode).append(" msg=").append(lastMsg).append("\n");
            }
            if (list.isEmpty() && isAuthCode(lastCode)) {
                authFailed = true;
            }
            if (list.isEmpty() && !lastRaw.isEmpty()) {
                sb.append("raw=").append(shorten(lastRaw, 600)).append("\n");
            }

            Set<String> liked = p.liked();
            int done = 0;
            int skipped = 0;
            int lim = Math.max(1, maxLike);
            for (JSONObject f : list) {
                if (done >= lim) break;
                String k = keyOf(f);
                if (k.isEmpty() || liked.contains(k) || f.optBoolean("isliked", false)) {
                    // 已赞的也进记录，方便在「记录」页看到点过赞的人
                    p.addRecord(f.optString("uin"), nick(f), f.optString("avatar"),
                            f.optString("fid"), false);
                    skipped++;
                    continue;
                }

                String r = like(f);
                boolean ok = isOk(r);
                if (ok) {
                    p.bump();
                    p.addLiked(Collections.singletonList(k));
                    p.addRecord(f.optString("uin"), nick(f), f.optString("avatar"), f.optString("fid"), true);
                    done++;
                    sb.append("已赞 ").append(nick(f)).append("\n");
                } else {
                    if (isAuthResp(r)) authFailed = true;
                    sb.append("点赞失败：").append(shorten(r, 160)).append("\n");
                    break;
                }
                Thread.sleep(1200 + new Random().nextInt(2500));
            }
            sb.append("跳过 ").append(skipped).append(" 条（已赞/已是点赞状态）\n");
            sb.append("本轮点赞 ").append(done).append(" 条");
        } catch (Throwable t) {
            sb.append("异常：").append(t.getClass().getSimpleName())
              .append(" ").append(String.valueOf(t.getMessage()));
        }
        return sb.toString();
    }

    // ---------------- 内部工具 ----------------

    private static String attr(String attrs, String name) {
        Matcher m = Pattern.compile("data-" + name + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }

    private static String pad10(String s) {
        if (s == null) s = "";
        while (s.length() < 10) s = "0" + s;
        return s;
    }

    private static String get(String cookie, String key) {
        for (String part : cookie.split(";")) {
            String t = part.trim();
            if (t.startsWith(key + "=")) return t.substring(key.length() + 1);
        }
        return null;
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    /** QQ 空间的 g_tk：DJB 风格哈希，初值 5381，输入是 p_skey。 */
    public static long calcGtk(String s) {
        long h = 5381;
        for (int i = 0; i < s.length(); i++) {
            h += (h << 5) + s.charAt(i);
        }
        return h & 0x7fffffff;
    }

    private static String unwrap(String s) {
        s = s.trim();
        int i = s.indexOf('(');
        if (i > 0 && s.startsWith("_")) {
            s = s.substring(i + 1);
            int j = s.lastIndexOf(')');
            if (j > 0) s = s.substring(0, j);
        }
        return s;
    }

    private static String unescapeJs(String s) {
        // \x22 \x3C \x26 \/ 之类
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 3 < s.length() && (s.charAt(i + 1) == 'x' || s.charAt(i + 1) == 'X')) {
                try {
                    int v = Integer.parseInt(s.substring(i + 2, i + 4), 16);
                    out.append((char) v);
                    i += 3;
                    continue;
                } catch (Exception ignore) {
                }
            }
            if (ch == '\\' && i + 1 < s.length() && s.charAt(i + 1) == '"') {
                out.append('"');
                i += 1;
                continue;
            }
            if (ch == '\\' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                out.append('/');
                i += 1;
                continue;
            }
            out.append(ch);
        }
        return out.toString();
    }

    private static String keyOf(JSONObject f) {
        String tid = f.optString("fid");
        if (!tid.isEmpty()) return "v2:" + tid;
        String unikey = f.optString("unikey");
        if (!unikey.isEmpty()) return unikey;
        String fid = f.optString("fid");
        if (!fid.isEmpty()) return fid + "#" + f.optString("abstime");
        return "";
    }

    private static String nick(JSONObject f) {
        String n = f.optString("nickname");
        if (n.isEmpty()) n = f.optString("name");
        if (n.isEmpty()) n = f.optString("uin");
        return n.isEmpty() ? "好友" : n;
    }

    private static boolean isAuthCode(String c) {
        if (c == null) return false;
        c = c.trim();
        return "-3".equals(c) || "-100".equals(c) || "-3000".equals(c)
                || "-10001".equals(c) || "-10006".equals(c);
    }

    private static boolean isAuthResp(String r) {
        try {
            JSONObject o = new JSONObject(unwrap(r));
            return isAuthCode(String.valueOf(o.optLong("code", 0)));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isOk(String r) {
        if (r == null) return false;
        try {
            JSONObject o = new JSONObject(unwrap(r));
            return o.optInt("ret", -1) == 0 || o.optInt("code", -1) == 0;
        } catch (Exception e) {
            return r.contains("\"ret\":0") || r.contains("\"code\":0");
        }
    }

    private static String shorten(String s, int n) {
        if (s == null) return "";
        s = s.replace("\n", " ");
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    private String http(String url, String postBody) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Cookie", cookie);
        c.setRequestProperty("Referer", "https://user.qzone.qq.com/" + uin);
        c.setRequestProperty("Accept", "*/*");
        c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");

        if (postBody != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            byte[] b = postBody.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(b.length);
            OutputStream os = c.getOutputStream();
            os.write(b);
            os.close();
        }

        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
