# 倒计时（CD Timer）

> 一个「够用就好」的 Android 原生倒计时小工具，仅根据个人需求制作，无多余功能。

`倒计时` 是一个运行在 Android 8.0 及以上的单机倒计时应用：可同时管理多个倒计时，在通知栏和桌面小组件上实时查看剩余时间，到点后以**锁屏也能弹出的响铃卡片**提醒你，并统计每一轮的完成次数。

- 开发：Nbx
- 当前版本：**v2.15**（versionCode 25）
- 包名：`com.kouzi.cdtimer`
- 兼容范围：minSdk 26（Android 8.0） · targetSdk 33 · compileSdk 35

---

## 界面预览

### 主界面

可同时管理多个倒计时，顶部显示总累计轮数与倒计时数量，支持新建、改名、改时长、删除与一键清零。

![主界面](docs/images/main.jpg)

### 桌面小组件

提供**单个**与**双个**两种桌面小组件，剩余时间实时刷新，按钮可直接开始 / 暂停 / 复位 / 结束，右上角「背景 60%」可循环调节背景透明度（100→80→60→40→20→100）。

| 单倒计时小组件 | 双倒计时小组件 |
| :---: | :---: |
| ![单倒计时小组件](docs/images/widget-single.jpg) | ![双倒计时小组件](docs/images/widget-double.jpg) |

### 到点响铃

到点时屏幕中央弹出一张小卡片（锁屏下同样弹出），提供「复位 / 停止」两个大按钮；多个倒计时同时响铃时，可一键「全部停止」。

---

## 功能特性

- **多倒计时并行**：自由新建任意数量的倒计时，各自独立计时、独立统计轮次。
- **精确闹钟调度**：基于 `AlarmManager.setAlarmClock` 的墙钟闹钟，配合前台服务持续刷新，锁屏 / 黑屏 / 后台下到点仍能响铃。
- **循环计数**：每完成一轮自动累计，分别统计「本段轮次」与「程序总累计」；提前结束 / 复位也按规则结算，总累计可一键清零。
- **桌面小组件**：单 / 双两种尺寸，实时显示剩余时间，支持直接控制与背景透明度调节。
- **响铃卡片**：屏幕中央弹层 + 铃声 / 震动 + 唤醒锁，参考系统闹钟的交互，点完即走、不跳页、不留残页。
- **开机恢复**：开机或覆盖安装后自动重建计时基准、重排闹钟；崩溃残留的响铃态会自动回收。
- **无第三方依赖**：纯原生 Java + Android SDK，不引入任何库；不联网、不上传数据。

---

## 技术说明

这是一个**不使用 Gradle** 的原生 Android 项目，通过 shell 脚本直接调用 Android 构建工具链打包：

```
aapt2 compile → aapt2 link → javac → d8 → 注入 classes.dex → zipalign → apksigner
```

关键实现要点（改代码前建议了解）：

1. **`resources.arsc` 必须 STORED 未压缩 + 4 字节对齐**：Android 11+ 强制要求，脚本用 Python `zipfile` 重打包时逐条目保留原 `compress_type` 即为此。
2. **RemoteViews 只能用白名单控件**：小组件布局里裸 `<View>`、`<Space>`、自定义 View 都会导致「载入窗口小部件时出现问题」，占位用空 `TextView`。
3. **通知渠道重要性只在首次创建时生效**：修改渠道等级需全新安装或清除数据才会生效。
4. **多响铃通知模型**：前台服务固定绑定一条汇总通知（避免 Android 12+ 换 ID 吞掉上一条），每个响铃另发一条独立操作通知，可逐个复位 / 停止。
5. **Android 14+ 前台服务类型**：计时服务用 `specialUse`，响铃服务用 `systemExempted`，以满足后台启动限制。
6. **精确闹钟权限**：使用 `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM`，`setAlarmClock` 为主路径。

---

## 目录结构

```
cdtimer/
├── README.md                    本说明文档
├── build.sh                     构建脚本（aapt2 + javac + d8 + zipalign + apksigner）
├── docs/
│   └── images/                  界面截图（README 配图）
├── project/
│   ├── AndroidManifest.xml
│   ├── src/com/kouzi/cdtimer/   14 个 Java 源文件
│   └── res/                     drawable / layout / values / xml / mipmap
└── .gitignore
```

### Java 模块职责

| 文件 | 职责 |
| :--- | :--- |
| `MainActivity.java` | 主界面：倒计时列表、新建 / 编辑 / 删除、总累计、权限与电池优化引导、关于入口 |
| `Timers.java` | 数据层：SharedPreferences 持久化、状态机（就绪 / 运行 / 暂停 / 响铃）、轮次统计与版本迁移 |
| `TimerService.java` | 计时前台服务，每秒刷新通知与小组件，兜底检测到达 |
| `NotifyHelper.java` | 通知渠道、进度通知、`setAlarmClock` 精确闹钟调度与响铃通知 |
| `AlarmReceiver.java` | AlarmManager 到点回调，转交 AlarmService |
| `AlarmService.java` | 响铃前台服务（`systemExempted`），负责铃声 / 震动 / 唤醒锁 |
| `AlarmActivity.java` | 屏幕中央响铃小卡片，锁屏也弹 |
| `ControlReceiver.java` | 复位 / 停止 / 启停 / 全部停止的控制广播入口 |
| `BootReceiver.java` | 开机与覆盖安装后恢复计时和闹钟 |
| `WidgetSingle.java` / `WidgetDouble.java` | 单 / 双倒计时桌面小组件 Provider |
| `Widgets.java` | 小组件公共渲染与刷新逻辑、透明度调节 |
| `WidgetConfig.java` / `WidgetConfigDouble.java` | 小组件配置页 |
| `AboutActivity.java` | 关于说明页（开发署名 + 应用定位） |

---

## 构建指南

### 1. 准备工具链

脚本默认从仓库内 `tools/` 目录读取工具，**需自行准备**（也可用环境变量覆盖对应路径）：

```
tools/
├── android-sdk/
│   ├── build-tools/34.0.0/      aapt2、d8、zipalign、apksigner
│   └── platforms/android-35/android.jar
├── jdk-17.0.20.1+1/bin/          javac、java（JDK 17）
└── debug.keystore                签名用（alias=kouzi，密码 android）
```

可用环境变量覆盖：

| 变量 | 说明 | 默认值 |
| :--- | :--- | :--- |
| `BT` | build-tools 目录 | `tools/android-sdk/build-tools/34.0.0` |
| `JDK` | JDK bin 目录 | `tools/jdk-17.0.20.1+1/bin` |
| `ANDROID_JAR` | android.jar 路径 | `tools/android-sdk/platforms/android-35/android.jar` |
| `KS` | 签名 keystore | `tools/debug.keystore` |

若无签名密钥，可自行生成：

```bash
keytool -genkeypair -v -keystore debug.keystore -alias kouzi \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass android -keypass android \
  -dname "CN=Kouzi, OU=Personal, O=Kouzi, L=Dongguan, ST=Guangdong, C=CN"
```

### 2. 执行构建

```bash
chmod +x build.sh
./build.sh
```

产物默认输出到 `/tmp/倒计时APP_v2.15.apk`，并拷贝到 `交付/` 目录（同时附一份 zip 便于传输）。

---

## 使用提示

为保证锁屏 / 黑屏下到点能正常响铃，首次启动请按引导完成以下设置：

1. 通知权限选择「允许」；
2. 应用信息 → 耗电管理 / 电池：允许后台运行、允许自启动；
3. 多任务界面把应用下拉加锁。

不同 ROM 路径略有差异（例如 realme：长按应用图标 → 应用信息 → 耗电管理）。

---

## 版本要点

| 版本 | 主要变化 |
| :--- | :--- |
| v2.10 | 修复单组件标题丢失 |
| v2.11 | 单组件时间上移 8dp |
| v2.12 | 双组件默认 4×3 → 3×3，窄宽度适配 |
| v2.13 | 响铃页停止不跳主界面；FGS 通知走 MIN 级渠道 |
| v2.14 | 响铃改为屏幕中央小卡片，复位 / 停止两个 48dp 大按钮，多响铃「另有 N 个 · 全部停止」 |
| **v2.15** | 新增关于说明页（开发署名 + 应用定位），顶栏 ⓘ 入口 |

---

## 许可

本项目仅供个人学习与自用参考。源码版权归原作者所有，请勿用于任何商业用途。
