package com.example.wiki.source;

import com.example.wiki.config.AppProperties;
import com.example.wiki.model.WikiPage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

@Component
@RequiredArgsConstructor
public class ConfluenceApiSource implements DocumentSource {

    private static final Logger log = LoggerFactory.getLogger(ConfluenceApiSource.class);
    private static final int PAGE_LIMIT = 25;
    private static final int MAX_RETRIES = 3;

    private final AppProperties props;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private volatile String overrideBaseUrl;
    private volatile String overrideAuthType;
    private volatile String overrideCredential;
    private volatile List<String> overrideSpaceKeys;
    private volatile String overrideServerType;

    public void configure(String baseUrl, String authType, String credential, List<String> spaceKeys, String serverType) {
        this.overrideBaseUrl = baseUrl;
        this.overrideAuthType = authType;
        this.overrideCredential = credential;
        this.overrideSpaceKeys = spaceKeys;
        this.overrideServerType = serverType;
    }

    @Override
    public String name() {
        return "confluence";
    }

    @Override
    public List<WikiPage> load() {
        String baseUrl = overrideBaseUrl != null ? overrideBaseUrl : props.getSource().getConfluence().getBaseUrl();
        String authType = overrideAuthType != null ? overrideAuthType : props.getSource().getConfluence().getAuthType();
        String credential = overrideCredential != null ? overrideCredential : props.getSource().getConfluence().getCredential();
        List<String> spaceKeys = overrideSpaceKeys != null ? overrideSpaceKeys : props.getSource().getConfluence().getSpaceKeys();
        String serverType = overrideServerType != null ? overrideServerType : props.getSource().getConfluence().getServerType();

        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("CONFLUENCE_URL не задан");
        }

        String apiPath = resolveApiPath(baseUrl, serverType);
        log.info("Confluence server type: {} → API path: {}", serverType, apiPath);

        RestClient client = buildClient(baseUrl, authType, credential);
        List<WikiPage> pages = new ArrayList<>();

        if (spaceKeys == null || spaceKeys.isEmpty()) {
            spaceKeys = loadAllSpaceKeys(client, baseUrl, apiPath);
            if (spaceKeys.isEmpty()) {
                throw new IllegalStateException("Не найдено ни одного пространства Confluence. Укажите CONFLUENCE_SPACES явно.");
            }
        }

        for (String spaceKey : spaceKeys) {
            pages.addAll(loadSpace(client, baseUrl, apiPath, spaceKey));
        }

        log.info("ConfluenceApiSource: загружено {} страниц", pages.size());
        return pages;
    }

    public void testConnection(String baseUrl, String authType, String credential) {
        String serverType = props.getSource().getConfluence().getServerType();
        String apiPath = resolveApiPath(baseUrl, serverType);
        RestClient client = buildClient(baseUrl, authType, credential);
        try {
            client.get()
                    .uri(baseUrl + apiPath + "/space?limit=1")
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            throw new RuntimeException("Ошибка подключения к Confluence: " + e.getStatusCode() + " " + e.getMessage());
        }
    }

    private String resolveApiPath(String baseUrl, String serverType) {
        if ("server".equalsIgnoreCase(serverType) || "dc".equalsIgnoreCase(serverType)) {
            return "/rest/api";
        }
        if ("cloud".equalsIgnoreCase(serverType)) {
            return "/wiki/rest/api";
        }
        // auto: detect by URL — atlassian.net is Cloud, everything else is Server/DC
        return baseUrl.contains("atlassian.net") ? "/wiki/rest/api" : "/rest/api";
    }

    private RestClient buildClient(String baseUrl, String authType, String credential) {
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, buildAuthHeader(authType, credential))
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private String buildAuthHeader(String authType, String credential) {
        if ("pat".equalsIgnoreCase(authType)) {
            return "Bearer " + credential;
        }
        // Basic: credential = "email:token" или уже base64
        if (!credential.contains(":")) {
            return "Basic " + credential;
        }
        return "Basic " + Base64.getEncoder().encodeToString(credential.getBytes(StandardCharsets.UTF_8));
    }

    private List<String> loadAllSpaceKeys(RestClient client, String baseUrl, String apiPath) {
        List<String> keys = new ArrayList<>();
        try {
            String response = client.get()
                    .uri(baseUrl + apiPath + "/space?limit=100")
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(response);
            for (JsonNode result : root.path("results")) {
                keys.add(result.path("key").asText());
            }
        } catch (Exception e) {
            log.error("Не удалось получить список пространств: {}", e.getMessage());
            throw new RuntimeException("Не удалось получить список пространств Confluence", e);
        }
        return keys;
    }

    private List<WikiPage> loadSpace(RestClient client, String baseUrl, String apiPath, String spaceKey) {
        List<WikiPage> pages = new ArrayList<>();
        int start = 0;
        boolean hasMore = true;

        while (hasMore) {
            String url = String.format("%s%s/content?spaceKey=%s&expand=body.storage,version,space&limit=%d&start=%d",
                    baseUrl, apiPath, spaceKey, PAGE_LIMIT, start);
            try {
                String response = fetchWithRetry(client, url);
                JsonNode root = objectMapper.readTree(response);
                JsonNode results = root.path("results");

                for (JsonNode page : results) {
                    WikiPage wikiPage = parseConfluencePage(page, baseUrl);
                    if (wikiPage != null) {
                        pages.add(wikiPage);
                    }
                }

                String nextLink = root.path("_links").path("next").asText(null);
                hasMore = nextLink != null && !nextLink.isBlank();
                start += PAGE_LIMIT;
            } catch (Exception e) {
                log.error("Ошибка при загрузке пространства {}: {}", spaceKey, e.getMessage());
                hasMore = false;
            }
        }

        log.info("Пространство {}: загружено {} страниц", spaceKey, pages.size());
        return pages;
    }

    private String fetchWithRetry(RestClient client, String url) {
        Exception last = null;
        for (int i = 0; i < MAX_RETRIES; i++) {
            try {
                ResponseEntity<String> response = client.get().uri(url).retrieve().toEntity(String.class);
                String body = response.getBody();
                if (body == null || body.isBlank()) {
                    log.warn("Confluence вернул пустой ответ: status={}, url={}", response.getStatusCode(), url);
                    throw new RuntimeException("Confluence вернул пустое тело ответа (status " + response.getStatusCode() + ") для " + url);
                }
                return body;
            } catch (HttpClientErrorException e) {
                if (e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403) {
                    throw new RuntimeException("Ошибка авторизации Confluence: " + e.getStatusCode());
                }
                if (e.getStatusCode().value() == 429) {
                    try { Thread.sleep(Duration.ofSeconds(2 * (i + 1)).toMillis()); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                }
                last = e;
            } catch (Exception e) {
                last = e;
                try { Thread.sleep(1000L * (i + 1)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            }
        }
        throw new RuntimeException("Не удалось загрузить страницу после " + MAX_RETRIES + " попыток: " + url, last);
    }

    private WikiPage parseConfluencePage(JsonNode page, String baseUrl) {
        try {
            String id = page.path("id").asText();
            String title = page.path("title").asText();
            String spaceKey = page.path("space").path("key").asText("unknown");
            String storageHtml = page.path("body").path("storage").path("value").asText("");
            String webui = page.path("_links").path("webui").asText("");
            String url = baseUrl + webui;
            String whenStr = page.path("version").path("when").asText(null);
            Instant lastModified = whenStr != null ? Instant.parse(whenStr) : Instant.now();

            String text = HtmlToText.fromConfluenceStorage(storageHtml);
            if (text.isBlank()) {
                return null;
            }
            return new WikiPage(id, title, spaceKey, url, lastModified, text);
        } catch (Exception e) {
            log.warn("Не удалось разобрать страницу Confluence: {}", e.getMessage());
            return null;
        }
    }
}
