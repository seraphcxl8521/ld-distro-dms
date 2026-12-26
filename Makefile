SHELL := /bin/bash

JAVA_HOME ?= $(shell if [ -x /opt/homebrew/opt/openjdk@21/bin/java ]; then echo /opt/homebrew/opt/openjdk@21; elif [ -d /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home ]; then echo /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home; fi)
MVN := $(if $(JAVA_HOME),JAVA_HOME=$(JAVA_HOME) PATH="$(JAVA_HOME)/bin:$$PATH" mvn,mvn)

.PHONY: generate-db-schema verify-backend verify-frontend verify demo-up

generate-db-schema:
	node scripts/generate-db-schema.mjs

verify-backend:
	$(MVN) test

verify-frontend:
	cd frontend-admin && pnpm install && pnpm build
	cd frontend-mobile && pnpm install && pnpm type-check && pnpm build:h5 && pnpm build:mp-weixin

verify: generate-db-schema verify-backend verify-frontend

demo-up:
	test -f .env || (echo "缺少 .env：请先复制 .env.example 为 .env 并填写本地占位值" && exit 1)
	set -a && . ./.env && set +a && docker compose -f docker-compose.demo.yml --env-file .env up -d --wait
	set -a && . ./.env && set +a && docker compose -f docker-compose.demo.yml --env-file .env exec -T mysql mysql -uroot -p"$${MYSQL_ROOT_PASSWORD}" "$${DB_NAME:-ld_distro_dms}" < dms-app/src/main/resources/db/demo/demo_seed.sql
	@echo "演示环境已启动；Flyway 迁移数据已由应用启动加载，演示种子 db/demo/demo_seed.sql 已显式导入非生产库"
