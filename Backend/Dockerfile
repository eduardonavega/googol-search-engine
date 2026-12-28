FROM eclipse-temurin:21-jdk-alpine

WORKDIR /app

# 1. Copiar bibliotecas
COPY Backend/lib /app/lib

# 2. Copiar código do Backend
COPY Backend/src /app/src

# 3. DISTRIBUIR O CÓDIGO COMUM
# Colocar TUDO na pasta 'common', porque o teu código faz 'import common.IBarrel;'
RUN mkdir -p /app/src/common

# Copia todos os ficheiros .java da pasta common raiz para src/common no container
COPY common/*.java /app/src/common/

# 4. Compilar
# Nota: Removi src/gateway/*.java da lista de compilação se a Gateway estiver no pacote common. 
# Mas assumindo que tens a implementação Gateway.java em src/gateway, mantemos assim:
RUN javac -cp "src:lib/jsoup-1.21.2.jar" -d bin src/common/*.java src/queue/*.java src/barrel/*.java src/gateway/*.java src/downloader/*.java src/multicast/*.java

RUN mkdir -p barrel-data

ENTRYPOINT ["java", "-cp", "bin:lib/jsoup-1.21.2.jar"]
