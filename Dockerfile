FROM mirror.gcr.io/library/eclipse-temurin:17-jdk-jammy AS build
WORKDIR /workspace

COPY gradlew gradlew
COPY gradle gradle
COPY settings.gradle.kts build.gradle.kts ./
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon

COPY src src
RUN ./gradlew buildFatJar --no-daemon

FROM mirror.gcr.io/library/eclipse-temurin:17-jre-jammy
ARG APP_VERSION=dev
ARG APP_REVISION=local
ENV APP_VERSION=$APP_VERSION APP_REVISION=$APP_REVISION
LABEL org.opencontainers.image.version=$APP_VERSION \
      org.opencontainers.image.revision=$APP_REVISION \
      org.opencontainers.image.source="https://github.com/h1l3xx/info-school"
WORKDIR /app
COPY --from=build /workspace/build/libs/*-all.jar app.jar

# Uploaded files are temporary data; the application does not need root.
RUN groupadd --gid 10001 infoschool && \
    useradd --uid 10001 --gid infoschool --no-create-home --shell /usr/sbin/nologin infoschool
USER infoschool

# Памяти контейнеру выделяется 1.5 ГБ (см. docker-compose), JVM берёт 75%
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC -XX:MaxGCPauseMillis=100"

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
