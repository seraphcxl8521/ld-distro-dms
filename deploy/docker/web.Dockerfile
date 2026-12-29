# syntax=docker/dockerfile:1

FROM node:22-alpine AS builder
WORKDIR /build/frontend-admin

ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0
RUN corepack enable && corepack prepare pnpm@11.22.0 --activate

COPY frontend-admin/package.json frontend-admin/pnpm-lock.yaml frontend-admin/pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile

COPY frontend-admin/ ./
ARG VITE_DEMO_MODE=false
ENV VITE_DEMO_MODE=${VITE_DEMO_MODE}
RUN pnpm build

FROM nginx:1.27-alpine AS runtime

COPY deploy/docker/nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=builder /build/frontend-admin/dist /usr/share/nginx/html

ENV BACKEND_UPSTREAM=dms-app:8080
EXPOSE 80

HEALTHCHECK --interval=3s --timeout=2s --start-interval=2s --start-period=10s --retries=10 \
    CMD wget -qO- http://127.0.0.1/ >/dev/null 2>&1 || exit 1

STOPSIGNAL SIGQUIT
