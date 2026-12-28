# README Googol Web 

Projeto de Sistemas Distribuídos que implementa um motor de pesquisa distribuído para páginas Web, com backend em Java RMI (Meta 1) e frontend Web em Spring Boot (Meta 2).

Este README contém **toda a informação necessária** para compilar, configurar e executar o sistema completo (Backend + Frontend), tanto numa única máquina como em várias máquinas.

---

## 1. Estrutura do projeto

GOOGOL_WEB/
Backend/
lib/
jsoup-1.21.2.jar
src/
barrel/
Barrel.java
IBarrel.java
client/
Client.java
common/
Config.java
PageData.java
RetryLogic.java
downloader/
Downloader.java
IDownloader.java
gateway/
Gateway.java
IGateway.java
multicast/
ReliableMulticast.java
queue/
IQueue.java
URLQueue.java
config_back.properties
README.md (opcional)
Frontend/
src/
main/
java/pt/googol/googol_web/...
controller/
HomeController.java
SearchController.java
StatsController.java
rmi/
RmiGatewayClient.java
rest/
HackerNewsClient.java
AiAnalysisClient.java
websocket/
StatsWebSocket.java
common/
Config.java
RetryLogic.java
dto/
ChatRequestDTO.java
ChatResponseDTO.java
ChatMessageDTO.java
HNStoryDTO.java
StatsDTO.java
resources/
templates/
home.html
search_results.html
incoming_links.html
stats.html
application.properties
config_front.properties
pom.xml


---

## 2. Pré‑requisitos

- Java JDK 17 ou superior instalado e no `PATH`.
- Maven 3.8+ instalado (para o Frontend).
- Acesso à Internet (para o crawler e para as APIs REST Hacker News e IA).
- Sistema operativo: qualquer com suporte a Java (Windows, Linux, macOS).

> Nos exemplos, em Windows usa‑se `;` no classpath; em Linux/macOS deve ser substituído por `:`.

---

## 3. Configuração

### 3.1 Backend – `config_back.properties`

Na pasta `Backend`, criar/editar `config_back.properties` com:

Onde corre o RMI Registry (máquina da Queue)
registry.host=localhost
registry.port=1099

Onde corre a Gateway
gateway.host=localhost
gateway.port=1099

Diretório para persistência de dados dos barrels
barrel.storageDir=barrel-data

Número "lógico" de instâncias (para estatísticas / planeamento)
barrel.count=2
downloader.count=1



- Para correr tudo numa máquina: deixar `localhost` em ambos.
- Para correr em máquinas diferentes, ver secção 6.

### 3.2 Frontend – `application.properties` e `config_front.properties`

No ficheiro `Frontend/src/main/resources/application.properties`:

spring.application.name=googol-web

Hacker News
hackernews.base-url=https://hacker-news.firebaseio.com/v0
hackernews.max-stories=100

API de IA (endpoint compatível com OpenAI)
openai.base-url=... # ex: https://generativelanguage.googleapis.com/v1beta/openai
openai.api-key=... # chave válida da API
openai.model=gemini-2.5-flash # ou outro modelo suportado



Na raiz de `Frontend`, criar `config_front.properties`:

gateway.host=localhost
gateway.port=1099



O `RmiGatewayClient` usa esta configuração (via classe `Config`) para saber em que host e porta está a Gateway da Meta 1.

---

## 4. Compilação

### 4.1 Backend – Compilar `.java` para `.class`

1. Abrir consola na pasta `Backend`:

cd Backend



2. Compilar todos os `.java` para `out/`:

- **Windows**:

javac -cp ".;lib/jsoup-1.21.2.jar" -d out src***.java



- **Linux/macOS**:

javac -cp ".:lib/jsoup-1.21.2.jar" -d out src/**/*.java



Isto gera todos os `.class` necessários na pasta `out/`.

### 4.2 Frontend – Maven

1. Abrir consola na pasta `Frontend`:

cd Frontend



2. Compilar o projeto Spring Boot:

mvn clean package -DskipTests



Também podes arrancar diretamente com `mvn spring-boot:run` (ver secção 5.2).

---

## 5. Execução na mesma máquina

### 5.1 Arranque do Backend (Meta 1)

Abre **quatro consolas** distintas (todas na pasta `Backend`) e executa pela seguinte ordem:

1. **URL Queue (RMI Registry + fila de URLs)**

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" queue.URLQueue



- Cria/usa o RMI Registry na porta `registry.port` (1099 por omissão).
- Mostra uma mensagem tipo “Queue pronta em …”.

2. **Gateway**

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" gateway.Gateway



- Regista o objeto remoto `Gateway` no RMI Registry.
- Mantém lista de barrels e estatísticas globais.

3. **Barrel(s)**

Para cada instância de Barrel (podes abrir 1 ou mais consolas):

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" barrel.Barrel



- Regista‑se na Gateway.
- Armazena e replica índice invertido e metadados.

4. **Downloader(s)**

Para cada Downloader:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" downloader.Downloader



- Vai buscar URLs à Queue.
- Faz download de páginas com jsoup.
- Envia conteúdo para os barrels.

Opcional – Cliente de consola Meta 1:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" client.Client



Permite testar indexação e pesquisa via linha de comandos.

### 5.2 Arranque do Frontend (Meta 2)

Com o Backend já a correr:

1. Na pasta `Frontend`:

cd Frontend
mvn spring-boot:run



2. O Spring Boot arranca em `http://localhost:8080`.  
   No log verás algo como:

- `Tomcat started on port 8080`  
- `[Web] Conectado à Gateway RMI em localhost:1099` (se a ligação RMI for bem sucedida).

---

## 6. Execução em máquinas diferentes

### 6.1 Backend inteiro numa máquina A, Frontend numa máquina B

**Máquina A (Backend)**  
Supondo IP `192.168.1.10`:

`Backend/config_back.properties`:

registry.host=192.168.1.10
registry.port=1099

gateway.host=192.168.1.10
gateway.port=1099

barrel.storageDir=barrel-data
barrel.count=2
downloader.count=1



Arrancar Queue, Gateway, Barrels e Downloaders em A como na secção 5.1.

Garantir que a firewall da máquina A permite ligações à porta 1099 (TCP).

**Máquina B (Frontend)**  
Supondo IP `192.168.1.20`:

`Frontend/config_front.properties`:

gateway.host=192.168.1.10
gateway.port=1099



Compilar/arrancar:

cd Frontend
mvn spring-boot:run



No browser (na máquina B ou noutra da rede):

http://192.168.1.20:8080


### 6.2 Backend distribuído em duas máquinas

Neste cenário usam‑se duas máquinas também:

- **Máquina #1**: corre 1 Downloader, 1 Storage Barrel e a Gateway.  
- **Máquina #2**: corre 1 Downloader, 1 Storage Barrel e 1 Cliente RMI.

Assume‑se que:

- A Máquina #1 tem IP `192.168.1.10`.  
- A Máquina #2 tem IP `192.168.1.20`.  
- O RMI Registry é criado na Máquina #1 (pela Queue ou pela Gateway).  

#### 6.2.1 Configuração comum (`config_back.properties` em ambas as máquinas)

Colocar um ficheiro **idêntico** `config_back.properties` na pasta `Backend` das duas máquinas, com:

RMI Registry sempre na Máquina #1
registry.host=192.168.1.10
registry.port=1099

Gateway também na Máquina #1
gateway.host=192.168.1.10
gateway.port=1099

barrel.storageDir=barrel-data
barrel.count=2
downloader.count=2



Isto garante que todos os processos (em ambas as máquinas) contactam o mesmo Registry e a mesma Gateway.

#### 6.2.2 Máquina #1 – Gateway + Barrel + Downloader

Na Máquina #1 (IP `192.168.1.10`), depois de compilar o backend:

1. **URL Queue** (cria/usa o RMI Registry):

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" queue.URLQueue



2. **Gateway**:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" gateway.Gateway



3. **Barrel #1**:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" barrel.Barrel



4. **Downloader #1**:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" downloader.Downloader



A firewall da Máquina #1 deve permitir ligações TCP à porta `1099` a partir da Máquina #2.

#### 6.2.3 Máquina #2 – Barrel + Downloader + Cliente

Na Máquina #2 (IP `192.168.1.20`), copiar a pasta `Backend/` (com o mesmo código e `config_back.properties`), compilar e arrancar:

1. **Barrel #2**:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" barrel.Barrel



2. **Downloader #2**:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" downloader.Downloader



3. **Cliente RMI (Client)**:

cd Backend
java -cp ".;lib/jsoup-1.21.2.jar;out" client.Client



O cliente vai contactar a Gateway na Máquina #1 (`192.168.1.10:1099`) através do RMI Registry definido em `config_back.properties`.

Com esta configuração:

- Os dois downloaders partilham a mesma Queue e Registry na Máquina #1.  
- Os dois barrels registam‑se na mesma Gateway e replicam o índice entre si.  
- O cliente na Máquina #2 consegue pesquisar e indexar URLs através da Gateway remota.
---

## 7. Utilização da aplicação Web

Com o sistema a correr:

1. Abrir browser em `http://localhost:8080` (ou IP da máquina do frontend).  
2. Na página inicial:
   - Introduzir termos de pesquisa (separados por espaços) e submeter.  
3. Página `/search`:
   - Resultados paginados (10 entradas por página) com título, URL e snippet.  
   - Link para ver incoming links de cada página (se ativado no template).  
   - Análise automática “🤖 Análise automática” gerada pela API de IA (se configurada).  
4. Botão/ação para “indexar histórias do Hacker News” com os mesmos termos, que:
   - Chama o `HackerNewsClient` para obter stories relevantes.
   - Envia seus URLs para `gatewayClient.indexURL(...)`.  
5. Página `/incoming-links`:
   - Lista de URLs que apontam para a página alvo, também paginada.  
6. Página `/stats` ou secção de estatísticas:
   - Estatísticas globais atualizadas em tempo real via WebSocket (top pesquisas, barrels ativos, tempos médios de resposta).  

---

## 8. Erros frequentes e resolução

### 8.1 `Connection refused to host: localhost` no frontend

- Verificar se **Gateway** e **Queue** estão a correr.  
- Confirmar que `gateway.host`/`gateway.port` em `config_front.properties` apontam para o IP e porta corretos.  
- Em cenário multi‑máquina, usar o IP da máquina da Gateway em vez de `localhost`.

### 8.2 `Config] Não foi possível ler config_back.properties` ou `config_front.properties`

- Verificar se o ficheiro existe na pasta correta (`Backend/` ou `Frontend/`) e se o nome está exato.  
- Se não existir, o sistema usa defaults (`localhost` / `1099`), o que pode não funcionar em ambiente distribuído.

### 8.3 Erros HTTP 400/429 na API de IA

- 400: modelo ou formato do pedido incompatível com o endpoint; rever `openai.base-url` e `openai.model`.  
- 429: limite de quota atingido; reduzir chamadas (menos pesquisas consecutivas) ou usar chave com mais quota.

### 8.4 Problemas ao compilar Backend

- Certificar‑se de que está a usar o JDK (não apenas JRE).  
- Em Linux/macOS, usar `:` no classpath em vez de `;`.

---

## 9. Recompilação limpa

Sempre que alterares o código:

Backend
cd Backend
rm -rf out
javac -cp ".;lib/jsoup-1.21.2.jar" -d out src***.java # Windows

ou
javac -cp ".:lib/jsoup-1.21.2.jar" -d out src/**/*.java # Linux/macOS

Frontend
cd Frontend
mvn clean package -DskipTests



Depois repetir os passos de arranque do Backend e do Frontend.
