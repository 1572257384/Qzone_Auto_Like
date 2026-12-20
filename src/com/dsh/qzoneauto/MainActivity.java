package com.dsh.qzoneauto;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.text.method.ScrollingMovementMethod;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int BG = 0xFF101018;
    private static final int SURFACE = 0xFF1B1928;
    private static final int SURFACE2 = 0xFF252239;
    private static final int PRIMARY = 0xFF7C9BFF;
    private static final int TEXT = 0xFFEDEAF7;
    private static final int MUTED = 0xFF9C99B0;
    private static final int GREEN = 0xFF6FD39C;
    private static final int RED = 0xFFFF7B7B;

    private Prefs p;
    private FrameLayout host;
    private ScrollView svStatus, svSettings;

    private TextView tvState, tvToday, tvTotal, tvLast, tvLogin, tvLog;
    private TextView btnStart, btnStop, tvAvatarCount, tvKeepAlive, tvAccount, tvOverlay;
    private EditText etAccountUin, etAccountPass;
    private CheckBox cbAutoLogin;
    private LinearLayout accountList;
    private ScrollView logScroll;
    private View stateDot;
    private LinearLayout avatarCol;
    private EditText etInterval, etMax;
    private CheckBox cbJitter, cbWifi, cbBoot, cbName, cbStrict;
    private final ImageView[] navIcons = new ImageView[2];
    private final TextView[] navLabels = new TextView[2];
    private int current = 0;
    private boolean showingRaw = false;
    private boolean showingDebug = false;

    private final android.os.Handler uiTick = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoRefresh = new Runnable() {
        @Override
        public void run() {
            refresh(false);
            uiTick.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = new Prefs(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        setContentView(buildRoot());
        switchPage(0);
        if (b != null && "login".equals(b.getString("open"))) {
            startActivity(new Intent(this, LoginActivity.class));
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        autoResumeAfterLogin();
        uiTick.postDelayed(autoRefresh, 2000);
    }

    /** 登录失效被暂停后，检测到已重新登录就自动恢复后台。 */
    private void autoResumeAfterLogin() {
        if (!p.needLogin()) return;
        QzoneClient c = new QzoneClient();
        if (!c.loadSession()) return;
        p.setNeedLogin(false);
        p.setEnabled(true);
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.cancel(LikeService.NID_LOGIN);
        } catch (Throwable ignore) {
        }
        Intent i = new Intent(this, LikeService.class);
        startForegroundService(i);
        toast("已重新登录，后台点赞已恢复");
        refresh();
    }

    @Override
    protected void onPause() {
        uiTick.removeCallbacks(autoRefresh);
        super.onPause();
    }

    // ---------------- 基础工具 ----------------

    private int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v);
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp((int) radiusDp));
        return d;
    }

    private GradientDrawable roundTop(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        float r = dp((int) radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return d;
    }

    private TextView button(String s, int bgColor, int textColor, View.OnClickListener l) {
        TextView t = text(s, 14, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        RippleDrawable rd = new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), round(bgColor, 16), null);
        t.setBackground(rd);
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams lpWeight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout rowOf(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            LinearLayout.LayoutParams lp = lpWeight();
            if (i < views.length - 1) lp.rightMargin = dp(10);
            v.setLayoutParams(lp);
            r.addView(v);
        }
        r.setPadding(dp(14), dp(4), dp(14), dp(4));
        r.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(SURFACE, 22));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(12), dp(6), dp(12), dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private LinearLayout sectionTitle(String title, String sub) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(dp(18), dp(18), dp(18), dp(8));
        h.addView(text(title, 16, TEXT, true));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, 12, MUTED, false);
            s.setPadding(0, dp(4), 0, 0);
            h.addView(s);
        }
        return h;
    }

    // ---------------- 根结构 ----------------

    private View buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        svStatus = new ScrollView(this);
        svStatus.setFillViewport(true);
        svStatus.addView(buildStatusPage());
        svSettings = new ScrollView(this);
        svSettings.setFillViewport(true);
        svSettings.addView(buildSettingsPage());

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackground(roundTop(SURFACE, 26));
        nav.setPadding(dp(8), dp(10), dp(8), dp(14));
        nav.addView(navItem(0, R.drawable.ic_status, "状态"));
        nav.addView(navItem(1, R.drawable.ic_settings, "设置"));
        root.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return root;
    }

    private LinearLayout navItem(int index, int iconRes, String label) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        item.setPadding(0, dp(4), 0, 0);

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView tv = text(label, 10, MUTED, false);
        tv.setPadding(0, dp(4), 0, 0);
        tv.setGravity(Gravity.CENTER);
        item.addView(iv);
        item.addView(tv);
        item.setOnClickListener(v -> switchPage(index));

        navIcons[index] = iv;
        navLabels[index] = tv;
        return item;
    }

    private void switchPage(int index) {
        current = index;
        host.removeAllViews();
        ScrollView target = index == 0 ? svStatus : svSettings;
        host.addView(target, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        for (int i = 0; i < 2; i++) {
            boolean on = i == index;
            navIcons[i].setColorFilter(on ? PRIMARY : MUTED);
            navLabels[i].setTextColor(on ? PRIMARY : MUTED);
            navIcons[i].setAlpha(on ? 1f : 0.85f);
        }
        refresh();
    }

    // ---------------- 状态页 ----------------

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(18), dp(16), dp(10));

        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setBackground(round(SURFACE2, 18));
        iconBox.setGravity(Gravity.CENTER);
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_like);
        iv.setColorFilter(PRIMARY);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(24)));
        iconBox.addView(iv);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        header.addView(iconBox);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), 0, 0, 0);
        col.addView(text("空间秒赞", 22, TEXT, true));
        TextView sub = text("自动给新动态点赞", 12, MUTED, false);
        sub.setPadding(0, dp(3), 0, dp(6));
        col.addView(sub);

        String ver = "";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignore) {
        }
        TextView pill = text("v" + ver, 11, PRIMARY, true);
        pill.setBackground(round(0xFF1F2B4D, 10));
        pill.setPadding(dp(8), dp(3), dp(8), dp(3));
        pill.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(pill);
        header.addView(col);
        return header;
    }

    private LinearLayout buildStatusPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, 0, 0, dp(20));
        page.addView(buildHeader());

        // 左列：状态 + 按钮；右列：点赞头像（简短显示）
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        main.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 状态卡片
        LinearLayout statusCard = card();

        LinearLayout stateRow = new LinearLayout(this);
        stateRow.setOrientation(LinearLayout.HORIZONTAL);
        stateRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(round(0xFF6FD39C, 4));
        dot.setLayoutParams(new LinearLayout.LayoutParams(dp(9), dp(9)));
        stateDot = dot;
        tvState = text("已停止", 14, GREEN, true);
        tvState.setPadding(dp(8), 0, 0, 0);
        stateRow.addView(dot);
        stateRow.addView(tvState);
        statusCard.addView(stateRow);

        tvToday = text("0", 20, TEXT, true);
        tvTotal = text("0", 20, TEXT, true);
        tvLast = text("—", 16, TEXT, true);
        tvLogin = text("—", 14, TEXT, true);

        statusCard.addView(spacer(dp(12)));
        statusCard.addView(rowOf(tile("今日点赞", tvToday), tile("累计点赞", tvTotal)));
        statusCard.addView(rowOf(tile("上次检查", tvLast), tile("登录状态", tvLogin)));
        left.addView(statusCard);

        // 操作按钮
        left.addView(rowOf(
                button("立即点赞一次", PRIMARY, 0xFF0F1526, v -> likeNow()),
                button("登录 QQ 空间", SURFACE2, PRIMARY, v -> startActivity(new Intent(this, LoginActivity.class)))
        ));
        btnStart = button("开始后台点赞", 0xFF2B3A5E, 0xFFBFD0FF, v -> {
            p.setEnabled(true);
            p.setNeedLogin(false);
            if (p.strict()) KeepAlive.holdWake(this);
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                nm.cancel(LikeService.NID_LOGIN);
            } catch (Throwable ignore) {
            }
            Intent i = new Intent(this, LikeService.class);
            startForegroundService(i);
            refresh();
            toast("后台点赞已开启");
        });
        btnStop = button("停止", SURFACE2, RED, v -> {
            p.setEnabled(false);
            stopService(new Intent(this, LikeService.class));
            refresh();
            toast("已停止");
        });
        LinearLayout row2 = rowOf(btnStart, btnStop);
        row2.setPadding(dp(14), dp(4), dp(14), dp(10));
        left.addView(row2);

        // 右侧头像列
        main.addView(buildAvatarPanel());

        page.addView(main);

        // 日志
        page.addView(sectionTitle("上次运行日志", "点「立即点赞一次」或等后台执行后更新"));
        LinearLayout logCard = card();
        logScroll = new ScrollView(this);
        logScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        tvLog = text("还没有运行记录", 11, TEXT, false);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setLineSpacing(dp(2), 1f);
        logScroll.addView(tvLog);
        logCard.addView(logScroll);
        LinearLayout logRow = new LinearLayout(this);
        logRow.setOrientation(LinearLayout.HORIZONTAL);
        logRow.setPadding(0, dp(10), 0, 0);
        TextView b1 = button("刷新", SURFACE2, TEXT, v -> { showingRaw = false; showingDebug = false; refresh(); });
        TextView b2 = button("调试日志", SURFACE2, TEXT, v -> {
            showingRaw = false;
            showingDebug = !showingDebug;
            refresh();
        });
        TextView b3 = button("原始响应", SURFACE2, TEXT, v -> {
            String raw = p.lastRaw();
            showingRaw = true;
            tvLog.setText(raw.isEmpty() ? "还没有原始响应" : raw);
        });
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l1.rightMargin = dp(10);
        b1.setLayoutParams(l1);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l2.rightMargin = dp(10);
        b2.setLayoutParams(l2);
        b3.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        logRow.addView(b1);
        logRow.addView(b2);
        logRow.addView(b3);
        logCard.addView(logRow);
        page.addView(logCard);

        return page;
    }

    private LinearLayout buildAvatarPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackground(round(SURFACE, 22));
        panel.setPadding(dp(4), dp(10), dp(4), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(6), dp(10), dp(6));
        panel.setLayoutParams(lp);

        panel.addView(text("点赞", 11, MUTED, false));
        tvAvatarCount = text("0", 16, TEXT, true);
        tvAvatarCount.setGravity(Gravity.CENTER);
        panel.addView(tvAvatarCount);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(250)));
        avatarCol = new LinearLayout(this);
        avatarCol.setOrientation(LinearLayout.VERTICAL);
        avatarCol.setGravity(Gravity.CENTER_HORIZONTAL);
        sv.addView(avatarCol);
        panel.addView(sv);

        return panel;
    }

    private LinearLayout tile(String label, TextView value) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(round(SURFACE2, 18));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView l = text(label, 11, MUTED, false);
        value.setPadding(0, dp(6), 0, 0);
        t.addView(l);
        t.addView(value);
        return t;
    }

    private View spacer(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, h));
        return v;
    }

    // ---------------- 点赞头像 ----------------

    private void refreshAvatars() {
        if (avatarCol == null) return;
        avatarCol.removeAllViews();
        List<JSONObject> list = p.records();
        tvAvatarCount.setText(String.valueOf(list.size()));
        boolean showName = p.showName();
        int max = Math.min(list.size(), 60);
        for (int i = 0; i < max; i++) {
            avatarCol.addView(avatarItem(list.get(i), showName));
        }
    }

    private View avatarItem(JSONObject o, boolean showName) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        wrap.setPadding(0, 0, 0, dp(8));

        String name = o.optString("name");
        if (name.isEmpty()) name = o.optString("uin");
        String avatar = o.optString("avatar");

        FrameLayout av = new FrameLayout(this);
        av.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
        av.setBackground(round(SURFACE2, 21));
        TextView letter = text(name.isEmpty() ? "?" : name.substring(0, 1), 16, PRIMARY, true);
        letter.setGravity(Gravity.CENTER);
        letter.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        av.addView(letter);

        if (!avatar.isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    outline.setOval(0, 0, v.getWidth(), v.getHeight());
                }
            });
            av.addView(iv);
            Avatars.load(avatar, bmp -> {
                iv.setImageBitmap(bmp);
                letter.setVisibility(View.GONE);
            });
        }
        wrap.addView(av);
        wrap.setClickable(true);
        wrap.setOnClickListener(v -> showDetail(o));

        if (showName) {
            TextView n = text(name, 9, MUTED, false);
            n.setMaxLines(1);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            n.setGravity(Gravity.CENTER);
            n.setPadding(dp(2), dp(3), dp(2), 0);
            wrap.addView(n);
        }
        return wrap;
    }

    private void showDetail(JSONObject o) {
        String name = o.optString("name");
        if (name.isEmpty()) name = o.optString("uin");
        String uin = o.optString("uin");
        String avatar = o.optString("avatar");
        long t = o.optLong("t", 0);
        boolean auto = o.optBoolean("auto", false);
        String tid = o.optString("tid");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(round(SURFACE, 24));
        root.setPadding(dp(20), dp(20), dp(20), dp(16));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(detailAvatar(name, avatar, 64));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), 0, 0, 0);
        col.addView(text(name, 18, TEXT, true));
        TextView q = text("QQ " + uin, 12, MUTED, false);
        q.setPadding(0, dp(4), 0, 0);
        col.addView(q);
        head.addView(col);
        root.addView(head);

        root.addView(spacer(dp(16)));
        root.addView(detailLine("点赞方式", auto ? "自动点赞" : "已经是点赞状态"));
        root.addView(detailLine("点赞时间", t == 0 ? "—"
                : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(t))));
        root.addView(detailLine("动态标识", tid.isEmpty() ? "—" : tid));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(16), 0, 0);
        TextView open = button("去 TA 的空间", PRIMARY, 0xFF0F1526, v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://user.qzone.qq.com/" + uin)));
            } catch (Exception e) {
                toast("打不开浏览器");
            }
        });
        TextView close = button("关闭", SURFACE2, TEXT, v -> {
        });
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p1.rightMargin = dp(10);
        open.setLayoutParams(p1);
        close.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnRow.addView(open);
        btnRow.addView(close);
        root.addView(btnRow);

        AlertDialog dlg = new AlertDialog.Builder(this).setView(root).create();
        dlg.show();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(0));
            dlg.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.88),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        close.setOnClickListener(v -> dlg.dismiss());
    }

    private FrameLayout detailAvatar(String name, String avatar, int sizeDp) {
        FrameLayout av = new FrameLayout(this);
        av.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        av.setBackground(round(SURFACE2, sizeDp / 2f));
        TextView letter = text(name.isEmpty() ? "?" : name.substring(0, 1), 22, PRIMARY, true);
        letter.setGravity(Gravity.CENTER);
        letter.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        av.addView(letter);
        if (!avatar.isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    outline.setOval(0, 0, v.getWidth(), v.getHeight());
                }
            });
            av.addView(iv);
            Avatars.load(avatar, bmp -> {
                iv.setImageBitmap(bmp);
                letter.setVisibility(View.GONE);
            });
        }
        return av;
    }

    private LinearLayout detailLine(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView l = text(label, 12, MUTED, false);
        l.setLayoutParams(new LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(l);
        TextView v = text(value, 13, TEXT, false);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(v);
        return row;
    }

    // ---------------- 设置页 ----------------

    private LinearLayout buildSettingsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, 0, 0, dp(20));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(18), dp(22), dp(18), dp(6));
        head.addView(text("设置", 22, TEXT, true));
        page.addView(head);

        LinearLayout c = card();
        c.addView(fieldLabel("检查间隔（秒）"));
        etInterval = new EditText(this);
        etInterval.setInputType(InputType.TYPE_CLASS_NUMBER);
        etInterval.setText(String.valueOf(p.interval()));
        styleInput(etInterval);
        c.addView(etInterval);

        c.addView(fieldLabel("每轮最多点赞（1–20）"));
        etMax = new EditText(this);
        etMax.setInputType(InputType.TYPE_CLASS_NUMBER);
        etMax.setText(String.valueOf(p.maxPerRound()));
        styleInput(etMax);
        c.addView(etMax);

        cbJitter = check("随机间隔（防风控，建议开）", p.jitter());
        cbWifi = check("仅 Wi-Fi 下运行", p.wifiOnly());
        cbBoot = check("开机自动启动", p.bootStart());
        cbName = check("点赞头像下面显示名字", p.showName());
        cbStrict = check("严格定时（持唤醒锁，更准时但耗电）", p.strict());
        c.addView(cbJitter);
        c.addView(cbWifi);
        c.addView(cbBoot);
        c.addView(cbName);
        c.addView(cbStrict);

        TextView save = button("保存设置", PRIMARY, 0xFF0F1526, v -> {
            try {
                p.setInterval(Integer.parseInt(etInterval.getText().toString().trim()));
                p.setMaxPerRound(Integer.parseInt(etMax.getText().toString().trim()));
            } catch (Exception e) {
                toast("数字格式不对");
                return;
            }
            p.setJitter(cbJitter.isChecked());
            p.setWifiOnly(cbWifi.isChecked());
            p.setBootStart(cbBoot.isChecked());
            p.setShowName(cbName.isChecked());
            p.setStrict(cbStrict.isChecked());
            toast("已保存");
            refresh();
        });
        save.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        save.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(spacer(dp(10)));
        c.addView(save);
        page.addView(c);

        page.addView(sectionTitle("维护", null));
        page.addView(rowOf(
                button("清空去重记录", SURFACE2, TEXT, v -> {
                    p.clearLiked();
                    toast("已清空，下次会重新点赞");
                }),
                button("导出调试信息", SURFACE2, TEXT, v -> exportDebug())
        ));
        page.addView(sectionTitle("账户", "登录失效时后台自动重新登录"));
        LinearLayout acCard = card();
        tvAccount = text("当前账号：—", 12, MUTED, false);
        acCard.addView(tvAccount);
        accountList = new LinearLayout(this);
        accountList.setOrientation(LinearLayout.VERTICAL);
        accountList.setPadding(0, dp(6), 0, dp(6));
        acCard.addView(accountList);
        acCard.addView(fieldLabel("添加账户 · QQ 号"));
        etAccountUin = new EditText(this);
        etAccountUin.setInputType(InputType.TYPE_CLASS_NUMBER);
        styleInput(etAccountUin);
        acCard.addView(etAccountUin);
        acCard.addView(fieldLabel("密码（Keystore 加密保存）"));
        etAccountPass = new EditText(this);
        etAccountPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        styleInput(etAccountPass);
        acCard.addView(etAccountPass);
        cbAutoLogin = check("登录失效时自动登录", p.autoLogin());
        acCard.addView(cbAutoLogin);
        tvOverlay = text("后台自动登录权限：检测中…", 11, MUTED, false);
        acCard.addView(tvOverlay);
        TextView ovBtn = button("开启后台自动登录权限", SURFACE2, PRIMARY, v -> requestOverlay());
        ovBtn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ovBtn.setPadding(dp(14), dp(10), dp(14), dp(10));
        acCard.addView(ovBtn);
        TextView addAcc = button("添加并验证", PRIMARY, 0xFF0F1526, v -> addAccount());
        addAcc.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addAcc.setPadding(dp(14), dp(12), dp(14), dp(12));
        acCard.addView(spacer(dp(8)));
        acCard.addView(addAcc);
        TextView accNote = text("添加后会静默登录一次验证 QQ 号和密码。要在后台自动登录，必须先在系统里授予「显示在其他应用上层」权限（点上面的按钮）。若 QQ 要求滑块或短信验证，状态会显示「需要手动验证」。", 11, MUTED, false);
        accNote.setPadding(0, dp(8), 0, 0);
        accNote.setLineSpacing(dp(2), 1.1f);
        acCard.addView(accNote);
        page.addView(acCard);

        page.addView(sectionTitle("保活", null));
        LinearLayout ka = card();
        tvKeepAlive = text("电池优化：检测中…", 12, MUTED, false);
        ka.addView(tvKeepAlive);
        TextView one = button("一键保活", PRIMARY, 0xFF0F1526, v -> oneKeyKeepAlive());
        one.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        one.setPadding(dp(14), dp(12), dp(14), dp(12));
        ka.addView(spacer(dp(8)));
        ka.addView(one);
        TextView kt = text("会申请加入电池优化白名单，并尝试打开系统的自启动/后台管理页面（按机型自动匹配）。若没跳到，请到 设置 → 应用 → 空间秒赞 里把自启动打开、电池设为「不限制」。", 11, MUTED, false);
        kt.setPadding(0, dp(8), 0, 0);
        kt.setLineSpacing(dp(2), 1.1f);
        ka.addView(kt);
        page.addView(ka);

        page.addView(sectionTitle("关于", null));
        LinearLayout about = card();
        String ver = "";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignore) {
        }
        about.addView(text("空间秒赞 v" + ver, 14, TEXT, true));
        TextView d = text("登录一次 QQ 空间后，App 会复用登录态定时检查好友动态，只给新内容点赞。注意：自动点赞违反 QQ 用户协议，存在被限制功能或封号的风险，请自行评估频率。", 12, MUTED, false);
        d.setPadding(0, dp(8), 0, 0);
        d.setLineSpacing(dp(2), 1.1f);
        about.addView(d);
        page.addView(about);

        return page;
    }

    private TextView fieldLabel(String s) {
        TextView t = text(s, 12, MUTED, false);
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private void styleInput(EditText e) {
        e.setTextColor(TEXT);
        e.setTextSize(15);
        e.setPadding(dp(4), dp(4), dp(4), dp(4));
    }

    private CheckBox check(String s, boolean checked) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setTextSize(14);
        c.setTextColor(TEXT);
        c.setChecked(checked);
        c.setButtonTintList(ColorStateList.valueOf(PRIMARY));
        c.setPadding(0, dp(8), 0, dp(2));
        return c;
    }

    // ---------------- 逻辑 ----------------

    private void refresh() {
        refresh(true);
    }

    private void refresh(boolean withAvatars) {
        boolean enabled = p.enabled();
        tvState.setText(enabled ? "运行中" : "已停止");
        tvState.setTextColor(enabled ? GREEN : RED);
        if (stateDot != null) stateDot.setBackground(round(enabled ? GREEN : RED, 4));
        if (btnStart != null) {
            btnStart.setText(enabled ? "后台运行中" : "开始后台点赞");
            styleButton(btnStart, enabled ? SURFACE2 : 0xFF2B3A5E,
                    enabled ? MUTED : 0xFFBFD0FF);
            styleButton(btnStop, enabled ? RED : SURFACE2, enabled ? 0xFFFFFFFF : RED);
        }
        tvToday.setText(String.valueOf(p.today()));
        tvTotal.setText(String.valueOf(p.total()));
        long t = p.lastRun();
        tvLast.setText(t == 0 ? "—" : new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date(t)));
        tvLast.setTextSize(t == 0 ? 16 : 14);

        QzoneClient c = new QzoneClient();
        boolean logged = c.loadSession();
        tvLogin.setText(logged ? "已登录" : "未登录");
        tvLogin.setTextColor(logged ? GREEN : RED);
        tvLogin.setTextSize(14);

        if (!showingRaw) {
            String src = showingDebug ? p.debugLog() : p.log();
            String txt = src.isEmpty()
                    ? (showingDebug ? "还没有调试日志" : "还没有运行记录")
                    : src;
            if (!txt.equals(String.valueOf(tvLog.getText()))) {
                int y = logScroll != null ? logScroll.getScrollY() : 0;
                tvLog.setText(txt);
                if (logScroll != null) {
                    logScroll.post(() -> logScroll.scrollTo(0, y));
                }
            }
        }
        if (tvAccount != null) {
            String acc;
            if (logged) {
                acc = "当前账号：" + c.uin + (p.needLogin() ? "（登录失效）" : "");
            } else {
                String saved = new Accounts(this).current();
                if (saved.isEmpty()) saved = p.accountUin();
                acc = "当前账号：" + (saved.isEmpty() ? "未登录" : saved + "（未登录）");
            }
            tvAccount.setText(acc);
        }
        if (tvOverlay != null) {
            try {
                boolean ok = android.provider.Settings.canDrawOverlays(this);
                tvOverlay.setText(ok ? "后台自动登录权限：已开启 ✓" : "后台自动登录权限：未开启（点下面按钮）");
                tvOverlay.setTextColor(ok ? GREEN : MUTED);
            } catch (Throwable ignore) {
            }
        }
        if (current == 1) refreshAccounts();
        if (withAvatars) refreshAvatars();
        State.write(this, p);

        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean ignored = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            boolean exact = true;
            if (Build.VERSION.SDK_INT >= 31) {
                android.app.AlarmManager am =
                        (android.app.AlarmManager) getSystemService(Context.ALARM_SERVICE);
                exact = am == null || am.canScheduleExactAlarms();
            }
            if (tvKeepAlive != null) {
                tvKeepAlive.setText(
                        (ignored ? "电池优化：已加入白名单 ✓" : "电池优化：未加入（点下面按钮）")
                        + "\n" + (exact ? "精确闹钟：已允许 ✓" : "精确闹钟：未允许（点下面按钮）"));
                tvKeepAlive.setTextColor(ignored ? GREEN : MUTED);
            }
        } catch (Throwable ignore) {
        }
    }

    private void requestOverlay() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Throwable ignore) {
            }
        }
    }

    private void addAccount() {
        String uin = etAccountUin.getText().toString().trim();
        String pass = etAccountPass.getText().toString();
        if (!uin.matches("\\d{5,12}")) {
            toast("QQ 号格式不对");
            return;
        }
        if (pass.isEmpty()) {
            toast("请填写密码");
            return;
        }
        try {
            Accounts acc = new Accounts(this);
            acc.save(uin, pass);
            p.setAutoLogin(cbAutoLogin.isChecked());
            etAccountPass.setText("");
            toast("已添加，后台验证中…");
            Intent i = new Intent(this, SilentLoginActivity.class);
            i.putExtra(SilentLoginActivity.EXTRA_UIN, uin);
            startActivity(i);
            refresh();
        } catch (Throwable t) {
            toast("保存失败：" + t.getClass().getSimpleName());
        }
    }

    private void refreshAccounts() {
        if (accountList == null) return;
        accountList.removeAllViews();
        Accounts acc = new Accounts(this);
        JSONArray a = acc.list();
        String cur = acc.current();
        if (a.length() == 0) {
            accountList.addView(text("还没有账户", 12, MUTED, false));
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            final String uin = o.optString("uin");
            final String st = o.optString("status");

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));

            TextView name = text(uin + (uin.equals(cur) ? "（当前）" : ""), 13, TEXT, true);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(name);

            TextView status = text(Accounts.statusLabel(st), 11,
                    "ok".equals(st) ? GREEN : MUTED, false);
            row.addView(status);

            TextView use = button("验证", SURFACE2, PRIMARY, v -> {
                try {
                    Intent it = new Intent(this, SilentLoginActivity.class);
                    it.putExtra(SilentLoginActivity.EXTRA_UIN, uin);
                    startActivity(it);
                    toast("正在验证…");
                } catch (Throwable ignore) {
                }
            });
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.leftMargin = dp(6);
            use.setLayoutParams(ulp);
            use.setPadding(dp(10), dp(4), dp(10), dp(4));
            row.addView(use);

            TextView del = button("删除", SURFACE2, RED, v -> {
                acc.remove(uin);
                refreshAccounts();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = dp(4);
            del.setLayoutParams(dlp);
            del.setPadding(dp(10), dp(4), dp(10), dp(4));
            row.addView(del);
            accountList.addView(row);
        }
    }

    private void oneKeyKeepAlive() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean ignored = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
            if (!ignored) {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    } catch (Exception ignore) {
                    }
                }
            }
        } catch (Throwable ignore) {
        }

        if (Build.VERSION.SDK_INT >= 31) {
            try {
                android.app.AlarmManager am =
                        (android.app.AlarmManager) getSystemService(Context.ALARM_SERVICE);
                if (am != null && !am.canScheduleExactAlarms()) {
                    Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                }
            } catch (Throwable ignore) {
            }
        }

        boolean opened = false;
        String[][] pages = {
                // 小米 / 红米
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.miui.securitycenter", "com.miui.securitycenter.permission.startup.StartupAppListActivity"},
                // 华为 / 荣耀
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"},
                {"com.honor.systemmanager", "com.honor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                // OPPO / 一加 / realme
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"},
                {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"},
                {"com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"},
                // vivo / iQOO
                {"com.iqoo.secure", "com.iqoo.secure.safeguard.PurviewTabActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                // 三星
                {"com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"},
                {"com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"},
                // 魅族
                {"com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"},
        };
        for (String[] pg : pages) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(pg[0], pg[1]));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (getPackageManager().resolveActivity(i, 0) != null) {
                    startActivity(i);
                    opened = true;
                    break;
                }
            } catch (Throwable ignore) {
            }
        }

        KeepAlive.schedule(this);
        if (opened) {
            toast("已打开后台管理设置，请把「空间秒赞」设为允许");
        } else {
            // 找不到厂商页面时，退回到本应用的系统详情页
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                toast("已打开应用详情页，请手动开启自启动/电池不限制");
            } catch (Throwable ignore) {
                showManualKeepAliveDialog();
            }
        }
        refresh();
    }

    private void showManualKeepAliveDialog() {
        new AlertDialog.Builder(this)
                .setTitle("手动开启保活")
                .setMessage("没有找到厂商的自启动设置页，请手动操作：\n\n"
                        + "1. 设置 → 应用 → 应用管理 → 空间秒赞\n"
                        + "2. 电池 → 选择「不限制」\n"
                        + "3. 自启动 → 允许\n"
                        + "4. 最近任务里下拉卡片 → 锁定")
                .setPositiveButton("去设置", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_SETTINGS));
                    } catch (Exception ignore) {
                    }
                })
                .setNegativeButton("好", null)
                .show();
    }

    private void styleButton(TextView b, int bg, int fg) {
        b.setTextColor(fg);
        b.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), round(bg, 16), null));
    }

    private void likeNow() {
        toast("正在检查并点赞…");
        new Thread(() -> {
            QzoneClient c = new QzoneClient();
            String log = c.checkOnce(p, p.maxPerRound());
            p.setLastRun(System.currentTimeMillis());
            p.addLog(new SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(new Date()) + "\n" + log);
            boolean failed = c.authFailed;
            if (failed) LikeService.handleAuthFailure(this, p);
            runOnUiThread(() -> {
                refresh();
                State.write(this, p);
                toast(failed ? "登录已过期，已暂停后台" : ("本轮：" + (log.contains("点赞失败") ? "点赞失败，看日志" : "已执行")));
            });
        }).start();
    }

    private void exportDebug() {
        StringBuilder sb = new StringBuilder();
        sb.append("== version ==\n").append(versionName()).append("\n\n");
        sb.append("== log ==\n").append(p.log()).append("\n\n");
        sb.append("== debug ==\n").append(p.debugLog()).append("\n\n");
        sb.append("== raw ==\n").append(p.lastRaw());
        String text = sb.toString();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, "qzone-debug.txt");
                cv.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new RuntimeException("插入下载目录失败");
                OutputStream os = getContentResolver().openOutputStream(uri);
                os.write(text.getBytes(StandardCharsets.UTF_8));
                os.close();
                toast("已导出到 下载/qzone-debug.txt");
            } else {
                File f = new File(getExternalFilesDir(null), "qzone-debug.txt");
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(text.getBytes(StandardCharsets.UTF_8));
                fos.close();
                toast("已导出到 " + f.getAbsolutePath());
            }
        } catch (Exception e) {
            toast("导出失败：" + e.getMessage());
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ---------------- 头像加载 ----------------

    private static class Avatars {
        static final LruCache<String, Bitmap> CACHE = new LruCache<>(64);
        static final ExecutorService EX = Executors.newFixedThreadPool(2);
        static final Handler MAIN = new Handler(Looper.getMainLooper());

        interface Cb {
            void onBitmap(Bitmap b);
        }

        static void load(String url, Cb cb) {
            if (url == null || url.isEmpty()) return;
            if (url.startsWith("http://")) url = "https://" + url.substring(7);
            final String u = url;
            Bitmap b = CACHE.get(u);
            if (b != null) {
                cb.onBitmap(b);
                return;
            }
            EX.execute(() -> {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0");
                    c.setInstanceFollowRedirects(true);
                    InputStream in = c.getInputStream();
                    Bitmap bmp = BitmapFactory.decodeStream(in);
                    in.close();
                    c.disconnect();
                    if (bmp != null) {
                        CACHE.put(u, bmp);
                        MAIN.post(() -> cb.onBitmap(bmp));
                    }
                } catch (Throwable ignore) {
                }
            });
        }
    }
}
