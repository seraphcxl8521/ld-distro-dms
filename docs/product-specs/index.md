# Product Specs

> 职责：登记产品需求、范围和验收标准，供设计、实现和测试共同引用。

## 当前状态

核心业务流程规格已 `Approved`（见 [core-business-flows.md](core-business-flows.md)）；商业定位等其余产品基线仍待确认（见 [PRODUCT_SENSE.md](../PRODUCT_SENSE.md)），`new-user-onboarding.md` 为未批准的 Draft 占位。

## 文档列表

| 文档 | 状态 | 范围 | 最近更新 |
| --- | --- | --- | --- |
| [core-business-flows.md](core-business-flows.md) | Approved | 5 条端到端核心业务流程、异常处理与验收标准（含 Mermaid 流程图） | 2026-12-26 |
| [new-user-onboarding.md](new-user-onboarding.md) | Draft（占位，未批准） | 新用户首次进入与引导流程 | 2026-12-26 |

## 状态约定

- `Draft`：草稿或占位，不能作为开发承诺。
- `Approved`：已由产品负责人确认，可作为设计、实现和验收依据。
- `Implemented`：已实现并通过验收；需求变化时回到 `Draft` 或新增修订。
- `Superseded`：已被新规格替代，保留记录并链接替代文档。

## 每份规格至少包含

1. 背景、问题和目标用户。
2. 目标与非目标。
3. 前置条件、主流程、业务规则和异常场景。
4. 可验证的验收标准，明确角色、输入和预期结果。
5. 成功指标、埋点或人工衡量方式（如适用）。
6. 依赖、风险和开放问题。

## 维护规则

- 新规格使用小写 kebab-case 文件名，并在本表登记。
- 行为变化先更新规格和状态，再进入实现；已完成功能若与规格不一致，要明确记录差异。
- 视觉与交互约束见 [DESIGN.md](../DESIGN.md)，产品判断依据见 [PRODUCT_SENSE.md](../PRODUCT_SENSE.md)。
