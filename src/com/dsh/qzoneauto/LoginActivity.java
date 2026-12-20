package com.dsh.qzoneauto;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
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

public class LoginActivity extends Activity {

    public static final String EXTRA_AUTO = "auto";

    private WebView web;
    private TextView tip;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean done;
    private boolean autoMode;
    private int autoAttempts;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (done) return;
            if (hasSession()) {
                tip.setText("检测到登录态" + (autoMode ? "，自动登录成功，正在恢复后台…" : "，确认页面已进入 QQ 空间后再点下方按钮返回"));
                if (autoMode) {
                    done = true;
                    CookieManager.getInstance().flush();
                    resumeIfNeeded();
                    h.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            setResult(RESULT_OK);
                            finish();
                        }
                    }, 800);
                    return;
                }
            } else {
                tip.setText(autoMode
                        ? "正在尝试自动登录 QQ 空间…"
                        : "在这一页登录 QQ 空间（可用账号密码），登录完成后点下方按钮返回");
            }
            h.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent it = getIntent();
        autoMode = it != null && it.getBooleanExtra(EXTRA_AUTO, false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        tip = new TextView(this);
        tip.setText(autoMode
                ? "正在尝试自动登录 QQ 空间…"
                : "在这一页登录 QQ 空间（可用账号密码），登录完成后点下方按钮返回");
        tip.setPadding(24, 24, 24, 12);
        root.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
            public void onPageFinished(WebView view, String url) {
                if (autoMode && !hasSession() && autoAttempts < 3) {
                    autoAttempts++;
                    h.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            autoFill();
                        }
                    }, 2500);
                }
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button finish = new Button(this);
        finish.setText("我已登录，返回");
        finish.setAllCaps(false);
        finish.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                CookieManager.getInstance().flush();
                resumeIfNeeded();
                setResult(RESULT_OK);
                finish();
            }
        });
        root.addView(finish, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        web.loadUrl("https://i.qq.com/");
        h.postDelayed(poll, 3000);
    }

    private boolean hasSession() {
        String c = CookieManager.getInstance().getCookie("https://user.qzone.qq.com");
        if (c == null || !c.contains("skey=")) c = CookieManager.getInstance().getCookie("https://qzone.qq.com");
        if (c == null) c = CookieManager.getInstance().getCookie("https://qq.com");
        if (c == null) return false;
        return c.contains("skey=") && c.contains("p_skey=")
                && (c.contains("uin=") || c.contains("p_uin="));
    }

    /** 用已保存的账号密码在页面里填表并提交。 */
    private void autoFill() {
        if (hasSession()) return;
        Prefs p = new Prefs(this);
        String uin = p.accountUin();
        String pass = p.accountPass();
        if (uin == null || uin.isEmpty() || pass == null || pass.isEmpty()) {
            tip.setText("没有保存账号密码，请手动登录");
            return;
        }
        String js = "(function(){"
                + "function q(s){return document.querySelector(s)}"
                + "function sv(el,v){if(!el)return;try{el.focus();}catch(e){}el.value=v;"
                + "try{el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}catch(e){}}"
                + "var els=document.querySelectorAll('a,div,span,button,li,p');"
                + "for(var i=0;i<els.length;i++){var t=(els[i].textContent||'').trim();"
                + "if(t==='密码登录'||t==='账号密码登录'||t==='使用密码登录'){try{els[i].click();}catch(e){}break;}}"
                + "setTimeout(function(){"
                + "var u=q('#u')||q('input[name=u]')||q('input[type=text]');"
                + "var pw=q('#p')||q('input[name=p]')||q('input[type=password]');"
                + "sv(u,'" + jsEsc(uin) + "');sv(pw,'" + jsEsc(pass) + "');"
                + "var b=q('#login_button')||q('input[type=submit]')||q('button[type=submit]');"
                + "if(b)b.click();},1200);"
                + "})();";
        try {
            web.evaluateJavascript(js, null);
        } catch (Throwable ignore) {
        }
    }

    private static String jsEsc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    /** 登录成功后，如果之前是因登录失效被暂停，自动恢复后台。 */
    private void resumeIfNeeded() {
        try {
            Prefs p = new Prefs(this);
            if (!p.needLogin() && !p.enabled()) return;
            if (!hasSession()) return;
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
    protected void onDestroy() {
        done = true;
        h.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
