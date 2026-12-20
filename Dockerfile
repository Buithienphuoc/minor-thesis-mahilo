# Mahilo-Scala: một tiến trình JVM chạy mahilo.bootstrap.ServerMain (web UI ở /ui/, WebSocket ở /ws/{agent}).
# Build:  docker build -t mahilo .
# Chạy:   docker run -p 8000:8000 -e MAHILO_LLM=fake mahilo   rồi mở http://localhost:8000/ui/
# Deploy lên Azure Container Apps: xem deploy/azure/setup.sh và .github/workflows/ci-cd.yml.

# ---- build ----
FROM eclipse-temurin:21-jdk AS build
ARG SBT_VERSION=1.10.7
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates && rm -rf /var/lib/apt/lists/* \
 && curl -fsSL "https://github.com/sbt/sbt/releases/download/v${SBT_VERSION}/sbt-${SBT_VERSION}.tgz" | tar xz -C /opt
ENV PATH="/opt/sbt/bin:${PATH}"
WORKDIR /src
# Tải dependency trước để Docker cache lớp này khi chỉ sửa code.
COPY project/build.properties project/plugins.sbt project/
COPY build.sbt .
RUN sbt -batch update || true
COPY . .
RUN sbt -batch bootstrap/stage

# ---- run ----
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 1001 mahilo && mkdir -p /data && chown mahilo /data
WORKDIR /app
COPY --from=build /src/modules/bootstrap/target/universal/stage /app
USER mahilo
# MAHILO_ENV_FILE trỏ vào /data để server không đọc nhầm file .env nào trong /app.
ENV PORT=8000 MAHILO_DB=/data/mahilo.db MAHILO_UI_SETTINGS_FILE=/data/.env.local MAHILO_ENV_FILE=/data/.env \
    JAVA_OPTS="-Xms128m -Xmx768m -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dcats.effect.warnOnNonMainThreadDetected=false --enable-native-access=ALL-UNNAMED"
EXPOSE 8000
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -cp '/app/lib/*' mahilo.bootstrap.ServerMain"]
