package com.whalefall.movie;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 1.9.545：TV 端央视频道的非 DRM HLS 源。
 *
 * <p>央视官网 tv.cctv.com 的直播流是 CDRM/DRM + MSE(hls.js) 播放，ExoPlayer 不能解密；
 * WebView 里 hls.js 在渲染主线程做 TS 转封装，TCL 电视上 CrRendererMain 可占 90% CPU
 * 导致 92% 帧 jank。这里改用公开的清晰 HLS 源，直接交给 NativeLiveScreen/ExoPlayer
 * 原生硬解。CCTV-16、4K、8K 暂无稳定源，继续走 WebView。
 *
 * <p>源来自公开列表（2026-12-30 验证至少可完成 ffprobe/ffmpeg 解码）：
 * best-fan/iptv-sources、feijiang1558-collab/cctv-iptv。每个频道第一条为主源，
 * 失败时 NativeLiveScreen 会依次尝试后面的备用源。
 */
final class CctvNativeSources {
  private CctvNativeSources() {}

  private static final Pattern NUMBER = Pattern.compile("^CCTV[-\\s]*(\\d+)");

  static List<String> urls(String channelName) {
    String key = key(channelName);
    if (key == null) return Collections.emptyList();
    switch (key) {
      case "1":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV1",
            "http://116.77.33.98:44330/tsfile/live/0001_1.m3u8?key=txiptv&playlive=0&authid=0");
      case "2":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV2",
            "http://shangyan-livod-cdn.cmsrict.com/gitv_live/G_CCTV-2-HQ/G_CCTV-2-HQ.m3u8");
      case "3":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV3",
            "http://63.141.230.178:82/gslb/zbdq5.m3u8?id=cctv3hd",
            "http://113.26.251.182:8009/hls/3/index.m3u8");
      case "4":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV4",
            "http://222.223.41.27:8888/hls/4/index.m3u8");
      case "5":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV5",
            "http://222.223.41.27:8888/hls/5/index.m3u8");
      case "5+":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV5p",
            "http://38.75.136.137:98/gslb/dsdqbv/cctv5p.m3u8?auth=test20251009");
      case "6":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV6",
            "http://shangyan-livod-cdn.cmsrict.com/gitv_live/G_CCTV-6-HQ/G_CCTV-6-HQ.m3u8");
      case "7":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV7",
            "http://8.138.7.223/so/tool/live/20261201111447_00006.m3u8");
      case "8":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV8",
            "http://121.57.88.206:898/hls/8/index.m3u8");
      case "9":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV9",
            "http://63.141.230.178:82/gslb/zbdq5.m3u8?id=cctv9hd");
      case "10":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV10",
            "http://shangyan-livod-cdn.cmsrict.com/gitv_live/G_CCTV-10-HQ/G_CCTV-10-HQ.m3u8");
      case "11":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV11",
            "http://59.172.112.202:8000/hls/11/index.m3u8");
      case "12":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV12",
            "http://107.150.60.122/live/cctv12hd.m3u8");
      case "13":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV13",
            "http://63.141.230.178:82/gslb/zbdq5.m3u8?id=cctv13hd");
      case "14":
        return list("http://101.35.240.114:88/live.php?id=CCTV14");
      case "15":
        return list(
            "http://101.35.240.114:88/live.php?id=CCTV15",
            "http://gmxw.7766.org:808/hls/102/index.m3u8");
      case "17":
        return list("http://101.35.240.114:88/live.php?id=CCTV17");
      default:
        return Collections.emptyList();
    }
  }

  private static String key(String channelName) {
    if (channelName == null) return null;
    String n = channelName.trim().toUpperCase(Locale.ROOT);
    if (n.startsWith("CCTV-5+") || n.startsWith("CCTV5+")) return "5+";
    if (n.startsWith("CCTV-4K") || n.startsWith("CCTV-8K")) return null;
    Matcher m = NUMBER.matcher(n);
    if (!m.find()) return null;
    return m.group(1);
  }

  private static List<String> list(String... urls) {
    List<String> out = new ArrayList<>();
    for (String url : urls) if (url != null && !url.isEmpty()) out.add(url);
    return out;
  }
}
