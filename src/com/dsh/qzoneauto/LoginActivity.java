package com.dsh.qzoneauto;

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

public class LoginActivity extends Activity {

    private WebView web;
    private TextView tip;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean done;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (done) return;
            String c = CookieManager.getInstance().getCookie("https://user.qzone.qq.com");
            if (c == null) c = CookieManager.getInstance().getCookie("https://qzone.qq.com");
            if (c != null && c.contains("skey=") && c.contains("p_skey=") && (c.contains("uin=") || c.contains("p_uin="))) {
                // 页面一打开 QQ 就会下发未登录态的 skey，所以这里只提示、不自动返回
                tip.setText("检测到登录态，确认页面已进入 QQ 空间后再点下方按钮返回");
            } else {
                tip.setText("在这一页登录 QQ 空间（可用账号密码），登录完成后点下方按钮返回");
            }
            h.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        tip = new TextView(this);
        tip.setText("在这一页登录 QQ 空间（可用账号密码），登录成功后会自动返回");
        tip.setPadding(24, 24, 24, 12);
        root.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(s.getUserAgentString());
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient());
        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button finish = new Button(this);
        finish.setText("我已登录，返回");
        tip.setText("在这一页登录 QQ 空间（可用账号密码），登录完成后点下方按钮返回");
        finish.setAllCaps(false);
        finish.setOnClickListener(v -> {
            CookieManager.getInstance().flush();
            setResult(RESULT_OK);
            finish();
        });
        root.addView(finish, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        web.loadUrl("https://i.qq.com/");
        h.postDelayed(poll, 3000);
    }

    @Override
    protected void onDestroy() {
        done = true;
        h.removeCallbacksAndMessages(null);
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
