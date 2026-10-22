FROM eclipse-temurin:21-jdk-alpine AS build

WORKDIR /workspace
COPY . .
RUN chmod +x gradlew && ./gradlew :app:installDist --no-daemon

FROM eclipse-temurin:21-jre-alpine

WORKDIR /app
COPY --from=build /workspace/app/build/install/app/ ./

EXPOSE 8080
ENTRYPOINT ["./bin/app"]
