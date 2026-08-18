package com.example.wiki.api;

import com.example.wiki.config.OllamaAvailability;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/health")
@RequiredArgsConstructor
public class HealthController {

    private final OllamaAvailability ollamaAvailability;

    @GetMapping
    public Map<String, Object> health() {
        return Map.of("status", "ok", "modelsReady", ollamaAvailability.isAvailable());
    }
}
