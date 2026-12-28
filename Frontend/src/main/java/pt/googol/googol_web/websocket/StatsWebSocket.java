package pt.googol.googol_web.websocket;

import java.util.ArrayList;
import java.util.List;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import pt.googol.googol_web.dto.StatsDTO;
import pt.googol.googol_web.rmi.RmiGatewayClient;

@Component
public class StatsWebSocket {

    private final SimpMessagingTemplate messagingTemplate;
    private final RmiGatewayClient gatewayClient;

    public StatsWebSocket(SimpMessagingTemplate messagingTemplate,
                                   RmiGatewayClient gatewayClient) {
        this.messagingTemplate = messagingTemplate;
        this.gatewayClient = gatewayClient;
    }


    // envio periódico a cada 1 segundo
    @Scheduled(fixedRate = 1000)
    public void sendStats() {
        doSendStats();
    }

    private void doSendStats() {
        try {
            // Aqui extrai as estatísticas reais da tua Gateway
            String rawStats = gatewayClient.getSystemStats(); // já tens isto no StatsController
            StatsDTO dto = parseStats(rawStats); // implementa parser ou fazes DTO direto na Gateway

            messagingTemplate.convertAndSend("/topic/stats", dto);
        } catch (Exception e) {
            // log e ignora
        }
    }

    private StatsDTO parseStats(String raw) {
        StatsDTO dto = new StatsDTO();
        if (raw == null || raw.isEmpty()) {
            dto.setTopQueries(List.of());
            dto.setActiveBarrels(List.of());
            dto.setAverageResponseTimeMs(0.0);
            return dto;
        }

        String[] lines = raw.split("\\R"); // quebra por \n ou \r\n

        List<String> topQueries = new ArrayList<>();
        List<String> activeBarrels = new ArrayList<>();
        Double avgTime = null;

        boolean inTopTerms = false;
        boolean inBarrelStats = false;

        for (String line : lines) {
            String trimmed = line.trim();

            // Secção dos top termos
            if (trimmed.startsWith("=== Top 10 Termos")) {
                inTopTerms = true;
                continue;
            }
            if (inTopTerms && trimmed.startsWith("===")) {
                inTopTerms = false;
            } else if (inTopTerms && trimmed.contains("->")) {
                // Exemplo: "a -> 1 vezes"
                String term = trimmed.split("->")[0].trim();
                if (!term.isEmpty()) {
                    topQueries.add(term);
                }
            }

            // Secção de estatísticas de cada Barrel
            if (trimmed.startsWith("=== Estatísticas de Cada Barrel")) {
                inBarrelStats = true;
                continue;
            }

            if (inBarrelStats) {
                // Nome do barrel: "=== Estatísticas de Barrel1 ==="
                if (trimmed.startsWith("=== Estatísticas de") && trimmed.endsWith("===")) {
                    String namePart = trimmed
                            .replace("=== Estatísticas de", "")
                            .replace("===", "")
                            .trim();
                    if (!namePart.isEmpty()) {
                        activeBarrels.add(namePart);
                    }
                }
                // Tempo médio de resposta global (último encontrado)
                if (trimmed.startsWith("Tempo médio de resposta:")) {
                    // Exemplo: "Tempo médio de resposta: 97,00 ms (baseado em 4 consultas)"
                    String withoutLabel = trimmed.substring("Tempo médio de resposta:".length()).trim();
                    String numberPart = withoutLabel.split(" ")[0]  // "97,00"
                                                    .replace(",", "."); // para Double.parseDouble
                    try {
                        avgTime = Double.parseDouble(numberPart);
                    } catch (NumberFormatException ignored) { }
                }
            }
        }

        dto.setTopQueries(topQueries);
        dto.setActiveBarrels(activeBarrels);
        dto.setAverageResponseTimeMs(avgTime != null ? avgTime : 0.0);

        return dto;
    }

}
