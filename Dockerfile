# syntax=docker/dockerfile:1
FROM node:24-alpine AS client
WORKDIR /game/frontend
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm test && npm run build

FROM eclipse-temurin:25-jdk-noble AS server
WORKDIR /game
COPY gradlew settings.gradle ./
COPY gradle/ ./gradle/
COPY backend/ ./backend/
COPY --from=client /game/frontend/dist ./frontend/dist
RUN chmod +x gradlew && ./gradlew :backend:test :backend:bootJar --no-daemon

FROM eclipse-temurin:25-jre-noble
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 game \
    && useradd --uid 10001 --gid game --no-create-home --shell /usr/sbin/nologin game
WORKDIR /game
COPY --from=server --chown=game:game /game/backend/build/libs/backend.jar ./game.jar
USER game
EXPOSE 8090
ENV PORT=8090
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=6 \
    CMD curl --fail --silent --show-error --max-time 3 "http://127.0.0.1:${PORT}/api/health" > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "game.jar"]
