# syntax=docker/dockerfile:1
FROM node:24-bookworm-slim AS client
WORKDIR /game/frontend
COPY frontend/package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY frontend/ ./
COPY music/ /game/music/
COPY content/ /game/content/
COPY scripts/generate-settings.mjs scripts/settings-compatibility.json /game/scripts/
COPY backend/ /game/backend/
RUN npm test && npm run build

FROM eclipse-temurin:25-jdk-noble AS server
WORKDIR /game
COPY --from=client /usr/local/bin/node /usr/local/bin/node
COPY gradlew settings.gradle ./
COPY gradle/ ./gradle/
COPY backend/ ./backend/
COPY telegram-bot/ ./telegram-bot/
COPY content/ ./content/
COPY scripts/generate-settings.mjs scripts/settings-compatibility.json ./scripts/
COPY --from=client /game/frontend/dist ./frontend/dist
RUN --mount=type=cache,target=/root/.gradle,sharing=locked \
    sed -i 's/\r$//' gradlew \
    && chmod +x gradlew \
    && ./gradlew :backend:test :backend:bootJar --no-daemon --max-workers=2

FROM eclipse-temurin:25-jre-noble
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 game \
    && useradd --uid 10001 --gid game --no-create-home --shell /usr/sbin/nologin game
WORKDIR /game
RUN mkdir -p /game/data && chown game:game /game/data
COPY --from=server --chown=game:game /game/backend/build/libs/backend.jar ./game.jar
USER game
EXPOSE 8090
ENV PORT=8090
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=6 \
    CMD curl --fail --silent --show-error --max-time 3 "http://127.0.0.1:${PORT}/api/health" > /dev/null \
    && curl --fail --silent --show-error --max-time 3 "http://127.0.0.1:${PORT}/" > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "game.jar"]
