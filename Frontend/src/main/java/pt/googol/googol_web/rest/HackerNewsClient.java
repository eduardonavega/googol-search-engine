package pt.googol.googol_web.rest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import pt.googol.googol_web.dto.HNStoryDTO;

@Service
public class HackerNewsClient {

    private final WebClient webClient;
    private final int maxStories;

    public HackerNewsClient(WebClient.Builder builder,
                            @Value("${hackernews.base-url:https://hacker-news.firebaseio.com/v0}") String baseUrl,
                            @Value("${hackernews.max-stories:100}") int maxStories) {
        this.webClient = builder.baseUrl(baseUrl).build();
        this.maxStories = maxStories;
        
    }

    public List<Long> getTopStoryIds() {
        Long[] ids = webClient.get()
                .uri("/topstories.json")
                .retrieve()
                .bodyToMono(Long[].class)
                .block();

        if (ids == null) return List.of();

        int limit = Math.min(ids.length, maxStories);
        List<Long> list = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            list.add(ids[i]);
        }
        System.out.println("[HN] Recebidos " + list.size() + " IDs de top stories.");
        return list;
    }

    public HNStoryDTO getStory(Long id) {
        return webClient.get()
                .uri("/item/{id}.json", id)
                .retrieve()
                .bodyToMono(HNStoryDTO.class)
                .block();
    }

    public List<HNStoryDTO> searchTopStoriesByTerms(List<String> terms) {
        List<String> normalizedTerms = terms.stream()
                .map(t -> t.toLowerCase(Locale.ROOT))
                .filter(t -> t.length() > 2) // ignora termos muito curtos
                .collect(Collectors.toList());

        List<Long> ids = getTopStoryIds();
        List<HNStoryDTO> result = new ArrayList<>();

        int fetched = 0;
        for (Long id : ids) {
            HNStoryDTO story = getStory(id);
            if (story == null) continue;
            fetched++;

            if (story.getUrl() == null || story.getUrl().isBlank()) continue;

            String content = ((story.getTitle() == null ? "" : story.getTitle()) + " " +
                              (story.getText() == null ? "" : story.getText()))
                    .toLowerCase(Locale.ROOT);

            // usa "qualquer termo" em vez de "todos" para ser menos restritivo
            boolean matchesAny = normalizedTerms.isEmpty() ||
                    normalizedTerms.stream().anyMatch(content::contains);

            if (matchesAny) {
                System.out.println("[HN] MATCH: " + story.getTitle() + " | " + story.getUrl());
                result.add(story);
            }
        }

        System.out.println("[HN] Fetched " + fetched + " stories. Matches: " + result.size());
        return result;
    }
}
