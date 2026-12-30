# ---- Stage 1: Build ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Google's mirror of Maven Central, for Maven itself and (docker-settings.xml) the
# libraries: Render's builders could not download from repo.maven.apache.org.
ENV MVNW_REPOURL=https://maven-central.storage-download.googleapis.com/maven2

# Cache Maven wrapper + dependencies first (faster rebuilds)
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -s .mvn/docker-settings.xml dependency:go-offline -B

# Copy source and build (runs unit tests — fails image build on test regressions)
COPY src/ src/
RUN ./mvnw -s .mvn/docker-settings.xml clean package -B

# ---- Stage 2: Run ----
FROM eclipse-temurin:21-jre
WORKDIR /app

# Non-root user for security
RUN groupadd -r appuser && useradd -r -g appuser appuser

COPY --from=build /app/target/expense-tracker-0.0.1-SNAPSHOT.jar app.jar

# Render sets PORT env var; Spring Boot reads SERVER_PORT
ENV SERVER_PORT=8080
EXPOSE 8080

USER appuser

# Memory-constrained for free tier (512 MB total on Render)
ENTRYPOINT ["java", "-Xmx256m", "-jar", "app.jar"]
