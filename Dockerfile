# ---------------------------------------------------------------------------
# Zeiterfassung server: multi-stage build.
#   Stage 1 (build):  compiles shared + server and bundles the web app.
#                     The Android app is skipped with SKIP_ANDROID=1
#                     (it needs the Android SDK, which is not available here).
#   Stage 2 (runtime): slim JRE, non-root user, data in /data.
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jdk AS build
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
# curl is only needed for the health check.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --create-home --home-dir /data ze

WORKDIR /app
COPY --from=build /dist /opt/dist
# The Android app is in apk/ if the release build put it there.
# The server then offers it to phones as a download (/download/zeiterfassung.apk).
COPY apk/ /opt/apk/
RUN mkdir -p /data && chown -R ze:ze /opt/dist /data

USER ze
ENV ZE_DATA_DIR=/data \
    ZE_PORT=15648
EXPOSE 15648
VOLUME /data

# Lightweight public endpoint, only for the health check; reveals nothing.
HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD curl -fsS "http://127.0.0.1:${ZE_PORT}/api/v1/health" || exit 1

# java expands "/opt/dist/lib/*" to the classpath of all jars itself.
ENTRYPOINT ["java", "-cp", "/opt/dist/lib/*", "de.zeiterfassung.server.MainKt"]