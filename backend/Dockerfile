FROM eclipse-temurin:25-jdk AS build

WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY shared-events shared-events
COPY src src
RUN chmod +x gradlew && ./gradlew --no-daemon installDist

FROM eclipse-temurin:25-jre

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system app && useradd --system --gid app app
WORKDIR /app

# OpenTelemetry Java agent provides HTTP/JDBC/Jedis traces with minimal code changes.
# Metrics/log export stay disabled (Prometheus handles metrics; logs go to stdout/Loki).
# When bumping OTEL_JAVA_AGENT_VERSION, also update OTEL_JAVA_AGENT_SHA256.
ARG OTEL_JAVA_AGENT_VERSION=v2.12.0
ARG OTEL_JAVA_AGENT_SHA256=bc7da8dd8789e396cb9547b671ee4eb64fdde0417a8393fe1f9279aa233b5599
RUN curl -fsSL -o /app/opentelemetry-javaagent.jar \
    "https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/${OTEL_JAVA_AGENT_VERSION}/opentelemetry-javaagent.jar" \
    && echo "${OTEL_JAVA_AGENT_SHA256}  /app/opentelemetry-javaagent.jar" | sha256sum -c -

COPY --from=build /workspace/build/install/url-shortener-api/ ./

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENV JAVA_TOOL_OPTIONS="-javaagent:/app/opentelemetry-javaagent.jar"
USER app
EXPOSE 8080
ENTRYPOINT ["bin/url-shortener-api"]
