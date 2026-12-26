# LibrePlay iOS / iPadOS 客户端（优先适配 iPhone 17 系列）

纯原生 **SwiftUI + AVFoundation + Network.framework** 实现（零第三方依赖，支持 `iOS 16.0+` / `iPadOS 16.0+`），与 Android `v1.0.1` 保持全功能对齐及一致的暗黑紫罗兰/极光青极简设计。

## 一、核心特性（对齐 Android `v1.0.1` + iPhone 17 专属优化）
- **iPhone 17 / 17 Air / 17 Pro / 17 Pro Max 深度适配**：
  - 竖屏详情页顶部灵动岛区域融入纯黑 OLED 播放器边框，5 列选集网格舒展不拥挤；
  - 横屏全屏播放画面边缘到边缘铺满，顶底 HUD、防误触锁屏键与右侧抽屉精准避让横屏灵动岛安全区，并自动隐藏底部 Home Indicator；
  - 全屏「更多」菜单支持 **画面原始比例 / 铺满屏幕** 一键切换，适配 19.5:9 屏幕；
  - 集成 iOS 原生 **自动画中画（PiP）**、**AirPlay 隔空播放**、锁屏播控与微震动反馈（Haptics）；
  - 同时完整支持 iPad 横竖屏与分屏（6 列海报墙 + Spotlight 焦点卡 + 1.62:1 影院双栏详情 + 双栏 Source Hub）。
- **零依赖播放提速引擎（`LocalHLSProxy` + `DiskMediaCache`）**：
  - 首页/搜索内存缓存 **0ms 秒开详情**；
  - 苹果原生 `Network.framework` 本地环回代理注入 Mobile UA、实时执行 M3U8 `#EXT-X-DISCONTINUITY` 短广告过滤并提取多码率 ABR 清晰度清单；
  - **256MB LRU 磁盘分片缓存** + 稳定起播 3 秒后静默预热下一集首段切片 + 8s 故障看门狗自动切换备用直链线路。
- **全功能闭环**：MacCMS V10 叶子分类自动提取、多源并发聚合搜索与相关性过滤、实时清晰度角标/切换、长按 2.5x 倍速快进、滑动进度预览、跳过片头、收藏与观看断点、JSON 批量导入源（直接兼容 `android/dist/libreplay-docker-sources.json`）。

## 二、无 Mac 环境下云端编译与真机安装（推荐流程）

仓库已内置 GitHub Actions 云端 macOS 打包工作流：[`.github/workflows/ios-build.yml`](../.github/workflows/ios-build.yml)。

1. **云端编译产包**：
   - 将包含 `ios/` 和 `.github/workflows/ios-build.yml` 的分支推送至 GitHub（或在 GitHub 仓库的 **Actions → Build iOS IPA (LibrePlay) → Run workflow** 手动触发）。
   - 工作流会自动在 `macos-latest`（Apple Silicon + 最新 Xcode）环境生成工程、在 iPhone 模拟器上运行 `LibrePlayTests` 单元测试，并打包产出 **`LibrePlay-v1.0.1-iOS-unsigned.ipa`**（位于对应 Run 页面底部的 **Artifacts** 下载区）。
2. **安装到 iPhone 17（Windows 电脑即可完成）**：
   - **方式 A · Sideloadly（最快捷，支持 Windows）**：
     1. Windows 安装 [Sideloadly](https://sideloadly.io/) 与 iTunes（非 Microsoft Store 版）；
     2. 数据线连接 iPhone 17，把下载的 `LibrePlay-v1.0.1-iOS-unsigned.ipa` 拖入 Sideloadly，登录你的 Apple ID 点击 **Start**；
     3. 安装后在 iPhone 打开 **设置 → 通用 → VPN 与设备管理**，信任你的开发者证书；若为首次侧载，在 **设置 → 隐私与安全性 → 开发者模式** 中开启开发者模式。
   - **方式 B · SideStore / AltStore（免费 Apple ID 可 Wi-Fi 自动续签）**：
     - 在 iPhone 配置 SideStore 后，直接将 `.ipa` 导入 SideStore 签装即可，每 7 天可在手机端连 Wi-Fi 一键刷新。
   - **方式 C · 有 Mac 或个人开发者账号**：
     - 本地安装 XcodeGen（`brew install xcodegen`），在 `ios/` 下执行 `xcodegen generate && open LibrePlay.xcodeproj`，选择你的 Team 后直连真机运行或 Archive 上传 TestFlight。
3. **导入 12 个视频源**：
   - 安装启动后进入底部 **「我的 → 导入 JSON」**，复制 `android/dist/libreplay-docker-sources.json` 内容，点 **「粘贴剪贴板 → 开始导入」** 即可。
