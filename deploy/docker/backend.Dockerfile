# syntax=docker/dockerfile:1

FROM --platform=$BUILDPLATFORM node:22-alpine AS kb-builder
WORKDIR /build/repo
COPY --from=cxl_kit /packages/knowledge-bundle-cli/src /build/cxl-ai-copilot-kit/packages/knowledge-bundle-cli/src
ENV CXL_AI_COPILOT_KIT_DIR=/build/cxl-ai-copilot-kit
COPY scripts/build-knowledge-bundle.mjs /build/repo/scripts/build-knowledge-bundle.mjs
COPY GLOSSARY.md /build/repo/GLOSSARY.md
COPY docs/help /build/repo/docs/help
COPY docs/product-specs /build/repo/docs/product-specs
COPY frontend-admin/src /build/repo/frontend-admin/src
RUN node /build/repo/scripts/build-knowledge-bundle.mjs

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY deploy/docker/maven-settings.xml /root/.m2/settings.xml
COPY --from=cxl_kit /java /tmp/cxl-kit/java
RUN mvn -B -ntp -f /tmp/cxl-kit/java/pom.xml -DskipTests install

COPY pom.xml ./
COPY dms-common/pom.xml dms-common/pom.xml
COPY dms-tenant-iam/pom.xml dms-tenant-iam/pom.xml
COPY dms-distributor/pom.xml dms-distributor/pom.xml
COPY dms-order/pom.xml dms-order/pom.xml
COPY dms-commission/pom.xml dms-commission/pom.xml
COPY dms-settlement/pom.xml dms-settlement/pom.xml
COPY dms-integration/pom.xml dms-integration/pom.xml
COPY dms-assistant/pom.xml dms-assistant/pom.xml
COPY dms-agent/pom.xml dms-agent/pom.xml
COPY dms-app/pom.xml dms-app/pom.xml
RUN mvn -B -ntp -pl dms-app -am -DskipTests dependency:go-offline

COPY dms-common/ dms-common/
COPY dms-tenant-iam/ dms-tenant-iam/
COPY dms-distributor/ dms-distributor/
COPY dms-order/ dms-order/
COPY dms-commission/ dms-commission/
COPY dms-settlement/ dms-settlement/
COPY dms-integration/ dms-integration/
COPY dms-assistant/ dms-assistant/
COPY dms-agent/ dms-agent/
COPY dms-app/ dms-app/
COPY --from=kb-builder /build/repo/dms-app/src/main/resources/assistant-knowledge dms-app/src/main/resources/assistant-knowledge
RUN mvn -B -ntp -pl dms-app -am -DskipTests install \
    && mvn -B -ntp -pl dms-app -DskipTests package spring-boot:repackage \
    && rm -f dms-app/target/*.original

FROM eclipse-temurin:21-jre-alpine AS runtime

RUN apk add --no-cache tzdata wget \
    && addgroup -S dms && adduser -S dms -G dms
WORKDIR /app

COPY --from=builder /build/dms-app/target/dms-app-*.jar /app/app.jar
RUN chown dms:dms /app/app.jar

USER dms
EXPOSE 8080

ENV SPRING_PROFILES_ACTIVE=prod \
    TZ=Asia/Shanghai \
    JAVA_OPTS="-Xms256m -Xmx512m"

HEALTHCHECK --interval=3s --timeout=2s --start-interval=2s --start-period=20s --retries=15 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness | grep -q '"status":"UP"' || exit 1

STOPSIGNAL SIGTERM

ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS} -jar /app/app.jar"]
