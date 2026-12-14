# P01 · T01 部分通过 · 2026-12-14
Windows x64 Microsoft OpenJDK 25.0.1，依赖见 USAGE.md，指纹见 SHA256SUMS.txt。主负责人负责集成，客户端成员交叉检查入口。初始仓库无历史。仅 P01 索引文件导出至 .local/p01。
 
- gradlew.bat -p .local/p01 clean build --max-workers=3 与 clean build --offline 均退出 0，verifyRuntime 通过，两次哈希相同。共享依赖缓存，未执行单元测试。
- runClient 退出 0，CLIENT 和 zh_cn 启动事件可见。与专服共用日志目录导致轮换冲突，开发身份未获 Realms 授权。
- runServer 初次因 EULA 未接受退出。用户同意后使用回环 25781、种子 292、p01-test。提前管送命令出现错误，终止该隔离进程。gradlew.bat -p .local/p01 -I ../stdin.gradle runServer --offline 在 JavaExec 转发标准输入并于 server ready 后 2.5 秒发送 list 和 stop，复测退出 0。以上为 Loom 开发启动，未验证成品安装或玩家登录。
- 本机回环异常使用 -Djdk.net.unixdomain.tmpdir=C:/missing-smallgame-socket-dir 让 JDK 走 TCP。TLS 中断后以校验过的 Gradle 包填充缓存并重试。严格编译首次因缺 InlineMe 失败，补充仅编译注解后通过。
 
原始日志仅本机 .local/b1.log、b2.log、b3.log、b4.log、client.log、live2.log、live3.log。下次分目录复测原版登录和增强端同服。
