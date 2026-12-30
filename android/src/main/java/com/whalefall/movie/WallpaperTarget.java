package com.whalefall.movie;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import java.io.File;
import java.util.Locale;

/**
 * 1.9.555：分析设备屏幕档位与 H.264 硬件编码能力，为动态壁纸选择 1K/2K/4K 目标。
 *
 * <p>TV 1920×1080 会选 1K（1920×1080@60）；2K/4K 屏按同样逻辑选 2K/4K，但如果本机编码器
 * 不支持对应分辨率/帧率则自动降档，避免生成设备自己放不了的壁纸。
 */
final class WallpaperTarget {
  final String label;
  final int width;
  final int height;
  final int fps;
  final int bitrate;
  final String encoder;

  private WallpaperTarget(
      String label, int width, int height, int fps, int bitrate, String encoder) {
    this.label = label;
    this.width = width;
    this.height = height;
    this.fps = fps;
    this.bitrate = bitrate;
    this.encoder = encoder;
  }

  static final class Probe {
    int width;
    int height;
    float fps;
    String mime = "";
  }

  static Probe probe(File file) {
    Probe out = new Probe();
    if (file == null || !file.isFile()) return out;
    MediaExtractor ex = null;
    try {
      ex = new MediaExtractor();
      ex.setDataSource(file.getAbsolutePath());
      for (int i = 0; i < ex.getTrackCount(); i++) {
        MediaFormat f = ex.getTrackFormat(i);
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (mime == null || !mime.startsWith("video/")) continue;
        out.mime = mime;
        try {
          out.width = f.getInteger(MediaFormat.KEY_WIDTH);
          out.height = f.getInteger(MediaFormat.KEY_HEIGHT);
        } catch (Throwable ignored) {
        }
        try {
          if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            try {
              out.fps = f.getInteger(MediaFormat.KEY_FRAME_RATE);
            } catch (Throwable ignored) {
              out.fps = f.getFloat(MediaFormat.KEY_FRAME_RATE);
            }
          }
        } catch (Throwable ignored) {
        }
        break;
      }
    } catch (Throwable ignored) {
    } finally {
      try {
        if (ex != null) ex.release();
      } catch (Throwable ignored) {
      }
    }
    return out;
  }

  static WallpaperTarget detect(MainActivity a, int srcW, int srcH, float srcFps) {
    String res = a == null || a.resClass == null ? "1K" : a.resClass;
    int screenLong = "4K".equals(res) ? 3840 : ("2K".equals(res) ? 2560 : 1920);
    int screenShort = "4K".equals(res) ? 2160 : ("2K".equals(res) ? 1440 : 1080);
    // 1.9.564：按解码器真实分辨率能力选档，不再按“旧电视/界面分辨率”硬压 1K。
    // 此机屏幕系统模式可能仍报 1080p，但 AVC/HEVC 解码器支持 4K；4K 源应保留 4K。
    int[][] caps = {{4096, 2304}, {2560, 1440}, {1920, 1080}};
    String[] labels = {"4K", "2K", "1K"};
    // 1K 源不外扩；4K/2K 源从对应档位开始，仅当解码器不支持时逐档降级。
    int sourceTier = 2;
    if (srcW > 0 && srcH > 0) {
      int longSide = Math.max(srcW, srcH);
      int shortSide = Math.min(srcW, srcH);
      if (longSide >= 3840 || shortSide >= 2160) sourceTier = 0;
      else if (longSide >= 2560 || shortSide >= 1440) sourceTier = 1;
    }
    String decoderName = "";
    for (int i = sourceTier; i < caps.length; i++) {
      int[] size = caps[i];
      boolean landscape = srcW <= 0 || srcH <= 0 || srcW >= srcH;
      int width = landscape ? size[0] : size[1];
      int height = landscape ? size[1] : size[0];
      int probeW = width, probeH = height;
      if (srcW > 0 && srcH > 0) {
        float fit = Math.min(1f, Math.min(width / (float) srcW, height / (float) srcH));
        probeW = even(Math.max(2, Math.round(srcW * fit)));
        probeH = even(Math.max(2, Math.round(srcH * fit)));
      }
      DecoderChoice choice = findDecoderSize(probeW, probeH);
      if (choice == null) continue;
      String label = labels[i];
      int fps = srcFps <= 0f ? 60 : Math.max(24, Math.min(120, Math.round(srcFps)));
      int bitrate = bitrateFor(label, fps);
      WallpaperTarget target =
          new WallpaperTarget(label, width, height, fps, bitrate, choice.name);
      AppLog.i(
          "Wallpaper",
          "target label="
              + label
              + " size="
              + width
              + "x"
              + height
              + " fps="
              + fps
              + " bitrate="
              + bitrate
              + " screen="
              + screenLong
              + "x"
              + screenShort
              + " resClass="
              + res
              + " source="
              + srcW
              + "x"
              + srcH
              + "@"
              + Math.round(srcFps)
              + " decoder="
              + choice.name);
      return target;
    }
    WallpaperTarget fallback =
        new WallpaperTarget("1K", 1920, 1080, 60, 6_000_000, decoderName);
    AppLog.i("Wallpaper", "target fallback label=1K no-decoder");
    return fallback;
  }

  static WallpaperTarget detect(MainActivity a, File file) {
    Probe p = probe(file);
    return detect(a, p.width, p.height, p.fps);
  }

  /** 1.9.557：源文件先过解码能力检查；4K120 这种本机解不了的视频无法在电视上转码。 */
  static boolean sourceDecodable(Probe p) {
    if (p == null || p.width <= 0 || p.height <= 0 || p.mime == null || p.mime.isEmpty()) {
      return false;
    }
    float fps = p.fps <= 0f ? 30f : p.fps;
    try {
      for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
        if (info.isEncoder()) continue;
        for (String type : info.getSupportedTypes()) {
          if (!p.mime.equalsIgnoreCase(type)) continue;
          try {
            MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(type);
            MediaCodecInfo.VideoCapabilities vc = caps.getVideoCapabilities();
            if (vc == null) continue;
            boolean ok = false;
            try {
              ok =
                  vc.areSizeAndRateSupported(p.width, p.height, fps)
                      || vc.areSizeAndRateSupported(p.height, p.width, fps);
            } catch (Throwable ignored) {
            }
            if (ok) return true;
          } catch (Throwable ignored) {
          }
        }
      }
    } catch (Throwable ignored) {
    }
    return false;
  }

  static boolean needsTranscode(WallpaperTarget t, int srcW, int srcH, float srcFps) {
    if (t == null) return false;
    // 1.9.564：分辨率在设备档位内时不再因容器 120fps 强行转码。
    // 这台机器容器 4K120 实际是重复帧；此前 1K 降级/拒绝就是 fps 判断造成的。
    return srcW > t.width || srcH > t.height;
  }

  private static int bitrateFor(String label, int fps) {
    int base;
    if ("4K".equals(label)) base = 20_000_000;
    else if ("2K".equals(label)) base = 12_000_000;
    else base = 7_000_000;
    return Math.round(base * (fps >= 60 ? 1.25f : 1f));
  }

  private static final class DecoderChoice {
    String name;
  }

  private static DecoderChoice findDecoderSize(int w, int h) {
    try {
      for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
        if (info.isEncoder()) continue;
        for (String type : info.getSupportedTypes()) {
          if (!"video/avc".equalsIgnoreCase(type)
              && !"video/hevc".equalsIgnoreCase(type)) continue;
          try {
            MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(type);
            MediaCodecInfo.VideoCapabilities vc = caps.getVideoCapabilities();
            if (vc == null) continue;
            boolean ok = false;
            try {
              ok = vc.isSizeSupported(w, h) || vc.isSizeSupported(h, w);
            } catch (Throwable ignored) {
            }
            if (!ok) continue;
            DecoderChoice choice = new DecoderChoice();
            choice.name = info.getName();
            return choice;
          } catch (Throwable ignored) {
          }
        }
      }
    } catch (Throwable ignored) {
    }
    return null;
  }

  private static DecoderChoice findDecoder(int w, int h, int fps) {
    try {
      for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
        if (info.isEncoder()) continue;
        for (String type : info.getSupportedTypes()) {
          if (!"video/avc".equalsIgnoreCase(type)) continue;
          try {
            MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(type);
            MediaCodecInfo.VideoCapabilities vc = caps.getVideoCapabilities();
            if (vc == null) continue;
            boolean ok = false;
            try {
              ok =
                  vc.areSizeAndRateSupported(w, h, fps)
                      || vc.areSizeAndRateSupported(h, w, fps);
            } catch (Throwable ignored) {
            }
            if (!ok) continue;
            DecoderChoice choice = new DecoderChoice();
            choice.name = info.getName();
            return choice;
          } catch (Throwable ignored) {
          }
        }
      }
    } catch (Throwable ignored) {
    }
    return null;
  }

  private static int even(int v) {
    return Math.max(2, v & ~1);
  }
}
