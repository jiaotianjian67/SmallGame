# 开发版命令
/sg list 与 /smallgame list 显示测试房、状态、参赛人数和剩余 tick。测试服务端 JVM 加 -Dsmallgame.testRooms=true 才允许以下命令。请使用独立测试世界。
 
- /sg test create alpha 由在线 OP 或集成服主人创建内存排队房。ID 允许 1–32 位小写英文、数字和下划线。
- /sg test join alpha、spectate alpha、leave alpha 仅操作本人。旁观仅验证席位。
- /sg test start alpha、stop alpha 限管理玩家。最低 1 人、上限 16 人。准备阶段自动取消测试，不发物、不传送、不产生战绩。重启清空房间。
