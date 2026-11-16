# 说明：手机端（含搜索/片源插件）不使用 R8。
# 实测结论：R8 优化、-dontoptimize、甚至仅裁剪(-dontoptimize -dontobfuscate) 三种配置下，
# 搜索/体检加载 spider 插件都会触发系统 WebView 原生崩溃（ApplicationExitInfo: CRASH_NATIVE），
# 而非 R8 构建完全正常。因此手机端固定非 R8；本文件仅供 TV 端（无插件搜索）使用。
-keep class com.whalefall.movie.** { *; }
