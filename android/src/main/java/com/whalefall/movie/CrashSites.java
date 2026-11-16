package com.whalefall.movie;

import android.content.Context;

/**
 * 1.9.467：崩溃源自动黑名单。
 *
 * <p>背景：部分 spider 插件会触发系统 WebView 原生崩溃（CRASH_NATIVE），Java 层无法捕获。
 * 这里在每次体检/搜索某源前写入「正在检查的源」，App 异常退出后下次启动把它加入黑名单，
 * 之后体检与搜索都会跳过该源，避免反复闪退。
 */
final class CrashSites {
 private CrashSites() {}

 private static final String PREFS = "movie";
 private static final String KEY_BLOCKED = "crash_blocked_sites";
 private static final String KEY_CHECKING = "crash_checking_site";

 static void markChecking(Context c, String siteKey) {
 try {
 c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
 .edit()
 .putString(KEY_CHECKING, siteKey == null ? "" : siteKey)
 .apply();
 } catch (Throwable ignored) {
 }
 }

 static void clearChecking(Context c) {
 try {
 c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
 .edit()
 .putString(KEY_CHECKING, "")
 .apply();
 } catch (Throwable ignored) {
 }
 }

 /** 把上次异常退出时正在处理的源加入黑名单。 */
 static void blockLastChecking(Context c) {
 try {
 android.content.SharedPreferences sp =
 c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
 String key = sp.getString(KEY_CHECKING, "");
 if (key == null || key.isEmpty()) return;
 java.util.Set<String> set =
 new java.util.HashSet<>(sp.getStringSet(KEY_BLOCKED, java.util.Collections.emptySet()));
 if (set.add(key)) {
 sp.edit().putStringSet(KEY_BLOCKED, set).putString(KEY_CHECKING, "").apply();
 AppLog.i("CrashSites", "block site=" + key + " total=" + set.size());
 }
 } catch (Throwable ignored) {
 }
 }

 static boolean blocked(Context c, String siteKey) {
 try {
 if (siteKey == null || siteKey.isEmpty()) return false;
 java.util.Set<String> set =
 c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
 .getStringSet(KEY_BLOCKED, java.util.Collections.emptySet());
 return set != null && set.contains(siteKey);
 } catch (Throwable ignored) {
 return false;
 }
 }

 static void clear(Context c) {
 try {
 c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
 .edit()
 .remove(KEY_BLOCKED)
 .apply();
 } catch (Throwable ignored) {
 }
 }
}
