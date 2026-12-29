SHELL := /bin/bash

JAVA_HOME ?= $(shell if [ -x /opt/homebrew/opt/openjdk@21/bin/java ]; then echo /opt/homebrew/opt/openjdk@21; elif [ -d /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home ]; then echo /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home; fi)
MVN := $(if $(JAVA_HOME),JAVA_HOME=$(JAVA_HOME) PATH="$(JAVA_HOME)/bin:$$PATH" mvn,mvn)

.PHONY: generate-db-schema verify-backend verify-integration verify-frontend verify demo-up

generate-db-schema:
	node scripts/generate-db-schema.mjs

verify-backend:
	$(MVN) test

verify-integration:
	test -f .env || (echo "缺少 .env：请先复制 .env.example 为 .env 并填写本地占位值" && exit 1)
	set -a && . ./.env && set +a && $(MVN) -pl dms-app -am test -Dgroups=integration -Ddms.test.excludedGroups=none

verify-frontend:
	cd frontend-admin && pnpm install && pnpm type-check && pnpm test && pnpm build
	cd frontend-mobile && pnpm install && pnpm type-check && pnpm build:h5 && pnpm build:mp-weixin

verify: generate-db-schema verify-backend verify-frontend

demo-up:
	test -f .env || (echo "缺少 .env：请先复制 .env.example 为 .env 并填写本地占位值" && exit 1)
	set -a && . ./.env && set +a && docker compose -f docker-compose.demo.yml --env-file .env up -d --wait
	$(MVN) -pl dms-app -am -DskipTests install
	set -a && . ./.env && set +a && $(MVN) -pl dms-app flyway:migrate \
		-Dflyway.url="jdbc:mysql://$${DB_HOST:-127.0.0.1}:$${DB_PORT:-3306}/$${DB_NAME:-ld_distro_dms}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true" \
		-Dflyway.user="$${DB_USERNAME}" \
		-Dflyway.password="$${DB_PASSWORD}"
	set -a && . ./.env && set +a && docker compose -f docker-compose.demo.yml --env-file .env exec -T mysql mysql --default-character-set=utf8mb4 -uroot -p"$${MYSQL_ROOT_PASSWORD}" "$${DB_NAME:-ld_distro_dms}" < dms-app/src/main/resources/db/demo/demo_seed.sql
	@echo "演示环境已启动：MySQL/Redis 就绪，Flyway V1 迁移完成，演示种子 db/demo/demo_seed.sql 已幂等导入非生产库"
