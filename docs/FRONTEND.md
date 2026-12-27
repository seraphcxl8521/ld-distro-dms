# Frontend

> 职责：记录前端技术选型、目录边界、实现约定和验证方式。
> 当前状态：已确认前端技术栈与双端工程划分（确认日期：2026-12-26）；已初始化双端工程骨架并通过类型检查/构建验证（验证日期：2026-12-26）。PC 端组件库采用 `Ant Design Vue`（已与 `004` ADR 同步）。

## 技术栈与终端划分

前端统一基于 **Vue 3 + Vite + TypeScript + Pinia + pnpm**，按使用角色与发布形态划分为两套独立工程（详见 [004-tech-stack-and-infrastructure.md](design-docs/004-tech-stack-and-infrastructure.md)）：

| 工程目录 | 技术栈与组件库 | 目标终端 | 目标角色与核心场景 |
| --- | --- | --- | --- |
| `frontend-admin` | Vue 3 + Vite + TypeScript + Ant Design Vue + Pinia + Vue Router + Axios | 桌面浏览器 | 平台超级管理员（租户管理）+ 租户运营后台（分销商管理、分润规则、正逆向订单、提现审核、对账看板） |
| `frontend-mobile` | uni-app（Vue 3 + Vite + TypeScript CLI 模式）+ Wot Design Uni + Pinia | H5 移动端 + 微信小程序 | 分销商工作台（推广链接/海报、团队层级、订单与分润明细、结算账户与提现申请） |

## 目录与模块边界

- 两套前端工程独立构建与发布，避免 PC 后台与移动端/小程序打包耦合。
- 已初始化源码目录：`frontend-admin/src/{api,layouts,router,stores,views}` 与 `frontend-mobile/src/{api,pages,stores,static}`。

## 数据、认证与状态约定

- 对接后端 `dms-app` 暴露的隔离通道：
  - `frontend-admin` 对接 `/api/platform/**`（平台端）与 `/api/tenant/**`（租户运营端）。
  - `frontend-mobile` 对接 `/api/distributor/**`（分销商端）。
- 请求客户端已封装：`frontend-admin` 通过 `platformRequest`/`tenantRequest` 分别对接 `/api/platform` 与 `/api/tenant`；`frontend-mobile` 通过 `distributorRequest` 对接 `/api/distributor`。四通道 Token/Header、统一响应体、错误码、分页与金额（整型分）契约详见 [006-api-contract-and-auth.md](design-docs/006-api-contract-and-auth.md)。

## 样式与主题

待确认：样式方案、token 入口、主题切换与响应式策略；设计规范见 [DESIGN.md](DESIGN.md)。

## 构建与测试

- `frontend-admin`：`pnpm install`、`pnpm type-check`（`vue-tsc --noEmit`）、`pnpm build`（`vue-tsc --noEmit && vite build`）。
- `frontend-mobile`：`pnpm install`、`pnpm type-check`、`pnpm build:h5`、`pnpm build:mp-weixin`。
- 统一入口：根目录 `make verify-frontend` 依次执行两端安装与构建。

## 维护规则

- 技术选型或目录边界确认后，再替换“待确认”内容。
- 前端实现变化时同步更新本文件、[DESIGN.md](DESIGN.md) 与 [QUALITY_SCORE.md](QUALITY_SCORE.md)。
