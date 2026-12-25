# Compose builds this image from the target directory of a packaged Maven module.
FROM eclipse-temurin:17-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --system eldercare
WORKDIR /app
COPY *-1.0.0.jar app.jar
USER eldercare
ENTRYPOINT ["java", "-jar", "app.jar"]
