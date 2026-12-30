# T06a：Nginx 精确透传配置（防劫持 `/oauth/consent`）

## 任务元数据

- **任务编号**：T06a（DAG 零依赖基础层，优先级 P2）
- **前置依赖**：无
- **关联 Issue**：Issue #24
- **预估完成时长**：4 分钟
- **难度评分**：2 / 4
- **委派智能体**：`pi`
- **工作树**：新开独立工作树 `../ld-distro-dms-ai-t06a`
- **分支**：`ai/t06a-nginx-routes`（基于主分支最新 `HEAD` 切出）
- **所属主计划**：[2026-12-30-cxl-ai-copilot-kit-integration.md](../2026-12-30-cxl-ai-copilot-kit-integration.md)

## 目标与参考

扩展单机 Nginx 与 ECS 反代模板，精确透传 OAuth 2.1 发现/授权/令牌/DCR/撤销端点与 MCP Streamable HTTP `/mcp`（关缓冲、长连接超时），同时**严禁劫持前端 SPA 授权页 `/oauth/consent`**。

参考：`deploy/docker/nginx/default.conf.template`、`deploy/frp/ecs-nginx-https.conf.example`。

## 精准改动清单

1. 修改 `deploy/docker/nginx/default.conf.template`：
   - 保持现有 `/actuator*`、`/internal*`、`/swagger-ui*`、`/v3/api-docs*` 返回 `404`；
   - 新增精确匹配反代至 `http://dms_backend`（透传 `Host`、`X-Real-IP`、`X-Forwarded-For`、`X-Forwarded-Proto`、`Connection ""`）：
     - `location = /.well-known/oauth-protected-resource`
     - `location = /.well-known/oauth-authorization-server`
     - `location = /oauth/authorize`
     - `location = /oauth/authorize/decision`
     - `location = /oauth/token`
     - `location = /oauth/register`
     - `location = /oauth/revoke`
     - `location = /mcp`（显式配置 `proxy_http_version 1.1`、`proxy_buffering off`、`proxy_read_timeout 180s`）
   - 确认 `/api/` 下已设置 `proxy_buffering off` 且满足 `/api/assistant/chat/stream` SSE 透传（可按需调优 `proxy_read_timeout 180s`）；
   - **关键防坑**：绝不使用 `location /oauth/` 或 `location ^~ /oauth/`，确保 `/oauth/consent` 落入 `location / { try_files $uri $uri/ /index.html; }`。
2. 同步核对并补充 `deploy/frp/ecs-nginx-https.conf.example` 的超时与流式配置注释（确认 `proxy_buffering off` 与 `proxy_read_timeout 180s`）。

## 禁止改动范围

- 严禁修改 `backend.Dockerfile`、`web.Dockerfile`、`deploy/*/docker-compose.yml`、`Makefile`、`.env.example` 或源码文件。

## 基础范围自检与交付标准

- 使用 `nginx:1.27-alpine` 渲染模板并执行 `nginx -t` 通过。
- 人工核对路由表：`/oauth/consent` 命中 `location /`，其余 8 条后端协议路径精确转发至 `dms_backend`。
- 在分支 `ai/t06a-nginx-routes` 提交改动并填写下方「已完成记录」。

## 熔断与交接要求

- 收到第 25 分钟预警或第 30 分钟熔断时，立即停止新改动，提交已完成文件并将已完成清单与剩余项写入下方「已完成记录」。

## 已完成记录（执行中/交接/熔断必填）

- 状态：Pending
- 已完成改动：
- 验证命令与结果：
- 剩余未完成项：
