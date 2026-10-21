# One Dockerfile for every service. Build from the services/ folder:
#   docker build --build-arg MODULE=api-gateway -t analytics/api-gateway services
ARG MODULE

FROM maven:3.9-eclipse-temurin-25 AS build
ARG MODULE
WORKDIR /build
# Poms first, so dependency downloads are cached between code changes
COPY pom.xml .
COPY platform-common/pom.xml platform-common/
COPY api-gateway/pom.xml api-gateway/
COPY datasource-service/pom.xml datasource-service/
COPY analytics-service/pom.xml analytics-service/
COPY dashboard-service/pom.xml dashboard-service/
COPY realtime-service/pom.xml realtime-service/
COPY alert-service/pom.xml alert-service/
RUN mvn -B -q -pl ${MODULE} -am dependency:go-offline -DexcludeReactor=true || true
COPY . .
RUN mvn -B -q -pl ${MODULE} -am package -DskipTests \
 && cp ${MODULE}/target/${MODULE}-*.jar /build/app.jar \
 && java -Djarmode=tools -jar /build/app.jar extract --layers --launcher --destination /build/extracted

FROM eclipse-temurin:25-jre
# Fonts, so the alert service can draw charts for report emails
RUN apt-get update && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/*
RUN groupadd --system app && useradd --system --gid app --uid 1001 app \
 && mkdir -p /data/storage && chown -R app:app /data
WORKDIR /app
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
