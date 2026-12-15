FROM gradle:9.2-jdk21 AS build
WORKDIR /src
COPY . .
RUN ./gradlew installDist --no-daemon -q

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/build/install/delivery-server ./
RUN useradd -r -u 10001 app
USER app
EXPOSE 8080
CMD ["bin/delivery-server"]
