package com.whalefall.movie;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.9.150：开源 IPTV（iptv-org）M3U 源。
 *
 * <p>后台下载 cn.m3u → 手写解析 → 缓存 m3u/json，离线可读；不依赖 WebView/X5。
 */
final class IptvOrg {
  private IptvOrg() {}

  static final String URL_CN = "https://iptv-org.github.io/iptv/countries/cn.m3u";
  static final String URL_CN_JS = "https://cdn.jsdelivr.net/gh/iptv-org/iptv@master/streams/cn.m3u";
  static final String URL_CN_RAW =
      "https://raw.githubusercontent.com/iptv-org/iptv/master/streams/cn.m3u";
  static final String URL_CN_HTTP = "http://iptv-org.github.io/iptv/countries/cn.m3u";
  static final String URL_ZHO_HTTP = "http://iptv-org.github.io/iptv/languages/zho.m3u";
  static final String URL_ZHO = "https://iptv-org.github.io/iptv/languages/zho.m3u";
  static final String CACHE_M3U = "iptv-org-cn.m3u";
  static final String CACHE_JSON = "iptv-org-channels.json";

  interface Callback {
    void done(List<TvLive.Channel> channels, boolean fromCache, String error);
  }

  /** 1.9.533：实测可用的央视频道备用源（优先于公共列表，放在 IPTV 分组最前）。 */
  static List<TvLive.Channel> curatedCctv() {
    List<TvLive.Channel> out = new ArrayList<>();
    out.add(new TvLive.Channel("央视 · CCTV-13 新闻 · 推荐源", "http://ali-m-l.cztv.com/channels/lantian/channel21/1080p.m3u8", TvLive.GROUP_IPTV));
    out.add(new TvLive.Channel("央视 · CCTV-4K · 推荐源", "http://vip1.xinketongxun.fun:8082/tsfile/live/1026_1.m3u8", TvLive.GROUP_IPTV));
    out.add(new TvLive.Channel("央视 · CCTV-4 Europe · 推荐源", "https://r.eu.cdn-redge.media/livehls/oeu/mt/live/cctv_4/live.livx/playlist.m3u8", TvLive.GROUP_IPTV));
    out.add(new TvLive.Channel("央视 · CCTV-15 音乐 · 推荐源", "http://gmxw.7766.org:808/hls/102/index.m3u8", TvLive.GROUP_IPTV));
    out.add(new TvLive.Channel("央视 · CCTV-10 科教 · 推荐源", "https://cdn4.skygo.mn/live/disk1/CCTV-10/HLSv3-FTA/CCTV-10.m3u8", TvLive.GROUP_IPTV));
    out.add(new TvLive.Channel("央视 · CCTV-1 综合 · 推荐源", "https://liveplay-srs.voc.com.cn/hls/tv/134_180adf.m3u8", TvLive.GROUP_IPTV));
    out.add(new TvLive.Channel("央视 · CCTV-3 综艺 · 推荐源", "http://74.91.26.218:82/live/cctv3hd.m3u8", TvLive.GROUP_IPTV));
    return out;
  }

  static List<TvLive.Channel> withCurated(List<TvLive.Channel> list) {
    List<TvLive.Channel> out = new ArrayList<>(curatedCctv());
    java.util.Set<String> urls = new java.util.HashSet<>();
    for (TvLive.Channel c : out) urls.add(c.url == null ? "" : c.url);
    if (list != null)
      for (TvLive.Channel c : list) {
        if (c == null || c.url == null || urls.contains(c.url)) continue;
        String n = c.name == null ? "" : c.name.toUpperCase(java.util.Locale.ROOT);
        if (!c.url.startsWith("http")) continue;
        if (!(n.contains("CCTV") || (c.name != null && c.name.contains("央视")))) continue;
        urls.add(c.url);
        out.add(c);
      }
    return out;
  }

  static File cacheM3u(MainActivity a) {
    return new File(a.getFilesDir(), CACHE_M3U);
  }

  static File cacheJson(MainActivity a) {
    return new File(a.getFilesDir(), CACHE_JSON);
  }

  /** 1.9.152：缓存 m3u（网络刷新成功）优先 → 内置 asset → json 缓存。 */
  static List<TvLive.Channel> cached(MainActivity a) {
    try {
      File m3u = cacheM3u(a);
      if (m3u.isFile()) {
        List<TvLive.Channel> list = parse(readText(m3u));
        if (!list.isEmpty()) {
          list = withCurated(list);
          AppLog.i("IptvOrg", "source=cache channels=" + list.size());
          return list;
        }
      }
    } catch (Throwable ignored) {
    }
    try {
      List<TvLive.Channel> assetList = parse(readAsset(a));
      if (!assetList.isEmpty()) {
        assetList = withCurated(assetList);
        AppLog.i("IptvOrg", "source=asset channels=" + assetList.size());
        return assetList;
      }
    } catch (Throwable error) {
      AppLog.w("IptvOrg", "asset read failed", error);
    }
    try {
      File json = cacheJson(a);
      if (json.isFile()) {
        List<TvLive.Channel> list = parseJson(readText(json));
        if (!list.isEmpty()) {
          list = withCurated(list);
          AppLog.i("IptvOrg", "source=json channels=" + list.size());
        }
        return list;
      }
    } catch (Throwable ignored) {
    }
    return new ArrayList<>();
  }

  /** 内置快照：assets/iptv-org-cn.m3u（2026-11-12，314 行）。 */
  static String readAsset(MainActivity a) throws IOException {
    try (InputStream in = a.getAssets().open("iptv-org-cn.m3u")) {
      return readStream(in);
    }
  }

  /** 后台下载并解析；失败回退缓存。完成后回主线程。 */
  static void fetch(final MainActivity a, final Callback callback) {
    if (a == null) return;
    a.worker.execute(
        () -> {
          List<TvLive.Channel> channels = null;
          String error = null;
          boolean fromCache = false;
          String usedUrl = "";
          try {
            Download download = downloadWithFallback();
            usedUrl = download.url;
            channels = parse(download.text);
            if (channels.isEmpty()) throw new IOException("播放列表为空");
            writeText(cacheM3u(a), download.text);
            writeText(cacheJson(a), toJson(channels));
          } catch (Throwable failure) {
            error = failure.getClass().getSimpleName() + ": " + failure.getMessage();
            channels = cached(a);
            fromCache = !channels.isEmpty();
          }
          final List<TvLive.Channel> result =
              channels == null ? withCurated(new ArrayList<>()) : withCurated(channels);
          final boolean cachedResult = fromCache;
          final String errorResult = error;
          final String finalUrl = usedUrl;
          AppLog.i(
              "IptvOrg",
              "fetch url="
                  + (finalUrl.isEmpty() ? URL_CN : finalUrl)
                  + " channels="
                  + result.size()
                  + " try="
                  + (finalUrl.startsWith("http://") ? "http" : "https")
                  + " fromCache="
                  + cachedResult
                  + (errorResult == null ? "" : " error=" + errorResult));
          if (a.ui == null) return;
          a.ui.post(() -> callback.done(result, cachedResult, errorResult));
        });
  }

  /** 清缓存后重新下载（源页「刷新开源»按钮）。 */
  static void refresh(final MainActivity a, final Callback callback) {
    cacheM3u(a).delete();
    cacheJson(a).delete();
    fetch(a, callback);
  }

  // ---------------- HTTP / 缓存 ----------------

  static final class Download {
    final String url;
    final String text;

    Download(String url, String text) {
      this.url = url;
      this.text = text;
    }
  }

  /** 1.9.151：https 证书链不认（老电视）时降级 http，再失败换中文语言列表。 */
  /**
   * 1.9.532：按多个镜像依次尝试下载 CN 频道列表。
   * 之前只尝试 github.io，一旦被网络拦截/超时就回退旧缓存（内有大量失效源）；
   * 现在轮询 github.io → jsdelivr → raw.githubusercontent → 中文语言列表，任一成功即用。
   */
  private static Download downloadWithFallback() throws Exception {
    String[] candidates = {
      URL_CN, URL_CN_JS, URL_CN_RAW, URL_CN_HTTP, URL_ZHO, URL_ZHO_HTTP
    };
    Exception last = null;
    for (String candidate : candidates) {
      try {
        String text = httpGet(candidate);
        if (text != null && (text.startsWith("#EXTM3U") || text.contains("#EXTINF:"))) {
          AppLog.i("IptvOrg", "try=" + candidate + " result=ok");
          return new Download(candidate, text);
        }
        AppLog.i("IptvOrg", "try=" + candidate + " result=empty");
      } catch (Exception error) {
        last = error;
        AppLog.i(
            "IptvOrg",
            "try=" + candidate + " result=fail reason=" + error.getClass().getSimpleName());
      }
    }
    if (last != null) throw last;
    throw new IOException("no iptv source available");
  }

  private static boolean isSslRelated(Throwable error) {
    for (Throwable t = error; t != null; t = t.getCause()) {
      if (t instanceof javax.net.ssl.SSLHandshakeException
          || t instanceof java.security.cert.CertificateException) return true;
    }
    return false;
  }

  /** 1.9.152：手动跟随最多 3 跳重定向（http 301→https 时若 SSL 失败按失败处理）。 */
  private static String httpGet(String address) throws IOException {
    String current = address;
    for (int hop = 0; hop <= 3; hop++) {
      HttpURLConnection connection = null;
      try {
        connection = (HttpURLConnection) new URL(current).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        // 手动处理重定向：老电视 http→https 跳转需要明确失败而不是自动吞掉
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "WhaleFall/1.9.152");
        int code = connection.getResponseCode();
        if (code >= 300 && code < 400) {
          String location = connection.getHeaderField("Location");
          if (location == null || location.isEmpty())
            throw new IOException("HTTP " + code + " no location");
          if (hop == 3) throw new IOException("HTTP redirect loop");
          current = new URL(new URL(current), location).toString();
          AppLog.i("IptvOrg", "redirect hop=" + (hop + 1) + " to=" + current);
          continue;
        }
        if (code != 200) throw new IOException("HTTP " + code);
        try (InputStream in = connection.getInputStream()) {
          return readStream(in);
        }
      } finally {
        if (connection != null) connection.disconnect();
      }
    }
    throw new IOException("HTTP redirect too many");
  }

  private static String readStream(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int n;
    while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
    return out.toString("UTF-8");
  }

  private static String readText(File file) throws IOException {
    try (InputStream in = new FileInputStream(file)) {
      return readStream(in);
    }
  }

  private static void writeText(File file, String text) throws IOException {
    try (FileOutputStream out = new FileOutputStream(file)) {
      out.write(text.getBytes(StandardCharsets.UTF_8));
    }
  }

  // ---------------- M3U 解析（手写，无新依赖） ----------------

  static List<TvLive.Channel> parse(String text) {
    List<TvLive.Channel> out = new ArrayList<>();
    if (text == null || text.isEmpty()) return out;
    String[] lines = text.split("\\r?\\n");
    String pendingName = null;
    String pendingGroup = "";
    for (String raw : lines) {
      String line = raw == null ? "" : raw.trim();
      if (line.isEmpty() || line.startsWith("#EXTM3U")) continue;
      if (line.startsWith("#EXTINF")) {
        pendingName = attr(line, "tvg-name");
        pendingGroup = attr(line, "group-title");
        if (pendingName == null || pendingName.trim().isEmpty()) {
          int comma = line.lastIndexOf(',');
          pendingName = comma >= 0 ? line.substring(comma + 1).trim() : "未命名频道";
        }
        continue;
      }
      if (line.startsWith("#")) continue;
      if (pendingName == null) continue;
      String name = pendingName.trim();
      if (name.isEmpty() || line.isEmpty()) {
        pendingName = null;
        continue;
      }
      String category = category(pendingGroup, name);
      // 1.9.533：IPTV 分组只保留央视频道（用户只需要央视，减少失效台干扰）
      if (!"央视".equals(category)) {
        pendingName = null;
        pendingGroup = "";
        continue;
      }
      String display = category + " · " + name;
      out.add(new TvLive.Channel(display, line, TvLive.GROUP_IPTV));
      pendingName = null;
      pendingGroup = "";
      if (out.size() >= 3000) break;
    }
    return out;
  }

  private static String attr(String line, String key) {
    String token = key + "=\"";
    int start = line.indexOf(token);
    if (start < 0) return null;
    start += token.length();
    int end = line.indexOf('"', start);
    return end > start ? line.substring(start, end) : null;
  }

  /** group-title → 央视 / 卫视 / 地方 / 其他。 */
  private static String category(String group, String name) {
    String g = (group == null ? "" : group).toLowerCase();
    String n = name == null ? "" : name.toLowerCase();
    if (g.contains("cctv") || g.contains("央视") || n.contains("cctv")) return "央视";
    if (g.contains("卫视") || n.contains("卫视")) return "卫视";
    if (g.contains("news")
        || g.contains("sports")
        || g.contains("movie")
        || g.contains("music")
        || g.contains("kids")
        || g.contains("documentary")
        || g.contains("education")
        || g.contains("entertainment")
        || g.contains("general")) return "地方";
    return "其他";
  }

  private static String toJson(List<TvLive.Channel> channels) {
    JSONArray array = new JSONArray();
    for (TvLive.Channel channel : channels) {
      try {
        JSONObject item = new JSONObject();
        item.put("name", channel.name);
        item.put("url", channel.url);
        array.put(item);
      } catch (Throwable ignored) {
      }
    }
    return array.toString();
  }

  private static List<TvLive.Channel> parseJson(String text) {
    List<TvLive.Channel> out = new ArrayList<>();
    try {
      JSONArray array = new JSONArray(text);
      for (int i = 0; i < array.length(); i++) {
        JSONObject item = array.optJSONObject(i);
        if (item == null) continue;
        String name = item.optString("name");
        String url = item.optString("url");
        if (name.isEmpty() || url.isEmpty()) continue;
        out.add(new TvLive.Channel(name, url, TvLive.GROUP_IPTV));
      }
    } catch (Throwable ignored) {
    }
    return out;
  }
}
