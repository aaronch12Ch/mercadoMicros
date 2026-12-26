FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace/RewardService
COPY Checkstyle.xml /workspace/Checkstyle.xml
COPY RewardService/pom.xml .
RUN mvn -B -ntp dependency:go-offline
COPY RewardService/src src
RUN mvn -B -ntp package -DskipTests

FROM eclipse-temurin:25-jre
# pebble viene en la imagen base, no se usa y arrastra fallos de la biblioteca de Go.
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/* /usr/bin/pebble \
    && useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /workspace/RewardService/target/app.jar app.jar
USER 10001
EXPOSE 8086
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]
