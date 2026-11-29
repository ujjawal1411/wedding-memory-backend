# =========================================================
# Stage 1: Build Spring Boot JAR with Maven + Java 21
# =========================================================
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /app

# Cache dependencies first
COPY pom.xml .
RUN mvn -B dependency:go-offline

# Copy source and package application
COPY src ./src
RUN mvn -B clean package -DskipTests

# =========================================================
# Stage 2: Lightweight JRE 21 Runtime
# =========================================================
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Run as non-root user for security
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser

COPY --from=builder /app/target/*.jar app.jar

EXPOSE 8080

# Constrain JVM heap for 512MB free-tier containers (Render / Koyeb)
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
