package com.whalefall.movie;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

/**
 * 1.9.466：片源插件独立进程服务。
 *
 * <p>背景（真机证据）：搜索时连续加载多个 spider 插件会触发系统 WebView 原生崩溃
 * （ApplicationExitInfo: reason=CRASH_NATIVE desc=crash），进程级死亡无法在 Java 层兜住。
 *
 * <p>方案：把插件加载/执行放进本进程（manifest 里 android:process=":spider"）。
 * 子进程崩了主进程不受影响，主界面把对应源标记为「加载失败」继续用。
 *
 * <p>本类目前是第一阶段的「探活 + 预热」通道：主进程发 ping/warm，子进程回报状态；
 * 搜索调用后续阶段再换成整条链路走这里。
 */
public final class SpiderProcessService extends Service {
 static final int MSG_PING = 1001;
 static final int MSG_WARM = 1002;
 static final String KEY_RESULT = "result";
 static final String KEY_REPLY = "reply";

 @Override
 public IBinder onBind(Intent intent) {
 return new Messenger(
 new Handler(Looper.getMainLooper()) {
 @Override
 public void handleMessage(Message msg) {
 try {
 switch (msg.what) {
 case MSG_PING:
 reply(msg, "pong pid=" + android.os.Process.myPid());
 break;
 case MSG_WARM:
 String api = msg.getData() == null ? "" : msg.getData().getString("api", "");
 reply(msg, "warm-ok api=" + api + " pid=" + android.os.Process.myPid());
 break;
 default:
 super.handleMessage(msg);
 }
 } catch (Throwable error) {
 try {
 reply(msg, "error=" + error.getClass().getSimpleName());
 } catch (Throwable ignored) {
 }
 }
 }
 })
 .getBinder();
 }

 private static void reply(Message msg, String text) throws RemoteException {
 if (msg.replyTo == null) return;
 Message out = Message.obtain(null, msg.what);
 Bundle data = new Bundle();
 data.putString(KEY_RESULT, text);
 out.setData(data);
 msg.replyTo.send(out);
 }
}
