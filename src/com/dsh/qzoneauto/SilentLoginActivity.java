package com.dsh.qzoneauto;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.graphics.Bitmap;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 后台静默登录：窗口透明、1x1 像素，用户看不到界面。
 * 快速探测登录表单：表单一出现就填，提交后每 600ms 查一次登录态。
 */
public class SilentLoginActivity extends Activity {

    public static final String EXTRA_UIN = "uin";
    private static final String LOGIN_URL = "https://ui.ptlogin2.qq.com/cgi-bin/login?daid=5&pt_qzone_sig=1&hide_title_bar=1&low_login=0&qlogin_auto_login=1&no_verifyimg=1&link_target=blank&appid=549000912&style=12&target=self&s_url=http%3A//qzs.qq.com/qzone/v5/loginsucc.html?para=izone&pt_qr_app=%CA%D6%BB%FAQQ%BF%D5%BC%E4&pt_qr_link=http%3A//z.qzone.com/download.html&self_regurl=http%3A//qzs.qq.com/qzone/v6/reg/index.html&pt_qr_help_link=http%3A//z.qzone.com/download.html";
    private static final long TIMEOUT = 30000L;

    private static final String JS_CHECK = "(function(){"
            + "var u=document.querySelector('#u');"
            + "var p=document.querySelector('#p');"
            + "var tab=document.querySelector('#switcher_plogin');"
            + "var cap=!!document.querySelector('#tcaptcha_iframe,iframe[src*=captcha],.tcaptcha');"
            + "var t=(document.body?document.body.innerText:'');"
            + "var wrong=/(密码错误|密码不正确|帐号或密码错误|账号或密码错误)/.test(t);"
            + "return JSON.stringify({u:!!u,p:!!p,tab:!!tab,cap:cap,wrong:wrong,title:document.title,url:String(location.href)});"
            + "})()";
    private WebView web;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String target;
    private String pass;
    private boolean finished;
    private boolean submitted;
    private boolean tabClicked;
    private String lastDbg = "";
    private int jsNull;
    private int jsTested;
    private boolean waitLogged;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setLayout(1, 1);
        getWindow().setGravity(Gravity.TOP | Gravity.START);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);

        Accounts acc = new Accounts(this);
        target = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_UIN);
        if (target == null || target.isEmpty()) target = acc.current();
        pass = target == null ? "" : acc.password(target);
        if (target == null || target.isEmpty() || pass.isEmpty()) {
            if (target != null && !target.isEmpty()) acc.setStatus(target, "wrong");
            finishSilently();
            return;
        }
        acc.setStatus(target, "pending");
        log("自动登录开始：" + target);
        try {
            startForegroundService(new Intent(this, GuardService.class));
        } catch (Throwable ignore) {
        }

        // 清掉旧会话，避免把上一个账号的登录态误判成成功
        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Throwable ignore) {
        }

        web = new WebView(this);
        try {
            web.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        } catch (Throwable ignore) {
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(s.getUserAgentString());
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, Bitmap favicon) {
                dbg("打开页面：" + url);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                dbg("页面加载完成：" + url);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest request, WebResourceError error) {
                try {
                    if (request != null && !request.isForMainFrame()) return;
                } catch (Throwable ignore) {
                }
                dbg("页面错误：" + (request == null ? "" : request.getUrl()) + " " + error.getDescription());
            }
        });
        setContentView(web);
        web.loadUrl(LOGIN_URL);

        h.postDelayed(poll, 400);
        h.postDelayed(timeout, TIMEOUT);
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (finished) return;
            if (hasSessionFor(target)) {
                onSuccess();
                return;
            }
            if (jsTested < 2) {
                jsTested++;
                try {
                    web.evaluateJavascript("1+1", value -> dbg("JS 桥测试：" + value));
                } catch (Throwable ignore) {
                }
            }
            try {
                web.evaluateJavascript(JS_CHECK, value -> {
                    if (value == null || value.isEmpty() || "null".equals(value)) {
                        jsNull++;
                        if (jsNull == 3) dbg("JS 无返回：脚本没有执行或返回 null");
                        return;
                    }
                    try {
                        Object outer = new JSONTokener(value).nextValue();
                        JSONObject o;
                        if (outer instanceof JSONObject) {
                            o = (JSONObject) outer;
                        } else {
                            o = new JSONObject(String.valueOf(outer));
                        }
                        String dbg = o.toString();
                        if (!dbg.equals(lastDbg)) {
                            lastDbg = dbg;
                            dbg("页面状态：" + dbg);
                        }
                        if (o.optBoolean("wrong")) {
                            onResult("wrong");
                        } else if (o.optBoolean("cap")) {
                            onResult("verify");
                        } else if (o.optBoolean("tab") && !tabClicked) {
                            tabClicked = true;
                            dbg("已点击「密码登录」");
                            web.evaluateJavascript("(function(){"
                                    + "var t=document.querySelector('#switcher_plogin');"
                                    + "if(t){try{t.click();}catch(e){}}"
                                    + "})();", null);
                        } else if (o.optBoolean("u") && o.optBoolean("p") && !submitted) {
                            submitted = true;
                            dbg("已填写账号密码并提交");
                            fill();
                        } else if (submitted && !waitLogged) {
                            waitLogged = true;
                            dbg("已提交，等待跳转");
                        }
                    } catch (Throwable t) {
                        dbg("JS 解析失败：" + t.getClass().getSimpleName() + " " + value);
                    }
                });
            } catch (Throwable ignore) {
            }
            h.postDelayed(this, 600);
        }
    };

    /** 表单可见后立刻填并提交。 */
    private void fill() {
        String js = "(function(){"
                + "function q(s){return document.querySelector(s)}"
                + "function sv(el,v){if(!el)return;el.value=v;"
                + "try{el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('keyup',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.dispatchEvent(new Event('blur',{bubbles:true}));}catch(e){}}"
                + "var u=q('#u')||q('input[name=u]')||q('input[type=text]');"
                + "var pw=q('#p')||q('input[name=p]')||q('input[type=password]');"
                + "sv(u,'" + jsEsc(target) + "');sv(pw,'" + jsEsc(pass) + "');"
                + "var b=q('#login_button')||q('input[type=submit]')||q('button[type=submit]');"
                + "if(b)b.click();"
                + "})();";
        try {
            web.evaluateJavascript(js, null);
        } catch (Throwable ignore) {
        }
    }

    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            if (finished) return;
            try {
                if (web != null) dbg("超时页面：" + web.getUrl());
            } catch (Throwable ignore) {
            }
            onResult("timeout");
        }
    };

    private boolean hasSessionFor(String uin) {
        String c = CookieManager.getInstance().getCookie("https://user.qzone.qq.com");
        if (c == null) c = CookieManager.getInstance().getCookie("https://qzone.qq.com");
        if (c == null) c = CookieManager.getInstance().getCookie("https://qq.com");
        if (c == null) return false;
        if (!c.contains("p_skey=") || !c.contains("skey=")) return false;
        String u = value(c, "uin");
        if (u == null) u = value(c, "p_uin");
        if (u == null) return false;
        if (u.startsWith("o")) u = u.substring(1);
        return uin != null && uin.equals(u);
    }

    private static String value(String cookie, String key) {
        for (String part : cookie.split(";")) {
            String t = part.trim();
            if (t.startsWith(key + "=")) return t.substring(key.length() + 1);
        }
        return null;
    }

    private void onSuccess() {
        if (finished) return;
        finished = true;
        try {
            Accounts acc = new Accounts(this);
            acc.setStatus(target, "ok");
            acc.setCurrent(target);
            new Prefs(this).setNeedLogin(false);
        } catch (Throwable ignore) {
        }
        log("自动登录成功：" + target);
        resumeIfNeeded();
        h.removeCallbacksAndMessages(null);
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignore) {
        }
        setResult(RESULT_OK);
        finishSilently();
    }

    private void onResult(String status) {
        if (finished) return;
        finished = true;
        try {
            new Accounts(this).setStatus(target, status);
        } catch (Throwable ignore) {
        }
        log("自动登录失败：" + target + "（" + Accounts.statusLabel(status) + "）");
        h.removeCallbacksAndMessages(null);
        finishSilently();
    }

    private void resumeIfNeeded() {
        try {
            Prefs p = new Prefs(this);
            if (!p.needLogin()) return;
            p.setNeedLogin(false);
            p.setEnabled(true);
            try {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                nm.cancel(LikeService.NID_LOGIN);
            } catch (Throwable ignore) {
            }
            Intent i = new Intent(this, LikeService.class);
            startForegroundService(i);
        } catch (Throwable ignore) {
        }
    }

    @Override
    protected void onPause() {
        dbg("登录页 onPause");
        super.onPause();
    }

    @Override
    protected void onStop() {
        dbg("登录页 onStop");
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        dbg("登录页 onDestroy");
        h.removeCallbacksAndMessages(null);
        if (web != null) {
            try {
                web.destroy();
            } catch (Throwable ignore) {
            }
            web = null;
        }
        try {
            stopService(new Intent(this, GuardService.class));
        } catch (Throwable ignore) {
        }
        super.onDestroy();
    }

    private void log(String msg) {
        try {
            Prefs p = new Prefs(this);
            String time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
            p.addLog(time + "\n" + msg);
        } catch (Throwable ignore) {
        }
    }

    private void dbg(String msg) {
        try {
            Prefs p = new Prefs(this);
            String time = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
            p.addDebug(time + "\n" + msg);
        } catch (Throwable ignore) {
        }
    }

    private void finishSilently() {
        try {
            overridePendingTransition(0, 0);
        } catch (Throwable ignore) {
        }
        finish();
    }

    private static String jsEsc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

}
