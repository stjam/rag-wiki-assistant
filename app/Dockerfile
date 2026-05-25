FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/rag-wiki-assistant-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
