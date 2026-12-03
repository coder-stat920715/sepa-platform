# syntax=docker/dockerfile:1.7
# Build context is the REPOSITORY ROOT (the parent POM and sepa-common are needed):
#   docker build -f payment-orchestrator-service/Dockerfile -t sepa/payment-orchestrator-service .

############################ 1. build ############################
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
# Tests already ran in the pipeline; the cache mount keeps ~/.m2 between builds.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -q -pl payment-orchestrator-service -am -DskipTests -Djacoco.skip=true package

############################ 2. split the Spring Boot jar into layers ############################
FROM eclipse-temurin:21-jre-jammy AS layers
WORKDIR /layers
COPY --from=build /workspace/payment-orchestrator-service/target/payment-orchestrator-service.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

############################ 3. Application Insights Java agent ############################
FROM eclipse-temurin:21-jre-jammy AS agent
ARG APPINSIGHTS_VERSION=3.6.2
ADD --chmod=644 https://github.com/microsoft/ApplicationInsights-Java/releases/download/${APPINSIGHTS_VERSION}/applicationinsights-agent-${APPINSIGHTS_VERSION}.jar /agent/applicationinsights-agent.jar

############################ 4. runtime (JRE only, non-root) ############################
FROM eclipse-temurin:21-jre-jammy
ARG VCS_REF=unknown
ARG BUILD_DATE=unknown
LABEL org.opencontainers.image.title="payment-orchestrator-service" \
      org.opencontainers.image.source="https://dev.azure.com/your-org/sepa-platform" \
      org.opencontainers.image.revision="${VCS_REF}" \
      org.opencontainers.image.created="${BUILD_DATE}"

RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app

# least-changing layers first => fast pushes and pulls
COPY --from=layers --chown=10001:10001 /layers/extracted/dependencies/ ./
COPY --from=layers --chown=10001:10001 /layers/extracted/spring-boot-loader/ ./
COPY --from=layers --chown=10001:10001 /layers/extracted/snapshot-dependencies/ ./
COPY --from=layers --chown=10001:10001 /layers/extracted/application/ ./
COPY --from=agent  --chown=10001:10001 /agent/applicationinsights-agent.jar /app/agent/applicationinsights-agent.jar
COPY --chown=10001:10001 observability/applicationinsights.json /app/agent/applicationinsights.json

# The agent stays dormant unless APPLICATIONINSIGHTS_CONNECTION_STRING is set (it is, in AKS).
ENV JAVA_TOOL_OPTIONS="-javaagent:/app/agent/applicationinsights-agent.jar" \
    APPLICATIONINSIGHTS_CONFIGURATION_FILE=/app/agent/applicationinsights.json \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

USER 10001:10001
EXPOSE 8082
ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS} org.springframework.boot.loader.launch.JarLauncher"]
