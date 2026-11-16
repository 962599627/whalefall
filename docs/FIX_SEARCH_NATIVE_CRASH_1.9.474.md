# 搜索/片源体检原生崩溃修复记录（1.9.474）

## 结论
手机端**禁止使用 R8**。R8 处理后的包在加载 spider 插件（同 jar 内多个 Guard 类）时
必现系统 WebView 原生崩溃；非 R8 包完全正常。

## 证据
- ApplicationExitInfo：`reason=CRASH_NATIVE status=6 desc=crash`（多次复现）
- 崩溃前日志固定为连续 `CspEngine: init ... plugin=...Guard`
- 三种 R8 配置都会崩：
  - 1.9.470 默认（优化+混淆）
  - 1.9.472 `-dontoptimize`
  - 1.9.473 `-dontoptimize -dontobfuscate`（仅裁剪）
- 1.9.471 / 1.9.474 非 R8：搜索 30/31 源完成、体检正常，无崩溃

## 已经落地的配套改动
| 版本 | 改动 |
|---|---|
| 1.9.408 | manifest minSdk 统一 23，修复更新校验静默失败 |
| 1.9.451 | 全局崩溃落日志（AppLog `Crash`） |
| 1.9.456 | 异常退出检测：下次启动写 `files/crash-last.txt` |
| 1.9.459 | 读取 ApplicationExitInfo，记录 `[系统退出原因]` |
| 1.9.462 | 修复 `logBuildStamp` 用 prefs 字段导致的「崩溃版本: 未知」 |
| 1.9.467 | 崩溃源自动黑名单（`CrashSites`） |
| 1.9.472 | 插件初始化时间窗限流 30s / 40 个 |
| 1.9.475 | 构建脚本禁止 R8 手机包（需 `MARCOMOVIE_ALLOW_R8_MOBILE=1` 才放行） |

## 发布约定
- TV：`python3 scripts/build_android.py`（可加 R8）
- 手机/平板：`MARCOMOVIE_MOBILE_ABIS=arm64-v8a python3 scripts/build_android.py`（不要加 MARCOMOVIE_R8）
