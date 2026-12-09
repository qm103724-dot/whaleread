package com.xiaojing.novel;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** 用隐藏 WebView 抓网页，再在页面里用 CSS 选择器抽数据（避免 CORS） */
public class Fetcher {
    public interface Cb { void ok(String json); void err(String msg); }

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView wv;
    private Cb pending;
    private String pendingJs;
    private Runnable timeout;

    public Fetcher(Activity a) { act = a; }

    private void ensure() {
        if (wv != null) return;
        wv = new WebView(act);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadsImagesAutomatically(false);
        s.setBlockNetworkImage(true);
        s.setUserAgentString("Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        wv.setWebViewClient(new WebViewClient() {
            private boolean done = false;
            @Override public void onPageFinished(WebView v, String url) {
                if (done) return;
                done = true;
                ui.postDelayed(new Runnable() {
                    @Override public void run() { runJs(); }
                }, 700);
            }
            @Override public void onReceivedError(WebView v, int code, String desc, String failingUrl) {
                fail("加载失败：" + desc);
            }
        });
    }

    /** 加载 url 并执行 js，js 的返回值（字符串）回调给你 */
    public void fetch(final String url, final String js, int timeoutMs, final Cb cb) {
        ensure();
        pending = cb;
        pendingJs = js;
        if (timeout != null) ui.removeCallbacks(timeout);
        timeout = new Runnable() {
            @Override public void run() { fail("请求超时，检查网络或网址"); }
        };
        ui.postDelayed(timeout, Math.max(3000, timeoutMs));
        ui.post(new Runnable() {
            @Override public void run() {
                try { wv.loadUrl(url); } catch (Throwable t) { fail("网页打开失败：" + t); }
            }
        });
    }

    private void runJs() {
        if (pending == null || wv == null) return;
        ui.post(new Runnable() {
            @Override public void run() {
                try {
                    wv.evaluateJavascript(pendingJs, new android.webkit.ValueCallback<String>() {
                        @Override public void onReceiveValue(String v) {
                            if (timeout != null) ui.removeCallbacks(timeout);
                            if (pending == null) return;
                            Cb cb = pending; pending = null;
                            cb.ok(v);
                        }
                    });
                } catch (Throwable t) { fail("解析失败：" + t); }
            }
        });
    }

    private void fail(String msg) {
        if (timeout != null) ui.removeCallbacks(timeout);
        Cb cb = pending; pending = null;
        if (cb != null) cb.err(msg);
    }

    public void destroy() {
        try { if (wv != null) { wv.destroy(); wv = null; } } catch (Throwable ignored) {}
    }
}
