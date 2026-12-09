# Reproducible Java 21 build + small runtime image for Cloud Run.
# Used automatically by:  gcloud run deploy notes --source .
# Tests are NOT run here (they need PostgreSQL): run them before deploying (see README).

FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN ./mvnw -B -q -DskipTests package && cp target/notes-*.jar /workspace/app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 appuser
WORKDIR /app
COPY --from=build /workspace/app.jar /app/app.jar
USER appuser
# Cloud Run sets PORT (the app reads it). The cloud profile needs the settings listed in README.
ENV SPRING_PROFILES_ACTIVE=cloud \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
