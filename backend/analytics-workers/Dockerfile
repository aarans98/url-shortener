FROM eclipse-temurin:21-jdk AS build

WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY shared-events shared-events
COPY analytics-workers/build.gradle analytics-workers/build.gradle
COPY analytics-workers/src analytics-workers/src
RUN chmod +x gradlew && ./gradlew --no-daemon :analytics-workers:installDist

FROM eclipse-temurin:21-jre

RUN groupadd --system app && useradd --system --gid app app
WORKDIR /app

COPY --from=build /workspace/analytics-workers/build/install/analytics-workers/ ./

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
USER app
ENTRYPOINT ["bin/analytics-workers"]
