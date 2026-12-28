# **Relatório Técnico de Desenvolvimento: Projeto Googol – Motor de Pesquisa de Páginas Web**

## **1\. Introdução**

O presente relatório técnico descreve de forma exaustiva o processo de conceção, arquitetura, implementação e validação do sistema «Googol», um motor de pesquisa distribuído para páginas Web. Este projeto académico, inspirado na funcionalidade e complexidade de serviços comerciais de referência como o Google, Qwant ou Ecosia, foi desenvolvido ao longo de duas metas sequenciais e complementares, visando a consolidação de conhecimentos nas áreas de Sistemas Distribuídos e Desenvolvimento de Aplicações Empresariais.

O objetivo primordial deste sistema reside na criação de uma infraestrutura capaz de realizar a indexação automática da Web (processo conhecido como *crawling*), armazenar eficientemente grandes volumes de dados não estruturados através de índices invertidos e disponibilizar interfaces de pesquisa performantes e relevantes para o utilizador final. A complexidade inerente a tal sistema exige uma abordagem arquitetural robusta, capaz de lidar com a natureza assíncrona da rede, falhas parciais de componentes e a necessidade de escalabilidade horizontal.

Na primeira fase do desenvolvimento, **Meta 1**, os esforços concentraram-se na construção do *backend* distribuído utilizando tecnologias Java nativas, especificamente Java RMI (*Remote Method Invocation*). Esta fase estabeleceu os alicerces do sistema: uma rede de componentes interdependentes incluindo *Downloaders* para a recolha de dados, uma *URL Queue* para a gestão centralizada da fronteira de *crawling*, *Barrels* para o armazenamento redundante e indexação de dados, e uma *Gateway* que atua como ponto único de acesso e orquestrador de carga. A ênfase técnica recaiu sobre a tolerância a falhas, protocolos de consistência de dados e comunicação entre processos remotos.

A segunda fase, **Meta 2**, marcou a evolução do sistema para uma arquitetura orientada à Web moderna. Sobre a infraestrutura RMI existente, foi desenvolvida uma camada de apresentação e controlo utilizando a *framework* Spring Boot e o motor de templates Thymeleaf. Esta evolução permitiu não apenas expor as funcionalidades de pesquisa via navegador (browser), mas também enriquecer a experiência do utilizador com interatividade em tempo real via WebSockets e integração semântica com serviços externos. Especificamente, o sistema passou a integrar dados da plataforma Hacker News e a utilizar APIs de Inteligência Artificial Generativa (compatíveis com OpenAI) para fornecer análises contextuais dos resultados de pesquisa, demonstrando a capacidade de interoperabilidade do sistema com o ecossistema de APIs RESTful contemporâneo.

Este documento detalha cada componente, decisão arquitetural, algoritmo implementado e estratégia de teste, servindo como documentação técnica completa do sistema Googol.

## ---

**2\. Visão Geral do Sistema**

O sistema Googol foi desenhado para operar como um ecossistema distribuído modular, onde a responsabilidade pelo processamento, armazenamento e serviço é segregada em componentes especializados. O fluxo de informação no sistema é bidirecional e contínuo, caracterizado por dois ciclos principais: o ciclo de ingestão de dados (Indexação) e o ciclo de recuperação de informação (Pesquisa).

### **2.1 Capacidades Funcionais**

O sistema oferece um conjunto abrangente de funcionalidades que cobrem todo o ciclo de vida da informação web:

* **Indexação Automática e Recursiva:** O sistema inicia a sua operação a partir de uma "semente" de URLs. A partir destes, o processo de *crawling* descobre novas ligações de forma iterativa e recursiva, expandindo a base de conhecimento do motor de pesquisa autonomamente. Este processo é gerido por uma fila centralizada que alimenta múltiplos *workers* distribuídos.  
* **Construção de Índice Invertido Distribuído:** Os dados recolhidos não são apenas armazenados, mas sim transformados num índice invertido. Esta estrutura de dados mapeia termos (palavras) para os documentos (URLs) onde ocorrem, permitindo pesquisas de texto completo com complexidade temporal reduzida. O armazenamento é distribuído por múltiplos nós (*Barrels*) para garantir redundância e capacidade de resposta.  
* **Pesquisa por Termos e Operadores:** Os utilizadores podem submeter consultas compostas por múltiplos termos. O sistema interpreta estas consultas (tipicamente como uma conjunção lógica "E") e recupera as páginas que satisfazem os critérios.  
* **Ordenação por Relevância (Ranking):** Ao contrário de um simples sistema de base de dados, o Googol implementa um algoritmo de *ranking*. A relevância de uma página é determinada, de forma aproximada, pelo número de *incoming links* (ligações de entrada) que recebe de outras páginas indexadas, simulando uma métrica de autoridade ou popularidade na rede.  
* **Consulta de Ligações (Incoming Links):** O sistema permite a introspeção da sua própria estrutura de grafo, permitindo aos utilizadores visualizar quais as páginas que apontam para um determinado URL específico.

### **2.2 Extensões da Meta 2**

Na Meta 2, a camada de aplicação Web expande estas capacidades nucleares com funcionalidades de valor acrescentado:

* **Apresentação Paginada:** Para melhorar a usabilidade e o desempenho da transferência de dados, os resultados de pesquisa são apresentados em páginas de 10 itens, com mecanismos de navegação intuitivos.  
* **Integração Hacker News:** O sistema conecta-se à API do Hacker News para identificar e indexar histórias populares, permitindo que o Googol sirva como um motor de pesquisa atualizado para conteúdos tecnológicos recentes.  
* **Monitorização em Tempo Real:** Através de WebSockets, o sistema envia estatísticas vitais (top pesquisas, latência dos *Barrels*, estado dos nós) para o *frontend* sem necessidade de *polling* ou atualização da página.  
* **Análise Semântica via IA:** Integração com um modelo de linguagem (LLM) externo para gerar resumos ou análises contextuais sobre os resultados da pesquisa, oferecendo ao utilizador uma síntese inteligente da informação recuperada.

### **2.3 Fluxo de Dados Lógico**

A tabela seguinte resume os fluxos de dados principais entre os componentes do sistema:
| Origem | Destino | Protocolo | Tipo de Dados | Descrição |

| URLQueue | Downloader | RMI | String (URL) | Atribuição de tarefas de *crawling*. |

| Web | Downloader | HTTP/HTTPS | HTML (Raw) | Obtenção de conteúdo das páginas. |

| Downloader | Barrel | RMI (Multicast) | Objeto (PageData) | Envio de dados processados para indexação. |

| Downloader | URLQueue | RMI | String (URL) | Descoberta de novos links para visita futura. |

| Cliente/Web | Gateway | RMI | Objeto (Query) | Pedido de pesquisa ou estatísticas. |

| Gateway | Barrel | RMI | Objeto (Result) | Consulta ao índice invertido. |

| HackerNews API | Servidor Web | REST (JSON) | JSON (Stories) | Ingestão de URLs externos. |

| OpenAI API | Servidor Web | REST (JSON) | JSON (Chat) | Geração de resumo por IA. |

| Servidor Web | Browser | WebSocket | JSON (Stats) | Push de estatísticas em tempo real. |

## ---

**3\. Arquitetura de Software**

A arquitetura do Googol evoluiu de um sistema puramente distribuído baseado em objetos remotos para uma arquitetura híbrida que combina serviços RMI de *backend* com uma aplicação Web MVC moderna. Esta secção disseca a arquitetura em detalhe, componente a componente.

### **3.1 Arquitetura da Meta 1: Infraestrutura RMI**

A Meta 1 foca-se na robustez, consistência e disponibilidade dos dados. A escolha do Java RMI permite uma abstração de alto nível sobre *sockets*, onde objetos residindo em diferentes máquinas virtuais (JVMs) invocam métodos entre si de forma transparente.

#### **3.1.1 URL Queue (Gestor de Fronteira)**

A URLQueue é o componente central de coordenação do processo de *crawling*. Funciona como um repositório persistente de URLs descobertos mas ainda não visitados. A sua implementação deve garantir rigorosa segurança entre *threads* (thread-safety), dado que múltiplos *Downloaders* concorrem simultaneamente para obter e inserir URLs.

* **Responsabilidades:**  
  * Manter a ordem de visita (tipicamente FIFO - *First-In, First-Out*, embora possa suportar priorização).  
  * Garantir a unicidade dos URLs para evitar ciclos de processamento e redundância.  
  * Expor a interface remota IQueue para interação com o resto do sistema.  
* **Estruturas de Dados Internas:**  
  * Queue<String> queue: Uma implementação como LinkedList ou ArrayDeque (protegida por sincronização) armazena a lista ordenada de URLs a visitar.  
  * Set<String> visited: Um HashSet ou ConcurrentHashMap.KeySetWrapper mantém o registo de todos os URLs já processados ou agendados. Antes de adicionar um novo URL à fila, verifica-se a sua existência neste conjunto. Para sistemas de grande escala, esta estrutura poderia ser otimizada com um Filtro de Bloom, mas no âmbito deste projeto, estruturas em memória Java são utilizadas.  
* **Interface Remota (IQueue):**  
  * boolean enqueue(String url): Recebe um URL, normaliza-o e, se novo, adiciona-o à fila. Retorna true se adicionado com sucesso.  
  * String dequeue(): Retorna o próximo URL da fila. Se a fila estiver vazia, pode bloquear ou retornar null dependendo da implementação.

#### **3.1.2 Downloaders (Workers de Indexação)**

Os Downloaders são as unidades de trabalho do sistema. Desenhados para serem executados em paralelo (múltiplas instâncias em múltiplas máquinas), conferem ao sistema a sua capacidade de escalabilidade na ingestão de dados.

* **Ciclo de Vida:**  
  1. **Obtenção de Tarefa:** O Downloader invoca queue.dequeue() via RMI para obter um URL alvo.  
  2. **Download e Parsing:** Utiliza a biblioteca **Jsoup** para efetuar uma ligação HTTP ao URL. O Jsoup é crucial para lidar com HTML mal formatado ("tag soup"). O Downloader extrai:  
     * Título da página (\<title\>).  
     * Texto visível (removendo tags HTML, scripts e estilos).  
     * Hiperligações de saída (<a href="...">), convertendo URLs relativos em absolutos.  
  3. **Processamento:** Estrutura os dados num objeto de transferência (DTO) ou domínio.  
  4. **Distribuição:** Envia o conteúdo processado (URL, título, texto, ligações) para os *Barrels* via interface IBarrel.  
  5. **Realimentação:** Envia as novas hiperligações encontradas de volta para a URLQueue via enqueue(), alimentando a recursividade do sistema.  
* Tratamento de Falhas e Robustez:  
  Os Downloaders implementam mecanismos avançados de tolerância a falhas. A classe RetryLogic é utilizada para envolver chamadas remotas. Se a conexão à URLQueue ou a um Barrel falhar com uma RemoteException (devido a falha de rede ou queda do servidor remoto), o Downloader não termina. Em vez disso, aguarda um intervalo de tempo (backoff) e tenta novamente a operação, até um número máximo de tentativas configurado. Isto garante que falhas transitórias não interrompem o processo de indexação.

#### **3.1.3 Barrels (Armazenamento de Índice)**

Os Barrels são os nós de armazenamento do sistema. Num ambiente de produção real, estes seriam bases de dados distribuídas, mas no Googol são implementados como servidores de estruturas de dados em memória persistentes. O sistema suporta múltiplos Barrels ativos simultaneamente para redundância e disponibilidade.

* **Componentes de Dados:**  
  * **Índice Invertido (Map<String, Set<String>>):** A estrutura central. As chaves são termos (palavras normalizadas) e os valores são conjuntos de URLs. Esta estrutura permite responder à pergunta: "Que páginas contêm a palavra X?" com complexidade O(1).  
  * **Base de Dados de Documentos (Map<String, PageData>):** Armazena os metadados completos de cada URL indexado. A classe PageData encapsula o título, uma citação/snippet, a lista de links de saída (outgoing) e a lista de links de entrada (incoming).  
* Multicast Fiável (ReliableMulticast):  
  Para garantir que todos os Barrels possuem uma cópia idêntica do índice (replicação total), é implementado um protocolo de multicast fiável ao nível da aplicação. Quando um Downloader tem dados para indexar, não escolhe um Barrel aleatoriamente; ele envia a atualização para todos os Barrels conhecidos.  
  * **Mecanismo:** O módulo ReliableMulticast gere o envio sequencial ou paralelo da mensagem de indexação para a lista de Barrels.  
  * **Confirmação:** Cada Barrel deve confirmar a receção (ACK). Se um Barrel não responder (timeout ou exceção), o protocolo deve lidar com essa falha, seja através de retransmissão ou marcando o nó como inativo para evitar inconsistências futuras.  
* Interface Remota (IBarrel):  
  Expõe métodos como indexPage(PageData data), search(List<String> terms) e getIncomingLinks(String url).

#### **3.1.4 Gateway RMI (Orquestrador)**

A Gateway serve como fachada (Facade Pattern) para todo o sistema de *storage*. Para os clientes (Consola ou Web), o sistema parece ser uma entidade única, mas internamente a Gateway distribui o tráfego.

* Balanceamento de Carga e Failover:  
  A Gateway mantém um registo (List<IBarrel>) de todos os Barrels ativos. Quando recebe um pedido de pesquisa:  
  1. Seleciona um Barrel da lista. A estratégia pode ser aleatória (Random), Round-Robin, ou baseada em métricas de desempenho (menor latência média).  
  2. Encaminha o pedido via RMI.  
  3. **Gestão de Erro:** Se o Barrel selecionado lançar uma exceção (indicando falha), a Gateway captura o erro, remove esse Barrel da lista de ativos (temporária ou permanentemente) e tenta imediatamente o próximo Barrel disponível. Este mecanismo de *failover* transparente é crítico para a alta disponibilidade \.  
* Agregação de Estatísticas:  
  A Gateway centraliza métricas globais do sistema. Conta o número total de pesquisas, agrega as "top searches" e calcula os tempos médios de resposta reportados pelos Barrels, disponibilizando estes dados via getSystemStats().

#### **3.1.5 Cliente RMI (Consola)**

Desenvolvido na Meta 1, este cliente simples permite a interação direta com a Gateway via linha de comandos. Serve principalmente para validação técnica das interfaces RMI, permitindo testar a indexação e pesquisa sem a complexidade da camada Web.

### ---

**3.2 Arquitetura da Meta 2: Interface Web e Integração**

A Meta 2 introduz uma arquitetura em camadas baseada em **Spring Boot**, seguindo o padrão MVC (Model-View-Controller). Esta camada atua como um cliente da infraestrutura RMI da Meta 1, traduzindo pedidos HTTP em chamadas de métodos remotos.

#### **3.2.1 Servidor Web e MVC**

O *frontend* é construído sobre o ecossistema Spring, garantindo injeção de dependências, configuração simplificada e suporte robusto a protocolos Web.

* Controllers (@Controller):  
  São os pontos de entrada dos pedidos HTTP.  
  * HomeController: Gere a rota raiz (/), servindo a página inicial com o formulário de pesquisa.  
  * SearchController: Processa a submissão do formulário. Recebe a *query string*, invoca o serviço RMI para obter resultados e coloca-os no Model para renderização. Gere também a lógica de indexação de URLs do Hacker News.  
  * StatsController: Disponibiliza endpoints REST e gere o fluxo de dados para as vistas de estatísticas .  
* Views (Thymeleaf):  
  O Thymeleaf é utilizado como motor de templates server-side. Os ficheiros HTML em src/main/resources/templates contêm atributos especiais (th:each, th:text) que são processados no servidor para gerar o HTML final enviado ao browser.  
  * search_results.html: Itera sobre a lista de resultados, gerando a estrutura visual para cada item (título, link, snippet). Implementa a lógica de paginação, exibindo apenas 10 resultados por página e botões de navegação ("Anterior", "Seguinte").  
  * incoming_links.html: Exibe uma tabela com os URLs que apontam para uma página específica.  
* Configuração e DTOs:  
  Classes de configuração (WebClientConfig, WebSocketConfig) definem os beans necessários. DTOs (Data Transfer Objects) como SearchResultDTO ou StatsDTO são usados para desacoplar as estruturas internas do RMI das estruturas usadas na camada Web e JSON.
#### **3.2.2 Cliente RMI no Web (RmiGatewayClient)**

A integração entre o mundo Spring (Web) e o mundo RMI (Legacy) é feita através de uma classe de serviço dedicada, RmiGatewayClient.

* **Bridge Spring-RMI:** Esta classe é gerida como um Bean do Spring (@Service). No seu arranque (@PostConstruct), lê as configurações de host e porto da Gateway (definidas em application.properties ou classe Config) e executa o Naming.lookup() para obter a referência remota (stub) da Gateway.  
* **Resiliência e Reconexão:** Dado que o servidor RMI pode reiniciar independentemente do servidor Web, a referência pode tornar-se obsoleta (StaleReference). O RmiGatewayClient utiliza a RetryLogic para envolver todas as chamadas. Se uma chamada falhar, ele tenta automaticamente restabelecer a ligação (novo *lookup*) e repetir a operação, garantindo que o *frontend* recupera automaticamente de falhas no *backend* .

#### **3.2.3 Integração com Hacker News (REST)**

O sistema consome a API pública do Hacker News para enriquecer o seu índice.

* **Cliente REST (HackerNewsClient):** Utiliza o WebClient do Spring (reativo e não-bloqueante) para fazer pedidos HTTP.  
* **Fluxo de Execução:**  
  1. O utilizador pesquisa por um termo e clica na opção "Indexar Hacker News".  
  2. O cliente obtém a lista de IDs das "Top Stories" (/v0/topstories.json).  
  3. Para cada ID, obtém os detalhes da história (/v0/item/{id}.json).  
  4. Filtra localmente as histórias cujo título ou URL contenha os termos pesquisados.  
  5. Para as histórias correspondentes, extrai o URL e envia-o para a Gateway RMI (indexURL), desencadeando o processo de *crawling* interno.

#### **3.2.4 Integração com API de IA (OpenAI-compatible)**

Para fornecer valor semântico, o sistema gera resumos automáticos.

* **Cliente de IA (AiAnalysisClient):** Configurado com um *base URL* e *API Key*, permitindo usar tanto a OpenAI oficial como alternativas compatíveis (e.g., LocalAI, Groq).  
* **Engenharia de Prompt:** O cliente constrói um *prompt* estruturado que inclui a consulta do utilizador e os *snippets* dos primeiros 5 resultados de pesquisa. O pedido é enviado como um ChatRequestDTO (modelo JSON com messages, model, temperature).  
* **Tratamento de Erros:** APIs externas são propensas a falhas (limites de taxa 429, erros de servidor 500). O cliente implementa tratamento de exceções robusto para garantir que uma falha na IA não impede a visualização dos resultados da pesquisa, apresentando uma mensagem amigável de "Análise indisponível".

#### **3.2.5 WebSockets e Estatísticas em Tempo Real**

A natureza estática do HTTP é superada pelo uso de WebSockets para monitorização.

* **Arquitetura STOMP:** O Spring implementa o protocolo STOMP (*Simple Text Oriented Messaging Protocol*) sobre WebSockets. O servidor atua como um *broker* de mensagens.  
* **Publicação/Subscrição:**  
  * O cliente (JavaScript no browser) subscreve o tópico /topic/stats.  
  * O servidor (StatsWebSocket ou um serviço agendado) monitoriza as métricas na Gateway. Quando há alterações significativas ou em intervalos regulares, publica um objeto StatsDTO no tópico.  
  * Todos os clientes conectados recebem a atualização instantaneamente, atualizando gráficos e contadores na página stats.html .

## ---

**4\. Modelo de Dados e Índice Invertido**

A eficiência do Googol depende da organização dos seus dados. Esta secção detalha as estruturas lógicas utilizadas para armazenamento e recuperação de informação.

### **4.1 Estrutura do Índice Invertido**

O índice invertido é a estrutura central de qualquer motor de busca. A sua função é inverter a relação natural "Documento -> Palavras" para "Palavra -> Documentos".

* **Mapeamento Lógico:** Map<String, Set<String>> invertedIndex  
  * **Chave (Key):** O termo de pesquisa (String). Antes de inserção, os termos são normalizados: conversão para minúsculas, remoção de acentos e pontuação, e filtragem de espaços em branco.  
  * **Valor (Value):** Um conjunto (Set) de URLs. O uso de Set (como HashSet) garante automaticamente que não existem duplicados: se a palavra "computador" aparece 10 vezes na mesma página, a página só é listada uma vez no índice para esse termo.

### **4.2 Metadados da Página (PageData)**

Para além da presença das palavras, o sistema necessita de informações contextuais para apresentar resultados e calcular relevância. A classe PageData armazena estes dados para cada URL indexado.

| Campo | Tipo | Descrição |

| url | String | Identificador único da página (chave primária). |

| title | String | O título extraído da tag HTML |

| quote / snippet | String | Um excerto do texto da página, tipicamente as primeiras linhas ou um parágrafo relevante, usado na visualização dos resultados. |

| outgoingLinks | Set\<String> | Lista de URLs para os quais esta página aponta. Usado para análise de grafo e recursividade do crawler. |

| incomingLinks | List\<String> | Lista de URLs que apontam para esta página. Este campo é dinâmico e atualizado à medida que outras páginas são indexadas. É a base do cálculo de relevância. |

### **4.3 Estruturas Auxiliares na Gateway**

A Gateway, embora não armazene o índice, mantém estruturas de metadados para gestão do sistema:

* activeBarrels: Lista de referências RMI para balanceamento.  
* stats: Contadores atómicos (AtomicInteger) para número de pesquisas e mapas concorrentes para tempos de resposta, garantindo consistência estatística em ambiente multithreaded.

## ---

**5\. Algoritmos e Protocolos Distribuídos**

O funcionamento coordenado dos componentes do Googol baseia-se em algoritmos específicos para *crawling*, replicação e ordenação.

### **5.1 Algoritmo do Crawler (Downloader)**

O processo de indexação segue um algoritmo iterativo robusto:

1. **Fetch Task:** O Downloader solicita um URL à URLQueue. Se a fila estiver vazia, aguarda (polling ou bloqueio).  
2. **Download:** Efetua o pedido HTTP. Verifica o Content-Type. Se não for text/html, descarta o URL. Trata erros HTTP (404, 500\) adequadamente.  
3. **Parse:** Usa o Jsoup para construir a árvore DOM (Document Object Model).  
   * doc.text(): Extrai o conteúdo textual limpo.  
   * doc.title(): Extrai o título.  
   * doc.select("a[href]"): Seleciona todos os elementos de âncora e extrai o atributo href absoluto.  
4. **Send Data:** Envia o objeto PageData resultante para os Barrels.  
5. **Recycle Links:** Itera sobre os links encontrados (outgoingLinks). Aplica filtros (e.g., rejeitar mailto:, javascript:, ou domínios em *blacklist*). Envia os links válidos para a URLQueue para agendamento futuro.

### **5.2 Protocolo de Multicast Fiável (Reliable Multicast)**

A consistência dos dados entre Barrels é crítica. O sistema implementa um protocolo de *multicast* ao nível da aplicação para garantir a replicação.

* **Estratégia:** Envio iniciado pela fonte (*Source-ordered*).  
* Funcionamento:  
  Quando um Downloader ou a Gateway necessitam de alterar o estado do índice (adicionar página ou registar incoming link), não comunicam com apenas um Barrel.  
  1. O emissor obtém a lista de todos os Barrels configurados.  
  2. Itera sobre a lista e envia a mesma mensagem RMI para cada um.  
  3. **Gestão de ACKs:** O retorno sem exceção do método RMI funciona como um ACK (Acknowledge) implícito.  
  4. **Tratamento de Falhas:** Se o envio para um Barrel falhar (RemoteException), o emissor regista a ocorrência. Dependendo da política de consistência (estrita vs. eventual), o sistema pode tentar retransmitir ou simplesmente continuar, assumindo que o mecanismo de recuperação de nós (não implementado nesta fase básica) lidaria com a dessincronização. No âmbito da Meta 1, a ênfase é garantir que **pelo menos um** Barrel receba os dados e que a falha de um não bloqueie o sistema .

### **5.3 Algoritmo de Ranking e Ordenação**

A pesquisa não devolve resultados aleatórios. A ordenação é computada em tempo de execução da pesquisa.

1. **Recuperação:** O Barrel identifica o conjunto de URLs que contêm todos os termos de pesquisa (Interseção de conjuntos).  
2. **Cálculo de Score:** Para cada URL no conjunto resultante, o sistema consulta os seus metadados PageData.  
   * score \= pageData.getIncomingLinks().size()  
   * Esta métrica simples assume que uma página é mais relevante quanto mais citada for por outras páginas indexadas.  
3. **Ordenação:** A lista de resultados é ordenada de forma decrescente pelo score.  
4. **Paginação:** Apenas o subconjunto de resultados correspondente à página solicitada (ex: índices 0 a 9 para a página 1\) é devolvido ao cliente, otimizando a largura de banda.

### **5.4 Stop Words Distribuídas**

Para otimizar o índice, palavras muito frequentes (preposições, artigos) devem ser ignoradas. O sistema implementa uma abordagem distribuída:

* Cada Barrel mantém contadores de frequência para cada termo indexado.  
* Se a frequência de um termo ultrapassa um limiar pré-definido (ex: aparece em >80% dos documentos), esse termo é marcado localmente como *Stop Word*.  
* Nas pesquisas subsequentes, esse termo é ignorado, ou a sua presença não afeta a recuperação, reduzindo o ruído nos resultados .

## ---

**6\. Requisitos Não Funcionais e Tolerância a Falhas**

A robustez de um sistema distribuído define-se pela sua capacidade de lidar com o imprevisto.

### **6.1 Tratamento de Exceções e RetryLogic**

Em sistemas distribuídos, falhas de rede são a norma, não a exceção. O projeto adota uma classe utilitária RetryLogic que encapsula o padrão de desenho *Retry*.

* **Funcionamento:** Recebe uma expressão lambda (a operação remota a executar). Se a execução lançar uma exceção recuperável (como RemoteException ou falha temporária de rede), o código aguarda um período exponencialmente crescente e tenta novamente.  
* **Aplicação:** Usado nos Downloaders ao contactar a Queue e os Barrels, e no Cliente Web ao contactar a Gateway. Isto previne que um "soluço" na rede cause o colapso de uma operação de indexação ou pesquisa.

### **6.2 Redundância e Failover**

* **Barrels:** A existência de múltiplos Barrels com dados replicados permite que, se um servidor falhar (Crash failure), a Gateway possa redirecionar imediatamente o tráfego para os restantes. A Gateway deteta a falha ao receber RemoteException e remove o nó da sua lista de balanceamento .  
* **Gateway:** Embora seja um ponto único de acesso para os clientes, a sua lógica é *stateless* (sem estado crítico persistente), permitindo que seja reiniciada rapidamente. A persistência reside nos Barrels e na Queue.

### **6.3 Escalabilidade e Desempenho**

* **Paralelismo:** A arquitetura permite adicionar mais Downloaders a qualquer momento para aumentar a velocidade de indexação.  
* **Estruturas em Memória:** O uso de HashMaps para o índice invertido garante tempos de acesso constantes O(1), essenciais para responder a pesquisas em tempo real, mesmo com milhares de páginas indexadas.

## ---

**7\. Estratégia de Testes**

A garantia de qualidade foi assegurada através de uma abordagem de testes multifacetada, cobrindo desde a lógica unitária até fluxos de sistema complexos.

### **7.1 Testes Unitários e Integração (Backend)**

Testes focados em componentes isolados ou pequenas interações.

* **T1 \- Queue Logic:** Verificar se URLQueue rejeita duplicados e mantém a ordem FIFO.  
* **T2 \- Downloader Parsing:** Fornecer HTML complexo ao Jsoup e verificar se extrai corretamente links relativos e absolutos.  
* **T3 \- Barrel Indexing:** Inserir PageData fictício e verificar se o índice invertido é atualizado corretamente para todos os termos presentes.

### **7.2 Testes de Sistema e Recuperação (Distributed)**

Testes que envolvem a execução completa da infraestrutura.

* **T4 \- Indexação Completa:** Iniciar o sistema com URL semente. Aguardar N minutos. Verificar se os Barrels contêm dados e se a Queue foi populada com novos links.  
* **T5 \- Tolerância a Falhas (Barrel Kill):** Durante uma pesquisa contínua, terminar forçadamente o processo de um Barrel. Verificar se a Gateway comuta para o outro Barrel e se o cliente recebe os resultados sem erro (apenas com ligeiro atraso devido ao *retry*).  
* **T6 \- Persistência de Dados:** Verificar se, após indexação de várias páginas, a pesquisa por termos comuns retorna a lista correta de URLs.

### **7.3 Testes de Interface e Integração Externa (Frontend)**

* **T7 \- Web Search:** Realizar pesquisa via browser. Verificar paginação (10 itens) e presença de snippets.  
* **T8 \- Hacker News Integration:** Executar pesquisa com termo popular (ex: "AI"). Acionar indexação HN. Verificar logs do sistema para confirmar a injeção de novos URLs na Queue.  
* **T9 \- AI Analysis:** Simular resposta da OpenAI (ou usar API real). Verificar se o texto gerado aparece no topo dos resultados. Testar comportamento quando a API retorna erro 429 (Too Many Requests) \- o sistema deve mostrar resultados sem análise, em vez de página de erro .

## ---

**8\. Distribuição de Tarefas**

O desenvolvimento do projeto foi apenas feito por mim, com alguma ajuda na organização da estrutura na parte referente à Meta 1.
## ---

**9\. Planos Futuros e Extensões**

Embora o sistema atual cumpra os requisitos funcionais de um motor de pesquisa académico, existem várias vias para evolução futura (Meta 3):

1. **Persistência em Disco:** Evoluir dos Barrels em memória para bases de dados NoSQL ou motores de busca dedicados, permitindo indexar milhões de páginas sem limitações de RAM.  
2. **Ranking Avançado (PageRank/TF-IDF):** Implementar algoritmos de *scoring* mais sofisticados que ponderem a frequência do termo no documento e a autoridade global da página, em vez de apenas contar links de entrada.  
3. **Crawling Distribuído Geograficamente:** Coordenar Downloaders em diferentes regiões geográficas para reduzir latência e evitar bloqueios por IP.  
4. **Autenticação e Segurança:** Adicionar camada de segurança para acesso a funcionalidades administrativas e estatísticas.

## ---

**10\. Instruções de Instalação e Execução**

Para colocar o sistema em funcionamento, é necessário seguir uma ordem estrita de arranque dos processos, garantindo que as dependências (RMI Registry, Queue) estão disponíveis antes dos consumidores.

### **10.1 Pré-requisitos**

* Java Development Kit (JDK) 17 ou superior.  
* Maven 3.6+ para gestão de dependências e compilação.  
* Conexão à Internet (para Downloaders e APIs externas).

### **10.2 Configuração (Backend)**

No ficheiro config.properties (ou similar no backend), definir:

Properties

rmi.registry.host\=localhost  
rmi.registry.port\=1099  
gateway.service.name\=Gateway  
barrel.storage.path\=./data

### **10.3 Compilação e Execução**

1. Backend (Meta 1) – Compilação dos .class
Entrar na pasta Backend:

cd Backend
Compilar todos os ficheiros .java para a pasta out/:

Em Windows:

javac -cp ".;lib/jsoup-1.21.2.jar" -d out src\**\*.java
Em Linux/macOS (usar : no classpath):

bash
javac -cp ".:lib/jsoup-1.21.2.jar" -d out src/**/*.java
 
2. Arrancar o RMI Registry:  
    É iniciado automaticamente pela URLQueue no código.  
3. **Iniciar Componentes Backend (em terminais separados):**  
   * Passo 1: URL Queue (Deve ser o primeiro a iniciar para aceitar conexões).  
     java -cp ".;lib/jsoup-1.21.2.jar;out" queue.URLQueue  
   * Passo 2: Barrels (Iniciar pelo menos 2 para redundância).  
     java -cp ".;lib/jsoup-1.21.2.jar;out" barrel.Barrel
     java -cp ".;lib/jsoup-1.21.2.jar;out" barrel.Barrel 
   * Passo 3: Gateway (Conecta-se aos Barrels e Queue).  
     java -cp ".;lib/jsoup-1.21.2.jar;out" gateway.Gateway 
   * Passo 4: Downloaders (Iniciam o trabalho de indexação).  
     java -cp ".;lib/jsoup-1.21.2.jar;out" downloader.Downloader

    (Em Linux/macOS, substituir ; por : no -cp.)

4. Iniciar Frontend Web (Meta 2):  

   Executar o servidor Spring Boot:  
   mvn spring-boot:run 

5. Acesso:  
   Abrir o navegador em http://localhost:8080.

## ---

**11\. Conclusão**

O projeto Googol demonstra a viabilidade de construir um sistema de pesquisa distribuído complexo utilizando tecnologias standard. A Meta 1 provou a robustez do Java RMI para comunicação entre processos e sincronização de dados, enquanto a Meta 2 ilustrou a flexibilidade do Spring Boot para modernizar sistemas legados e integrá-los na Web semântica e interativa. O sistema resultante é tolerante a falhas, escalável e rico em funcionalidades, cumprindo integralmente os objetivos pedagógicos e técnicos propostos.