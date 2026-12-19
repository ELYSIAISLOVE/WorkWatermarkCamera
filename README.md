# 工作水印相机（Work Watermark Camera）

面向工程、物业和巡检日常留证。拍摄时在照片上印上时间、地点与工作备注，也可以把多张照片做成一份汇报。

## 下载与安装

**[下载最新正式版 APK](https://github.com/ELYSIAISLOVE/WorkWatermarkCamera/releases/latest)**（Android 7.0 及以上）。当前发布的修订号、更新记录和 SHA-256 校验文件均在该页面。

这是已签名的 Release 版（`com.watermark.camera`），与 Debug 测试版（`com.watermark.camera.debug`）可并存，两个版本不会自动迁移相册记录和草稿。若本机曾装其他机器签名的 Debug，可用 `-PdebugApplicationIdSuffix=.debug.settings` 构建并存的回归包。GitHub Actions 里的 Debug 包主要用于开发验证，不是公开安装入口。

## 快速上手

- **首次安装**：完成权限说明后，指引在真实相机、相册界面框出按钮。点高亮区域或「下一步」，也可跳过。指引不会替你拍照或修改照片。
- **拍照和水印**：轻点常用倍率，或按住拖动圆盘微调。点档位和拖过刻度有轻触感，可用系统或应用触感设置关闭。只有相机报告支持 20× 才显示该档位。点「水印」选择样式，调整不透明度、大小、内容；在取景框里拖动可移动水印。大小和不透明度会记住，普通和项目拍摄共用。
- **工作项目与批量分享**：保存成功以成片等比缩小飞入相册和缩略图轻闪反馈，不打断连拍。拍照页可保存项目名称、固定地点和当前水印模板；长按项目卡片可编辑或删除，删除不影响已拍照片。按下快门时记录项目，相册可同时按项目和日期筛选；旧照片保留在全部相册，不被自动归类。一次可分享最多 27 张原照片或隐私副本。
- **相册和拼图**：在详情页左右滑动切换照片，原倍率时照片跟随手指；长按照片可进入多选，滑过其他照片连续选中。拼图可从系统相册加图，长按拖到亮线处排序，可撤销最近一次排序；支持表头、外框和草稿恢复。九宫格每行三张，最多 27 张。预览清晰度按内存情况调整，不改变导出尺寸。第一次进入拼图编辑会显示分步引导，可跳过；之后点右上角的「引导」可重看。
- **照片标注**：在大图里画箭头或方框，再生成独立副本。原照片不动，副本不复制原照的 EXIF 定位或验真记录。
- **地点、时间和分享**：没有网络仍可拍照。时间会自动校准并明确标注来源；地点可用系统定位或选择、输入工作地点。验真图标可查看应用记录的时间信息，**不证明照片像素内容从未被修改**。分享隐私副本会移除隐藏的 GPS 标签，印在照片上的地址仍可见。

- **设置**：只有主题（跟随系统、浅色、深色）和四项拍摄开关（九宫格辅助线、屏幕常亮、触感反馈、快门声音）。

### 离线店名试点

在相机的「水印地点」可开启离线店名匹配，详情见[数据来源、片区下载与限制](docs/OFFLINE_POI.md)。

## 构建

本机构建需要 **JDK 17**（AGP 8.2.2 + Gradle 8.4 不支持更高版本）。

```bash
# 1. 指向 Android SDK（也可用环境变量 ANDROID_HOME）
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# 2. Debug 包
./gradlew assembleDebug

# 3. 单元测试
./gradlew testDebugUnitTest

# 4. Release 包（签名从环境变量读取，见下）
./gradlew assembleRelease
```

### v1.0.2 修订 11（装订与动效测试）

- 活页手记换成真实结构的密排双线圈、独立纸孔和上翻薄页，保留叠页与底板。不改照片几何或水印。
- 单张旋转只动该照片；表头切换只过渡纸面。固定格混排可让位，重新计算尺寸的混排继续用插入线。
- Android 14+ 兼容场景提供随系统侧滑进度的移动与取消回弹。选择态、键盘、弹窗、编辑确认及相机预览继续遵循原返回规则。
- 公开 Release 不随代码更新自动更换；[验收清单](docs/COLLAGE_MOTION_BINDING_QA.md)。

### v1.0.2 修订 10（拼图材质测试）

- 暖白巡检采用哑光纤维纸与错位叠页；蓝色公文保留蓝墨双线，改为冷白纸和浅色切边；活页手记强化纸孔、金属环与方格纸。
- 简洁日报改为细纹记录纸，正式汇报改为布面标题带；纯拼图保持原样。
- 材质只在表头、框底及外侧页边绘制。照片布局、选图顺序、水印渲染、压缩质量和公开 Release 不变。参见 [材质验收记录](docs/COLLAGE_STOCK_QA.md)。

### v1.0.2 修订 9（测试）

- 九宫格同尺寸照片从原位抓起，拖动时邻格让位，落位与新预览同步；混排保留安全的插入线。
- 暖白拼图表头和 A3 工单增强纸边与装订，保持既有文字版式和照片边界。
- 优化页面进退、模板选框、面板和快门反馈；相册照片在可见缩略图与大图间过渡。
- 验收流程见 [#58／#59 检查清单](docs/ISSUE58_59_QA.md)。公开下载仍以 Releases 页面为准。

### v1.0.2 修订 8

- 拼图页提供可跳过、可重看的分步引导。
- 细化拼图拖排与落位反馈、相册切换、水印和拼图表头的纸面效果。可在 [Issue #57](https://github.com/ELYSIAISLOVE/WorkWatermarkCamera/issues/57) 查看设计依据。

### v1.0.2 修订 7

- 相册大图左右滑动时按方向切换；系统关闭动画时立即切换。
- 支持项目归档筛选、照片标注副本、拍照完成动效及窄屏界面优化。

### Release 签名

签名材料**不入库**。发布更新时应继续使用与已发布 APK 相同的签名密钥。本地自用或首次独立发布，可在构建前设置环境变量：

```bash
export WORKCAMERA_KEYSTORE_PATH=/secure/path/release.jks
export WORKCAMERA_KEYSTORE_PASSWORD='***'
export WORKCAMERA_KEY_ALIAS='workcamera'
export WORKCAMERA_KEY_PASSWORD='***'
```

未设置口令时 `assembleRelease` 产出未签名 APK（可用于验证构建，不可分发）。

### 首次生成签名证书

```bash
keytool -genkeypair -keystore release.jks -alias workcamera \
  -keyalg RSA -keysize 2048 -validity 9125 \
  -dname "CN=Work Camera, OU=Mobile, O=Work Camera, L=Shanghai, ST=Shanghai, C=CN"
```

## 持续集成

[`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml)：

- push / PR 时跑单元测试 → Lint → 构建 Debug 包
- 产物与报告以 artifact 形式附在运行记录上（保留 14 天）

## 文档

| 文档 | 内容 |
|---|---|
| `docs/00-项目记忆.md` | 项目现状、决策记录、构建环境 |
| `docs/01-审计报告.md` | 安全与质量审计（P0/P1/P2） |
| `docs/02-需求对齐.md` | 需求问答记录 |
| `docs/03-需求规格-v1.0.md` | 冻结需求规格（唯一权威） |
| `docs/04-M1-技术方案.md` | 技术方案与任务分解 |
| `docs/05-证据链格式.md` | 可信时间与验真格式 |

## 许可

见 [LICENSE](LICENSE)。