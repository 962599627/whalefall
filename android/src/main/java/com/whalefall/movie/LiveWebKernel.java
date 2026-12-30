package com.whalefall.movie;

import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * 1.9.147：网页直播 / 网页播放的 WebView 内核选择（自动 → 腾讯 X5 → 系统）。
 *
 * <p>X5（TBS）通过反射加载：tbssdk 是可选的 {@code libs/tbssdk-*.jar}，未打包/初始化失败时
 * 自动回退系统 WebView 并 toast 提示。页面只持有 {@link Page} 包装，不关心具体内核。
 */
final class LiveWebKernel {
  static final String AUTO = "auto", X5 = "x5", SYSTEM = "system";
  private static final String TAG = "LiveKernel";
  private static final String UA =
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
          + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

  private LiveWebKernel() {}

  /** 页面加载失败回调（系统内核可收到；X5 基本 client 不保证）。 */
  interface ErrorSink {
    void onLoadError(String description);
  }

  /** 1.9.532：TV 网页直播检测到真实媒体地址时交给原生 ExoPlayer 硬解。 */
  interface MediaSink {
    void onMedia(String url, String referer, String cookie);
  }

  static String userAgent() {
    return UA;
  }

  static String mode(MainActivity a) {
    String value = a == null ? AUTO : a.prefs.getString(Prefs.LIVE_WEB_KERNEL, AUTO);
    if (X5.equals(value) || SYSTEM.equals(value)) return value;
    return AUTO;
  }

  static String label(String mode) {
    if (X5.equals(mode)) return "腾讯 X5";
    if (SYSTEM.equals(mode)) return "系统 WebView";
    return "自动";
  }

  /** 自动 → 腾讯 X5 → 系统 → 自动。 */
  static String cycle(String mode) {
    if (X5.equals(mode)) return SYSTEM;
    if (SYSTEM.equals(mode)) return AUTO;
    return X5;
  }

  /** 1.9.150 构建修复：X5 SDK 未集成（tbssdk jar 仅 export 接口），一律系统 WebView。 */
  static Page create(MainActivity a, ErrorSink sink) {
    return create(a, sink, null);
  }

  static Page create(MainActivity a, ErrorSink sink, MediaSink mediaSink) {
    String mode = mode(a);
    if (X5.equals(mode) || AUTO.equals(mode)) {
      AppLog.i(TAG, "mode=" + mode + " used=system reason=x5-sdk-missing");
      if (X5.equals(mode)) a.toast("X5 SDK 未集成，使用系统 WebView");
    } else {
      AppLog.i(TAG, "mode=" + mode + " used=system reason=mode-system");
    }
    try {
      return createSystem(a, sink, mediaSink);
    } catch (Throwable error) {
      AppLog.w(TAG, "system webview create failed", error);
      a.toast("网页组件不可用，请重启应用");
      android.widget.TextView fallback = new android.widget.TextView(a);
      fallback.setText("网页组件加载失败\n请返回后重试");
      fallback.setGravity(android.view.Gravity.CENTER);
      fallback.setTextColor(0xffffffff);
      Page page = new Page(fallback, false, sink);
      page.loadFailedStatic = true;
      AppLog.i(TAG, "mode=" + mode + " used=system reason=system-create-failed");
      return page;
    }
  }

  private static void log(String mode, boolean x5) {
    AppLog.i(TAG, "mode=" + mode + " used=" + (x5 ? "x5" : "system"));
  }

  static boolean isMediaUrl(String url) {
    if (url == null) return false;
    String low = url.toLowerCase(java.util.Locale.ROOT);
    if (low.startsWith("blob:") || low.startsWith("data:")) return false;
    // 1.9.538：只看 URL 路径（去掉 ?query），避免把 CCTV 埋点 p.data.cctv.com 的
    // streamUrl=...m3u8 统计请求误判成直播流（ExoPlayer 解析到 JSON 报 3002）。
    int q = low.indexOf('?');
    String path = q >= 0 ? low.substring(0, q) : low;
    int h = path.indexOf('#');
    if (h >= 0) path = path.substring(0, h);
    if (path.contains("p.data.cctv.com/play.")) return false;
    // 1.9.541：央视官网的 cdrmld... 是 CDRM/DRM 加密流，ExoPlayer 无商业 DRM 解密
    // 会出绿色花屏但音频正常；这类流交回 WebView 官方播放器播放，不切原生。
    if (path.contains("cdrmld")) return false;
    // 直播只认 HLS/FLV/MPD；mp4 常是网页广告/预览片段
    return path.contains(".m3u8") || path.contains(".flv") || path.contains(".mpd");
  }

  /** 1.9.532：注入 JS 探针，捕获网页播放器设置的媒体地址，交原生 ExoPlayer。 */
  static final String HOOK_JS =
      "(function(){"
          + "if(window.__wlMediaHook)return;window.__wlMediaHook=1;"
          + "try{window.RTCPeerConnection=undefined;window.webkitRTCPeerConnection=undefined;window.RTCDataChannel=undefined;}catch(e){}"
          + "function R(u){try{if(u&&/\\.(m3u8|flv|mpd|mp4)/i.test(String(u)))console.log('WHALEMEDIA:'+u)}catch(e){}}"
          + "try{var f=window.fetch;if(f){window.fetch=function(i,o){try{var u=(typeof i==='string')?i:(i&&i.url);R(u)}catch(e){}return f.apply(this,arguments)}}}catch(e){}"
          + "try{var o=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){try{R(u)}catch(e){}return o.apply(this,arguments)}}catch(e){}"
          + "try{var d=Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype,'src');Object.defineProperty(HTMLMediaElement.prototype,'src',{configurable:true,get:function(){return d.get.call(this)},set:function(v){try{R(v)}catch(e){}return d.set.call(this,v)}})}catch(e){}"
          + "try{setInterval(function(){try{"
          + "if(window.Hls&&window.Hls.prototype&&!window.__wlHls){window.__wlHls=1;var p=window.Hls.prototype;if(p.loadSource){var ls=p.loadSource;p.loadSource=function(u){try{R(u)}catch(e){}return ls.apply(this,arguments)}}}"
          + "var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){var u=vs[i].currentSrc||vs[i].src;if(u)R(u)}"
          + "}catch(e){}},800)}catch(e){}"
          + "})();";

  /** 系统 WebView（现状行为：JS/DOM/媒体自动播放 + 错误回调 + 全屏视频）。 */
  private static Page createSystem(
      final MainActivity a, final ErrorSink sink, final MediaSink mediaSink) {
    final WebView view = new WebView(a);
    try {
      // 1.9.534：记录实际硬件加速状态；若窗口未开硬件加速则强制 WebView 硬件层
      boolean winFlag =
          (a.getWindow().getAttributes().flags
                  & android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
              != 0;
      AppLog.i(
          TAG,
          "webview hardwareAccelerated="
              + view.isHardwareAccelerated()
              + " windowFlag="
              + winFlag
              + " sdk="
              + android.os.Build.VERSION.SDK_INT);
      if (!view.isHardwareAccelerated()) {
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
      }
    } catch (Throwable ignored) {
    }
    WebSettings settings = view.getSettings();
    settings.setJavaScriptEnabled(true);
    settings.setDomStorageEnabled(true);
    settings.setMediaPlaybackRequiresUserGesture(false);
    try {
      settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
    } catch (Throwable ignored) {
    }
    settings.setUserAgentString(UA);
    final Page page = new Page(view, false, sink);
    final java.util.concurrent.atomic.AtomicBoolean mediaHandled =
        new java.util.concurrent.atomic.AtomicBoolean(false);
    final String[] pageUrlHolder = {""};
    view.setWebViewClient(
        new WebViewClient() {
          private void handleMedia(String url, String referer) {
            if (mediaSink == null || url == null || url.isEmpty()) return;
            if (!isMediaUrl(url)) return;
            if (!mediaHandled.compareAndSet(false, true)) return;
            final String mediaUrl = url;
            final String ref = referer == null || referer.isEmpty() ? url : referer;
            AppLog.i("WebLive", "media intercept url=" + mediaUrl);
            // 1.9.536：CookieManager/媒体回调统一回主线程，避免后台线程访问 WebView/Chromium 抛异常
            a.ui.post(
                () -> {
                  try {
                    String cookie = "";
                    try {
                      cookie = CookieManager.getInstance().getCookie(mediaUrl);
                    } catch (Throwable ignored) {
                    }
                    mediaSink.onMedia(mediaUrl, ref, cookie == null ? "" : cookie);
                  } catch (Throwable error) {
                    mediaHandled.set(false);
                    AppLog.i("WebLive", "handoff failed=" + error.getClass().getSimpleName());
                  }
                });
          }

          @Override
          public android.webkit.WebResourceResponse shouldInterceptRequest(
              WebView wv, android.webkit.WebResourceRequest request) {
            try {
              if (request != null && request.getUrl() != null) {
                handleMedia(request.getUrl().toString(), pageUrlHolder[0]);
              }
            } catch (Throwable ignored) {
            }
            return null;
          }

          @Override
          @SuppressWarnings("deprecation")
          public android.webkit.WebResourceResponse shouldInterceptRequest(
              WebView wv, String url) {
            try {
              handleMedia(url, wv.getUrl());
            } catch (Throwable ignored) {
            }
            return null;
          }

          @Override
          public void onPageStarted(WebView wv, String url, android.graphics.Bitmap favicon) {
            pageUrlHolder[0] = url == null ? "" : url;
            try {
              // 1.9.533：页面脚本执行前先装 hook，避免播放器先缓存原始 XHR/fetch/Hls
              wv.evaluateJavascript(HOOK_JS, null);
            } catch (Throwable ignored) {
            }
          }

          @Override
          public void onPageFinished(WebView wv, String url) {
            pageUrlHolder[0] = url == null ? "" : url;
            page.markLoaded();
            try {
              wv.evaluateJavascript(HOOK_JS, null);
              // 再扫一次当前 video 的 currentSrc，覆盖 onPageFinished 前已设好的流
              wv.evaluateJavascript(
                  "(function(){try{var vs=document.querySelectorAll('video');"
                      + "for(var i=0;i<vs.length;i++){var u=vs[i].currentSrc||vs[i].src;"
                      + "if(u&&/\\.(m3u8|flv|mpd|mp4)/i.test(u))console.log('WHALEMEDIA:'+u);}}catch(e){}})();",
                  null);
            } catch (Throwable ignored) {
            }
          }

          @Override
          public void onLoadResource(WebView wv, String url) {
            try {
              handleMedia(url, pageUrlHolder[0]);
            } catch (Throwable ignored) {
            }
          }

          @Override
          public void onReceivedError(
              WebView wv, int code, String desc, String failingUrl) {
            AppLog.i("WebView", "error code=" + code + " desc=" + desc);
            if (sink != null) sink.onLoadError(desc);
          }
        });
    view.setWebChromeClient(
        new WebChromeClient() {
          @Override
          public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
            try {
              if (cm != null
                  && cm.message() != null
                  && cm.message().startsWith("WHALEMEDIA:")) {
                String url = cm.message().substring("WHALEMEDIA:".length());
                if (mediaSink != null
                    && isMediaUrl(url)
                    && mediaHandled.compareAndSet(false, true)) {
                  String cookie = "";
                  try {
                    cookie = CookieManager.getInstance().getCookie(url);
                  } catch (Throwable ignored) {
                  }
                  final String mediaUrl = url;
                  final String ref = pageUrlHolder[0].isEmpty() ? mediaUrl : pageUrlHolder[0];
                  final String ck = cookie == null ? "" : cookie;
                  AppLog.i("WebLive", "media js url=" + mediaUrl);
                  a.ui.post(
                      () -> {
                        try {
                          mediaSink.onMedia(mediaUrl, ref, ck);
                        } catch (Throwable ignored) {
                        }
                      });
                }
              }
            } catch (Throwable ignored) {
            }
            return false;
          }

          @Override
          public void onShowCustomView(View v, CustomViewCallback callback) {
            page.enterFullscreen(a, v, callback);
          }

          @Override
          public void onHideCustomView() {
            page.exitFullscreen();
          }
        });
    return page;
  }

  /** 注入网页播放的网盘 Cookie（1.9.150：X5 未集成，仅系统 CookieManager）。 */
  static void setCookies(String base, String cookie, boolean x5) {
    if (cookie == null || cookie.isEmpty()) return;
    try {
      CookieManager cookies = CookieManager.getInstance();
      cookies.setAcceptCookie(true);
      for (String pair : cookie.split(";")) {
        String value = pair.trim();
        if (value.isEmpty() || !value.contains("=")) continue;
        cookies.setCookie(base, value + "; path=/");
      }
      cookies.flush();
    } catch (Throwable error) {
      AppLog.w(TAG, "setCookies failed", error);
    }
  }

  /** 页面持有的 WebView 包装：统一 loadUrl/reload/destroy/全屏处理。 */
  static final class Page {
    final View view;
    final boolean x5;
    java.lang.reflect.Method x5LoadUrl, x5Reload, x5StopLoading, x5Destroy;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    // 1.9.148：加载超时兜底与错误提示
    private ErrorSink sink;
    private boolean loaded;
    private Runnable loadTimeout;
    boolean loadFailedStatic;

    Page(View view, boolean x5) {
      this(view, x5, null);
    }

    Page(View view, boolean x5, ErrorSink sink) {
      this.view = view;
      this.x5 = x5;
      this.sink = sink;
    }

    void markLoaded() {
      loaded = true;
      if (loadTimeout != null) {
        view.removeCallbacks(loadTimeout);
        loadTimeout = null;
      }
    }

    private void reportLoadError(String description) {
      if (loaded) return;
      loaded = true;
      if (loadTimeout != null) {
        view.removeCallbacks(loadTimeout);
        loadTimeout = null;
      }
      AppLog.i(TAG, "load error x5=" + x5 + " desc=" + description);
      if (sink != null) sink.onLoadError(description);
      else if (view.getContext() instanceof MainActivity)
        ((MainActivity) view.getContext()).toast("网页加载失败");
    }

    void loadUrl(String url) {
      try {
        if (x5) {
          if (x5LoadUrl != null) x5LoadUrl.invoke(view, url);
        } else if (view instanceof WebView) {
          ((WebView) view).loadUrl(url);
        } else {
          return;
        }
        loaded = false;
        if (loadTimeout != null) view.removeCallbacks(loadTimeout);
        loadTimeout = () -> reportLoadError("timeout");
        view.postDelayed(loadTimeout, 12000);
      } catch (Throwable error) {
        AppLog.w(TAG, "loadUrl failed x5=" + x5, error);
        reportLoadError(error.getClass().getSimpleName());
      }
    }

    void reload() {
      try {
        if (x5) {
          if (x5Reload != null) x5Reload.invoke(view);
        } else {
          ((WebView) view).reload();
        }
      } catch (Throwable ignored) {
      }
    }

    void stopLoading() {
      try {
        if (x5) {
          if (x5StopLoading != null) x5StopLoading.invoke(view);
        } else {
          ((WebView) view).stopLoading();
        }
      } catch (Throwable ignored) {
      }
    }

    void destroy() {
      try {
        if (x5) {
          if (x5Destroy != null) x5Destroy.invoke(view);
        } else {
          ((WebView) view).destroy();
        }
      } catch (Throwable ignored) {
      }
    }

    boolean fullscreen() {
      return fullscreenView != null;
    }

    void enterFullscreen(
        MainActivity a, View v, WebChromeClient.CustomViewCallback callback) {
      fullscreenView = v;
      fullscreenCallback = callback;
      if (a != null && a.root != null) {
        a.root.addView(v, new FrameLayout.LayoutParams(-1, -1));
      }
    }

    /** @return 是否真的退出了全屏。 */
    boolean exitFullscreen() {
      if (fullscreenView == null) return false;
      if (fullscreenView.getParent() instanceof ViewGroup) {
        ((ViewGroup) fullscreenView.getParent()).removeView(fullscreenView);
      }
      fullscreenView = null;
      if (fullscreenCallback != null) {
        try {
          fullscreenCallback.onCustomViewHidden();
        } catch (Throwable ignored) {
        }
        fullscreenCallback = null;
      }
      return true;
    }
  }
}
