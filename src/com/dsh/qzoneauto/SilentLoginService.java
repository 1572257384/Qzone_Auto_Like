package com.dsh.qzoneauto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.View;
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
 * 后台静默登录服务：不启动任何 Activity，在服务里创建不可见的 WebView。
 * 适合被后台拦截 Activity 的系统（ColorOS 等）。
 */
public class SilentLoginService extends Service {

    public static final String EXTRA_UIN = "uin";
    private static final String LOGIN_URL = "https://ui.ptlogin2.qq.com/cgi-bin/login?daid=5&pt_qzone_sig=1&hide_title_bar=1&low_login=0&qlogin_auto_login=1&no_verifyimg=1&link_target=blank&appid=549000912&style=12&target=self&s_url=http%3A//qzs.qq.com/qzone/v5/loginsucc.html?para=izone&pt_qr_app=%CA%D6%BB%FAQQ%BF%D5%BC%E4&pt_qr_link=http%3A//z.qzone.com/download.html&self_regurl=http%3A//qzs.qq.com/qzone/v6/reg/index.html&pt_qr_help_link=http%3A//z.qzone.com/download.html";
    private static final String CH = "qzone";
    private static final int NID = 1003;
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

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        target = intent == null ? null : intent.getStringExtra(EXTRA_UIN);
        Accounts acc = new Accounts(this);
        if (target == null || target.isEmpty()) target = acc.current();
        pass = target == null ? "" : acc.password(target);

        if (target == null || target.isEmpty() || pass.isEmpty()) {
            log("自动登录跳过：没有可用的账号或密码");
            stopSelf();
            return START_NOT_STICKY;
        }

        createChannel();
        startForeground(NID, notif("正在自动登录 " + target));
        acc.setStatus(target, "pending");
        log("自动登录开始：" + target);

        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Throwable ignore) {
        }

        web = new WebView(getApplicationContext());
        try {
            web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        } catch (Throwable ignore) {
        }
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
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(s.getUserAgentString());
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.loadUrl(LOGIN_URL);

        h.postDelayed(poll, 400);
        h.postDelayed(timeout, TIMEOUT);
        return START_NOT_STICKY;
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (finished) return;
            if (hasSessionFor(target)) {
                onSuccess();
                return;
            }
            try {
                web.evaluateJavascript(JS_CHECK, value -> {
                    if (value == null || value.isEmpty() || "null".equals(value)) {
                        jsNull++;
                        if (jsNull == 3) log("JS 无返回（WebView 可能没有渲染）");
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
                            web.evaluateJavascript("(function(){"
                                    + "var t=document.querySelector('#switcher_plogin');"
                                    + "if(t){try{t.click();}catch(e){}}"
                                    + "})();", null);
                        } else if (o.optBoolean("u") && o.optBoolean("p") && !submitted) {
                            submitted = true;
                            fill();
                        }
                    } catch (Throwable ignore) {
                    }
                });
            } catch (Throwable ignore) {
            }
            h.postDelayed(this, 600);
        }
    };

    private void fill() {
        String js = "(function(){"
                + "function q(s){return document.querySelector(s)}"
                + "function sv(el,v){if(!el)return;el.value=v;"
                + "try{el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('keyup',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.dispatchEvent(new Event('blur',{bubbles:true}));}catch(e){}}"
                + "var u=q('#u')||q('input[name=u]')||q('input[type=text]');"
                + "var pw=q('#p')||q('input[name=p]')||q('input[type=password]');"
                + "sv(u,'" + jsEsc(target) + "');sv(pw,'" + jsEsc(pass) + "');"
                + "var b=q('#login_button')||q('.login_button')||q('input[type=submit]');"
                + "if(b){try{b.disabled=false;}catch(e){}try{b.click();}catch(e){}}"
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
                if (web != null) {
                    dbg("超时页面：" + web.getUrl() + " | " + web.getTitle());
                }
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
            Prefs p = new Prefs(this);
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
        log("自动登录成功：" + target);
        stopSelf();
    }

    private void onResult(String status) {
        if (finished) return;
        finished = true;
        try {
            new Accounts(this).setStatus(target, status);
            log("自动登录失败：" + target + "（" + Accounts.statusLabel(status) + "）");
            if (new Prefs(this).needLogin()) {
                notifyLoginFailed(status);
            }
        } catch (Throwable ignore) {
        }
        stopSelf();
    }

    private void notifyLoginFailed(String status) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Intent open = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 2, open,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b;
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                b = new Notification.Builder(this, CH);
            } else {
                b = new Notification.Builder(this);
            }
            nm.notify(LikeService.NID_LOGIN, b
                    .setContentTitle("空间秒赞：自动登录失败")
                    .setContentText("请打开 App 手动登录（" + Accounts.statusLabel(status) + "）")
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build());
        } catch (Throwable ignore) {
        }
    }

    private void createChannel() {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CH, "空间秒赞", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification notif(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CH);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setContentTitle("空间秒赞")
                .setContentText(text)
                .setContentIntent(pi)
                .setSmallIcon(android.R.drawable.ic_menu_share)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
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

    private static String jsEsc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (web != null) {
            try {
                web.destroy();
            } catch (Throwable ignore) {
            }
            web = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
