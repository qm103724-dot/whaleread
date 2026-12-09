package com.xiaojing.novel;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** 开放 AI 接口：任何 OpenAI 兼容服务（用户自己填 Base / Key / Model） */
public class AiClient {
    public interface Cb {
        void onDelta(String text);
        void onDone();
        void onError(String msg);
    }

    private final Handler ui = new Handler(Looper.getMainLooper());

    public void chat(final String base, final String key, final String model,
                     final String system, final String prompt, final Cb cb) {
        JSONArray msgs = new JSONArray();
        try {
            if (system != null && !system.trim().isEmpty()) {
                JSONObject sm = new JSONObject();
                sm.put("role", "system"); sm.put("content", system);
                msgs.put(sm);
            }
            JSONObject um = new JSONObject();
            um.put("role", "user"); um.put("content", prompt);
            msgs.put(um);
        } catch (Throwable ignored) {}
        chatMulti(base, key, model, msgs, cb);
    }

    /** 多轮：messages 已经包含 system 和完整历史 */
    public void chatMulti(final String base, final String key, final String model,
                          final JSONArray msgs, final Cb cb) {
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection c = null;
                try {
                    String b = base.trim();
                    if (b.endsWith("/")) b = b.substring(0, b.length() - 1);
                    URL url = new URL(b + "/chat/completions");
                    c = (HttpURLConnection) url.openConnection();
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(120000);
                    c.setRequestProperty("Content-Type", "application/json");
                    c.setRequestProperty("Authorization", "Bearer " + key.trim());
                    c.setRequestProperty("Accept", "text/event-stream");

                    JSONObject body = new JSONObject();
                    body.put("model", model.trim());
                    body.put("messages", msgs);
                    body.put("stream", true);
                    body.put("temperature", 0.8);

                    OutputStream os = c.getOutputStream();
                    os.write(body.toString().getBytes("UTF-8"));
                    os.close();

                    int code = c.getResponseCode();
                    if (code >= 400) {
                        InputStream es = c.getErrorStream();
                        final String err = es == null ? "" : readAll(es);
                        ui.post(new Runnable() { @Override public void run() {
                            cb.onError("HTTP 错误：" + err); }});
                        return;
                    }
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    String line;
                    final StringBuilder sb = new StringBuilder();
                    while ((line = br.readLine()) != null) {
                        if (!line.startsWith("data:")) continue;
                        String d = line.substring(5).trim();
                        if (d.equals("[DONE]")) break;
                        try {
                            JSONObject o = new JSONObject(d);
                            JSONObject ch = o.optJSONArray("choices").optJSONObject(0);
                            if (ch == null) continue;
                            JSONObject delta = ch.optJSONObject("delta");
                            String piece = delta == null ? "" : delta.optString("content", "");
                            if (piece == null || piece.isEmpty()) continue;
                            sb.append(piece);
                            final String cur = sb.toString();
                            ui.post(new Runnable() { @Override public void run() { cb.onDelta(cur); }});
                        } catch (Throwable ignored) {}
                    }
                    br.close();
                    ui.post(new Runnable() { @Override public void run() { cb.onDone(); }});
                } catch (final Throwable t) {
                    ui.post(new Runnable() { @Override public void run() { cb.onError(friendly(t)); }});
                } finally {
                    try { if (c != null) c.disconnect(); } catch (Throwable ignored) {}
                }
            }
        }).start();
    }

    private String readAll(InputStream in) {
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b2 = new byte[4096]; int n;
            while ((n = in.read(b2)) > 0) bo.write(b2, 0, n);
            String s = bo.toString("UTF-8");
            return s.length() > 300 ? s.substring(0, 300) : s;
        } catch (Throwable t) { return ""; }
    }

    private String friendly(Throwable t) {
        String m = String.valueOf(t.getMessage());
        if (m.contains("401") || m.toLowerCase().contains("unauthorized")) return "密钥无效或没有权限（检查 API Key）";
        if (m.contains("404")) return "接口地址不对（应填到 /v1 这层，例如 https://api.deepseek.com/v1）";
        if (m.contains("UnknownHost") || m.contains("Unable to resolve")) return "域名解析失败，检查接口地址或网络";
        if (m.contains("timeout") || m.contains("timed out")) return "请求超时，模型响应慢或网络不好";
        return "请求失败：" + m;
    }
}
