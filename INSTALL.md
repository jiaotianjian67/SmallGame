# 安装与构建
当前 0.1.0-alpha.1 用于验证入口，尚无可玩游戏。使用 Java 25、Minecraft Java 26.1.2、Fabric Loader 0.20.1 和 Fabric API 0.155.5+26.1.2。在独立测试实例 mods 目录加入 API 与构建出的单个 SmallGame JAR。专服只绑定回环地址，阅读并同意 Minecraft EULA 后启动。单人或局域网由开服者安装，访客可选安装同一 JAR，原版连接仍待验证。升级前备份实例，避免加载两版。
 
Windows 用 .\gradlew.bat clean build，其他平台用 ./gradlew clean build。输出在 build/libs。运行 runServer 和 runClient 时分别使用独立工作目录或依次启动，避免日志锁。首次联网下载依赖，缓存就绪后可加 --offline。
 
依据 [Mojang 元数据](https://piston-meta.mojang.com/v1/packages/e8f220e0a86281990a85efb5691d99418186ebfb/26.1.2.json)、[Fabric Loader](https://meta.fabricmc.net/v2/versions/loader/26.1.2)、[API](https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/)、[Loom](https://docs.fabricmc.net/develop/loom/)。Gradle 9.5.1 校验锁定，Loom 1.16.3 直接使用未混淆名称。Error Prone 注解仅参与编译。Gradle 与 Fabric API 适用 Apache-2.0，Loader 为 Apache-2.0，Minecraft 受其 EULA 约束，不随项目分发。项目许可证依 Q267 待定。
