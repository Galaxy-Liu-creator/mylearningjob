# syntax=docker/dockerfile:1

# EliteAcademy 后端构建与运行镜像。
# 构建在容器内完成，宿主机只需要 Docker，不需要预装 JDK/Gradle 或提前生成 jar。

FROM eclipse-temurin:21-jdk AS build

WORKDIR /workspace

# 先复制构建入口以复用依赖缓存，再复制源码。
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
COPY deploy/tencent/gradle.init.gradle /tmp/gradle-mirrors.gradle
RUN chmod +x gradlew

COPY src ./src

RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon --max-workers=2 --init-script /tmp/gradle-mirrors.gradle \
    -Dorg.gradle.jvmargs="-Xmx768m -XX:MaxMetaspaceSize=384m" \
    test --tests 'com.example.learning.ai.client.*' \
    --tests 'com.example.learning.ai.config.*' \
    --tests 'com.example.learning.ai.security.*' \
    --tests 'com.example.learning.ai.controller.*' \
    --tests com.example.learning.assistant.service.AssistantServiceTest \
    --tests com.example.learning.question.service.QuestionAiExplanationServiceTest \
    --tests com.example.learning.config.DotenvEnvironmentPostProcessorTest bootJar \
    && JAR_FILE="$(find build/libs -maxdepth 1 -type f -name 'Learning-*.jar' ! -name '*-plain.jar' -print -quit)" \
    && test -n "$JAR_FILE" \
    && cp "$JAR_FILE" /workspace/app.jar

FROM eclipse-temurin:21-jre AS runtime

RUN if [ -f /etc/apt/sources.list.d/ubuntu.sources ]; then \
      sed -i -e 's|http://archive.ubuntu.com/ubuntu/|https://mirrors.cloud.tencent.com/ubuntu/|g' \
             -e 's|http://security.ubuntu.com/ubuntu/|https://mirrors.cloud.tencent.com/ubuntu/|g' \
             /etc/apt/sources.list.d/ubuntu.sources; \
    fi \
    && apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system --gid 1001 app \
    && useradd --system --uid 1001 --gid app --create-home app

WORKDIR /app

COPY --from=build /workspace/app.jar /app/app.jar

# 上传目录需可写；生产应挂载独立卷，避免容器重建丢失文件。
RUN mkdir -p /app/upload && chown -R app:app /app
USER app

EXPOSE 8080

# 用 readiness 分组而非聚合 health：聚合结果包含与"能否接收流量"无关的指示器。
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=10 \
    CMD curl -fsS http://localhost:8080/actuator/health/readiness || exit 1

# 密钥一律由运行时环境注入（JWT_SECRET 等），镜像内不得内置任何可用默认值。
ENV JAVA_TOOL_OPTIONS=""
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
