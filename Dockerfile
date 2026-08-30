# Jar собирается локально: ./gradlew buildFatJar
FROM mirror.gcr.io/library/eclipse-temurin:17-jre-jammy
WORKDIR /app
COPY build/libs/*-all.jar app.jar

# Памяти контейнеру выделяется 1.5 ГБ (см. docker-compose), JVM берёт 75%
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC -XX:MaxGCPauseMillis=100"

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
