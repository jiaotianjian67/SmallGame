# 配置设计与生效规则

## 目录契约

- config/smallgame/ 放全局设置、权限、性能、语言、数据库连接引用和 imports/、music/、themes/。主配置建议 JSON5，扩展定义使用严格 JSON。具体解析库由构建验证决定。
- 世界目录下 smallgame/ 保存世界覆盖、地图、房间、大厅、比赛记录、待恢复快照和备份。不同世界不能共享位置快照。
- 客户端偏好仅管理界面、按键、曲库和辅助显示。不能覆盖服务端判定。

下例是建议配置模型，不是可直接加载的已实现文件。

```json
{
  "schemaVersion": 1,
  "arena": {"dimension": "current", "minBoundaryChunks": 32},
  "says": {"rounds": 15, "difficulty": "normal", "categories": {"memory": {"difficulty": "inherit"}}},
  "color": {"rounds": 15, "shape": "square", "material": "concrete", "allEliminated": "no_winner"},
  "tntrun": {"shape": "circle", "layerGap": 7, "collision": false, "allEliminatedSameTick": "no_winner"},
  "recommendation": {"enabled": true, "crossSession": false},
  "updates": {"automatic": false}
}
```

## 合并与回滚

按内置 → 全局 → 世界 → 游戏 → 模式 → 房间 → 任务 → 本局临时覆盖合并。分类的难度覆写放在单任务之前，inherit 回退上级。三个游戏互不继承。集合默认整体替换，显式合并需字段规则。权限、世界边界、资源上限必须始终有效。

重载先读到独立副本，再依次检查格式、版本、枚举、范围、跨文件引用、互斥组合与候选池可用性。全部通过才替换活动配置。失败时指出文件、字段路径、旧值与修复建议，隐藏机密。局内规则使用开局冻结版本。权限撤销即时生效。重载前后用 /sg get 对照来源。详情见 [数据系统](../systems/05-配置与数据.md)。
