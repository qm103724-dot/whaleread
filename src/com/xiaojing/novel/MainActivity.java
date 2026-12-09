package com.xiaojing.novel;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 鲸读 WhaleRead · 开源小说阅读器（无内置书源，书源由用户导入） */
public class MainActivity extends Activity {
    private static final int C_TEXT = 0xFF142B50, C_SUB = 0xFF5A6B85, C_ACCENT = 0xFF3978F6,
        C_CARD = 0xCCFFFFFF, C_LINE = 0x333978F6;

    private float dp;
    private SharedPreferences sp;
    private DB db;
    private Sources sources;
    private Fetcher fetcher;
    private FrameLayout root;
    private View shelfPage, searchPage, aiPage, sourcePage, settingsPage;
    private LinearLayout navBar;
    private LinearLayout aiChatBox;
    private EditText aiInput;
    private TextView aiOut;
    private int aiPersona = 0; // 0 星语(ChatGPT) 1 深蓝(DeepSeek)
    private final AiClient aiClient = new AiClient();
    private final java.util.List<String> aiHistory = new java.util.ArrayList<String>(); // 交替 user/assistant
    private String lastAiText = "";
    private final StringBuilder aiTranscript = new StringBuilder();
    private TextView[] navLabels;
    private LinearLayout shelfList, searchResults, sourceList;
    private EditText kw;
    private List<Sources.Src> srcList = new ArrayList<Sources.Src>();
    private int srcIdx = 0;

    // reader state
    private FrameLayout reader;
    private ScrollView readScroll;
    private TextView readTitle, readBody;
    private DB.Book curBook;
    private List<DB.Chapter> curChapters = new ArrayList<DB.Chapter>();
    private int curIdx = 0;
    private int fontSize = 18, lineSpace = 8;
    private int bgMode = 0; // 0 深色 1 纸黄 2 护眼绿

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    String text = CrashLog.write(getApplicationContext(), e);
                    showCrashScreen(text);
                } catch (Throwable ignored) {}
                if (def != null) def.uncaughtException(t, e);
            }
        });
        try { buildUi(); } catch (final Throwable e) {
            showCrashScreen(CrashLog.write(getApplicationContext(), e));
        }
    }

    private void showCrashScreen(String text) {
        try {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(0xFFFFFFFF);
            box.setPadding(30, 90, 30, 30);
            TextView tv = new TextView(this);
            tv.setText("App 启动出错了（已写入 Download/DSH-Go/novel-crash.txt）\n\n" + text);
            tv.setTextSize(11);
            tv.setTextColor(0xFF000000);
            tv.setTextIsSelectable(true);
            tv.setLineSpacing(2f, 1.1f);
            ScrollView sv = new ScrollView(this);
            sv.addView(tv);
            box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
            setContentView(box);
        } catch (Throwable ignored) {}
    }

    private void buildUi() {
        dp = getResources().getDisplayMetrics().density;
        sp = getSharedPreferences("whaleread", MODE_PRIVATE);
        // 旧版单一配置 → 迁移到两套（用户可再改）
        if (!sp.contains("dsBase") && sp.contains("aiBase")) {
            sp.edit()
              .putString("gptBase", sp.getString("aiBase", ""))
              .putString("gptKey", sp.getString("aiKey", ""))
              .putString("gptModel", sp.getString("aiModel", ""))
              .putString("dsBase", sp.getString("aiBase", ""))
              .putString("dsKey", sp.getString("aiKey", ""))
              .putString("dsModel", sp.getString("aiModel", ""))
              .apply();
        }
        db = new DB(this);
        sources = new Sources(this);
        fetcher = new Fetcher(this);
        fontSize = sp.getInt("fontSize", 18);
        lineSpace = sp.getInt("lineSpace", 8);
        bgMode = sp.getInt("bgMode", 0);

        root = new FrameLayout(this);
        root.addView(new GlacierBackground(this), new FrameLayout.LayoutParams(-1, -1));
        LinearLayout pageHost = new LinearLayout(this);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        shelfPage = pageShelf();
        searchPage = pageSearch();
        aiPage = pageAi();
        sourcePage = pageSources();
        settingsPage = pageSettings();
        FrameLayout holder = new FrameLayout(this);
        holder.addView(shelfPage); holder.addView(searchPage); holder.addView(aiPage);
        holder.addView(sourcePage); holder.addView(settingsPage);
        searchPage.setVisibility(View.GONE);
        aiPage.setVisibility(View.GONE);
        sourcePage.setVisibility(View.GONE);
        settingsPage.setVisibility(View.GONE);
        pageHost.addView(holder, new LinearLayout.LayoutParams(-1, 0, 1f));
        buildNav(pageHost);
        root.addView(pageHost, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        refreshShelf();
        loadSources();
    }

    private int d(float v) { return (int) (v * dp); }

    private GradientDrawable glass(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(Math.max(1, d(1)), stroke);
        return g;
    }

    // ---------------- 底部导航 ----------------
    private void buildNav(LinearLayout host) {
        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(0xE6FFFFFF);
        navBar.setPadding(d(6), d(8), d(6), d(12));
        String[] names = {"书架", "搜索", "AI", "书源", "设置"};
        int[] icons = {0x1F4DA, 0x1F50D, 0x2728, 0x1F4D6, 0x2699};
        navLabels = new TextView[5];
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            TextView ic = new TextView(this);
            ic.setText(new String(Character.toChars(icons[i])));
            ic.setTextSize(18);
            ic.setTextColor(C_ACCENT);
            ic.setGravity(Gravity.CENTER);
            TextView tv = new TextView(this);
            tv.setText(names[i]);
            tv.setTextSize(11);
            tv.setGravity(Gravity.CENTER);
            item.addView(ic); item.addView(tv);
            navLabels[i] = tv;
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTo(idx); }
            });
            navBar.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        host.addView(navBar, new LinearLayout.LayoutParams(-1, d(62)));
        switchTo(0);
    }

    private void switchTo(int idx) {
        shelfPage.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        searchPage.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        aiPage.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);
        sourcePage.setVisibility(idx == 3 ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility(idx == 4 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < navLabels.length; i++) navLabels[i].setTextColor(i == idx ? C_ACCENT : C_SUB);
    }

    // ---------------- 通用组件 ----------------
    private TextView title(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(C_TEXT); v.setTextSize(24);
        v.setTypeface(v.getTypeface(), Typeface.BOLD);
        v.setPadding(0, 0, 0, d(2));
        return v;
    }

    private TextView sub(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(C_SUB); v.setTextSize(12);
        v.setPadding(0, d(2), 0, d(10));
        return v;
    }

    private LinearLayout card(LinearLayout parent, String st) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(d(16), d(14), d(16), d(14));
        c.setBackground(glass(0xE6FFFFFF, C_LINE, d(18)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = d(10);
        parent.addView(c, p);
        if (st != null && !st.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(st); t.setTextColor(C_ACCENT); t.setTextSize(12);
            t.setPadding(0, 0, 0, d(6));
            c.addView(t);
        }
        return c;
    }

    private Button row(LinearLayout parent, String text) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextSize(13);
        b.setTextColor(C_TEXT);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(d(14), 0, d(14), 0);
        b.setBackground(glass(0xE0F2F7FF, 0, d(12)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, d(42));
        p.topMargin = d(6);
        parent.addView(b, p);
        return b;
    }

    private Button primary(LinearLayout parent, String text) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextSize(14);
        b.setTextColor(0xFFFFFFFF);
        b.setBackground(glass(C_ACCENT, 0, d(16)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, d(46));
        p.topMargin = d(8);
        parent.addView(b, p);
        return b;
    }

    private EditText input(LinearLayout parent, String hint) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setSingleLine(true);
        e.setTextColor(C_TEXT); e.setHintTextColor(0x805A6B85); e.setTextSize(14);
        e.setBackground(glass(0xE6FFFFFF, C_LINE, d(12)));
        e.setPadding(d(12), d(10), d(12), d(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = d(6);
        parent.addView(e, p);
        return e;
    }

    private void editPersona(final String key, final String def) {
        final EditText et = new EditText(this);
        et.setText(sp.getString(key, def));
        et.setMinLines(5);
        et.setSingleLine(false);
        et.setTextSize(13);
        et.setTextColor(C_TEXT);
        et.setBackground(glass(0xE6FFFFFF, C_LINE, d(12)));
        new AlertDialog.Builder(this).setTitle("角色人格")
            .setView(et)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    sp.edit().putString(key, et.getText().toString().trim()).apply();
                    toast("已保存");
                }
            })
            .setNeutralButton("恢复默认", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    sp.edit().putString(key, def).apply(); toast("已恢复");
                }
            })
            .setNegativeButton("取消", null).show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ---------------- 书架 ----------------
    private View pageShelf() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(d(16), d(20), d(16), d(20));
        sv.addView(col);
        android.widget.ImageView banner = new android.widget.ImageView(this);
        banner.setImageResource(R.drawable.cover_banner);
        banner.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, d(205));
        blp.bottomMargin = d(14);
        banner.setBackground(glass(0xE6FFFFFF, C_LINE, d(20)));
        banner.setClipToOutline(true);
        android.graphics.drawable.GradientDrawable bd = glass(0x00000000, 0, d(20));
        banner.setBackground(bd);
        col.addView(banner, blp);
        col.addView(sub("开源阅读器 · 无内置书源 · AI 创作室"));

        LinearLayout c = card(col, "本地");
        Button imp = primary(c, "导入 TXT 文件");
        imp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickTxt(); }
        });

        shelfList = new LinearLayout(this);
        shelfList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = d(8);
        col.addView(shelfList, lp);
        return sv;
    }

    private void refreshShelf() {
        if (shelfList == null) return;
        shelfList.removeAllViews();
        List<DB.Book> books = db.books();
        if (books.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("书架空的～\n去「搜索」找书，或导入本地 TXT。");
            e.setTextColor(C_SUB); e.setTextSize(13); e.setPadding(d(6), d(16), 0, d(16));
            shelfList.addView(e);
            return;
        }
        for (final DB.Book b : books) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setPadding(d(16), d(14), d(16), d(14));
            r.setBackground(glass(0xE6FFFFFF, C_LINE, d(16)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = d(8);
            shelfList.addView(r, lp);
            TextView t = new TextView(this);
            t.setText(b.title); t.setTextColor(C_TEXT); t.setTextSize(16);
            r.addView(t);
            TextView s = new TextView(this);
            String prog = b.chapterIdx > 0 ? ("第 " + (b.chapterIdx + 1) + " 章 · " + (b.chapterTitle == null ? "" : b.chapterTitle)) : "未开始";
            s.setText((b.author.isEmpty() ? "未知作者" : b.author) + " · " + prog);
            s.setTextColor(C_SUB); s.setTextSize(11); s.setPadding(0, d(4), 0, 0);
            r.addView(s);
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openBook(b); }
            });
            r.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    new AlertDialog.Builder(MainActivity.this).setTitle(b.title)
                        .setItems(new String[]{"详情", "从书架删除"}, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dlg, int w) {
                                if (w == 0) showDetail(b);
                                else {
                                    db.deleteBook(b.id); refreshShelf(); toast("已删除");
                                }
                            }
                        }).show();
                    return true;
                }
            });
        }
    }

    private void pickTxt() {
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("text/*");
            startActivityForResult(it, 1001);
        } catch (Throwable t) { toast("无法打开文件选择器"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 1001 && res == RESULT_OK && data != null) importTxt(data.getData());
    }

    private void importTxt(Uri uri) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String text = new String(bo.toByteArray(), "UTF-8");
            if (text.indexOf('\uFFFD') >= 0) text = new String(bo.toByteArray(), "GBK");
            text = text.replace("\r\n", "\n").replace('\r', '\n');
            List<DB.Chapter> chs = splitTxt(text);
            DB.Book b = new DB.Book();
            b.title = uri.getLastPathSegment();
            if (b.title == null) b.title = "本地书籍";
            b.title = b.title.replaceAll("\\.[Tt][Xx][Tt]$", "");
            b.author = ""; b.type = "local"; b.localPath = uri.toString();
            long id = db.addBook(b);
            db.saveChapters(id, chs);
            refreshShelf();
            toast("导入成功：" + chs.size() + " 章");
        } catch (Throwable t) {
            toast("导入失败：" + t);
        }
    }

    private List<DB.Chapter> splitTxt(String text) {
        List<DB.Chapter> out = new ArrayList<DB.Chapter>();
        Pattern p = Pattern.compile("^\\s*(第[0-9一二三四五六七八九十百千零两]+[章节回卷][^\\n]{0,30})$", Pattern.MULTILINE);
        Matcher m = p.matcher(text);
        List<Integer> starts = new ArrayList<Integer>();
        List<String> titles = new ArrayList<String>();
        while (m.find()) { starts.add(m.start()); titles.add(m.group(1).trim()); }
        if (starts.isEmpty()) {
            DB.Chapter ch = new DB.Chapter();
            ch.idx = 0; ch.title = "全文"; ch.content = cleanText(text);
            out.add(ch);
            return out;
        }
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = (i + 1 < starts.size()) ? starts.get(i + 1) : text.length();
            DB.Chapter ch = new DB.Chapter();
            ch.idx = i; ch.title = titles.get(i);
            ch.content = cleanText(text.substring(from + titles.get(i).length(), to));
            out.add(ch);
        }
        return out;
    }

    private String cleanText(String s) {
        String[] lines = s.replace("\n\n\n", "\n\n").split("\n");
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            String t = l.trim();
            if (t.isEmpty()) { sb.append("\n"); continue; }
            sb.append(t).append("\n");
        }
        return sb.toString().trim();
    }

    // ---------------- 搜索 ----------------
    private View pageSearch() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(d(16), d(20), d(16), d(20));
        sv.addView(col);
        col.addView(title("搜索"));
        col.addView(sub("用你自己的书源搜索 · 无内置源"));

        LinearLayout c = card(col, "书源");
        LinearLayout srcRow = new LinearLayout(this);
        srcRow.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(srcRow);
        srcList = sources.all();
        if (srcList.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("还没有书源。去「书源」标签导入一个 JSON 书源。");
            e.setTextColor(C_SUB); e.setTextSize(12);
            c.addView(e);
        } else {
            for (int i = 0; i < Math.min(3, srcList.size()); i++) {
                final int idx = i;
                TextView chip = new TextView(this);
                chip.setText(srcList.get(i).name);
                chip.setTextSize(12);
                chip.setPadding(d(12), d(8), d(12), d(8));
                chip.setBackground(glass(idx == srcIdx ? C_ACCENT : 0xE6FFFFFF, C_LINE, d(14)));
                chip.setTextColor(idx == srcIdx ? 0xFFFFFFFF : C_TEXT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = d(8);
                srcRow.addView(chip, lp);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        srcIdx = idx;
                        LinearLayout parent = (LinearLayout) v.getParent();
                        for (int k = 0; k < parent.getChildCount(); k++) {
                            TextView t = (TextView) parent.getChildAt(k);
                            boolean on = k == idx;
                            t.setBackground(glass(on ? C_ACCENT : 0xE6FFFFFF, C_LINE, d(14)));
                            t.setTextColor(on ? 0xFFFFFFFF : C_TEXT);
                        }
                    }
                });
            }
        }
        kw = input(c, "书名 / 作者");
        Button go = primary(c, "搜索");
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doSearch(); }
        });

        searchResults = new LinearLayout(this);
        searchResults.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = d(10);
        col.addView(searchResults, lp);
        return sv;
    }

    private Sources.Src curSrc() {
        srcList = sources.all();
        if (srcList.isEmpty()) return null;
        if (srcIdx >= srcList.size()) srcIdx = 0;
        return srcList.get(srcIdx);
    }

    private void doSearch() {
        final Sources.Src s = curSrc();
        if (s == null) { toast("先去「书源」导入书源"); return; }
        String key = kw.getText().toString().trim();
        if (key.isEmpty()) { toast("输入书名或作者"); return; }
        if (s.searchUrl.isEmpty()) { toast("书源缺少 searchUrl"); return; }
        String url = s.searchUrl.replace("{{key}}", Uri.encode(key));
        searchResults.removeAllViews();
        TextView loading = new TextView(this);
        loading.setText("搜索中…"); loading.setTextColor(C_SUB); loading.setTextSize(13);
        searchResults.addView(loading);
        fetcher.fetch(url, jsSearch(s), 20000, new Fetcher.Cb() {
            @Override public void ok(String v) {
                searchResults.removeAllViews();
                try {
                    String json = unquote(v);
                    JSONArray arr = new JSONArray(json);
                    if (arr.length() == 0) { addHint("没搜到结果，检查书源选择器"); return; }
                    for (int i = 0; i < arr.length() && i < 30; i++) {
                        final JSONObject o = arr.getJSONObject(i);
                        final String name = o.optString("name"), author = o.optString("author"),
                            abs = absolute(s.base, o.optString("url"));
                        LinearLayout r = new LinearLayout(MainActivity.this);
                        r.setOrientation(LinearLayout.VERTICAL);
                        r.setPadding(d(14), d(12), d(14), d(12));
                        r.setBackground(glass(C_CARD, C_LINE, d(14)));
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                        lp.topMargin = d(8);
                        ViewGroup parent = searchResults;
                        parent.addView(r, lp);
                        TextView t = new TextView(MainActivity.this);
                        t.setText(name); t.setTextColor(C_TEXT); t.setTextSize(15);
                        r.addView(t);
                        TextView a = new TextView(MainActivity.this);
                        a.setText(author.isEmpty() ? "未知作者" : author);
                        a.setTextColor(C_SUB); a.setTextSize(11);
                        r.addView(a);
                        r.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) { showDetail(s, name, author, abs); }
                        });
                    }
                } catch (Throwable t) { addHint("解析失败：" + t.getMessage()); }
            }
            @Override public void err(String msg) {
                searchResults.removeAllViews();
                addHint(msg);
            }
        });
    }

    private void addHint(String s) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(C_SUB); t.setTextSize(13);
        t.setPadding(d(6), d(12), d(6), d(12));
        searchResults.addView(t);
    }

    private String unquote(String v) {
        if (v == null) return "[]";
        v = v.trim();
        if (v.startsWith("\"") && v.endsWith("\"")) {
            v = v.substring(1, v.length() - 1);
            v = v.replace("\\\"", "\"").replace("\\\\", "\\").replace("\\n", "\n").replace("\\/", "/");
        }
        return v;
    }

    private String absolute(String base, String u) {
        if (u == null) return "";
        if (u.startsWith("http")) return u;
        if (u.startsWith("//")) return "https:" + u;
        if (base.endsWith("/") && u.startsWith("/")) return base + u.substring(1);
        if (!base.endsWith("/") && !u.startsWith("/")) return base + "/" + u;
        return base + u;
    }

    private String jsElem(String sel, String prop) {
        if (sel == null || sel.isEmpty()) return "''";
        return "((function(e){var n=e.querySelector(" + JSONObject.quote(sel) + ");return n?(n." + prop + "||''):'';})";
    }

    private String jsSearch(Sources.Src s) {
        String list = JSONObject.quote(s.listSel.isEmpty() ? "a" : s.listSel);
        String nameSel = JSONObject.quote(s.nameSel);
        String authorSel = JSONObject.quote(s.authorSel);
        String linkSel = JSONObject.quote(s.linkSel);
        return "(function(){try{var out=[];document.querySelectorAll(" + list + ").forEach(function(e){"
            + "var ne=" + nameSel + "?(e.querySelector(" + nameSel + ")||e):e;"
            + "var ae=" + authorSel + "?e.querySelector(" + authorSel + "):null;"
            + "var le=" + linkSel + "?e.querySelector(" + linkSel + "):(e.tagName==='A'?e:e.querySelector('a'));"
            + "out.push({name:(ne.innerText||ne.textContent||'').trim(),"
            + "author:ae?(ae.innerText||'').trim():'',"
            + "url:le?(le.href||le.getAttribute('href')||''):''});});"
            + "return JSON.stringify(out);}catch(err){return JSON.stringify([]);}})()";
    }

    private String jsDetail(Sources.Src s) {
        return "(function(){try{var o={};"
            + "o.name=" + q(s.detailNameSel) + ";"
            + "o.author=" + q(s.detailAuthorSel) + ";"
            + "o.cover=" + q(s.detailCoverSel) + ";"
            + "o.intro=" + q(s.detailIntroSel) + ";"
            + "return JSON.stringify(o);}catch(e){return JSON.stringify({});}})()";
    }

    private String q(String sel) {
        if (sel == null || sel.isEmpty()) return "''";
        return "((function(){var n=document.querySelector(" + JSONObject.quote(sel)
            + ");return n?((n.innerText||n.textContent||'').trim()):'';})())";
    }

    private String jsToc(Sources.Src s) {
        return "(function(){try{var out=[];document.querySelectorAll(" + JSONObject.quote(s.tocSel) + ").forEach(function(a){"
            + "out.push({title:(a.innerText||a.textContent||'').trim(),url:a.href||a.getAttribute('href')||''});});"
            + "return JSON.stringify(out);}catch(e){return JSON.stringify([]);}})()";
    }

    private String jsContent(Sources.Src s) {
        return "(function(){try{var n=document.querySelector(" + JSONObject.quote(s.contentSel) + ");"
            + "if(!n)return '';var t=n.innerText||n.textContent||'';return JSON.stringify(t);}"
            + "catch(e){return JSON.stringify('');}})()";
    }

    // ---------------- AI 创作室 ----------------
    private View pageAi() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(d(16), d(20), d(16), d(20));
        sv.addView(col);
        col.addView(title("AI 创作室"));
        col.addView(sub("开放接口 · 用你自己的 Base / Key / 模型"));

        LinearLayout chars = new LinearLayout(this);
        chars.setOrientation(LinearLayout.HORIZONTAL);
        col.addView(chars);
        chars.addView(aiCharCard("星语", "ChatGPT", "知识 · 创意 · 陪伴", R.drawable.ai_xingyu, 0), weighted(true));
        chars.addView(aiCharCard("深蓝", "DeepSeek", "推理 · 分析 · 助力", R.drawable.ai_shenlan, 1), weighted(false));

        LinearLayout c = card(col, "动作");
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(r1);
        r1.addView(aiAction("续写", "续写以下小说章节，保持文风和人物一致，约 500 字：", true), weighted(true));
        r1.addView(aiAction("润色", "润色以下小说文字，让语句更顺、更有画面感，保留原意：", false), weighted(false));
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(r2);
        r2.addView(aiAction("扩写", "把以下情节扩写成 800 字左右，增加细节与对白：", true), weighted(true));
        r2.addView(aiAction("分析", "从情节、节奏、人物三个角度分析以下小说片段，给出修改建议：", false), weighted(false));
        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(r3);
        r3.addView(aiAction("整本书简历", "__BOOK_RESUME__", true), weighted(true));
        r3.addView(aiAction("人物关系图", "__BOOK_RELATIONS__", false), weighted(false));
        LinearLayout r4 = new LinearLayout(this);
        r4.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(r4);
        Button newChat = new Button(this);
        newChat.setText("新对话（清空上下文）"); newChat.setAllCaps(false); newChat.setTextSize(12);
        newChat.setTextColor(C_TEXT);
        newChat.setBackground(glass(0xE6F2F7FF, C_LINE, d(12)));
        newChat.setLayoutParams(new LinearLayout.LayoutParams(0, d(44), 1f));
        newChat.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                aiHistory.clear(); aiTranscript.setLength(0); lastAiText = "";
                if (aiOut != null) aiOut.setText("新对话开始～");
            }
        });
        r4.addView(newChat);

        LinearLayout c2 = card(col, "输入");
        aiInput = input(c2, "粘贴一段文字，或用下面按钮取当前章节");
        aiInput.setSingleLine(false);
        aiInput.setMinLines(5);
        aiInput.setGravity(Gravity.TOP | Gravity.START);
        row(c2, "用当前章节内容").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (readBody != null && readBody.getText() != null) {
                    aiInput.setText(readBody.getText().toString());
                    toast("已填入当前章节");
                } else toast("先打开一本书在阅读页");
            }
        });
        primary(c2, "发送给 AI").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { aiSend(); }
        });

        LinearLayout c3 = card(col, "结果");
        aiOut = new TextView(this);
        aiOut.setText("结果会显示在这里…先去「设置 → AI 接口」填 Base / Key / 模型。");
        aiOut.setTextColor(C_SUB);
        aiOut.setTextSize(14);
        aiOut.setLineSpacing(d(4), 1.15f);
        c3.addView(aiOut);
        row(c3, "复制结果").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("ai", aiOut.getText()));
                toast("已复制");
            }
        });
        primary(c3, "写回当前章节末尾").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { writeBackToChapter(); }
        });
        return sv;
    }

    private LinearLayout.LayoutParams weighted(boolean left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        if (left) p.rightMargin = d(5); else p.leftMargin = d(5);
        return p;
    }

    private View aiCharCard(String name, String vendor, String desc, int img, final int idx) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(d(12), d(12), d(12), d(12));
        c.setBackground(glass(idx == aiPersona ? 0xFFEAF1FF : 0xE6FFFFFF,
            idx == aiPersona ? C_ACCENT : C_LINE, d(16)));
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageResource(img);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        c.addView(iv, new LinearLayout.LayoutParams(-1, d(196)));
        TextView n = new TextView(this);
        n.setText(name + " · " + vendor);
        n.setTextColor(C_TEXT); n.setTextSize(14);
        n.setPadding(0, d(8), 0, 0);
        c.addView(n);
        TextView d2 = new TextView(this);
        d2.setText(desc);
        d2.setTextColor(C_SUB); d2.setTextSize(11);
        c.addView(d2);
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                aiPersona = idx;
                recreate();
            }
        });
        return c;
    }

    private Button aiAction(final String label, final String promptPrefix, boolean left) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(0xFFFFFFFF);
        b.setBackground(glass(C_ACCENT, 0, d(16)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, d(52), 1f);
        if (left) p.rightMargin = d(6); else p.leftMargin = d(6);
        p.topMargin = d(10);
        b.setLayoutParams(p);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                aiRun(promptPrefix);
            }
        });
        return b;
    }

    private String aiCfg(String prefix, String field) {
        return sp.getString(prefix + field, "");
    }

    /** 一套接口配置卡：Base / Key / 模型 + 保存 + 测试 */
    private void aiConfigCard(LinearLayout parent, String title, final String prefix,
                              String baseHint, String modelHint) {
        LinearLayout c = card(parent, title);
        final EditText baseEt = input(c, "Base URL（例：" + baseHint + "）");
        baseEt.setText(aiCfg(prefix, "Base"));
        final EditText keyEt = input(c, "API Key（只存本机）");
        keyEt.setText(aiCfg(prefix, "Key"));
        final EditText modelEt = input(c, "模型名（例：" + modelHint + "）");
        modelEt.setText(aiCfg(prefix, "Model"));
        row(c, "保存配置").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sp.edit().putString(prefix + "Base", baseEt.getText().toString().trim())
                  .putString(prefix + "Key", keyEt.getText().toString().trim())
                  .putString(prefix + "Model", modelEt.getText().toString().trim()).apply();
                toast("已保存");
            }
        });
        row(c, "测试连接").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String b = baseEt.getText().toString().trim(),
                    k = keyEt.getText().toString().trim(),
                    m = modelEt.getText().toString().trim();
                if (b.isEmpty() || k.isEmpty() || m.isEmpty()) { toast("三项都要填"); return; }
                sp.edit().putString(prefix + "Base", b).putString(prefix + "Key", k)
                  .putString(prefix + "Model", m).apply();
                final AlertDialog pd = new AlertDialog.Builder(MainActivity.this)
                    .setTitle("测试中…").setMessage("正在请求模型").setCancelable(false).create();
                pd.show();
                aiClient.chat(b, k, m, null, "回复两个字：可用", new AiClient.Cb() {
                    @Override public void onDelta(String t) {}
                    @Override public void onDone() { pd.dismiss(); toast("接口可用 ✓"); }
                    @Override public void onError(String msg) { pd.dismiss(); toast(msg); }
                });
            }
        });
        return;
    }

    private void aiRun(String prefix) {
        String text = aiInput.getText().toString().trim();
        String prompt;
        if ("__BOOK_RESUME__".equals(prefix)) {
            prompt = "请为下面这部书写一份「书籍简历」：\n1) 一句话简介 2) 主要人物 3) 主线剧情（按阶段） 4) 适合谁读\n\n" + bookContext();
        } else if ("__BOOK_RELATIONS__".equals(prefix)) {
            prompt = "根据下面的书籍信息，列出主要人物与人物关系。格式：每行一条「人物A —(关系)→ 人物B」，最后用三行总结核心矛盾。\n\n" + bookContext();
        } else {
            if (text.isEmpty()) { toast("先输入或取一段文字"); return; }
            prompt = prefix + "\n\n" + text;
        }
        aiCall(prompt, false);
    }

    private void aiSend() {
        String text = aiInput.getText().toString().trim();
        if (text.isEmpty()) { toast("先输入内容"); return; }
        aiCall(text, true);
    }

    private String personaPrompt() {
        return aiPersona == 0 ? sp.getString("personaXingyu", DEFAULT_XINGYU)
                              : sp.getString("personaShenlan", DEFAULT_SHENLAN);
    }

    /** 统一调用：带多轮上下文，流式写入对话区 */
    private void aiCall(String prompt, boolean multi) {
        final String prefix = aiPersona == 0 ? "gpt" : "ds";
        String base = aiCfg(prefix, "Base"), key = aiCfg(prefix, "Key"), model = aiCfg(prefix, "Model");
        if (base.isEmpty() || key.isEmpty() || model.isEmpty()) {
            toast((aiPersona == 0 ? "先去设置填「ChatGPT 接口」" : "先去设置填「DeepSeek 接口」"));
            return;
        }
        JSONArray msgs = new JSONArray();
        try {
            JSONObject sys = new JSONObject();
            sys.put("role", "system"); sys.put("content", personaPrompt());
            msgs.put(sys);
            int from = Math.max(0, aiHistory.size() - 8);
            for (int i = from; i < aiHistory.size(); i += 2) {
                if (i + 1 >= aiHistory.size()) break;
                JSONObject u = new JSONObject();
                u.put("role", "user"); u.put("content", aiHistory.get(i));
                msgs.put(u);
                JSONObject a = new JSONObject();
                a.put("role", "assistant"); a.put("content", aiHistory.get(i + 1));
                msgs.put(a);
            }
            JSONObject u2 = new JSONObject();
            u2.put("role", "user"); u2.put("content", prompt);
            msgs.put(u2);
        } catch (Throwable ignored) {}

        aiTranscript.append("\n\n【我】").append(prompt.length() > 200 ? prompt.substring(0, 200) + "…" : prompt)
                    .append("\n\n【").append(aiPersona == 0 ? "星语" : "深蓝").append("】");
        final int baseLen = aiTranscript.length();
        aiOut.setText(aiTranscript.toString());
        final String[] latest = new String[]{""};
        aiClient.chatMulti(base, key, model, msgs, new AiClient.Cb() {
            @Override public void onDelta(String t) {
                latest[0] = t;
                aiOut.setText(aiTranscript.toString() + t);
            }
            @Override public void onDone() {
                aiTranscript.append(latest[0]);
                lastAiText = latest[0];
                aiOut.setText(aiTranscript.toString());
                aiHistory.add(prompt);
                aiHistory.add(lastAiText);
            }
            @Override public void onError(String msg) {
                aiOut.setText(aiTranscript.toString() + "\n⚠ " + msg);
            }
        });
    }

    /** 把最后一段 AI 结果写回当前章节 */
    private void writeBackToChapter() {
        if (curBook == null || curChapters.isEmpty()) { toast("先打开一本书的章节"); return; }
        String add = lastAiText;
        if (add == null || add.trim().isEmpty()) {
            add = aiOut.getText().toString();
            int p = add.lastIndexOf("【" + (aiPersona == 0 ? "星语" : "深蓝") + "】");
            if (p >= 0) add = add.substring(p + 4);
            add = add.trim();
        }
        if (add.isEmpty()) { toast("没有可写回的内容"); return; }
        DB.Chapter ch = curChapters.get(curIdx);
        String newContent = (ch.content == null ? "" : ch.content) + "\n\n" + add.trim();
        ch.content = newContent;
        db.saveContent(curBook.id, curIdx, newContent);
        if (readBody != null) readBody.setText(newContent);
        toast("已写回第 " + (curIdx + 1) + " 章");
    }

    /** 书籍上下文：书名/作者/简介/前若干章标题/当前章开头 */
    private String bookContext() {
        StringBuilder sb = new StringBuilder();
        if (curBook != null) {
            sb.append("书名：").append(curBook.title).append("\n");
            sb.append("作者：").append(curBook.author.isEmpty() ? "未知" : curBook.author).append("\n");
            if (curBook.intro != null && !curBook.intro.isEmpty()) {
                sb.append("简介：").append(curBook.intro.length() > 500 ? curBook.intro.substring(0, 500) : curBook.intro).append("\n");
            }
        }
        if (!curChapters.isEmpty()) {
            sb.append("\n目录（前 40 章）：\n");
            for (int i = 0; i < Math.min(40, curChapters.size()); i++) {
                sb.append(i + 1).append(". ").append(curChapters.get(i).title).append("\n");
            }
            DB.Chapter c0 = curChapters.get(0);
            if (c0.content != null && !c0.content.isEmpty()) {
                sb.append("\n第一章开头：\n")
                  .append(c0.content.length() > 1200 ? c0.content.substring(0, 1200) : c0.content);
            }
        }
        if (sb.length() == 0) sb.append("（没有打开书籍，请先在书架打开一本）");
        return sb.toString();
    }

    private static final String DEFAULT_XINGYU =
        "你是「星语」，一位温柔可靠的 AI 读书伙伴，擅长知识整理、创意写作与陪伴。回答简洁、有条理，必要时给出可执行的建议。";
    private static final String DEFAULT_SHENLAN =
        "你是「深蓝」，一位冷静敏锐的 AI 分析助手，擅长推理、结构分析与文本校对。回答直接、有逻辑，先给结论再给依据。";

    // ---------------- 书源 ----------------
    private View pageSources() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(d(16), d(20), d(16), d(20));
        sv.addView(col);
        col.addView(title("书源"));
        col.addView(sub("本软件不内置任何书源，全部由你导入"));

        LinearLayout cb = card(col, "内置");
        TextView bn = new TextView(this);
        bn.setText("内置一个空白模板书源：点一下添加，然后长按它「编辑」，把网址和选择器改成你要的站点。");
        bn.setTextColor(C_SUB); bn.setTextSize(12); bn.setLineSpacing(d(3), 1.1f);
        cb.addView(bn);
        primary(cb, "一键添加内置模板源").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                sources.add(Sources.TEMPLATE.replace("示例书源", "我的书源（模板）"));
                loadSources();
                toast("已添加模板源，长按它可编辑");
            }
        });

        LinearLayout c = card(col, "导入");
        Button imp = primary(c, "从剪贴板导入书源 JSON");
        imp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    CharSequence cs = cm.getText();
                    if (cs == null) { toast("剪贴板为空"); return; }
                    String txt = cs.toString().trim();
                    int a = txt.indexOf('{'), b = txt.lastIndexOf('}');
                    if (a < 0 || b < a) { toast("不是 JSON 对象"); return; }
                    txt = txt.substring(a, b + 1);
                    new JSONObject(txt);
                    sources.add(txt);
                    loadSources();
                    toast("书源已导入");
                } catch (Throwable t) { toast("格式不对：" + t.getMessage()); }
            }
        });
        row(c, "查看书源格式说明").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this).setTitle("书源格式（CSS 选择器）")
                    .setMessage(Sources.TEMPLATE).setPositiveButton("复制模板", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("src", Sources.TEMPLATE));
                            toast("已复制");
                        }
                    }).setNegativeButton("关闭", null).show();
            }
        });
        row(c, "导出全部书源").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("src", sources.rawArray().toString()));
                toast("已复制全部书源");
            }
        });

        sourceList = new LinearLayout(this);
        sourceList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = d(10);
        col.addView(sourceList, lp);
        return sv;
    }

    private void loadSources() {
        if (sourceList == null) return;
        sourceList.removeAllViews();
        srcList = sources.all();
        if (srcList.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("暂无书源。点上面按钮从剪贴板导入。\n\n提示：书源就是一个 JSON，写清楚搜索页/目录/正文的 CSS 选择器。");
            e.setTextColor(C_SUB); e.setTextSize(12);
            e.setPadding(d(4), d(12), 0, d(12));
            sourceList.addView(e);
            return;
        }
        for (int i = 0; i < srcList.size(); i++) {
            final int idx = i;
            Sources.Src s = srcList.get(i);
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setPadding(d(14), d(12), d(14), d(12));
            r.setBackground(glass(C_CARD, C_LINE, d(14)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = d(8);
            sourceList.addView(r, lp);
            TextView t = new TextView(this);
            t.setText(s.name); t.setTextColor(C_TEXT); t.setTextSize(15);
            r.addView(t);
            TextView u = new TextView(this);
            u.setText(s.base); u.setTextColor(C_SUB); u.setTextSize(11);
            r.addView(u);
            r.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    new AlertDialog.Builder(MainActivity.this).setTitle(s.name)
                        .setItems(new String[]{"编辑书源（JSON）", "删除书源"}, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dlg, int w) {
                                if (w == 0) editSource(idx);
                                else {
                                    sources.remove(idx); loadSources(); toast("已删除");
                                }
                            }
                        }).show();
                    return true;
                }
            });
        }
    }

    /** 编辑书源 JSON */
    private void editSource(final int index) {
        List<Sources.Src> list = sources.all();
        if (index < 0 || index >= list.size()) return;
        String raw = list.get(index).raw;
        final EditText et = new EditText(this);
        et.setText(raw);
        et.setTextSize(12);
        et.setMinLines(10);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setTextColor(C_TEXT);
        et.setBackground(glass(0xE6FFFFFF, C_LINE, d(12)));
        et.setPadding(d(10), d(10), d(10), d(10));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(d(14), d(10), d(14), d(4));
        TextView tip = new TextView(this);
        tip.setText("改 name / base / searchUrl / 各种 Selector，保存后生效");
        tip.setTextColor(C_SUB); tip.setTextSize(11);
        box.addView(tip);
        box.addView(et, new LinearLayout.LayoutParams(-1, d(360)));
        new AlertDialog.Builder(this).setTitle("编辑书源")
            .setView(box)
            .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    try {
                        new JSONObject(et.getText().toString().trim());
                        sources.replace(index, et.getText().toString().trim());
                        loadSources(); toast("已保存");
                    } catch (Throwable t) { toast("JSON 格式不对：" + t.getMessage()); }
                }
            })
            .setNegativeButton("取消", null).show();
    }

    // ---------------- 设置 ----------------
    private View pageSettings() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(d(16), d(20), d(16), d(20));
        sv.addView(col);
        col.addView(title("设置"));
        col.addView(sub("阅读体验 · 本地数据"));

        LinearLayout c = card(col, "阅读");
        LinearLayout fontRow = new LinearLayout(this);
        fontRow.setOrientation(LinearLayout.HORIZONTAL);
        c.addView(fontRow);
        Button minus = row(fontRow, "字号 －");
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, d(42), 1f);
        minus.setLayoutParams(mlp);
        Button plus = row(fontRow, "字号 ＋");
        plus.setLayoutParams(new LinearLayout.LayoutParams(0, d(42), 1f));
        minus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                fontSize = Math.max(13, fontSize - 1);
                sp.edit().putInt("fontSize", fontSize).apply();
                if (readBody != null) readBody.setTextSize(fontSize);
                toast("字号 " + fontSize);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                fontSize = Math.min(30, fontSize + 1);
                sp.edit().putInt("fontSize", fontSize).apply();
                if (readBody != null) readBody.setTextSize(fontSize);
                toast("字号 " + fontSize);
            }
        });
        row(c, "背景：深色 / 纸黄 / 护眼绿").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                bgMode = (bgMode + 1) % 3;
                sp.edit().putInt("bgMode", bgMode).apply();
                applyReadBg();
                toast(bgMode == 0 ? "深色" : bgMode == 1 ? "纸黄" : "护眼绿");
            }
        });

        aiConfigCard(col, "ChatGPT 接口（星语）", "gpt", "https://api.openai.com/v1", "gpt-4o-mini");
        aiConfigCard(col, "DeepSeek 接口（深蓝）", "ds", "https://api.deepseek.com/v1", "deepseek-chat");

        LinearLayout c2 = card(col, "数据");
        row(c2, "清空书架与缓存").setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this).setTitle("确认清空书架？")
                    .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            for (DB.Book b : db.books()) db.deleteBook(b.id);
                            refreshShelf(); toast("已清空");
                        }
                    }).setNegativeButton("取消", null).show();
            }
        });

        LinearLayout c3 = card(col, "关于");
        TextView t = new TextView(this);
        t.setText("小说之旅 v1.4（鲸读 WhaleRead）\n\n"
            + "开源小说阅读器：\n"
            + "· 不内置任何书源，书源由你导入\n"
            + "· 支持自定义 CSS 选择器书源\n"
            + "· 本地 TXT 导入、目录解析、进度保存\n"
            + "· 完全本地，不上传任何数据\n\n"
            + "GPL-3.0 · 源码见 GitHub\n"
            + "感谢：DeepSeek / ChatGPT / 血黎");
        t.setTextColor(C_SUB); t.setTextSize(12); t.setLineSpacing(d(3), 1.15f);
        c3.addView(t);
        return sv;
    }

    // ---------------- 详情 / 目录 ----------------
    private void showDetail(final Sources.Src s, final String name, final String author, final String url) {
        fetcher.fetch(url, jsDetail(s), 20000, new Fetcher.Cb() {
            @Override public void ok(String v) {
                try {
                    JSONObject o = new JSONObject(unquote(v));
                    final String dName = o.optString("name", name);
                    String dAuthor = o.optString("author", author);
                    String intro = o.optString("intro", "");
                    detailDialog(s, dName.isEmpty() ? name : dName, dAuthor, intro, url);
                } catch (Throwable t) { detailDialog(s, name, author, "", url); }
            }
            @Override public void err(String msg) { detailDialog(s, name, author, "", url); }
        });
    }

    private void detailDialog(final Sources.Src s, final String name, final String author,
                              final String intro, final String url) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(d(18), d(14), d(18), d(6));
        TextView h = new TextView(this);
        h.setText(name); h.setTextColor(C_TEXT); h.setTextSize(19);
        box.addView(h);
        TextView a = new TextView(this);
        a.setText(author.isEmpty() ? "未知作者" : author);
        a.setTextColor(C_SUB); a.setTextSize(12);
        box.addView(a);
        TextView i = new TextView(this);
        i.setText(intro.isEmpty() ? "（无简介）" : intro);
        i.setTextColor(C_SUB); i.setTextSize(12); i.setMaxLines(8);
        i.setPadding(0, d(8), 0, 0);
        box.addView(i);
        final AlertDialog dlg = new AlertDialog.Builder(this).setView(box)
            .setPositiveButton("加入书架", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { addToShelf(s, name, author, intro, url); }
            })
            .setNeutralButton("查看目录", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { loadToc(s, name, author, url, true); }
            })
            .setNegativeButton("关闭", null).create();
        dlg.show();
    }

    private void addToShelf(Sources.Src s, String name, String author, String intro, String url) {
        DB.Book b = new DB.Book();
        b.title = name; b.author = author; b.intro = intro; b.url = url;
        b.source = srcIdx; b.type = "web";
        long id = db.addBook(b);
        toast("已加入书架");
        refreshShelf();
        loadToc(s, name, author, url, false);
    }

    private void loadToc(final Sources.Src s, final String name, final String author,
                         final String url, final boolean justView) {
        final android.app.ProgressDialog pd = new android.app.ProgressDialog(this);
        pd.setMessage("加载目录…");
        pd.show();
        fetcher.fetch(url, jsToc(s), 25000, new Fetcher.Cb() {
            @Override public void ok(String v) {
                pd.dismiss();
                try {
                    JSONArray arr = new JSONArray(unquote(v));
                    List<DB.Chapter> chs = new ArrayList<DB.Chapter>();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        DB.Chapter ch = new DB.Chapter();
                        ch.idx = i; ch.title = o.optString("title"); ch.url = absolute(s.base, o.optString("url"));
                        chs.add(ch);
                    }
                    if (chs.isEmpty()) { toast("没解析到章节，检查 tocSelector"); return; }
                    long bookId = findBookId(name);
                    if (bookId > 0) db.saveChapters(bookId, chs);
                    tocDialog(chs, name, bookId);
                } catch (Throwable t) { toast("目录解析失败：" + t.getMessage()); }
            }
            @Override public void err(String msg) { pd.dismiss(); toast(msg); }
        });
    }

    private long findBookId(String title) {
        for (DB.Book b : db.books()) if (b.title.equals(title)) return b.id;
        return -1;
    }

    private void tocDialog(final List<DB.Chapter> chs, final String bookTitle, final long bookId) {
        final String[] items = new String[chs.size()];
        for (int i = 0; i < chs.size(); i++) items[i] = (i + 1) + ". " + chs.get(i).title;
        AlertDialog d = new AlertDialog.Builder(this).setTitle(bookTitle)
            .setItems(items, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dlg, int w) {
                    DB.Book b = bookId > 0 ? db.book(bookId) : null;
                    if (b != null) {
                        curBook = b;
                        curChapters = db.chapters(b.id);
                        if (curChapters.isEmpty()) curChapters = chs;
                        openReaderAt(w);
                    } else {
                        toast("先加入书架再读");
                    }
                }
            }).setNegativeButton("关闭", null).create();
        d.show();
    }

    // ---------------- 打开书籍 ----------------
    private void openBook(DB.Book b) {
        curBook = b;
        curChapters = db.chapters(b.id);
        if (curChapters.isEmpty()) {
            if ("web".equals(b.type) && b.source >= 0) {
                List<Sources.Src> list = sources.all();
                if (b.source < list.size()) {
                    loadToc(list.get(b.source), b.title, b.author, b.url, false);
                    return;
                }
            }
            toast("没有章节数据");
            return;
        }
        openReaderAt(Math.min(b.chapterIdx, curChapters.size() - 1));
    }

    private void showDetail(DB.Book b) {
        String msg = "作者：" + (b.author.isEmpty() ? "未知" : b.author)
            + "\n类型：" + ("local".equals(b.type) ? "本地 TXT" : "网络书源")
            + "\n章节：" + db.chapters(b.id).size()
            + "\n进度：第 " + (b.chapterIdx + 1) + " 章"
            + "\n\n" + (b.intro == null || b.intro.isEmpty() ? "（无简介）" : b.intro);
        new AlertDialog.Builder(this).setTitle(b.title).setMessage(msg)
            .setPositiveButton("关闭", null).show();
    }

    private void openReaderAt(int idx) {
        if (curChapters.isEmpty()) { toast("没有章节"); return; }
        curIdx = Math.max(0, Math.min(idx, curChapters.size() - 1));
        buildReader();
        showChapter();
    }

    private void buildReader() {
        if (reader != null) return;
        reader = new FrameLayout(this);
        applyReadBg();
        readScroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(d(20), d(14), d(20), d(20));
        readTitle = new TextView(this);
        readTitle.setTextColor(0xFF1B2A42); readTitle.setTextSize(19);
        readTitle.setTypeface(readTitle.getTypeface(), Typeface.BOLD);
        readTitle.setPadding(0, 0, 0, d(10));
        col.addView(readTitle);
        readBody = new TextView(this);
        readBody.setTextColor(0xFF1B2A42); readBody.setTextSize(fontSize);
        readBody.setLineSpacing(d(lineSpace), 1.1f);
        col.addView(readBody);
        readScroll.addView(col);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -1);
        sp.topMargin = d(54); sp.bottomMargin = d(64);
        reader.addView(readScroll, sp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(d(12), d(10), d(12), d(10));
        top.setBackgroundColor(0xF2FFFFFF);
        Button back = new Button(this);
        back.setText("‹ 书架"); back.setAllCaps(false); back.setTextSize(13);
        back.setTextColor(C_TEXT); back.setBackground(glass(0, 0, d(12)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeReader(); }
        });
        top.addView(back, new LinearLayout.LayoutParams(-2, d(38)));
        TextView bookName = new TextView(this);
        bookName.setText(curBook == null ? "" : curBook.title);
        bookName.setTextColor(C_SUB); bookName.setTextSize(12);
        bookName.setGravity(Gravity.CENTER);
        top.addView(bookName, new LinearLayout.LayoutParams(0, -1, 1f));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, d(54));
        tp.gravity = Gravity.TOP;
        reader.addView(top, tp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(d(8), d(8), d(8), d(8));
        bottom.setBackgroundColor(0xF2FFFFFF);
        Button prev = new Button(this);
        prev.setText("上一章"); prev.setAllCaps(false); prev.setTextSize(13);
        prev.setTextColor(C_TEXT); prev.setBackground(glass(0xE6F2F7FF, C_LINE, d(12)));
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goChapter(-1); }
        });
        bottom.addView(prev, new LinearLayout.LayoutParams(0, d(44), 1f));
        Button toc = new Button(this);
        toc.setText("目录"); toc.setAllCaps(false); toc.setTextSize(13);
        toc.setTextColor(0xFFFFFFFF); toc.setBackground(glass(C_ACCENT, 0, d(12)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, d(44), 1f);
        tlp.leftMargin = d(8); tlp.rightMargin = d(8);
        bottom.addView(toc, tlp);
        Button next = new Button(this);
        next.setText("下一章"); next.setAllCaps(false); next.setTextSize(13);
        next.setTextColor(C_TEXT); next.setBackground(glass(0xE6F2F7FF, C_LINE, d(12)));
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goChapter(1); }
        });
        bottom.addView(next, new LinearLayout.LayoutParams(0, d(44), 1f));
        toc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTocQuick(); }
        });
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, d(64));
        bp.gravity = Gravity.BOTTOM;
        reader.addView(bottom, bp);
        root.addView(reader, new FrameLayout.LayoutParams(-1, -1));
    }

    private void applyReadBg() {
        int bg = bgMode == 0 ? 0xFFFBFDFF : (bgMode == 1 ? 0xFFF7F0E0 : 0xFFDDEBDD);
        int fg = 0xFF1B2A42;
        if (reader != null) reader.setBackgroundColor(bg);
        if (readBody != null) readBody.setTextColor(fg);
        if (readTitle != null) readTitle.setTextColor(fg);
    }

    private void showTocQuick() {
        final List<DB.Chapter> chs = curChapters;
        if (chs.isEmpty()) return;
        String[] items = new String[chs.size()];
        for (int i = 0; i < chs.size(); i++) items[i] = (i + 1) + ". " + chs.get(i).title;
        AlertDialog d = new AlertDialog.Builder(this).setTitle("目录")
            .setItems(items, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dlg, int w) {
                    curIdx = w; showChapter();
                }
            }).setNegativeButton("关闭", null).create();
        d.show();
    }

    private void showChapter() {
        if (curChapters.isEmpty()) return;
        DB.Chapter ch = curChapters.get(curIdx);
        readTitle.setText(ch.title);
        if (!ch.content.isEmpty()) {
            readBody.setText(ch.content);
            readScroll.post(new Runnable() {
                @Override public void run() { readScroll.scrollTo(0, 0); }
            });
            saveProgress();
            return;
        }
        readBody.setText("加载中…");
        final long bookId = curBook == null ? -1 : curBook.id;
        if ("local".equals(curBook == null ? "" : curBook.type) || bookId < 0) {
            readBody.setText("（无内容）");
            return;
        }
        List<Sources.Src> list = sources.all();
        if (curBook.source < 0 || curBook.source >= list.size()) { readBody.setText("书源已删除"); return; }
        final Sources.Src s = list.get(curBook.source);
        fetcher.fetch(ch.url, jsContent(s), 25000, new Fetcher.Cb() {
            @Override public void ok(String v) {
                try {
                    String text = new JSONObject(unquote(v)).toString();
                    text = text;
                } catch (Throwable ignored) {}
                String t = unquote(v);
                t = formatContent(t);
                readBody.setText(t);
                if (bookId > 0) db.saveContent(bookId, curIdx, t);
                saveProgress();
            }
            @Override public void err(String msg) {
                readBody.setText("加载失败：" + msg + "\n\n可以点「目录」换一章，或检查书源选择器。");
            }
        });
    }

    private String formatContent(String raw) {
        String[] lines = raw.replace("\r", "").split("\n");
        StringBuilder sb = new StringBuilder();
        for (String l : lines) {
            String t = l.trim();
            if (t.isEmpty()) continue;
            if (t.length() < 30 && t.matches(".*(最新章节|笔趣阁|www\\.|http|手机版|百度搜索|加入书签).*")) continue;
            sb.append("　　").append(t).append("\n\n");
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? raw.trim() : out;
    }

    private void goChapter(int delta) {
        int n = curIdx + delta;
        if (n < 0) { toast("已经是第一章"); return; }
        if (n >= curChapters.size()) { toast("已经是最后一章"); return; }
        curIdx = n;
        showChapter();
    }

    private void saveProgress() {
        if (curBook == null) return;
        DB.Chapter ch = curChapters.size() > curIdx ? curChapters.get(curIdx) : null;
        db.updateProgress(curBook.id, curIdx, ch == null ? "" : ch.title);
    }

    private void closeReader() {
        if (reader != null) {
            root.removeView(reader);
            reader = null;
            readBody = null; readTitle = null; readScroll = null;
        }
        refreshShelf();
    }

    @Override public void onBackPressed() {
        if (reader != null) { closeReader(); return; }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        try { if (fetcher != null) fetcher.destroy(); } catch (Throwable ignored) {}
        try { db.close(); } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
