package com.example.wiki.config;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OllamaHealthChecker implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OllamaHealthChecker.class);

    private final AppProperties props;
    private final OllamaAvailability ollamaAvailability;

    @Override
    public void run(ApplicationArguments args) {
        String baseUrl = props.getOllama().getBaseUrl();
        if (ollamaAvailability.isAvailable()) {
            log.info("Ollama доступна по адресу {}", baseUrl);
        } else {
            log.warn("Ollama недоступна по адресу {}. Запустите setup.sh для загрузки моделей.", baseUrl);
        }
    }
}
