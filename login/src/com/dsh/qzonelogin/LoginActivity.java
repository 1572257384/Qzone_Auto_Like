package com.dsh.qzonelogin;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * 只做一件事：登录 QQ 空间，把 uin / skey / p_skey 写进
 * /sdcard/Android/data/com.dsh.qzonelogin/files/cookie.txt
 * 模块启动时会自动读取并导入。
 */
public class LoginActivity extends Activity {

    private WebView web;
    private TextView tip;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String last = "";

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (save()) {
                tip.setText("✅ 登录信息已同步给模块，可以关闭本页面了");
            }
            h.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        tip = new TextView(this);
        tip.setText("登录 QQ 空间，登录成功后会自动把登录信息同步给模块");
        tip.setTextSize(13);
        tip.setPadding(28, 28, 28, 14);
        root.addView(tip);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient());
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button done = new Button(this);
        done.setText("完成，关闭");
        done.setAllCaps(false);
        done.setOnClickListener(v -> {
            save();
            CookieManager.getInstance().flush();
            finish();
        });
        root.addView(done, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        web.loadUrl("https://i.qq.com/");
        h.postDelayed(poll, 3000);
    }

    /** 拿到完整登录态就写文件；返回是否已同步。 */
    private boolean save() {
        try {
            String c = CookieManager.getInstance().getCookie("https://user.qzone.qq.com");
            if (c == null) c = CookieManager.getInstance().getCookie("https://qzone.qq.com");
            if (c == null) c = CookieManager.getInstance().getCookie("https://qq.com");
            if (c == null) return false;

            String uin = value(c, "uin");
            if (uin == null) uin = value(c, "p_uin");
            String skey = value(c, "skey");
            String pskey = value(c, "p_skey");
            if (uin == null || skey == null || pskey == null || pskey.isEmpty()) return false;
            if (uin.startsWith("o")) uin = uin.substring(1);

            File dir = getExternalFilesDir(null);
            if (dir == null) return false;

            String text = "uin=" + uin
                    + "\nskey=" + decode(skey)
                    + "\np_skey=" + decode(pskey) + "\n";
            if (text.equals(last)) return true;
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "cookie.txt");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(text.getBytes(StandardCharsets.UTF_8));
            fos.close();
            last = text;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String value(String cookie, String key) {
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

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
