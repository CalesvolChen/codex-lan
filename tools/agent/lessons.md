# 开发经验

- 首轮推理强度与选择不同 / 创建时桌面端读取 collaborationMode.settings.reasoning_effort，标准速度严格比较前归一为 null / 用 tests/project-placement.test.mjs 模拟两种创建入口，结合 tests/first-turn.test.mjs 核对历史差异。

- 跨会话通知缺少本轮票据 / 用户请求事件可能缺失，旧会话也可能继续运行旧钩子 / 先查看看板和执行只读检查，核实工具接续及钩子版本，未签发时不复用旧票 / tests/steward-concurrency.test.mjs 覆盖四路接续、等待诊断与中断恢复。

按「症状 / 原因 / 处理 / 验证依据」追加已复现的问题。保留适用条件，失效后修订。禁止粘贴聊天、设备标识、凭据和原始日志。

- Java 引用漏报或混入枚举其他成员 / 原生语言服务曾遗漏两处调用，打开文件后仍有重复 / 运行 doctor 和 impact ReceiptPolicy.resolve，核对 QuickRecovery.poll 与 SendRecovery.settle。返回值没有 javac 来源时按旧会话处理。不要凭空结果删除代码。
- 接口实现为空 / Handover.Network 有匿名实现 / 用 find_implementations 查 Handover/Network，核对 android/LanRoutes.java，接口实现和调用点分开查询。
- Java 编译卡住 / Windows 的 javapath 转发器曾在子进程中挂起 / 将 JAVA_HOME 指向 JDK，测试入口优先使用其 bin，运行 test android/AnswerState.java 复核。
- JavaScript 引用为空 / 缺少覆盖 .mjs 的项目范围 / 保留 desktop/jsconfig.json，查 desktop/queue.mjs 的 queue 应能定位 desktop/server.mjs。
- UI 前台误判 / 部分系统的 dumpsys window windows 缺少焦点字段 / 使用 dumpsys window 检查当前窗口，前台不匹配就停止，见 kit.py 的 ui。
- 投递重复 / 断网时远端可能已经接收 / 核对回执和轮次后再决定补发，见 android/DeliveryRetry.java 和 tests/send-recovery.test.mjs。
- 权限撤销 / 旧队列和在途消息需要分别处理 / 核对项目、设备和轮次，运行 test tests/revocations.test.mjs，不能中断无关轮次。
- 平板键盘 / 触点键盘可能被标为内部设备 / 核对 android/Tablet.java，横屏下分别验证键盘接入与断开。
- Token 输出 / 成功日志逐项回传会占用上下文 / 保留完整本地日志，成功只回传摘要，失败按需定位。工具输出字符数与计费用量不能换算。
- 并行验收等待 / 旧管家会误认只读脚本文本并在命令结束后保留占用，整批预申请让测试与发布相互等待 / 使用独立快照和分阶段占用，核对 HEAD 与暂存差异 / tests/steward-parallel.test.mjs、tests/snapshot.test.mjs 覆盖误拦截、等待顺序、取消、交接和漂移。
- 会话模型 / 历史列表可能有保存值而实时配置不完整 / 展示与发送分开校验，发送禁止拼接不同来源的字段；仅写入成功并回读一致才标记设备 / tests/selection.test.mjs。
- 历史模型标记 / 大附件可能超过轮次读取窗口 / 已匹配 turn_id 的完整 turn_context 可独立使用，速度核对相邻设置事件，禁止从当前模型倒推 / tests/turn-model.test.mjs 覆盖大附件和同轮跨页。
