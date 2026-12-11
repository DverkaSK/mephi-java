# syntax=docker/dockerfile:1
# Сборка из корня репозитория: docker build -f shortener/Dockerfile -t shortener .

# ---------- build: JDK + Gradle Wrapper собирают дистрибутив модуля shortener ----------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# Сначала только файлы сборки: слой с зависимостями кешируется, пока они не меняются.
# settings.gradle подключает все модули, поэтому нужны и их build.gradle (без исходников)
COPY gradlew settings.gradle ./
COPY gradle ./gradle
COPY buildSrc ./buildSrc
COPY calculator/build.gradle calculator/gradle.lockfile ./calculator/
COPY weather/build.gradle weather/gradle.lockfile ./weather/
COPY shortener/build.gradle shortener/gradle.lockfile ./shortener/
RUN chmod +x gradlew && ./gradlew :shortener:dependencies --no-daemon -q > /dev/null

COPY config ./config
COPY shortener/src/main ./shortener/src/main
# Версия попадает в манифест jar и в ответ /health; тесты уже прошли в CI до сборки образа
ARG APP_VERSION=0.0.0-SNAPSHOT
RUN ./gradlew :shortener:installDist --no-daemon -PappVersion="${APP_VERSION}"

# ---------- runtime: только JRE и собранное приложение ----------
FROM eclipse-temurin:21-jre-alpine

ARG APP_VERSION=0.0.0-SNAPSHOT
LABEL org.opencontainers.image.title="shortener" \
      org.opencontainers.image.description="Сервис коротких ссылок с лимитом переходов и сроком жизни" \
      org.opencontainers.image.source="https://github.com/DverkaSK/mephi-java" \
      org.opencontainers.image.version="${APP_VERSION}"

# Обновления пакетов Alpine закрывают уязвимости базового образа, уже исправленные в репозитории
# дистрибутива (их находит сканирование образа Trivy в CI)
RUN apk upgrade --no-cache \
    && addgroup -S -g 10001 app && adduser -S -u 10001 -G app app \
    && mkdir /data && chown app:app /data

WORKDIR /app
COPY --from=build /workspace/shortener/build/install/shortener/ ./

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75" \
    SHORTENER_OPTS="-Dhttp.port=8080 -Dstorage.file=/data/links.json"

USER 10001:10001
VOLUME /data
EXPOSE 8080

HEALTHCHECK --interval=10s --timeout=3s --start-period=20s --retries=3 \
    CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:8080/health"]

ENTRYPOINT ["/app/bin/shortener"]
CMD ["serve"]
