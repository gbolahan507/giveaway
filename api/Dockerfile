# ---------- stage 1: build the jar ----------
# Maven and a full JDK, already installed. None of this reaches the
# final image. We use the official Maven image rather than the Maven
# wrapper here: the wrapper downloads and untars Maven at build time,
# which fails under x86 emulation on Apple Silicon ("Function not
# implemented" from tar). The wrapper stays in the repo for humans.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Copy only what Maven needs to resolve dependencies.
# Docker caches each instruction, so as long as pom.xml is unchanged
# the download below is reused — even when the Java source changes.
COPY pom.xml ./
RUN mvn dependency:go-offline -B

# Source changes often, so it comes last: only the steps from here
# down re-run on an ordinary code change.
COPY src/ src/
RUN mvn clean package -DskipTests -B

# ---------- stage 2: run it ----------
# JRE only — no compiler, no Maven, no source code on a public server.
FROM eclipse-temurin:21-jre
WORKDIR /app

# Run as a normal user. A container process that is root is root on the
# host kernel if it ever escapes; there is no reason for a web app to be.
RUN useradd --system --no-create-home appuser

# Reach back into stage 1 for the one file we actually want.
COPY --from=build /app/target/*.jar app.jar
RUN chown appuser:appuser app.jar

USER appuser

# Documentation only — publishing the port is done by `docker run -p`.
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
