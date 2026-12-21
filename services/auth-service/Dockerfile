# syntax=docker/dockerfile:1
# Build from the repository root (parent POM + libs + committed jOOQ sources):
#   docker build -f services/auth-service/Dockerfile -t messaging/auth-service:dev .
# Run with SPRING_PROFILES_ACTIVE=migrate for the one-shot schema job.

FROM maven:3.10.0-eclipse-temurin-25-noble AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -pl services/auth-service -am -DskipTests package

FROM eclipse-temurin:25-jre-noble AS extract
WORKDIR /extract
COPY --from=build /src/services/auth-service/target/auth-service-0.1.0-SNAPSHOT.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre-noble
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --home-dir /app --no-create-home app
WORKDIR /app
COPY --from=extract --chown=10001:10001 /extract/extracted/dependencies/ ./
COPY --from=extract --chown=10001:10001 /extract/extracted/spring-boot-loader/ ./
COPY --from=extract --chown=10001:10001 /extract/extracted/snapshot-dependencies/ ./
COPY --from=extract --chown=10001:10001 /extract/extracted/application/ ./
USER 10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "application.jar"]
