package com.xiaojing.novel;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 书源：全部由用户导入，无内置源 */
public class Sources {
    public static class Src {
        public String name = "";
        public String base = "";
        public String searchUrl = "";
        public String listSel = "";
        public String nameSel = "";
        public String authorSel = "";
        public String linkSel = "";
        public String detailNameSel = "";
        public String detailAuthorSel = "";
        public String detailCoverSel = "";
        public String detailIntroSel = "";
        public String tocSel = "";
        public String contentSel = "";
        public String raw = "";
        public boolean enabled = true;
        public String group = "";
    }

    private final SharedPreferences sp;
    public Sources(Context c) { sp = c.getSharedPreferences("whaleread", Context.MODE_PRIVATE); }

    public List<Src> all() {
        List<Src> out = new ArrayList<Src>();
        String s = sp.getString("sources", "[]");
        try {
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) out.add(parse(arr.getJSONObject(i)));
        } catch (Throwable ignored) {}
        return out;
    }

    public void saveAll(List<Src> list) {
        JSONArray arr = new JSONArray();
        for (Src s : list) {
            try { arr.put(new JSONObject(s.raw)); } catch (Throwable ignored) {}
        }
        sp.edit().putString("sources", arr.toString()).apply();
    }

    public void add(String rawJson) {
        List<Src> list = all();
        Src s;
        try { s = parse(new JSONObject(rawJson)); } catch (Throwable t) { s = new Src(); }
        if (s.name.isEmpty()) s.name = "未命名书源";
        s.raw = rawJson;
        list.add(s);
        saveAll(list);
    }

    /** 批量导入：JSON 数组（每个元素是一个书源对象） */
    public int addAll(String jsonArray) throws Exception {
        JSONArray arr = new JSONArray(jsonArray);
        int n = 0;
        List<Src> list = all();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.getJSONObject(i);
            Src s = parse(o);
            if (s.name.isEmpty()) s.name = "未命名书源";
            s.raw = o.toString();
            list.add(s);
            n++;
        }
        saveAll(list);
        return n;
    }

    public void replace(int index, String rawJson) {
        List<Src> list = all();
        if (index < 0 || index >= list.size()) return;
        Src s;
        try { s = parse(new JSONObject(rawJson)); } catch (Throwable t) { s = new Src(); }
        if (s.name.isEmpty()) s.name = "未命名书源";
        s.raw = rawJson;
        list.set(index, s);
        saveAll(list);
    }

    /** 上移/下移（delta = -1 / +1） */
    public void move(int index, int delta) {
        List<Src> list = all();
        int to = index + delta;
        if (index < 0 || index >= list.size() || to < 0 || to >= list.size()) return;
        Src a = list.get(index), b = list.get(to);
        list.set(index, b); list.set(to, a);
        saveAll(list);
    }

    /** 设置分组 */
    public void setGroup(int index, String group) {
        List<Src> list = all();
        if (index < 0 || index >= list.size()) return;
        Src s = list.get(index);
        try {
            JSONObject o = new JSONObject(s.raw);
            if (group == null || group.trim().isEmpty()) o.remove("group");
            else o.put("group", group.trim());
            s.raw = o.toString();
            s.group = group == null ? "" : group.trim();
            list.set(index, s);
            saveAll(list);
        } catch (Throwable ignored) {}
    }

    /** 启用/停用 */
    public void setEnabled(int index, boolean on) {
        List<Src> list = all();
        if (index < 0 || index >= list.size()) return;
        Src s = list.get(index);
        try {
            JSONObject o = new JSONObject(s.raw);
            o.put("enabled", on);
            s.raw = o.toString();
            s.enabled = on;
        } catch (Throwable ignored) { s.enabled = on; }
        list.set(index, s);
        saveAll(list);
    }

    /** 批量删除 */
    public void removeMany(java.util.Collection<Integer> indexes) {
        List<Src> list = all();
        List<Integer> sorted = new ArrayList<Integer>(indexes);
        java.util.Collections.sort(sorted, java.util.Collections.reverseOrder());
        for (int i : sorted) {
            if (i >= 0 && i < list.size()) list.remove(i);
        }
        saveAll(list);
    }

    public void remove(int index) {
        List<Src> list = all();
        if (index >= 0 && index < list.size()) { list.remove(index); saveAll(list); }
    }

    public JSONArray rawArray() {
        try { return new JSONArray(sp.getString("sources", "[]")); } catch (Throwable t) { return new JSONArray(); }
    }

    private Src parse(JSONObject o) {
        Src s = new Src();
        s.raw = o.toString();
        s.name = o.optString("name", "");
        s.base = o.optString("base", "");
        s.searchUrl = o.optString("searchUrl", "");
        s.listSel = o.optString("listSelector", "");
        s.nameSel = o.optString("nameSelector", "");
        s.authorSel = o.optString("authorSelector", "");
        s.linkSel = o.optString("linkSelector", "");
        s.detailNameSel = o.optString("detailNameSelector", "");
        s.detailAuthorSel = o.optString("detailAuthorSelector", "");
        s.detailCoverSel = o.optString("detailCoverSelector", "");
        s.detailIntroSel = o.optString("detailIntroSelector", "");
        s.tocSel = o.optString("tocSelector", "");
        s.contentSel = o.optString("contentSelector", "");
        s.enabled = o.optBoolean("enabled", true);
        s.group = o.optString("group", "");
        return s;
    }

    /** 书源格式示例（占位符，不含任何真实站点） */
    public static final String TEMPLATE =
        "{\n"
        + "  \"name\": \"示例书源\",\n"
        + "  \"base\": \"https://example.com\",\n"
        + "  \"searchUrl\": \"https://example.com/search?q={{key}}\",\n"
        + "  \"listSelector\": \".book-item\",\n"
        + "  \"nameSelector\": \".title\",\n"
        + "  \"authorSelector\": \".author\",\n"
        + "  \"linkSelector\": \"a\",\n"
        + "  \"detailNameSelector\": \"h1\",\n"
        + "  \"detailAuthorSelector\": \".author\",\n"
        + "  \"detailCoverSelector\": \"img.cover\",\n"
        + "  \"detailIntroSelector\": \".intro\",\n"
        + "  \"tocSelector\": \"#chapter-list a\",\n"
        + "  \"contentSelector\": \"#content\"\n"
        + "}\n";
}
