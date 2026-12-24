# MiniMax 周额度（Beta）

一个轻量的 Android 额度监控应用：查看 MiniMax 订阅的 5 小时窗口和周窗口额度，在通知栏常驻显示，并可在 Beta 版读取本机 RikkaHub 的用量统计。

> 本项目不是 MiniMax 官方项目，与 MiniMax、RikkaHub 均无关联。使用到的是个人观察到的接口，可能随服务更新而变化。

## 功能

- 读取 5 小时额度和周额度，显示剩余百分比及重置倒计时
- 全部 / 单天两种显示方式；单天额度按周额度 ÷ 7 本地均摊，不是官方每日额度
- 常驻通知，支持刷新、停止，开机后恢复监控
- Beta：读取 RikkaHub 本地接口，统计当前助手 MiniMax 模型的 token、缓存、会话和估算剩余时间
- 保存每日用量历史，并可导出 JSON
- 完全免费，无广告、无内购

## 安装

在 Releases 中下载最新的 Beta APK。

- 包名：`com.naihao.minimaxquota.test`
- 最低系统：Android 8.0（API 26）
- 本仓库只发布 Beta 版，普通版不在本仓库发布

## 使用

1. 打开应用，在“设置”中填写 MiniMax 订阅 Key（Bearer 后面的那一串）。
2. 允许通知权限；为了让后台监控稳定，建议把应用加入电池优化白名单并允许自启动。
3. 如需读取 RikkaHub 用量，在设置中开启 RikkaHub 集成，默认地址为 `http://127.0.0.1:8080`；如 RikkaHub 设置了访问密码，一并填写。

## 隐私与权限

- 订阅 Key 只保存在本机应用的私有 SharedPreferences 中，只会发送到 MiniMax 接口。
- RikkaHub 集成只访问本机 `127.0.0.1` / `localhost` 地址。
- 应用不包含统计 SDK，不向开发者服务器上传数据。
- 历史使用 JSON 和崩溃日志会写入 `Download/DSH-Go/`。历史文件可能包含 RikkaHub 的会话标题，分享前请自行检查。
- 需要的权限：网络（查询额度和访问本机 RikkaHub）、通知（Android 13+）、前台服务、开机启动、可选的电池优化白名单。

## 构建

仓库不包含 APK、`debug.keystore`、SDK 和构建工具。需要：

- JDK（`java`、`javac`、`keytool`）
- Android SDK Platform 34 的 `android.jar`
- Android SDK Build-Tools 中的 `aapt`、`zipalign`、`apksigner`，以及 `d8`（或等价的 R8 jar）
- Python 3

在 PATH 中已经有 `d8` 时可以这样构建：

```bash
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar" ./build-beta.sh
```

如果 `d8` 不在 PATH，可以指定 R8 jar：

```bash
ANDROID_JAR="/path/to/android-34/android.jar" \
D8_JAR="/path/to/r8.jar" \
./build-beta.sh
```

脚本会在首次构建时生成 `debug.keystore`，并输出 `MiniMaxQuotaTest.apk`。这个签名只适合本机测试；如果要对外发布长期 APK，请换成自己的发布签名密钥，并确保密钥不进入仓库。

构建脚本会为 Beta 设置 `is_beta=true`、Beta 标签和 `com.naihao.minimaxquota.test` 包名。本仓库不提供普通版构建脚本。

## 目录

```text
app/src/                   Java 源码
app/res/                   布局、图标、字符串等资源
app/AndroidManifest.xml    清单
build-beta.sh              Beta 构建脚本（无 Gradle）
```

## 已知限制

- 依赖非官方额度接口；接口变化时可能暂时无法刷新。
- 单天模式是按周额度的本地估算；MiniMax 官方最小窗口是 5 小时，官方并未提供“每日额度”。
- RikkaHub 联动依赖本机 RikkaHub 的接口，RikkaHub 更新后可能失效。
- 应用目前只提供 Beta 版源码和构建方式。
- `MigrationPrefs` / `MigrationImportActivity` 是旧包名 `com.dsh.*` 迁移到新包名时的辅助代码；公开构建默认不会显示迁移入口。

## 说明

- 项目地址：<https://github.com/NaiHao1113/minimax-quota>
- 本项目暂未附开源许可证；如需在许可证下使用或再分发，请先确定许可证。
