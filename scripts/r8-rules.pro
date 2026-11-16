# 鲸落 R8 保守规则：先只做 shrink、不混淆，保留反射/JNI/第三方运行时相关类
-dontobfuscate
-dontwarn **
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.pilipala.** { *; }
-keep class com.whalefall.movie.** { *; }
-keep class androidx.media3.** { *; }
-keep class org.json.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-keep class androidx.core.** { *; }
-keepclassmembers class **.R$* { public static <fields>; }

# 1.9.50: RecyclerView 等 androidx 组件由 media3 布局 inflate，构造器不能被裁剪
-keep class androidx.** { *; }

# 1.9.51: csp 插件用 DexClassLoader 加载，宿主 com.github.catvod 必须保留，否则 instanceof 失败
-keep class com.github.catvod.** { *; }
-keep class com.github.tvbox.** { *; }
# 1.9.51: csp 插件通过 DexClassLoader 反射使用宿主网络/JSON 库，R8 不能裁
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keep class com.google.gson.** { *; }
-keep class org.jsoup.** { *; }
-keep class org.json.** { *; }
-keep class wang.harlon.** { *; }

# 1.9.469: R8 下插件/WebView 相关原生崩溃的补救规则
# JS 桥方法名被 R8 改名后，插件注入的 JS 调用失败会连带把 WebView 弄崩
-keepclassmembers class * {
 @android.webkit.JavascriptInterface <methods>;
}
-keep class * implements com.github.catvod.crawler.Spider { *; }
-keepclassmembers class * implements com.github.catvod.crawler.Spider { *; }
-keepclasseswithmembernames class * {
 native <methods>;
}
-keepattributes *Annotation*, InnerClasses, EnclosingMethod
# 反射构造/调用的宿主入口
-keepclassmembers class com.whalefall.movie.CspEngine { *; }
-keep class com.whalefall.movie.CspEngine$* { *; }
-dontwarn com.github.catvod.**
-dontwarn org.slf4j.**

# 1.9.472: R8 下插件加载/搜索原生崩溃（非 R8 包完全正常，已实测确认）。
# 类合并（vertical class merging）会把 JNI/反射依赖的类改名或合入宿主类，导致
# .so 符号解析失败 / 插件反射找不到类 → 原生崩溃。关闭优化即可，同时保留压缩裁剪。
-dontoptimize

# 1.9.473: -dontoptimize 仍 CRASH_NATIVE，说明混淆改名本身破坏了 JNI/反射符号。
# 只保留「裁剪」（删除未使用代码），关闭优化与混淆；类名方法名保持不变。
-dontobfuscate
-keepclasseswithmembers,includedescriptorclasses class * { native <methods>; }
