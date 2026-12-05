# AI-assisted: multi-stage image for Cloud Run (Module E, task E9).
# Java 17 matches pom.xml. The build image supplies Maven; the runtime image is a JRE.
# Credentials are never copied into the image.

FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
COPY config ./config
COPY src ./src
RUN mvn -B -DskipTests package \
    && test -f /src/target/licensegraph-0.1.0-SNAPSHOT.jar

FROM eclipse-temurin:17-jre-jammy
RUN groupadd --system licensegraph \
    && useradd --system --gid licensegraph --home-dir /app --shell /usr/sbin/nologin licensegraph
WORKDIR /app
COPY --from=build /src/target/licensegraph-0.1.0-SNAPSHOT.jar /app/app.jar
USER licensegraph

# postgres profile reads DB_URL, DB_USER and DB_PASSWORD from the environment.
ENV SPRING_PROFILES_ACTIVE=postgres
EXPOSE 8080

# Cloud Run injects PORT. application.yml maps server.port from PORT.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
