# Googol: Distributed Web Search Engine

A distributed web search engine built for the Distributed Systems course at the University of Coimbra (2025/2026), by **Eduardo Navega**. A Java RMI backend crawls, indexes and replicates pages, and a Spring Boot web app exposes the search.

## Features

- Parallel crawling with jsoup, fed by a central URL queue
- Inverted index replicated across storage nodes ("barrels") through a reliable multicast layer
- Gateway as single entry point, with retry logic for failed nodes
- Web interface with search, incoming links and live statistics over WebSockets
- Hacker News integration and AI-generated analysis of results through an OpenAI-compatible API

## Architecture

```mermaid
flowchart LR
    B[Browser] --> W[Spring Boot web app]
    C[Console client] --> G[Gateway]
    W -- Java RMI --> G
    G --> Q[URL queue]
    G --> B1[Barrel 1]
    G --> B2[Barrel 2]
    D[Downloader] --> Q
    D -- reliable multicast --> B1
    D -- reliable multicast --> B2
```

| Folder | Contents |
|---|---|
| `Backend/` | Gateway, barrels, downloader, URL queue, multicast and console client |
| `common/` | RMI interfaces and classes shared by backend and frontend |
| `Frontend/` | Spring Boot and Thymeleaf web app |
| `docs/` | Detailed guide and technical report (Portuguese) |

## Run with Docker

```bash
export OPENAI_API_KEY=your_key
docker compose up --build
```

Then open http://localhost:8080. The key is only needed for the AI analysis.

## Tech stack

Java 21, Java RMI, Spring Boot, Thymeleaf, WebSockets, jsoup, Docker Compose
