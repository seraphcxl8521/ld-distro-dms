SHELL := /bin/bash

JAVA_HOME ?= $(shell if [ -x /opt/homebrew/opt/openjdk@21/bin/java ]; then echo /opt/homebrew/opt/openjdk@21; elif [ -d /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home ]; then echo /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home; fi)
MVN := $(if $(JAVA_HOME),JAVA_HOME=$(JAVA_HOME) PATH="$(JAVA_HOME)/bin:$$PATH" mvn,mvn)
DOCKER ?= docker
TAG ?= $(shell git rev-parse --short HEAD)
PLATFORM ?= linux/amd64
IMAGE_REGISTRY ?=
IMAGE_NAMESPACE ?=
IMAGE_ARCHIVE ?= dms-images-$(TAG).tar.gz
CXL_AI_COPILOT_KIT_DIR ?= $(if $(wildcard ../cxl-ai-copilot-kit/packages),../cxl-ai-copilot-kit,../../cxl-ai-copilot-kit)

.PHONY: generate-db-schema generate-demo-seed verify-demo-seed verify-backend verify-integration verify-frontend verify demo-up local-up local-down docker-build docker-push docker-save docker-load build-knowledge

build-knowledge:
	CXL_AI_COPILOT_KIT_DIR="$(CXL_AI_COPILOT_KIT_DIR)" node scripts/build-knowledge-bundle.mjs

generate-db-schema:
	node scripts/generate-db-schema.mjs

generate-demo-seed:
	node scripts/generate-demo-seed.mjs

verify-demo-seed:
	node scripts/generate-demo-seed.mjs --check

verify-backend:
	$(MVN) test

verify-integration:
	test -f .env || (echo "缺少 .env：请先复制 .env.example 为 .env 并填写本地占位值" && exit 1)
	set -a && . ./.env && set +a && $(MVN) -pl dms-app -am test -Dgroups=integration -Ddms.test.excludedGroups=none

verify-frontend:
	@set -e; \
	kit_link="$(abspath ../cxl-ai-copilot-kit)"; \
	cleanup=""; \
	if [ ! -d "$$kit_link/packages" ]; then \
		test -d "$(abspath $(CXL_AI_COPILOT_KIT_DIR))/packages" || (echo "Missing cxl-ai-copilot-kit; set CXL_AI_COPILOT_KIT_DIR" && exit 1); \
		if [ -e "$$kit_link" ] || [ -L "$$kit_link" ]; then echo "Unexpected $$kit_link; remove or fix it" && exit 1; fi; \
		ln -s "$(abspath $(CXL_AI_COPILOT_KIT_DIR))" "$$kit_link"; \
		cleanup=1; \
	fi; \
	trap 'if [ -n "$$cleanup" ]; then rm -f "$$kit_link"; fi' EXIT; \
	cd "$(CURDIR)/frontend-admin" && pnpm install && pnpm type-check && pnpm test && pnpm build; \
	cd "$(CURDIR)/frontend-mobile" && pnpm install && pnpm type-check && pnpm build:h5 && pnpm build:mp-weixin

verify: build-knowledge generate-db-schema verify-demo-seed verify-backend verify-frontend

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

local-up:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to start local stack" && exit 1)
	$(DOCKER) compose -f deploy/local/docker-compose.yml up -d --build

local-down:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to stop local stack" && exit 1)
	$(DOCKER) compose -f deploy/local/docker-compose.yml down

docker-build:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker with buildx to build images" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required (defaults to git short sha)" && exit 1)
	@test "$(TAG)" != "latest" || (echo "TAG=latest is not allowed; use an immutable git commit tag" && exit 1)
	$(DOCKER) buildx build --platform "$(PLATFORM)" --build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)" -f deploy/docker/backend.Dockerfile -t "dms-app:$(TAG)" --load .
	$(DOCKER) buildx build --platform "$(PLATFORM)" --build-context cxl_kit="$(CXL_AI_COPILOT_KIT_DIR)" -f deploy/docker/web.Dockerfile -t "dms-web:$(TAG)" --load .

docker-push:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to push images" && exit 1)
	@test -n "$(IMAGE_REGISTRY)" || (echo "IMAGE_REGISTRY is required" && exit 1)
	@test -n "$(IMAGE_NAMESPACE)" || (echo "IMAGE_NAMESPACE is required" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required" && exit 1)
	@test "$(TAG)" != "latest" || (echo "TAG=latest is not allowed; push an immutable git commit tag" && exit 1)
	$(DOCKER) tag "dms-app:$(TAG)" "$(IMAGE_REGISTRY)/$(IMAGE_NAMESPACE)/dms-app:$(TAG)"
	$(DOCKER) tag "dms-web:$(TAG)" "$(IMAGE_REGISTRY)/$(IMAGE_NAMESPACE)/dms-web:$(TAG)"
	$(DOCKER) push "$(IMAGE_REGISTRY)/$(IMAGE_NAMESPACE)/dms-app:$(TAG)"
	$(DOCKER) push "$(IMAGE_REGISTRY)/$(IMAGE_NAMESPACE)/dms-web:$(TAG)"

docker-save:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to save images" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required" && exit 1)
	@test "$(TAG)" != "latest" || (echo "TAG=latest is not allowed; save an immutable git commit tag" && exit 1)
	$(DOCKER) image inspect "dms-app:$(TAG)" >/dev/null
	$(DOCKER) image inspect "dms-web:$(TAG)" >/dev/null
	$(DOCKER) save "dms-app:$(TAG)" "dms-web:$(TAG)" | gzip > "$(IMAGE_ARCHIVE)"
	@echo "Saved offline image archive: $(IMAGE_ARCHIVE)"

docker-load:
	@command -v "$(DOCKER)" >/dev/null 2>&1 || (echo "Need Docker to load images" && exit 1)
	@test -n "$(TAG)" || (echo "TAG is required" && exit 1)
	@test "$(TAG)" != "latest" || (echo "TAG=latest is not allowed; load an immutable git commit tag" && exit 1)
	@test -f "$(IMAGE_ARCHIVE)" || (echo "Missing offline image archive: $(IMAGE_ARCHIVE)" && exit 1)
	gunzip -c "$(IMAGE_ARCHIVE)" | $(DOCKER) load
