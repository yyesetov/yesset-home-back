# Runtime image only: build the jar first with ./mvnw package
FROM eclipse-temurin:27-jre
WORKDIR /app
COPY target/yesset-home-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "app.jar"]
