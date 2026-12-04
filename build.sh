#!/bin/bash
# 倒计时 APP v2.15 构建脚本（vc=25，> v2.14 的 vc=24；同 CN=Kouzi 证书，可覆盖安装）
# 【v2.15 关于页】新增 AboutActivity（开发署名 Nbx + 应用定位说明），主界面顶栏
#   「＋ 新建」左侧加 ⓘ 入口；版本号运行时从 PackageManager 读取，无需硬编码。
# 【v2.13 通知体验】①FGS 常驻通知不再显示“点击查看全部倒计时”正文：新建 MIN 级渠道
#   cdtimer_fgs（“后台运行提示”），占位通知无正文、静默沉到通知栏底部；各倒计时剩余
#   时间仍走 LOW 渠道 cdtimer_running 独立展示，不受影响（注意：渠道重要性仅首次
#   创建生效，全新安装/清数据才取 MIN；同签名覆盖旧版本若渠道已存在不会降级，需手动
#   在系统设置把“后台运行提示”渠道关到最低或关闭，旧 cdtimer_running 上若残留 FGS
#   通知为一次性历史，重启服务后不再出现）。
#   ②响铃全屏页停止按钮不再 startActivity 回主页面，仅发 ACTION_STOP 广播后
#   finishAndRemoveTask；新增 onResume 500ms 自检：从通知栏停止/复位/全部停止/150s
#   自动停止后，若本倒计时已非 RINGING，全屏页自动关闭，不残留、不跳转。
# 【v2.12 双组件】默认尺寸 4×3→3×3（targetCellWidth 4→3，minWidth 250→180dp），
#   适配 5×6 桌面图标布局下横向 3 格居中摆放；窄宽度适配：根 padding 10→8dp、
#   时间 26→24sp（防 HH:MM:SS 贴边）、小键 36→34dp/复位键 40→36dp·15→14sp、
#   分隔线上下边距 6→4dp。单组件 wsTime marginBottom=26dp 已在 v2.11 落地，保持不变。
#   resizeMode 仍为 horizontal|vertical，旧的已放置 4×3 小组件升级后保持原尺寸，
#   需手动拖一个新的（或重新拖放）才按 3×3 落格。
# 【v2.11 微调】真机反馈 v2.10 时间仍偏下：wsTime 的 marginBottom 18dp→26dp，时间再上移 8dp，
#   三键仍贴底不动（顶部 weight=1 空 TextView 占位收缩吸收），其余布局/逻辑不变。
# 【v2.10 修复】①单组件倒计时标题丢失：顶行左侧 wsStatus 原本只显示“就绪/运行中”状态词，
#   从未显示倒计时名字（双组件有独立 wdName）。运行状态已由中间大按钮文案(开始/暂停/继续/停止)
#   表达，顶行左侧改显示倒计时标题 t.name（响铃时加 🔔 前缀），长名自动 ellipsize 省略。
#   ②时间数字下过头：wsTime 的 marginBottom 10dp→18dp，时间整体上移、与三键间距加大，
#   三键仍贴底不动（顶部 weight=1 占位吸收剩余高度的机制不变）。
# 【v2.9 修复】真机「载入窗口小部件时出现异常」：v2.8 在 widget_single.xml 新增的 <Space>
#   不在 RemoteViews 白名单——AOSP 里 android.widget.Space 类没有 @RemoteView 注解，
#   桌面(Launcher)进程 inflate 时被 LayoutInflater.Filter 拦截，直接加载失败。
#   改用白名单内的空 TextView（height=0dp、weight=1）等价占位，布局视觉效果完全一致。
# 【v2.8 修复】①v2.7 清零开关全新安装看不到：buildUi 里按钮代码上轮并行编辑被回滚（仅剩 confirm 方法，
#   按钮没挂上布局）；补回并做成白底紫字醒目胶囊「⟲ 总累计清零」。②单组件 2×3 底部留白：根布局加
#   weight=1 的 Space 把余量放在顶行与时间之间，时间+三键整体下移贴底，时间与按键间距 10dp。
#   ③响铃通知复位键突显：复位 action 置首、带系统旋转箭头图标、文案「复位（重新计时）」、
#   setSemanticAction(SNOOZE)+Android13 setContextual(true)（部分 ROM 内联高亮显示），通知 setColor 紫；
#   FGS 汇总通知同步 setColor。
# 【v2.7 计数模型分层】①新增独立持久化「主程序总累计 grand_loops」：不再求和各倒计时段计数，
#   删除倒计时不扣减，仅主界面左上角总累计旁新增的「清零」开关可归零（带确认，同时清空各本段显示）；
#   首次启动以旧版各段计数之和一次性迁移。②每个倒计时段计数 loops：用户主动点「结束/停止响铃/
#   全部停止」走新增 Timers.finish()——先结算本轮（本段+总累计各+1），再把本段清零，总累计不减；
#   复位不清零（保留连续累计）；服务端 150s 无人处理 autoStop 非用户主动，仍只结算不清零。
#   所有结算点（reset/stop/崩溃恢复 clearStaleRinging）同步 grand+1。
# 【v2.6 修复】提前复位/结束不累计轮次：reset/stop 计数条件 state==RINGING→state!=IDLE。
# 【v2.5 修复】①单组件默认尺寸 3×3→2×3（targetCellHeight 3→2，minHeight 180→110），
#   紧凑布局适配两行高度（padding12→8、按钮高微调、时间保留 34sp 大号）；
#   ②锁屏黑屏不响（v2.4 回归）：fullScreenIntent 必须挂在 FGS 前台通知上，v2.4 误挪到独立
#   普通通知，realme Doze 下不按闹钟放行；v2.5 全屏意图回归 FGS 汇总通知，独立通知只点击打开；
#   ③音量键显示"多媒体"：MediaPlayer.create() 内部已 prepare，之后 setAudioAttributes 在多数
#   ROM 不生效（仍按 MEDIA 路由）；改为 new→setAudioAttributes(USAGE_ALARM)→setDataSource→
#   prepare→start 正确顺序，音量键走闹钟/铃声通道；
#   ④双组件透明度开关冗余：透明度是全局单值，删除第二块的 wdOpacity2，只留第一块一个开关。
# 【v2.4 修复】①多个倒计时先后响铃时，通知栏只剩最后一条、点复位关不掉其它铃声：
#   Android12+ 同一 FGS 多次 startForeground 若换通知 ID，系统会自动取消上一条前台通知。
#   改法：FGS 固定绑定 ID=9900 的汇总通知（显示响铃数+「全部停止」），每个响铃另发一条
#   9000+hash 的独立普通通知（各自复位/停止，不被 FGS 换绑机制吞），处理一个少一个；
#   ControlReceiver 新增 ACTION_STOP_ALL；仍有响铃时刷新汇总计数，全部处理完才 stopService。
#   ②小组件时间上移到顶行与三键之间、居中（正对复位键），单组件 34→36sp、双组件 24→26sp；
#   双组件状态并入名称右侧（运行/暂停/到点/就绪·N轮 紧凑文案），单组件轮次改"N 轮"短文案。
# 【v2.3 修复】①黑屏锁屏不响铃：Android14+ 闹钟触发的后台前台服务必须带 FGS 类型，
#   否则后台启动被拒（亮屏前台不受限）。AlarmService 用 systemExempted（持精确闹钟权限的定时类合法类型），
#   TimerService 用 specialUse；startForeground 三参带类型，配 FOREGROUND_SERVICE_SYSTEM_EXEMPTED/SPECIAL_USE
#   及 USE_EXACT_ALARM+SCHEDULE_EXACT_ALARM 权限。②通知栏复位/停止关不掉铃：改为立即 stopService 收尾，
#   不再等 1.5s 自检，并立即取消响铃通知。③三键布局：复位移到中间并加大（开始|复位|结束）。
#   注意：android.jar 用 android-35（含 FGS 类型/新权限常量），targetSdk 仍 33 不变。
# 【v2.2 修复】「载入窗口小部件时出现问题」：小组件布局背景层/分隔线用了裸 <View>，
#   RemoteViews 有 View 白名单（裸 android.view.View 不在其中），改用 FrameLayout；透明度用 setFloat(setAlpha,α)。
# 【重打包经验】①versionCode 必须高于用户自编译包实际值（aapt2 dump badging 查，用户会跳号）；
#   ②用户用 Android Studio 默认 debug key（CN=Android Debug，指纹每机不同）≠ 我方 CN=Kouzi，
#     签名不一致只能先卸载再干净安装；③RemoteViews.setInt 签名是 (int viewId,String method,int value)，
#     参数错位抛 VerifyError（属 Error，catch(Exception) 抓不住）会闪退；
#   ④JDK17 javac 勿用 -bootclasspath 配 -target 11（用 -classpath android.jar）；aapt2 在 build-tools 目录。
#   ⑤【Android11+ 安装失败坑】resources.arsc 在 APK 中必须 STORED 未压缩+4字节对齐，
#     否则 PackageManager 直接拒绝安装。python zipfile 重打包时逐条目保留原 compress_type。
#   ⑥【小组件坑】RemoteViews 布局只能用白名单控件（FrameLayout/LinearLayout/TextView/Button/ImageView/
#     Space 等），裸 <View>/自定义 View 会致"载入窗口小部件时出现问题"；反射改透明度用 setFloat(id,"setAlpha",f)。
set -e
cd "$(dirname "$0")"

PROJ=project
BUILD="${BUILD:-/tmp/build25}"
# 工具链路径可用环境变量覆盖；默认指向仓库内 tools/ 目录（需自行准备，见 README）
BT="${BT:-tools/android-sdk/build-tools/34.0.0}"
JDK="${JDK:-tools/jdk-17.0.20.1+1/bin}"
ANDROID_JAR="${ANDROID_JAR:-tools/android-sdk/platforms/android-35/android.jar}"
KS="${KS:-tools/debug.keystore}"
OUT="${OUT:-/tmp/倒计时APP_v2.15.apk}"
DELIVER="${DELIVER:-交付/倒计时APP_v2.15.apk}"
ZIPDELIVER="${ZIPDELIVER:-交付/倒计时APP_v2.15_apk.zip}"

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/obj" "$BUILD/apk"

echo "== 1/7 aapt2 编译资源 =="
RES_LIST=$(find "$PROJ/res" -type f)
$BT/aapt2 compile --dir "$PROJ/res" -o "$BUILD/res.zip"

echo "== 2/7 aapt2 link（生成 R.java 与基础 apk）=="
$BT/aapt2 link \
  -I "$ANDROID_JAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 --target-sdk-version 33 \
  --version-code 25 --version-name 2.15 \
  -o "$BUILD/base.apk" \
  "$BUILD/res.zip"

echo "== 3/7 javac 编译源码 =="
JAVA_FILES=$(find "$PROJ/src" "$BUILD/gen" -name "*.java")
$JDK/javac -source 11 -target 11 \
  -classpath "$ANDROID_JAR" \
  -d "$BUILD/obj" $JAVA_FILES

echo "== 4/7 d8 转 dex =="
CLASSES=$(find "$BUILD/obj" -name "*.class")
$BT/d8 --min-api 26 --output "$BUILD/apk" $CLASSES --lib "$ANDROID_JAR"

echo "== 5/7 注入 classes.dex =="
python3 - "$BUILD/base.apk" "$BUILD/apk/classes.dex" <<'PY'
import sys, zipfile, shutil
base, dex = sys.argv[1], sys.argv[2]
out = base + ".new"
with zipfile.ZipFile(base, 'r') as zin, zipfile.ZipFile(out, 'w') as zout:
    for item in zin.infolist():
        if item.filename == "classes.dex":
            continue
        # 保留原始压缩方式：resources.arsc 必须 STORED 未压缩（Android 11+ 强制，否则装不上）
        zout.writestr(item, zin.read(item.filename), compress_type=item.compress_type)
    # classes.dex 用 deflate 压缩即可
    zout.write(dex, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
shutil.move(out, base)
print("dex injected (resources.arsc kept STORED)")
PY

echo "== 6/7 zipalign =="
$BT/zipalign -p -f 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

echo "== 7/7 签名 =="
$BT/apksigner sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias kouzi \
  --out "$OUT" "$BUILD/aligned.apk"

echo ""
echo "== 校验签名 =="
$BT/apksigner verify --print-certs "$OUT" | head -5
echo ""
ls -la "$OUT"

echo ""
echo "== 8/8 交付（另打 zip 兜底，便于网盘/IM 传输）=="
mkdir -p "$(dirname "$DELIVER")" "$(dirname "$ZIPDELIVER")"
cp "$OUT" "$DELIVER"
TMPZIP="${TMPDIR:-/tmp}/倒计时APP_v2.15_apk.zip"
python3 - "$OUT" "$TMPZIP" <<'ZIPPY'
import sys, zipfile
apk, out = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    z.write(apk, "倒计时APP_v2.15.apk")
ZIPPY
cp "$TMPZIP" "$ZIPDELIVER"
ls -la "$DELIVER" "$ZIPDELIVER"
echo "构建完成：$DELIVER"
echo "可靠下载包：$ZIPDELIVER"
