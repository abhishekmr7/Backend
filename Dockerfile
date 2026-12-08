FROM maven:3.9.16-eclipse-temurin-21 AS build
ARG SERVICE
WORKDIR /workspace

COPY pom.xml ./
COPY common/pom.xml common/pom.xml
COPY test-support/pom.xml test-support/pom.xml
COPY customer-service/pom.xml customer-service/pom.xml
COPY account-service/pom.xml account-service/pom.xml
COPY payment-service/pom.xml payment-service/pom.xml
COPY e2e-tests/pom.xml e2e-tests/pom.xml

RUN mvn -B -pl ${SERVICE} -am dependency:go-offline

COPY common/src common/src
COPY ${SERVICE}/src ${SERVICE}/src

RUN mvn -B -pl ${SERVICE} -am -DskipTests package

FROM eclipse-temurin:21-jre
ARG SERVICE
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
COPY --from=build /workspace/${SERVICE}/target/*-exec.jar app.jar

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
