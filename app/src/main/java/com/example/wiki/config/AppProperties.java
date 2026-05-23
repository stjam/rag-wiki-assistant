package com.example.wiki.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Ollama ollama = new Ollama();
    private Source source = new Source();
    private Index index = new Index();
    private Chat chat = new Chat();

    public Ollama getOllama() { return ollama; }
    public void setOllama(Ollama ollama) { this.ollama = ollama; }
    public Source getSource() { return source; }
    public void setSource(Source source) { this.source = source; }
    public Index getIndex() { return index; }
    public void setIndex(Index index) { this.index = index; }
    public Chat getChat() { return chat; }
    public void setChat(Chat chat) { this.chat = chat; }

    public static class Ollama {
        private String baseUrl = "http://localhost:11434";
        private String chatModel = "qwen2.5:7b-instruct";
        private String embeddingModel = "bge-m3";

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getChatModel() { return chatModel; }
        public void setChatModel(String chatModel) { this.chatModel = chatModel; }
        public String getEmbeddingModel() { return embeddingModel; }
        public void setEmbeddingModel(String embeddingModel) { this.embeddingModel = embeddingModel; }
    }

    public static class Source {
        private String type = "markdown";
        private String markdownPath = "/data/sample-wiki";
        private Confluence confluence = new Confluence();

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getMarkdownPath() { return markdownPath; }
        public void setMarkdownPath(String markdownPath) { this.markdownPath = markdownPath; }
        public Confluence getConfluence() { return confluence; }
        public void setConfluence(Confluence confluence) { this.confluence = confluence; }
    }

    public static class Confluence {
        private String baseUrl = "";
        private String authType = "basic";
        private String credential = "";
        private List<String> spaceKeys = List.of();

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getAuthType() { return authType; }
        public void setAuthType(String authType) { this.authType = authType; }
        public String getCredential() { return credential; }
        public void setCredential(String credential) { this.credential = credential; }
        public List<String> getSpaceKeys() { return spaceKeys; }
        public void setSpaceKeys(List<String> spaceKeys) { this.spaceKeys = spaceKeys; }
    }

    public static class Index {
        private int chunkSize = 800;
        private int chunkOverlap = 100;
        private int topK = 6;

        public int getChunkSize() { return chunkSize; }
        public void setChunkSize(int chunkSize) { this.chunkSize = chunkSize; }
        public int getChunkOverlap() { return chunkOverlap; }
        public void setChunkOverlap(int chunkOverlap) { this.chunkOverlap = chunkOverlap; }
        public int getTopK() { return topK; }
        public void setTopK(int topK) { this.topK = topK; }
    }

    public static class Chat {
        private int historyWindow = 6;

        public int getHistoryWindow() { return historyWindow; }
        public void setHistoryWindow(int historyWindow) { this.historyWindow = historyWindow; }
    }
}
