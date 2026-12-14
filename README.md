# 空间秒赞（Qzone Auto Like）

Android 上一个用来自动给 QQ 空间新动态点赞的小工具：登录一次 QQ 空间，之后定时拉取好友动态、解析每条动态的 `data-unikey` / `data-curkey`，只给没点过赞的新内容点赞。

> ⚠️ 自动点赞违反 QQ 用户协议，存在被限制功能或封号的风险；本项目仅供学习交流，请自行评估使用频率与风险。

## 组成

- **App（Java，无 Gradle）**：`src/`，负责 WebView 登录、定时轮询、点赞、记录与界面。
- **KSU 保活模块（Shell）**：`ksu2/`，开机自启、电池优化白名单、待机桶提升、看门狗保活。
- 早期还有一个纯模块版（`ksu/`，带静态 curl + WebUI），因部分 KernelSU 环境的 WebUI exec 桥不可用，已不推荐。

## 目录

```
AndroidManifest.xml      App 清单
src/                     Java 源码
res/                     图标（矢量）
build.sh                 构建脚本（aapt2 + javac + d8 + apksigner）
VERSION                  版本号（每次构建自动 +0.0.1）
login/                   极简登录器（早期方案，保留）
ksu/                     纯模块版（WebUI + curl，实验性）
ksu2/                    保活模块（当前推荐）
```

## 功能

- WebView 登录 QQ 空间，复用 cookie，无需抓包
- 定时拉取好友动态，解析并点赞新内容
- 今日 / 累计点赞统计、点赞记录（头像、昵称、QQ、时间）、运行日志
- 可配置检查间隔（最小 1 秒）、每轮上限、随机间隔、仅 Wi-Fi、开机自启

## 构建

需要 JDK 17 与 Android build-tools / platform（本仓库未内置）：

```sh
# 目录里需要 /opt/jdk-17... 与 /opt/sdk/android-34/android.jar
bash build.sh
```

产物在 `build/qzone-auto.apk`。

## 保活模块安装

1. 安装 `qzone-auto.apk`（模块里也带了一份）
2. KernelSU → 模块 → 安装 `ksu2/` 打包出的 zip → 重启
3. 打开 App 登录 QQ 空间，点「开始后台点赞」

## 说明

- 接口基于 QQ 空间网页版（`feeds3_html_more` / `internal_dolike_app`），字段可能随 QQ 更新变化。
- 请勿在公共电脑或不可信环境中使用，cookie 泄露等于账号被接管。
