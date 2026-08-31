# syntax=docker/dockerfile:1

# EliteAcademy 后端运行镜像。
#
# 前置：先在宿主机构建启动 jar
#     ./gradlew bootJar
# 本镜像只做打包与运行，不在容器内重新解析依赖——容器内访问 repo.maven.apache.org
# 在部分网络环境下会 TLS 握手失败，且每次构建重下全套依赖没有收益。
# 构建与测试的权威入口始终是 ./gradlew（CI 亦然），镜像不重复实现构建逻辑。
#
# 说明：后端自动化测试**不使用本文件**。测试走 Testcontainers，由测试进程直接调用宿主机
# Docker daemon 拉起 mysql:8.0 / redis:7（见 AbstractMySqlRedisIntegrationTest），
# 因此运行 ./gradlew test 只需要 Docker daemon 可用，不需要先构建本镜像。
# 本镜像用于以非测试上下文运行应用，例如核对 Actuator 端点的真实可达性。

FROM eclipse-temurin:21-jre AS runtime

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 1001 app \
    && useradd --system --uid 1001 --gid app --create-home app

WORKDIR /app

ARG JAR_FILE=build/libs/Learning-*.jar
COPY ${JAR_FILE} app.jar

# 上传目录需可写；生产应挂载独立卷，避免容器重建丢失文件。
RUN mkdir -p /app/upload && chown -R app:app /app
USER app

EXPOSE 8080

# 用 readiness 分组而非聚合 health：聚合结果包含与"能否接收流量"无关的指示器。
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=10 \
    CMD curl -fsS http://localhost:8080/actuator/health/readiness || exit 1

# 密钥一律由运行时环境注入（JWT_SECRET 等），镜像内不得内置任何可用默认值。
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
