FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -B -Ppostgres clean verify && cp target/kehoach-*.jar /app.jar

FROM eclipse-temurin:21-jre
WORKDIR /opt/kehoach
COPY --from=build /app.jar app.jar
USER 10001:10001
EXPOSE 8186
ENTRYPOINT ["java","-jar","app.jar","--spring.profiles.active=prod"]
