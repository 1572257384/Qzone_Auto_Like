# 空间秒赞（Qzone Auto Like）

Android 上一个用来自动给 QQ 空间新动态点赞的小工具：登录一次 QQ 空间，之后定时拉取好友动态、解析每条动态的 `data-unikey` / `data-curkey`，只给没点过赞的新内容点赞。

> ⚠️ 自动点赞违反 QQ 用户协议，存在被限制功能或封号的风险；本项目仅供学习交流，请自行评估使用频率与风险。

## 组成

- **App（Java，无 Gradle）**：`src/`，负责 WebView 登录、定时轮询、点赞、记录与界面。
- 不依赖 root，也不需要 KernelSU。

## 目录

```
AndroidManifest.xml      App 清单
src/                     Java 源码
res/                     图标（矢量）
build.sh                 构建脚本（aapt2 + javac + d8 + apksigner）
login/                   极简登录器（早期方案，保留）
```

## 功能

- WebView 登录 QQ 空间，复用 cookie，无需抓包
- 定时拉取好友动态，解析并点赞新内容
- 今日 / 累计点赞统计、点赞记录（头像、昵称、QQ、时间）、运行日志
- 可配置检查间隔（最小 1 秒）、每轮上限、随机间隔、仅 Wi-Fi、开机自启
- 登录失效自动暂停后台并在通知栏提示，重新登录后自动恢复

## 构建

需要 JDK 17 与 Android build-tools / platform（本仓库未内置）：

```sh
# 目录里需要 /opt/jdk-17... 与 /opt/sdk/android-34/android.jar
bash build.sh
```

产物在 `build/qzone-auto.apk`。

## 安装

1. 安装 `qzone-auto.apk`
2. 打开 App，用 WebView 登录 QQ 空间
3. 设置里点「一键保活」（申请电池优化白名单、精确闹钟、厂商自启动页）
4. 回到状态页点「开始后台点赞」

## 说明

- 接口基于 QQ 空间网页版（`feeds3_html_more` / `internal_dolike_app`），字段可能随 QQ 更新变化。
- 请勿在公共电脑或不可信环境中使用，cookie 泄露等于账号被接管。
