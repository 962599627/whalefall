package com.whalefall.movie;

import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 1.9.539：仅监听 127.0.0.1 的 AI / ADB 调试桥（默认端口 8765）。
 *
 * <p>用法：adb forward tcp:8765 tcp:8765，然后 curl http://127.0.0.1:8765/state。
 * 只给 DSH/ADB 调试用：能看页面/焦点/播放器/WebView/日志，并能按 tag 点击/聚焦/发按键。
 * 不暴露 Cookie、URL 里的 token 或任何账号信息。
 */
final class AiBridge {
  private static final int DEFAULT_PORT = 8765;
  private static ServerSocket server;
  private static volatile boolean started;
  private static volatile boolean stopping;

  private AiBridge() {}

  static void start(final MainActivity a) {
    if (a == null || started) return;
    try {
      if (!a.prefs.getBoolean("ai_bridge_enabled", true)) return;
    } catch (Throwable ignored) {
      return;
    }
    started = true;
    Thread t =
        new Thread(
            () -> {
              try {
                int port = DEFAULT_PORT;
                try {
                  port = a.prefs.getInt("ai_bridge_port", DEFAULT_PORT);
                } catch (Throwable ignored) {
                }
                ServerSocket ss =
                    new ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"));
                server = ss;
                AppLog.i("AiBridge", "listening 127.0.0.1:" + port);
                while (!stopping) {
                  Socket s = null;
                  try {
                    s = ss.accept();
                    s.setSoTimeout(5000);
                    handle(s);
                  } catch (Throwable error) {
                    if (!stopping) AppLog.i("AiBridge", "accept/handle error=" + error);
                  } finally {
                    try {
                      if (s != null) s.close();
                    } catch (Throwable ignored) {
                    }
                  }
                }
              } catch (Throwable error) {
                started = false;
                AppLog.i("AiBridge", "start failed=" + error);
              }
            },
            "AiBridge");
    t.setDaemon(true);
    t.start();
  }

  static void stop() {
    stopping = true;
    try {
      if (server != null) server.close();
    } catch (Throwable ignored) {
    }
    server = null;
    started = false;
  }

  private static void handle(Socket socket) throws Exception {
    BufferedReader reader =
        new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
    String request = reader.readLine();
    if (request == null || request.isEmpty()) return;
    String[] parts = request.split(" ");
    String method = parts.length > 0 ? parts[0] : "GET";
    String target = parts.length > 1 ? parts[1] : "/";
    int contentLength = 0;
    String line;
    while ((line = reader.readLine()) != null && !line.isEmpty()) {
      int idx = line.indexOf(':');
      if (idx > 0 && line.substring(0, idx).trim().equalsIgnoreCase("Content-Length")) {
        try {
          contentLength = Integer.parseInt(line.substring(idx + 1).trim());
        } catch (Throwable ignored) {
        }
      }
    }
    StringBuilder body = new StringBuilder();
    if (contentLength > 0 && contentLength < 65536) {
      char[] buf = new char[contentLength];
      int n = reader.read(buf, 0, contentLength);
      if (n > 0) body.append(buf, 0, n);
    }
    String path = target;
    String query = "";
    int q = target.indexOf('?');
    if (q >= 0) {
      path = target.substring(0, q);
      query = target.substring(q + 1);
    }
    JSONObject result;
    int status = 200;
    try {
      if ("GET".equals(method) && "/ping".equals(path)) {
        result = new JSONObject();
        result.put("ok", true);
        result.put("service", "whalefall-ai-bridge");
      } else if ("GET".equals(method) && "/state".equals(path)) {
        result = stateJson();
      } else if ("GET".equals(method) && "/views".equals(path)) {
        result = viewsJson();
      } else if ("GET".equals(method) && "/logs".equals(path)) {
        result = logsJson(parseQuery(query));
      } else if (("POST".equals(method) || "GET".equals(method))
          && ("/action".equals(path) || path.startsWith("/action/"))) {
        result = actionJson(method, path, parseQuery(query), body.toString());
      } else {
        status = 404;
        result = new JSONObject();
        result.put("ok", false);
        result.put("error", "not found: " + path);
      }
    } catch (Throwable error) {
      status = 500;
      result = new JSONObject();
      result.put("ok", false);
      result.put("error", String.valueOf(error));
    }
    byte[] bytes = result.toString().getBytes("UTF-8");
    OutputStream out = socket.getOutputStream();
    String header =
        "HTTP/1.1 "
            + status
            + (status == 200 ? " OK" : " ERROR")
            + "\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
            + bytes.length
            + "\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n";
    out.write(header.getBytes("UTF-8"));
    out.write(bytes);
    out.flush();
  }

  private static JSONObject parseQuery(String query) {
    JSONObject out = new JSONObject();
    try {
      if (query == null || query.isEmpty()) return out;
      for (String pair : query.split("&")) {
        int eq = pair.indexOf('=');
        String k = eq >= 0 ? pair.substring(0, eq) : pair;
        String v = eq >= 0 ? pair.substring(eq + 1) : "";
        out.put(
            URLDecoder.decode(k, "UTF-8"),
            URLDecoder.decode(v, "UTF-8"));
      }
    } catch (Throwable ignored) {
    }
    return out;
  }

  private static JSONObject runOnMain(MainActivity a, final Runnable r, long timeoutMs)
      throws Exception {
    if (a == null) return new JSONObject().put("ok", false).put("error", "no activity");
    final CountDownLatch latch = new CountDownLatch(1);
    final Throwable[] err = {null};
    a.ui.post(
        () -> {
          try {
            r.run();
          } catch (Throwable t) {
            err[0] = t;
          } finally {
            latch.countDown();
          }
        });
    latch.await(timeoutMs, TimeUnit.MILLISECONDS);
    if (err[0] != null) throw new RuntimeException(err[0]);
    return new JSONObject().put("ok", true);
  }

  private static JSONObject stateJson() throws Exception {
    final MainActivity a = MainActivity.activeActivity;
    final JSONObject out = new JSONObject();
    if (a == null) return out.put("ok", false).put("error", "no active activity");
    runOnMain(
        a,
        () -> {
          try {
            out.put("ok", true);
            try {
              android.content.pm.PackageInfo pi =
                  a.getPackageManager().getPackageInfo(a.getPackageName(), 0);
              out.put("versionName", pi.versionName);
              out.put("versionCode", pi.versionCode);
            } catch (Throwable ignored) {
            }
            out.put("page", a.pageTagForLog());
            out.put("miniMode", a.miniMode);
            out.put("expandedOverDetail", a.expandedOverDetail);
            out.put("controlsVisible", a.controlsVisible);
            out.put("prepared", a.prepared);
            out.put("playing", a.playing);
            out.put("foreground", a.foreground);
            out.put("playerNull", a.player == null);
            out.put("isTvDevice", a.isTvDevice());
            if (a.current != null) {
              out.put("currentPlayer", a.current.player);
              out.put("currentDetail", a.current.detail);
              out.put("currentHome", a.current.home);
              out.put("savedFocus", a.current.focus == null ? "" : a.current.focus);
            }
            View f = a.getCurrentFocus();
            JSONObject focus = new JSONObject();
            if (f != null) {
              focus.put("tag", f.getTag() == null ? "" : String.valueOf(f.getTag()));
              focus.put("class", f.getClass().getName());
              focus.put("shown", f.isShown());
              int[] loc = new int[2];
              f.getLocationOnScreen(loc);
              JSONArray rect = new JSONArray();
              rect.put(loc[0]);
              rect.put(loc[1]);
              rect.put(f.getWidth());
              rect.put(f.getHeight());
              focus.put("rect", rect);
            }
            out.put("focus", f == null ? JSONObject.NULL : focus);
            if (a.player != null) {
              try {
                out.put("player", a.player.debugInfoOnMain(a));
              } catch (Throwable error) {
                out.put("playerError", String.valueOf(error));
              }
            }
            try {
              out.put("nativeLive", NativeLiveScreen.debugInfoOnMain());
            } catch (Throwable ignored) {
            }
            try {
              View status = findByTag(a.root, "native-live-status");
              if (status instanceof android.widget.TextView) {
                out.put("statusText", ((android.widget.TextView) status).getText().toString());
              }
            } catch (Throwable ignored) {
            }
            try {
              WebView web = findWebView(a.root);
              if (web != null) {
                JSONObject w = new JSONObject();
                w.put("url", sanitizeUrl(web.getUrl()));
                w.put("progress", web.getProgress());
                w.put("title", String.valueOf(web.getTitle()));
                try {
                  w.put("hardwareAccelerated", web.isHardwareAccelerated());
                  w.put("layerType", web.getLayerType());
                  w.put("width", web.getWidth());
                  w.put("height", web.getHeight());
                } catch (Throwable ignored) {
                }
                out.put("webview", w);
              }
            } catch (Throwable error) {
              out.put("webviewError", String.valueOf(error));
            }
          } catch (Throwable error) {
            try {
              out.put("error", String.valueOf(error));
            } catch (Throwable ignored) {
            }
          }
        },
        3000);
    return out;
  }

  private static JSONObject viewsJson() throws Exception {
    final MainActivity a = MainActivity.activeActivity;
    final JSONObject out = new JSONObject();
    if (a == null) return out.put("ok", false).put("error", "no active activity");
    runOnMain(
        a,
        () -> {
          try {
            JSONArray arr = new JSONArray();
            collectViews(a.root, arr, 0);
            out.put("ok", true);
            out.put("count", arr.length());
            out.put("views", arr);
          } catch (Throwable error) {
            try {
              out.put("ok", false);
              out.put("error", String.valueOf(error));
            } catch (Throwable ignored) {
            }
          }
        },
        3000);
    return out;
  }

  private static void collectViews(View v, JSONArray out, int depth) {
    if (v == null || depth > 40 || out.length() >= 400) return;
    try {
      boolean focusable = v.isFocusable();
      if (focusable || v.isFocused() || v.getTag() != null) {
        JSONObject item = new JSONObject();
        item.put("tag", v.getTag() == null ? "" : String.valueOf(v.getTag()));
        item.put("class", v.getClass().getName());
        item.put("focusable", focusable);
        item.put("focused", v.isFocused());
        item.put("shown", v.isShown());
        item.put("clickable", v.isClickable());
        if (v instanceof android.widget.TextView) {
          String text = ((android.widget.TextView) v).getText().toString();
          item.put("text", text.length() > 120 ? text.substring(0, 120) : text);
        }
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        JSONArray rect = new JSONArray();
        rect.put(loc[0]);
        rect.put(loc[1]);
        rect.put(v.getWidth());
        rect.put(v.getHeight());
        item.put("rect", rect);
        out.put(item);
      }
    } catch (Throwable ignored) {
    }
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) collectViews(g.getChildAt(i), out, depth + 1);
    }
  }

  private static JSONObject logsJson(JSONObject q) throws Exception {
    JSONObject out = new JSONObject();
    String contains = q.optString("contains", "");
    int limit = q.optInt("limit", 200);
    if (limit <= 0) limit = 200;
    if (limit > 2000) limit = 2000;
    List<String> all = AppLog.entries();
    List<String> lines = new ArrayList<>();
    for (String line : all) {
      if (contains == null || contains.isEmpty()
          || line.toLowerCase(Locale.ROOT).contains(contains.toLowerCase(Locale.ROOT))) {
        lines.add(line);
      }
    }
    if (lines.size() > limit) lines = lines.subList(lines.size() - limit, lines.size());
    JSONArray arr = new JSONArray();
    for (String s : lines) arr.put(s);
    out.put("ok", true);
    out.put("count", arr.length());
    out.put("lines", arr);
    return out;
  }

  private static JSONObject actionJson(
      String method, String path, JSONObject query, String body) throws Exception {
    final MainActivity a = MainActivity.activeActivity;
    JSONObject out = new JSONObject();
    if (a == null) return out.put("ok", false).put("error", "no active activity");
    JSONObject params = query;
    if (body != null && !body.trim().isEmpty()) {
      try {
        JSONObject b = new JSONObject(body);
        java.util.Iterator<String> it = b.keys();
        while (it.hasNext()) {
          String k = it.next();
          params.put(k, b.opt(k));
        }
      } catch (Throwable ignored) {
      }
    }
    String cmd = params.optString("cmd", "");
    if (cmd.isEmpty() && path.startsWith("/action/")) cmd = path.substring("/action/".length());
    final String command = cmd;
    final JSONObject p = params;
    if ("js".equals(command)) {
      final String code = p.optString("code", "");
      if (code == null || code.isEmpty()) throw new IllegalStateException("missing code");
      final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
      final String[] result = {null};
      a.ui.post(
          () -> {
            try {
              WebView wv = findWebView(a.root);
              if (wv == null) {
                latch.countDown();
                return;
              }
              wv.evaluateJavascript(
                  code,
                  value -> {
                    result[0] = value;
                    latch.countDown();
                  });
            } catch (Throwable error) {
              result[0] = "error: " + error;
              latch.countDown();
            }
          });
      latch.await(3000, TimeUnit.MILLISECONDS);
      out.put("ok", result[0] != null);
      out.put("result", result[0] == null ? "" : result[0]);
      return out;
    }
    final Object[] result = new Object[] {null};
    try {
      runOnMain(
          a,
          () -> {
            try {
              switch (command) {
                case "back":
                  a.onBackPressed();
                  result[0] = "back";
                  break;
                case "refresh":
                  a.refresh();
                  result[0] = "refresh";
                  break;
                case "focus": {
                  String tag = p.optString("tag", "");
                  View v = findByTag(a.root, tag);
                  if (v == null) throw new IllegalStateException("tag not found: " + tag);
                  boolean ok = v.requestFocus();
                  result[0] = "focus " + tag + " ok=" + ok;
                  break;
                }
                case "click": {
                  String tag = p.optString("tag", "");
                  View v = findByTag(a.root, tag);
                  if (v == null) throw new IllegalStateException("tag not found: " + tag);
                  v.performClick();
                  result[0] = "click " + tag;
                  break;
                }
                case "key": {
                  String name = p.optString("code", "").toUpperCase(Locale.ROOT);
                  int code = keyCode(name);
                  if (code == 0) throw new IllegalStateException("unknown code: " + name);
                  String mode = p.optString("mode", "both");
                  long now = android.os.SystemClock.uptimeMillis();
                  if (!"up".equals(mode)) {
                    KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0);
                    a.dispatchKeyEvent(down);
                  }
                  if (!"down".equals(mode)) {
                    KeyEvent up = new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0);
                    a.dispatchKeyEvent(up);
                  }
                  result[0] = "key " + name;
                  break;
                }
                default:
                  throw new IllegalStateException("unknown action: " + command);
              }
            } catch (Throwable error) {
              result[0] = "error: " + error;
              throw error;
            }
          },
          3000);
      out.put("ok", true);
      out.put("result", result[0]);
    } catch (Throwable error) {
      out.put("ok", false);
      out.put("error", String.valueOf(error));
      out.put("result", result[0]);
    }
    return out;
  }

  private static int keyCode(String name) {
    switch (name) {
      case "BACK":
        return KeyEvent.KEYCODE_BACK;
      case "UP":
      case "DPAD_UP":
        return KeyEvent.KEYCODE_DPAD_UP;
      case "DOWN":
      case "DPAD_DOWN":
        return KeyEvent.KEYCODE_DPAD_DOWN;
      case "LEFT":
      case "DPAD_LEFT":
        return KeyEvent.KEYCODE_DPAD_LEFT;
      case "RIGHT":
      case "DPAD_RIGHT":
        return KeyEvent.KEYCODE_DPAD_RIGHT;
      case "OK":
      case "CENTER":
      case "DPAD_CENTER":
        return KeyEvent.KEYCODE_DPAD_CENTER;
      case "MENU":
        return KeyEvent.KEYCODE_MENU;
      default:
        return 0;
    }
  }

  private static View findByTag(View root, String tag) {
    if (root == null || tag == null || tag.isEmpty()) return null;
    if (tag.equals(root.getTag())) return root;
    if (root instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) root;
      for (int i = 0; i < g.getChildCount(); i++) {
        View found = findByTag(g.getChildAt(i), tag);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static WebView findWebView(View root) {
    if (root == null) return null;
    if (root instanceof WebView) return (WebView) root;
    if (root instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) root;
      for (int i = 0; i < g.getChildCount(); i++) {
        WebView w = findWebView(g.getChildAt(i));
        if (w != null) return w;
      }
    }
    return null;
  }

  private static String sanitizeUrl(String url) {
    if (url == null) return "";
    int q = url.indexOf('?');
    if (q < 0) return url;
    String base = url.substring(0, q);
    return base.contains(".m3u8") || base.contains(".flv") || base.contains(".mpd")
        ? base + "?..."
        : base;
  }
}
