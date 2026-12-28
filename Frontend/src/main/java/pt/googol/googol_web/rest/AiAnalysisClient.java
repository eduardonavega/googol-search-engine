package pt.googol.googol_web.rest;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import pt.googol.googol_web.dto.ChatMessageDTO;
import pt.googol.googol_web.dto.ChatRequestDTO;
import pt.googol.googol_web.dto.ChatResponseDTO;
import reactor.core.publisher.Mono;

@Service
public class AiAnalysisClient {

    private final WebClient webClient;
    private final String model;

    public AiAnalysisClient(WebClient.Builder builder,
                            @Value("${openai.base-url:https://api.openai.com/v1}") String baseUrl,
                            @Value("${openai.api-key}") String apiKey,
                            @Value("${openai.model:gpt-4o}") String model) {
        this.webClient = builder
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .build();
        this.model = model;
    }

    public String generateAnalysis(String query, List<String> snippets) {
        String snippetsText = snippets.stream()
            .limit(5)
            .collect(Collectors.joining("\n- ", "- ", ""));

        String userPrompt =
            "Termos da pesquisa: " + query + "\n" +
            "Snippets de resultados:\n" + snippetsText + "\n\n" +
            "Gera um parágrafo curto, em português, com uma análise contextualizada dos resultados.";

        List<ChatMessageDTO> messages = new ArrayList<>();
        messages.add(new ChatMessageDTO(
            "system",
            "És um assistente que gera análises curtas e claras sobre resultados de pesquisa em português."
        ));
        messages.add(new ChatMessageDTO("user", userPrompt));

        ChatRequestDTO request = new ChatRequestDTO();
        request.setModel(model);
        request.setMessages(messages);
        request.setTemperature(0.3);

        int maxAttempts = 2;       // 1 tentativa + 1 retry
        long delayMillis = 1000L;  // 1 segundo de backoff

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                ChatResponseDTO response = webClient.post()
                    .uri("/chat/completions")
                    .bodyValue(request)
                    .retrieve()
                    .onStatus(
                        status -> status.value() == 429,
                        resp -> Mono.error(new RuntimeException("Limite de pedidos da API de IA atingido (429)."))
                    )
                    .bodyToMono(ChatResponseDTO.class)
                    .block();

                if (response == null || response.getChoices() == null ||
                    response.getChoices().isEmpty() ||
                    response.getChoices().get(0).getMessage() == null) {
                    return "Não foi possível gerar a análise neste momento.";
                }

                return response.getChoices().get(0).getMessage().getContent();

            } catch (WebClientResponseException e) {
                if (e.getStatusCode().value() == 429) {
                    if (attempt == maxAttempts) {
                        return "Análise temporariamente indisponível: demasiados pedidos à API de IA (429).";
                    }
                    try {
                        Thread.sleep(delayMillis);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return "Erro ao gerar análise: thread interrompida durante retry.";
                    }
                } else {
                    return "Erro ao gerar análise: código HTTP " + e.getStatusCode().value();
                }
            } catch (Exception e) {
                if (attempt == maxAttempts) {
                    return "Erro ao gerar análise: " + e.getMessage();
                }
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return "Erro ao gerar análise: thread interrompida durante retry.";
                }
            }
        }

        return "Não foi possível gerar a análise neste momento.";
    }
}
