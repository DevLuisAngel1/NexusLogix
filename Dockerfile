# ============================================================
# Stage 1: Build Spring Boot JAR with Maven (Java 26)
# ============================================================
FROM eclipse-temurin:26-jdk AS builder
WORKDIR /app

# Copy Maven wrapper and pom.xml first for dependency layer caching
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw dependency:go-offline -B

# Copy source code and package JAR (tests run in CI)
COPY src/ src/
RUN ./mvnw clean package -DskipTests -B

# ============================================================
# Stage 2: Lightweight JRE Runtime for Render
# ============================================================
FROM eclipse-temurin:26-jre
WORKDIR /app

# Run as non-root user
RUN groupadd -r appgroup && useradd -r -g appgroup appuser

COPY --from=builder /app/target/nexuslogix-1.0.0.jar app.jar
RUN chown appuser:appgroup app.jar
USER appuser

EXPOSE 8090

# Render injects PORT dynamically; MaxRAMPercentage keeps JVM safe on 512MB Free Tier
ENTRYPOINT ["sh", "-c", "java -XX:MaxRAMPercentage=75.0 -Dserver.port=${PORT:-8090} -jar app.jar"]
