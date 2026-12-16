# syntax=docker/dockerfile:1.7
FROM eclipse-temurin:21-jdk-alpine AS build
# The protoc gRPC generator is linked against glibc.
RUN apk add --no-cache gcompat
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,id=mediahub-gradle,target=/root/.gradle,sharing=locked \
    ./gradlew :services:identity:installDist --no-daemon --max-workers=2

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S -g 10001 mediahub && adduser -S -u 10001 -G mediahub mediahub
WORKDIR /app
COPY --from=build --chown=10001:10001 /workspace/services/identity/build/install/identity/ ./
USER 10001:10001
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70.0 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080 50051
ENTRYPOINT ["./bin/identity"]
