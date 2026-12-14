# P02 中间构建，未验收
2026-12-14，Windows x64 Microsoft Java 25.0.1，工具链沿用 INSTALL.md。主负责人集成，房间与存储成员交叉审查并修复旧回调放锁及目录标识异常。gradlew.bat clean build --offline 退出 0，RoomTest 和 SnapshotStoreTest 为 JavaExec，覆盖席位、托管、离线、恢复隔离、重开、篡改、重复提交和并发。日志 .local/dev2.log。
 
gradlew.bat -I .local/dev.gradle runServer --offline 首轮因 Loom 使用 run 而非预期目录被 EULA 拦截。修正隔离目录后启用 smallgame.testRooms，种子 292，回环 25782。控制台 sg list 和 smallgame list 均返回 rooms=0，sg test create alpha 被拒，stop 正常，退出 0。见 .local/devserver2.log。未测试玩家登录、真实 OP、背包恢复或断电。
