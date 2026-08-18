package com.example.wiki.config;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Единая проверка "жива ли Ollama" — используется и при старте (лог), и в /api/health. */
@Component
@RequiredArgsConstructor
public class OllamaAvailability {

    private final AppProperties props;

    public boolean isAvailable() {
        try {
            RestClient.create().get()
                    .uri(props.getOllama().getBaseUrl() + "/api/tags")
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            return false;
        }
    }
}
