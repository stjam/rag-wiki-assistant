package com.example.wiki.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Ollama ollama = new Ollama();
    private Source source = new Source();
    private Index index = new Index();
    private Chat chat = new Chat();

    @Getter
    @Setter
    public static class Ollama {
        private String baseUrl = "http://localhost:11434";
        private String chatModel = "qwen2.5:7b-instruct";
        private String embeddingModel = "bge-m3";
        private double temperature = 0.2;
    }

    @Getter
    @Setter
    public static class Source {
        private String type = "markdown";
        private String markdownPath = "/data/sample-wiki";
        private Confluence confluence = new Confluence();
    }

    @Getter
    @Setter
    public static class Confluence {
        private String baseUrl = "";
        private String authType = "basic";
        private String credential = "";
        private List<String> spaceKeys = List.of();
        private String serverType = "auto";
    }

    @Getter
    @Setter
    public static class Index {
        private int chunkSize = 800;
        private int chunkOverlap = 100;
        private int topK = 6;
        private double minScore = 0.5;
        private double mmrLambda = 0.7;
        private String storeType = "file"; // file | postgres
        private Postgres postgres = new Postgres();
    }

    @Getter
    @Setter
    public static class Postgres {
        private String host = "localhost";
        private int port = 5432;
        private String database = "rag";
        private String user = "rag";
        private String password = "rag";
        private String table = "rag_embeddings";
        private int dimension = 1024;
    }

    @Getter
    @Setter
    public static class Chat {
        private int historyWindow = 6;
    }
}
