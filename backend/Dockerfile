# 개발(dev)과 운영(prod)을 한 파일의 멀티스테이지로 빌드한다.
#   dev : JDK 21 + Gradle, 소스 마운트와 함께 실행(변경 자동 재컴파일 + DevTools 재시작)
#   prod: bootJar 빌드 뒤 JRE 21 알파인에 jar 만 담아 실행

FROM eclipse-temurin:21-jdk-alpine AS dev
WORKDIR /app

COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies

EXPOSE 8080
CMD ["sh", "-c", "sh ./gradlew classes && (sh ./gradlew classes --continuous --quiet &) && exec sh ./gradlew bootRun"]

FROM dev AS build
COPY src ./src
RUN ./gradlew --no-daemon bootJar \
    && jar_file="$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' | head -n 1)" \
    && cp "$jar_file" /app/app.jar

FROM eclipse-temurin:21-jre-alpine AS prod
WORKDIR /app

RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/app.jar ./app.jar
RUN mkdir -p /data/uploads && chown app:app /data/uploads
USER app

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
