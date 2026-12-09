# 鲸读 WhaleRead

开源小说阅读器 · **不内置任何书源**，所有书源由你自己导入或编写。

## 特点
- 无内置书源、无推荐、无广告、无账号
- 自带书源格式（JSON + CSS 选择器），导入即可搜索/阅读
- 本地 TXT 导入：自动按「第 X 章」切章
- 阅读器：字号、行距、深色/纸黄/护眼绿、目录跳转、自动记忆进度
- 数据全部本地（SQLite + SharedPreferences），不上传任何内容

## 安装
从 Releases 下载 APK。

## 使用
1. **书源 → 从剪贴板导入书源 JSON**（下面是格式）
2. **搜索**：选书源 → 输入书名 → 搜索 → 点结果 → 加入书架
3. **书架**：点书继续读；长按可看详情/删除
4. **导入本地 TXT**：书架 → 导入 TXT

## 书源格式（CSS 选择器）
```json
{
  "name": "示例书源",
  "base": "https://example.com",
  "searchUrl": "https://example.com/search?q={{key}}",
  "listSelector": ".book-item",
  "nameSelector": ".title",
  "authorSelector": ".author",
  "linkSelector": "a",
  "detailNameSelector": "h1",
  "detailAuthorSelector": ".author",
  "detailCoverSelector": "img.cover",
  "detailIntroSelector": ".intro",
  "tocSelector": "#chapter-list a",
  "contentSelector": "#content"
}
```

| 字段 | 说明 |
|---|---|
| `name` | 书源名（显示用） |
| `base` | 站点根地址（相对链接会拼在它后面） |
| `searchUrl` | 搜索地址，`{{key}}` 会被替换成关键词（自动 URL 编码） |
| `listSelector` | 搜索结果列表项选择器 |
| `nameSelector` / `authorSelector` / `linkSelector` | 列表项内的书名/作者/链接 |
| `detailNameSelector` / `detailAuthorSelector` / `detailCoverSelector` / `detailIntroSelector` | 详情页字段 |
| `tocSelector` | 目录页所有章节链接 |
| `contentSelector` | 正文容器 |

> 抓取原理：用隐藏 WebView 打开页面，再在页面里执行 `document.querySelectorAll` 取数据，所以不受 CORS 限制；JS 渲染的站点也能用。

## 构建
```bash
javac -source 8 -target 8 -bootclasspath android.jar -d classes $(find src -name '*.java')
java -cp r8.jar com.android.tools.r8.D8 --lib android.jar --min-api 26 --output dex $(find classes -name '*.class')
aapt package -f -M AndroidManifest.xml -S res -I android.jar -F unsigned.apk
(cd dex && aapt add ../unsigned.apk classes.dex)
zipalign -f 4 unsigned.apk aligned.apk
apksigner sign --ks your.jks --out whaleread.apk aligned.apk
```

## 已知限制
- 书源要自己写（本软件不提供任何书源，避免版权与失效问题）
- 只支持 CSS 选择器抓取；需要登录/验证码的站点不支持
- 只支持阅读，不支持下载整本离线缓存（后续版本）

## 许可
GPL-3.0

## 致谢
DeepSeek / ChatGPT / 血黎
