package pt.googol.googol_web.controller;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import pt.googol.googol_web.dto.HNStoryDTO;
import pt.googol.googol_web.rest.AiAnalysisClient;
import pt.googol.googol_web.rest.HackerNewsClient;
import pt.googol.googol_web.rmi.RmiGatewayClient;


@Controller
public class SearchController {

    private final RmiGatewayClient gatewayClient;
    private final HackerNewsClient hackerNewsClient;
    private final AiAnalysisClient aiAnalysisClient;
    private final Map<String, Instant> aiCooldown = new ConcurrentHashMap<>();
    private static final long AI_COOLDOWN_SECONDS = 30L;

    public SearchController(RmiGatewayClient gatewayClient,
                            HackerNewsClient hackerNewsClient,
                            AiAnalysisClient aiAnalysisClient) {
        this.gatewayClient = gatewayClient;
        this.hackerNewsClient = hackerNewsClient;
        this.aiAnalysisClient = aiAnalysisClient;
    }

    private String truncateSnippet(String text, int maxLen) {
        if (text == null) return "";
        if (text.length() <= maxLen) return text;
        int lastSpace = text.lastIndexOf(' ', maxLen);
        if (lastSpace <= 0) return text.substring(0, maxLen) + "...";
        return text.substring(0, lastSpace) + "...";
    }

    @GetMapping("/search")
    public String search(@RequestParam("q") String query,
                         @RequestParam(value = "page", defaultValue = "0") int page,
                         Model model) {

        try {
            List<String> terms = Arrays.asList(query.trim().split("\\s+"));
            Map<String, String> resultMap = gatewayClient.search(terms);

            List<Map.Entry<String, String>> results =
                    new ArrayList<>(resultMap.entrySet());

            int pageSize = 10;
            int total = results.size();
            int totalPages = (int) Math.ceil(total / (double) pageSize);
            int from = page * pageSize;
            int to = Math.min(from + pageSize, total);

            List<Map.Entry<String, String>> pageResults =
                    from < to ? results.subList(from, to) : Collections.emptyList();

            model.addAttribute("query", query);
            model.addAttribute("results", pageResults);
            model.addAttribute("page", page);
            model.addAttribute("totalPages", totalPages);

            // Hacker News
            List<HNStoryDTO> hnStories = hackerNewsClient.searchTopStoriesByTerms(terms);
            model.addAttribute("hnStories", hnStories);

            if (page == 0 && !pageResults.isEmpty()) {
                List<String> snippets = pageResults.stream()
                    .map(Map.Entry::getValue)
                    .filter(s -> s != null && !s.isBlank())
                    .map(s -> truncateSnippet(s, 200))
                    .limit(5)
                    .toList();

                if (!snippets.isEmpty()) {
                    Instant now = Instant.now();
                    Instant lastCall = aiCooldown.get(query);
                    boolean canCall = lastCall == null ||
                            now.isAfter(lastCall.plusSeconds(AI_COOLDOWN_SECONDS));

                    if (canCall) {
                        String aiAnalysis = aiAnalysisClient.generateAnalysis(query, snippets);
                        aiCooldown.put(query, now);
                        model.addAttribute("aiAnalysis", aiAnalysis);
                    } else {
                        model.addAttribute("aiAnalysis",
                                "Análise recente já disponível. Tenta novamente daqui a alguns segundos.");
                    }
                }
            }


        } catch (Exception e) {
            model.addAttribute("error", "Erro ao pesquisar: " + e.getMessage());
        }

        return "search_results";
    }

    

    @PostMapping("/search/hackernews/index")
    public String indexHackerNews(@RequestParam("q") String query,
                                RedirectAttributes redirectAttributes) {
        try {
            List<String> terms = Arrays.asList(query.trim().split("\\s+"));
            List<HNStoryDTO> hnStories = hackerNewsClient.searchTopStoriesByTerms(terms);

            for (HNStoryDTO story : hnStories) {
                if (story.getUrl() != null && !story.getUrl().isBlank()) {
                    gatewayClient.indexURL(story.getUrl());
                }
            }

            redirectAttributes.addFlashAttribute(
                    "message",
                    "Histórias do Hacker News enviadas para indexação."
            );
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute(
                    "error",
                    "Erro ao indexar histórias do Hacker News: " + e.getMessage()
            );
        }

        return "redirect:/search?q=" + query;
    }


    @GetMapping("/incoming-links")
    public String incomingLinks(@RequestParam("url") String url,
                                @RequestParam(value = "page", defaultValue = "0") int page,
                                Model model) {
        try {
            List<String> links = gatewayClient.getIncomingLinks(url);

            int pageSize = 10;
            int total = links.size();
            int totalPages = (int) Math.ceil(total / (double) pageSize);
            int from = page * pageSize;
            int to = Math.min(from + pageSize, total);

            List<String> pageLinks =
                    from < to ? links.subList(from, to) : Collections.emptyList();

            model.addAttribute("targetUrl", url);
            model.addAttribute("links", pageLinks);
            model.addAttribute("page", page);
            model.addAttribute("totalPages", totalPages);
        } catch (Exception e) {
            model.addAttribute("error", "Erro ao obter incoming links: " + e.getMessage());
        }
        return "incoming_links";
    }
}
