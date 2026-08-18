package com.example.wiki.config;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaEmbeddingModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class OllamaConfig {

    @Bean
    public ChatModel chatModel(AppProperties props) {
        return OllamaChatModel.builder()
                .baseUrl(props.getOllama().getBaseUrl())
                .modelName(props.getOllama().getChatModel())
                .temperature(props.getOllama().getTemperature())
                .timeout(Duration.ofSeconds(300))
                .build();
    }

    @Bean
    public StreamingChatModel streamingChatModel(AppProperties props) {
        return OllamaStreamingChatModel.builder()
                .baseUrl(props.getOllama().getBaseUrl())
                .modelName(props.getOllama().getChatModel())
                .temperature(props.getOllama().getTemperature())
                .timeout(Duration.ofSeconds(300))
                .build();
    }

    @Bean
    public EmbeddingModel embeddingModel(AppProperties props) {
        return OllamaEmbeddingModel.builder()
                .baseUrl(props.getOllama().getBaseUrl())
                .modelName(props.getOllama().getEmbeddingModel())
                .timeout(Duration.ofSeconds(60))
                .build();
    }
}
