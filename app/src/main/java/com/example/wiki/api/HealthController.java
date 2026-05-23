package com.example.wiki.api;

import com.example.wiki.config.AppProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final AppProperties props;

    public HealthController(AppProperties props) {
        this.props = props;
    }

    @GetMapping
    public Map<String, Object> health() {
        boolean modelsReady = checkOllama();
        return Map.of("status", "ok", "modelsReady", modelsReady);
    }

    private boolean checkOllama() {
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
