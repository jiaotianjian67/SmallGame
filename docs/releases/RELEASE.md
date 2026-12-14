# 构建与发布规范

1. P01 记录实际可复现命令、前置版本、依赖来源和许可。使用 Wrapper 固定工具链，校验客户端和专服入口。开发运行目录与真实整合包隔离。
2. 开发使用 main 稳定线、dev 集成线，按需创建 beta/版本、功能与修复分支。当前交付不初始化仓库。计划前期私有，正式版后公开，公开与许可证由用户最终决定。
3. GitHub Actions 设计覆盖提交编译、PR 回归、静态检查、开发产物、测试报告、标签候选包、SHA-256 和更新日志。构建成功不自动公开。GitHub Releases、Modrinth、CurseForge、MC 百科与国内社区为候选渠道。
4. 每阶段在独立版本目录保留一个 SmallGame-Fabric-26.1.2-版本号.jar、SHA256SUMS.txt、CHANGELOG.md、FEATURES.md、TEST_REPORT.md、KNOWN_ISSUES.md、USAGE.md。失败时保留日志，不生成虚假成功包。
5. 1.0.0 前，逐项核对 DECISIONS.md，给出 Q 编号 → 实现文件 → 用例 → 证据的映射。检查首发内容、延期隔离、旧版迁移、回退和授权。预发布标记不能替代验证。
6. 更新渠道支持 Alpha、Beta、Stable。默认关闭自动联网，手动检查只提示，不静默下载替换。诊断仅本地或手动导出，移除账号、令牌、数据库密码和个人位置。
