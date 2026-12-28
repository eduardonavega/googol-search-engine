FROM maven:3.9.6-eclipse-temurin-21 AS build
WORKDIR /app

# Copia POM e código fonte do projeto
COPY Frontend/pom.xml .
COPY Frontend/src ./src

# DISTRIBUIR O CÓDIGO COMUM
# Cria apenas a pasta common (porque todos os ficheiros pertencem ao package common)
RUN mkdir -p ./src/main/java/common

# Copia TODOS os ficheiros da pasta common para src/main/java/common
# Isto inclui IGateway, IBarrel, Config, etc.
COPY common/*.java ./src/main/java/common/

# Compila
RUN mvn clean package -DskipTests

# Stage final (Execução)
FROM eclipse-temurin:21-jdk-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
