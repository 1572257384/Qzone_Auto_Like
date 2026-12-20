package com.dsh.qzoneauto;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** 多账户存储：账号、加密密码、验证状态。 */
public class Accounts {

    private final SharedPreferences sp;

    public Accounts(Context c) {
        sp = c.getSharedPreferences("accounts", Context.MODE_PRIVATE);
    }

    public JSONArray list() {
        try {
            return new JSONArray(sp.getString("list", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private void saveList(JSONArray a) {
        sp.edit().putString("list", a.toString()).apply();
    }

    public JSONObject find(String uin) {
        JSONArray a = list();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && uin != null && uin.equals(o.optString("uin"))) return o;
        }
        return null;
    }

    public boolean has(String uin) {
        return find(uin) != null;
    }

    public int count() {
        return list().length();
    }

    /** 添加或更新；password 为空表示保留原密码。 */
    public void save(String uin, String password) throws Exception {
        JSONArray a = list();
        JSONObject item = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && uin.equals(o.optString("uin"))) {
                item = o;
                break;
            }
        }
        if (item == null) {
            item = new JSONObject();
            item.put("uin", uin);
            item.put("status", "unknown");
            item.put("time", 0);
            a.put(item);
        }
        if (password != null && !password.isEmpty()) {
            item.put("pass", Crypto.encrypt(password));
            item.put("status", "unknown");
        }
        saveList(a);
    }

    public String password(String uin) {
        JSONObject o = find(uin);
        if (o == null) return "";
        try {
            String e = o.optString("pass", "");
            if (e.isEmpty()) return "";
            return Crypto.decrypt(e);
        } catch (Throwable t) {
            return "";
        }
    }

    public void setStatus(String uin, String status) {
        JSONArray a = list();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && uin.equals(o.optString("uin"))) {
                try {
                    o.put("status", status);
                    o.put("time", System.currentTimeMillis());
                } catch (Exception ignore) {
                }
            }
        }
        saveList(a);
    }

    public void remove(String uin) {
        JSONArray a = list();
        JSONArray b = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || !uin.equals(o.optString("uin"))) b.put(o);
        }
        saveList(b);
        if (uin.equals(current())) sp.edit().remove("current").apply();
    }

    public String current() {
        return sp.getString("current", "");
    }

    public void setCurrent(String uin) {
        sp.edit().putString("current", uin == null ? "" : uin).apply();
    }

    public static String statusLabel(String s) {
        if ("ok".equals(s)) return "正常";
        if ("wrong".equals(s)) return "账号或密码错误";
        if ("verify".equals(s)) return "需要手动验证";
        if ("timeout".equals(s)) return "登录超时";
        if ("pending".equals(s)) return "验证中…";
        return "待验证";
    }
}
