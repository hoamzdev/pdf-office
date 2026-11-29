FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build
COPY pom.xml ./
RUN mvn -B -ntp dependency:go-offline
COPY src ./src
RUN mvn -B -ntp package -DskipTests

FROM eclipse-temurin:21-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends \
        libreoffice-writer libreoffice-calc libreoffice-impress qpdf \
        fonts-noto-core fonts-noto-cjk fonts-liberation \
        fonts-dejavu-core fonts-dejavu-extra curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system pdfapp \
    && useradd --system --gid pdfapp --create-home --home-dir /home/pdfapp pdfapp \
    && mkdir -p /app /tmp/pdf-tools \
    && chown -R pdfapp:pdfapp /app /tmp/pdf-tools
WORKDIR /app
COPY --from=builder --chown=pdfapp:pdfapp /build/target/pdf-backend.jar /app/app.jar
ENV SPRING_PROFILES_ACTIVE=prod \
    PDF_TEMP_DIRECTORY=/tmp/pdf-tools \
    JAVA_TOOL_OPTIONS="-XX:+UseG1GC -Xmx1536m -Djava.awt.headless=true -Duser.timezone=UTC"
USER pdfapp
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl --fail --silent http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
