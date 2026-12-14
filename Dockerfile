# syntax=docker/dockerfile:1

# ==============================================================================
# Stage 1: Build poker-server fat JAR na architekturze hosta (szybki build
# wieloarchitekturowy bez emulacji QEMU dla Mavena — bajtkod Javy jest przenośny)
# ==============================================================================
FROM --platform=$BUILDPLATFORM maven:3-eclipse-temurin-25 AS builder
WORKDIR /workspace

# Cache zależności Mavena zanim skopiujemy kod źródłowy
COPY pom.xml lombok.config ./
COPY poker-model/pom.xml poker-model/pom.xml
COPY poker-common/pom.xml poker-common/pom.xml
COPY poker-server/pom.xml poker-server/pom.xml
COPY poker-client/pom.xml poker-client/pom.xml
COPY poker-client-gui/pom.xml poker-client-gui/pom.xml

RUN mvn --batch-mode -pl poker-server -am dependency:go-offline

# Kopiujemy wyłącznie moduły potrzebne do zbudowania poker-server
COPY poker-model/src poker-model/src
COPY poker-common/src poker-common/src
COPY poker-server/src poker-server/src

RUN mvn --batch-mode -pl poker-server -am package -DskipTests

# ==============================================================================
# Stage 2: Lekki wieloarchitekturowy obraz uruchomieniowy (linux/amd64 + arm64)
# ==============================================================================
FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app

# Niezależny, nieuprzywilejowany użytkownik
RUN addgroup -S poker && adduser -S -G poker poker

COPY --from=builder /workspace/poker-server/target/poker-server-1.0-SNAPSHOT-jar-with-dependencies.jar /app/poker-server.jar

ENV POKER_HOST="0.0.0.0" \
    POKER_PORT="8080" \
    POKER_PLAYERS="3" \
    POKER_ANTE="10" \
    POKER_SMALL_BET="10" \
    POKER_CHIPS="1000" \
    POKER_MAX_DRAW="5" \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

EXPOSE 8080

USER poker

HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
  CMD nc -z 127.0.0.1 "${POKER_PORT}" || exit 1

ENTRYPOINT ["/bin/sh", "-c", "exec java ${JAVA_OPTS} -jar /app/poker-server.jar --host \"${POKER_HOST}\" --port \"${POKER_PORT}\" --players \"${POKER_PLAYERS}\" --ante \"${POKER_ANTE}\" --small-bet \"${POKER_SMALL_BET}\" --chips \"${POKER_CHIPS}\" --max-draw \"${POKER_MAX_DRAW}\""]
