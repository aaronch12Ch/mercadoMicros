FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace/DeliveryService
COPY Checkstyle.xml /workspace/Checkstyle.xml
COPY DeliveryService/pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY DeliveryService/src src
RUN mvn -B -ntp package -DskipTests

FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /workspace/DeliveryService/target/app.jar app.jar
USER 10001
EXPOSE 8085
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]
