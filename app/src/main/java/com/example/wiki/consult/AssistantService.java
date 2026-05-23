package com.example.wiki.consult;

import com.example.wiki.config.AppProperties;
import com.example.wiki.model.Source;
import com.example.wiki.retrieve.RetrievalResult;
import com.example.wiki.retrieve.RetrievalService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final ChatModel chatModel;
    private final RetrievalService retrievalService;
    private final AppProperties props;
    private final String systemPromptTemplate;

    public AssistantService(ChatModel chatModel,
                            RetrievalService retrievalService,
                            AppProperties props) throws IOException {
        this.chatModel = chatModel;
        this.retrievalService = retrievalService;
        this.props = props;
        this.systemPromptTemplate = loadSystemPrompt();
    }

    public ChatResponse ask(String question, List<HistoryMessage> history) {
        RetrievalResult retrieval = retrievalService.retrieve(question);

        String chunksContext = buildChunksContext(retrieval.chunks());
        String systemPrompt = systemPromptTemplate
                .replace("{retrieved_chunks}", chunksContext)
                .replace("{question}", question);

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(systemPrompt));

        int window = props.getChat().getHistoryWindow();
        int historyStart = Math.max(0, history.size() - window);
        for (int i = historyStart; i < history.size(); i++) {
            HistoryMessage msg = history.get(i);
            if ("user".equals(msg.role())) {
                messages.add(UserMessage.from(msg.content()));
            } else if ("assistant".equals(msg.role())) {
                messages.add(AiMessage.from(msg.content()));
            }
        }
        messages.add(UserMessage.from(question));

        String answer;
        try {
            answer = chatModel.chat(messages).aiMessage().text();
        } catch (Exception e) {
            log.error("Ошибка LLM: {}", e.getMessage(), e);
            answer = "Произошла ошибка при обращении к языковой модели. Проверьте, что Ollama запущена.";
        }

        return new ChatResponse(answer, retrieval.sources());
    }

    private String buildChunksContext(List<TextSegment> chunks) {
        if (chunks.isEmpty()) {
            return "(фрагменты не найдены)";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            TextSegment seg = chunks.get(i);
            String title = seg.metadata().getString("title");
            String url = seg.metadata().getString("url");
            sb.append("[").append(i + 1).append("] Источник: ").append(title).append(" (").append(url).append(")\n");
            sb.append(seg.text()).append("\n---\n");
        }
        return sb.toString();
    }

    private String loadSystemPrompt() throws IOException {
        ClassPathResource resource = new ClassPathResource("prompts/system.txt");
        return resource.getContentAsString(StandardCharsets.UTF_8);
    }

    public record ChatResponse(String answer, List<Source> sources) {}
    public record HistoryMessage(String role, String content) {}
}
