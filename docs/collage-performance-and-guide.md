# Adaptive collage preview and first-use guide

- Preview sizing samples the display width, current Java heap headroom, Android low-memory status, physical memory headroom and the app's memory class. It caps dimensions, pixels and individual decoded tiles. Preview/export are serialized to avoid simultaneous bitmap peaks; a preview allocation failure retries once at a conservative budget. Export sizing remains independent. Keep the existing draft and previous preview on failure.
- Keep missing/unreadable sources at their original positions. Refuse export if a photo cannot be decoded. Guard dimensions and cap report text before layout; filenames and labels remain data. Close interrupted temporary copies, stop on stalled input, leave space for writes, check cancellation between copies and releases, and discard the source bitmap if its rotation allocation fails.
- The Settings page groups shooting, appearance, time/location, photos/privacy and about. “快速上手” can be replayed at any time. For a fresh install, offer it once after existing permission introduction, with a visible Skip action; do not force it onto upgraded installs. The original standalone practice screen was replaced in v1.0.2 by highlights on the real camera and gallery controls. Those highlights do not trigger capture, permission or sharing actions.
- Automated capacity checks combine benign corrupt/missing media, long/multilingual text, non-finite settings, EXIF and manual rotation, static GIF decode, fifteen normal/low-resource collage renders of a 27-photo 12 MP batch, and geometric bounds. Settings guide checks include 320×640 and 720×480 logical windows, enlarged text, light/dark themes, and pure first-install/upgrade/skip transitions.
- Host raster benchmark is not a phone benchmark. It times rendering and file encoding separately, not MediaStore writes or touch responsiveness. Output bitmap allocation excludes input/decoder/GPU/VM memory.


## v1.0.2：真实界面快速上手

- 权限说明后首次显示。教程由相机快门、水印、相册快捷入口过渡到相册拼图入口。
- 焦点依据实际组件的窗口坐标定位；点击高亮区域或「下一步」均推进。
- 引导期间不会执行拍摄或编辑动作。中途可跳过，之后可从设置重播。
- 变焦预设和拖动刻度有轻触反馈，支持应用及系统设置；仅在镜头报告范围允许时显示 20×。
