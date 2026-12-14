package com.dsh.qzoneauto;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** 把当前状态写到 files/state.json，供 KSU WebUI 读取。 */
public final class State {

    private State() {
    }

    public static void write(Context c, Prefs p) {
        try {
            JSONObject o = new JSONObject();
            o.put("enabled", p.enabled());
            o.put("today", p.today());
            o.put("total", p.total());
            o.put("last", p.lastRun());
            o.put("interval", p.interval());
            o.put("max", p.maxPerRound());
            o.put("jitter", p.jitter());
            o.put("wifi", p.wifiOnly());
            o.put("boot", p.bootStart());
            o.put("showname", p.showName());
            o.put("log", p.log());

            List<JSONObject> recs = p.records();
            JSONArray arr = new JSONArray();
            for (JSONObject r : recs) arr.put(r);
            o.put("records", arr);

            File f = new File(c.getFilesDir(), "state.json");
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(o.toString().getBytes(StandardCharsets.UTF_8));
            fos.close();
            f.setReadable(true, false);
        } catch (Throwable ignore) {
        }
    }
}
