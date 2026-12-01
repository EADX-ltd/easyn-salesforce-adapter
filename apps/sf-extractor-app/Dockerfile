FROM eclipse-temurin:17.0.11_9-jre
# runs as an unprivileged user; mounted volumes must be writable by uid 10001
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY target/sf-extractor-app-1.0.0-SNAPSHOT.jar /app/app.jar
# Kafka Streams state for the watermark KTable, and the log files of logback-spring.xml
RUN mkdir -p /app/kafka-streams /app/logs && chown -R app:app /app/kafka-streams /app/logs
ENV KAFKA_STREAMS_STATE_DIR=/app/kafka-streams
USER app
# 8080 = Jetty (WatermarkController, actuator), 8088 = Camel netty REST (/api/trigger-*)
EXPOSE 8080 8088
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
