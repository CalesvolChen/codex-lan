# Codex LAN

在 Android 手机或平板上接着使用 Windows 电脑里的 Codex 会话。电脑负责执行任务，移动端可以查看进度、追加消息、排队发送、审查改动和传输附件。平板支持常驻侧栏和任务详情栏。

这是独立的社区项目，与 OpenAI 无隶属关系。模型和听写沿用电脑端的账号及用量。更多操作见[使用说明](使用说明.md)。

## 1.5.48 更新

从 1.5.36 升级时，请同时更新电脑端源码和 Android 应用。先等队列和文件传输完成，再退出托盘。更新源码后按下方步骤重新构建、启动托盘，并使用原签名覆盖安装 APK。

- **回答与审批**　问题和选项直接显示在聊天底部。单题点选即发送，多题选完最后一题自动提交。支持自定义回答时，可在原输入框打字或听写。提交后保留答案，等待下条回复时不再重复展示旧选项。获授权的设备也可在聊天底部处理审批。
- **平板键盘**　连接实体键盘并启用键盘模式后，长按空格说话，按 Esc 取消。录音条显示音量和时长，蓝色文字提示「回填」或「直发」。空输入框出现预测时，短按空格填入编辑，按回车直接发送。中文输入法有候选词时，短按空格优先选词。
- **会话记录**　命令组可原位展开，刷新时保留展开状态。收到最终回复后结束执行计时。改进了连续追加消息的回执匹配，以及电脑粘贴截图和项目内图片的预览。
- **后台提醒**　短暂断开时先自动重试，连接恢复后重置重试间隔。解锁手机可唤醒等待中的重试。系统冻结应用期间，提醒仍可能延迟。

## 交给 Agent 安装

把下面这段话发给能操作 Windows 电脑的编程 Agent。也可以直接发仓库链接并说「帮我安装」。只发链接时，Agent 可能会先询问你的目的。

```text
请在这台 Windows 电脑上安装 https://github.com/CalesvolChen/codex-lan 。
先阅读仓库的 README.md 和 AGENTS.md，检查 Codex 桌面兼容性与已有安装，补齐构建依赖，从源码构建并验证。启动托盘，默认不设自启。如果只有一台已授权的 Android 真机，用 adb 保留数据安装 APK；否则告诉我 APK 的位置和安装方法。不要卸载旧版、公开调试端口或输出配对凭据。最后分别报告电脑服务、手机安装和配对状态，带我完成扫码。
```

**给读取本页的 Agent**　收到安装请求后，按 [AGENTS.md](AGENTS.md) 执行。仓库可在本地直接构建，无需 GitHub 写权限。遇到必须由本人完成的授权或扫码时再交接。

## 先检查桌面兼容性

项目依赖 Windows 商店版 Codex 的内部接口和本地历史数据结构。托盘会检查当前用户会话中监听 `127.0.0.1:9336` 的进程及其安装路径。打开并登录 Codex，在 PowerShell 运行以下命令。

```powershell
Get-NetTCPConnection -LocalAddress 127.0.0.1 -LocalPort 9336 -State Listen
```

如果没有监听，托盘会停在等待状态。此项目不会为 Codex 开启调试端口。端口存在也无法保证桌面版本兼容。升级后如遇连接故障，可先核对 [Tray.cs](desktop/Tray.cs) 和 [bridge.mjs](desktop/bridge.mjs) 中的检查条件。

**只在可信私网使用。** 不要向局域网开放 9336，也不要把服务端口转发到公网。即使选择「仅会话」，配对设备也能读取会话并向电脑发送任务。仅为确有需要的设备启用审批权限。

## 从源码构建

在 Windows x64 上准备 PowerShell 7、.NET Framework 4.x 编译器、Node.js 24（默认安装目录）、JDK 21、Python 3.10+ 和 Android SDK（Platform 36、Build Tools 36.0.0）。让 Java 和 Python 命令可从 PATH 调用。视频封面可选用 FFmpeg。

在项目根目录执行以下命令。若 SDK 安装在其他位置，请调整第一行。

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
python -m pip install cryptography
pwsh -File ./build.ps1
pwsh -File ./build-tray.ps1
.\Install.cmd -VerifyOnly
```

生成的安装包为 `dist/Codex-LAN.apk`（Android 9 及以上）和 `dist/CodexLAN.exe`。首次构建会在 `%LOCALAPPDATA%\CodexLAN` 创建 Android 签名文件 `mobile.p12` 和对应的 `.pass` 文件。请私下备份两者，后续覆盖升级需要相同签名。

## 首次连接

1. 保持电脑端 Codex 运行，启动 `dist\CodexLAN.exe`。保留项目目录结构。若希望登录 Windows 时自启，可在托盘未运行时执行 `Install.cmd`。
2. 在同一私网内的 Android 设备上安装 APK。双击 Windows 托盘图标，选择「添加设备」，选择权限，用移动端扫描一次性配对码。
3. 打开已有会话核对内容。若无法连接，检查电脑选择的网卡及私网防火墙，默认使用 TCP/UDP 18773。设备丢失时请立即在托盘撤销授权。

新建项目时，父目录默认是仓库所在的上级目录，可在启动托盘前通过环境变量 `CODEX_LAN_PROJECTS` 指定。请先核对目标位置。

切换版本前先检查队列和文件传输，空闲后退出托盘并重新启动。源码仓库不包含历史安装包或本机回退目录。

## 开发与发布

维护者的 Agent 每轮修改验收通过后，都会在交付前更新本页、提交相关改动、推送到 GitHub 并核对远端提交号。即使只改文档或配置也执行此流程。这项约束随仓库中的 [AGENTS.md](AGENTS.md#开发验收后的自动提交与推送) 同步，维护者换电脑或新开会话后仍适用。普通用户安装或使用时不会触发推送。

## 许可证

项目原创代码采用 [MIT](LICENSE)。随仓库提供的第三方组件保留各自许可，详见 [ZXing](lib/Apache-2.0.txt)、[CommonMark](lib/CommonMark-LICENSE.txt)、[MathJax](android/assets/mathjax-LICENSE.txt) 和 [Mermaid](android/assets/mermaid-LICENSE.txt)。
