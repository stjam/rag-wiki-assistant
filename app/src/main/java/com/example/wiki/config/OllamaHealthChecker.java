package com.example.wiki.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class OllamaHealthChecker implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(OllamaHealthChecker.class);
    private final AppProperties props;

    public OllamaHealthChecker(AppProperties props) {
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        String baseUrl = props.getOllama().getBaseUrl();
        try {
            RestClient.create().get()
                    .uri(baseUrl + "/api/tags")
                    .retrieve()
                    .toBodilessEntity();
            log.info("Ollama доступна по адресу {}", baseUrl);
        } catch (RestClientException e) {
            log.warn("Ollama недоступна по адресу {}. Запустите setup.sh для загрузки моделей. Ошибка: {}",
                    baseUrl, e.getMessage());
        }
    }
}
