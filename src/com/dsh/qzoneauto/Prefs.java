package com.dsh.qzoneauto;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("cfg", Context.MODE_PRIVATE);
    }

    // ---- 开关 ----
    public boolean enabled() { return sp.getBoolean("enabled", false); }
    public void setEnabled(boolean v) { sp.edit().putBoolean("enabled", v).apply(); }

    // ---- 频率与策略 ----
    public int interval() { return sp.getInt("interval", 300); }
    public void setInterval(int v) { sp.edit().putInt("interval", clamp(v, 1, 86400)).apply(); }

    public int maxPerRound() { return sp.getInt("max", 3); }
    public void setMaxPerRound(int v) { sp.edit().putInt("max", clamp(v, 1, 20)).apply(); }

    public boolean jitter() { return sp.getBoolean("jitter", true); }
    public void setJitter(boolean v) { sp.edit().putBoolean("jitter", v).apply(); }

    public boolean wifiOnly() { return sp.getBoolean("wifi", false); }
    public void setWifiOnly(boolean v) { sp.edit().putBoolean("wifi", v).apply(); }

    public boolean bootStart() { return sp.getBoolean("boot", true); }
    public void setBootStart(boolean v) { sp.edit().putBoolean("boot", v).apply(); }

    public boolean showName() { return sp.getBoolean("showname", false); }
    public void setShowName(boolean v) { sp.edit().putBoolean("showname", v).apply(); }

    /** 严格定时：持唤醒锁，Doze 也按点跑（耗电）。 */
    public boolean strict() { return sp.getBoolean("strict", false); }
    public void setStrict(boolean v) { sp.edit().putBoolean("strict", v).apply(); }

    /** 登录已失效，暂停后台。 */
    public boolean needLogin() { return sp.getBoolean("needlogin", false); }
    public void setNeedLogin(boolean v) { sp.edit().putBoolean("needlogin", v).apply(); }

    // ---- 账户（密码用 Keystore 加密） ----
    public String accountUin() { return sp.getString("acc_uin", ""); }

    public String accountPass() {
        try {
            String e = sp.getString("acc_pass", "");
            if (e.isEmpty()) return "";
            return Crypto.decrypt(e);
        } catch (Throwable t) {
            return "";
        }
    }

    public boolean autoLogin() { return sp.getBoolean("acc_auto", false); }
    public void setAutoLogin(boolean v) { sp.edit().putBoolean("acc_auto", v).apply(); }

    /** password 为空时保留原来的密码。 */
    public void saveAccount(String uin, String password, boolean auto) throws Exception {
        // 先验证加密可用，再写
        String enc = password == null ? "" : password;
        SharedPreferences.Editor ed = sp.edit();
        ed.putString("acc_uin", uin == null ? "" : uin.trim());
        ed.putBoolean("acc_auto", auto);
        if (enc != null && !enc.isEmpty()) {
            ed.putString("acc_pass", Crypto.encrypt(enc));
        }
        ed.apply();
    }

    public void clearAccount() {
        sp.edit().remove("acc_uin").remove("acc_pass").remove("acc_auto").apply();
    }

    // ---- 去重 ----
    public Set<String> liked() { return new HashSet<>(sp.getStringSet("liked", new HashSet<String>())); }

    public void addLiked(Collection<String> ids) {
        Set<String> s = liked();
        s.addAll(ids);
        if (s.size() > 3000) {
            List<String> l = new ArrayList<>(s);
            s = new HashSet<>(l.subList(l.size() - 2000, l.size()));
        }
        sp.edit().putStringSet("liked", s).apply();
    }

    public void clearLiked() { sp.edit().remove("liked").apply(); }

    // ---- 点赞记录 ----
    public void addRecord(String uin, String nick, String avatar, String tid, boolean auto) {
        try {
            JSONArray arr = new JSONArray(sp.getString("records", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject old = arr.optJSONObject(i);
                if (old != null && tid.equals(old.optString("tid"))) return;
            }
            JSONObject o = new JSONObject();
            o.put("uin", uin == null ? "" : uin);
            o.put("name", nick == null ? "" : nick);
            o.put("avatar", avatar == null ? "" : avatar);
            o.put("tid", tid == null ? "" : tid);
            o.put("t", System.currentTimeMillis());
            o.put("auto", auto);
            arr.put(o);
            while (arr.length() > 200) arr.remove(0);
            sp.edit().putString("records", arr.toString()).apply();
        } catch (Exception ignore) {
        }
    }

    public List<JSONObject> records() {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString("records", "[]"));
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(o);
            }
        } catch (Exception ignore) {
        }
        return out;
    }

    public void clearRecords() { sp.edit().remove("records").apply(); }

    // ---- 统计 ----
    private String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
    }

    public int today() {
        if (!todayKey().equals(sp.getString("date", ""))) return 0;
        return sp.getInt("today", 0);
    }

    public int total() { return sp.getInt("total", 0); }

    public void bump() {
        String d = todayKey();
        if (!d.equals(sp.getString("date", ""))) {
            sp.edit().putString("date", d).putInt("today", 0).apply();
        }
        sp.edit().putInt("today", today() + 1).putInt("total", total() + 1).apply();
    }

    public void resetStats() {
        sp.edit().putString("date", todayKey()).putInt("today", 0).putInt("total", 0).apply();
    }

    public long lastRun() { return sp.getLong("lastRun", 0); }
    public void setLastRun(long t) { sp.edit().putLong("lastRun", t).apply(); }

    public String log() { return sp.getString("log", ""); }

    /** 追加一条带时间的正常日志，只保留最近若干条。 */
    public void addLog(String entry) {
        sp.edit().putString("log", prepend(sp.getString("log", ""), entry)).apply();
    }

    /** 调试日志（页面状态、JS 桥测试等），与正常日志分开存放。 */
    public String debugLog() { return sp.getString("log_debug", ""); }

    public void addDebug(String entry) {
        sp.edit().putString("log_debug", prepend(sp.getString("log_debug", ""), entry)).apply();
    }

    private static String prepend(String old, String entry) {
        String s = entry + (old.isEmpty() ? "" : "\n----\n" + old);
        if (s.length() > 6000) s = s.substring(0, 6000);
        return s;
    }
    public void setLog(String s) {
        if (s == null) s = "";
        if (s.length() > 20000) s = s.substring(0, 20000);
        sp.edit().putString("log", s).apply();
    }

    public String lastRaw() { return sp.getString("raw", ""); }
    public void setLastRaw(String s) {
        if (s == null) s = "";
        if (s.length() > 20000) s = s.substring(0, 20000);
        sp.edit().putString("raw", s).apply();
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
