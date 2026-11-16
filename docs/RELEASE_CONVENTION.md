# 发布包命名与构建规范（1.9.476 起）

## 三端包
| 端 | 文件名 | 构建命令 | 说明 |
|---|---|---|---|
| TV / 盒子 | `WhaleFall-<版本>-tv.apk` | `python3 scripts/build_android.py` | **禁用 R8**（1.9.496 起全面禁用） |
| 手机原版 | `WhaleFall-<版本>-android-mobile.apk` | `MARCOMOVIE_MOBILE_ABIS="" python3 scripts/build_android.py` | **必须非 R8**，包含全部 ABI |
| arm64 | `WhaleFall-<版本>-arm64.apk` | `MARCOMOVIE_MOBILE_ABIS=arm64-v8a python3 scripts/build_android.py` | **必须非 R8**，仅 arm64-v8a |

## 硬性规则
1. **全面禁用 R8（TV 与手机都禁用）**：实测 470（默认）/472（-dontoptimize）/473（仅裁剪）三档 R8 配置
   都会在加载 spider 插件时触发系统 WebView 原生崩溃（`CRASH_NATIVE`），非 R8 完全正常。
   构建脚本已拦截：`MARCOMOVIE_R8=1` + `MARCOMOVIE_MOBILE_ABIS` 同时出现会报错，
   仅在显式设置 `MARCOMOVIE_ALLOW_R8_MOBILE=1` 时放行（仅供试错）。
2. 交付目录：`/sdcard/Download/DSH-Go/鲸落/`，只保留最新稳定包 + 一个回退包。
3. 版本号单一来源：`android/version.properties` 必须与 `AndroidManifest.xml` 一致。
4. 上传 GitHub 的资产名需满足 `UpdatePolicy.editionUrl()`：
   `WhaleFall-<版本>-android-<tv|mobile>.apk` 或 `WhaleFall-<版本>-mobile.apk`。

## 当前稳定版本
- 手机 / 平板：1.9.474（非 R8，arm64）→ 已确认搜索 30/31 源、体检正常、不闪退
- TV：1.9.409（Release 线上版）
