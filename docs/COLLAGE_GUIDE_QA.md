# 拼图引导回归

- 常规回归：`./gradlew :app:testDebugUnitTest :app:lintDebug`
- 界面回归：`./gradlew :app:testDebugUnitTest -PcollageGuideUi`。三种尺寸分别在独立的 Robolectric 进程中运行。
- 如需 PNG，运行界面回归前把 `WM_QA_SCREENSHOTS` 指向一个可写的输出目录。

覆盖小屏竖屏（320×640，大字体）、高分辨率竖屏（1220×2712）和横屏（3200×1440，放大字体）。以真实拼图编辑 Compose 页面验证四个高亮区、点亮框与下一步、完成后重看、跳过。引导内不触发系统选图、不生成拼图。此测试不代表手机实际帧率或触感。
