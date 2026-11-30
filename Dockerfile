FROM eclipse-temurin:17-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src src
RUN ./mvnw -B package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN groupadd --system midas && useradd --system --gid midas --no-create-home midas
COPY --from=build --chown=midas:midas /build/target/midas-core-1.1.0-SNAPSHOT.jar /app/midas.jar
USER midas
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/midas.jar"]
