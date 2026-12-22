# ---------------------------------------------------------------------------
# Zeiterfassung server: multi-stage build.
#   Stage 1 (build):  compiles shared + server and bundles the web app.
#                     The Android app is skipped with SKIP_ANDROID=1
#                     (it needs the Android SDK, which is not available here).
#   Stage 2 (runtime): slim JRE, data in /data. The start script fixes the
#                      data folder's owner and then drops root (PUID/PGID).
# ---------------------------------------------------------------------------
# The Java build is the same for every platform, so it always runs natively.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /build

# Build files first (cached layer), then the sources.
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY shared/build.gradle.kts ./shared/
COPY server/build.gradle.kts ./server/
COPY shared/src ./shared/src
COPY server/src ./server/src
COPY web ./web

ENV SKIP_ANDROID=1
RUN chmod +x gradlew && ./gradlew :server:installDist --no-daemon --console=plain
# The install directory is named after the project; the glob matches it.
# If the build fails, this step fails too (no "|| true").
RUN mkdir -p /dist/lib && cp -r server/build/install/*/lib/. /dist/lib/

# ---------------------------------------------------------------------------
# Runtime image: only the finished application, no build toolchain.
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jre
# curl is for the health check, the fonts are for PDF exports in all languages.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl fonts-dejavu-core fonts-droid-fallback \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=build /dist /opt/dist
# The Android app is in apk/ if the release build put it there.
# The server then offers it to phones as a download (/download/zeiterfassung.apk).
COPY apk/ /opt/apk/
COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod 755 /usr/local/bin/docker-entrypoint.sh && mkdir -p /data

ENV ZE_DATA_DIR=/data \
    ZE_PORT=15648
EXPOSE 15648
VOLUME /data

# Lightweight public endpoint, only for the health check; reveals nothing.
HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${ZE_PORT}/api/v1/health" || exit 1

# The start script runs: java -cp "/opt/dist/lib/*" de.zeiterfassung.server.MainKt
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]