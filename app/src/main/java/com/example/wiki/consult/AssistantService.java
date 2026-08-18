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
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final RetrievalService retrievalService;
    private final AppProperties props;
    private final String systemPromptTemplate=loadSystemPrompt();


    public ChatResponse ask(String question, List<HistoryMessage> history) {
        RetrievalResult retrieval = retrievalService.retrieve(question);
        List<ChatMessage> messages = buildMessages(question, history, retrieval.chunks());

        String answer;
        try {
            answer = chatModel.chat(messages).aiMessage().text();
        } catch (Exception e) {
            log.error("Ошибка LLM: {}", e.getMessage(), e);
            answer = "Произошла ошибка при обращении к языковой модели. Проверьте, что Ollama запущена.";
        }

        return new ChatResponse(answer, retrieval.sources());
    }

    /**
     * Стриминговая версия: источники отдаются сразу (retrieval уже завершён к этому моменту),
     * токены — по мере генерации. Колбэки StreamingChatResponseHandler вызываются на фоновом
     * HTTP-потоке langchain4j, не на потоке вызывающего.
     */
    public void askStreaming(String question, List<HistoryMessage> history, StreamCallback callback) {
        RetrievalResult retrieval = retrievalService.retrieve(question);
        callback.onSources(retrieval.sources());

        List<ChatMessage> messages = buildMessages(question, history, retrieval.chunks());

        streamingChatModel.chat(messages, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String token) {
                callback.onToken(token);
            }

            @Override
            public void onCompleteResponse(dev.langchain4j.model.chat.response.ChatResponse response) {
                callback.onComplete();
            }

            @Override
            public void onError(Throwable error) {
                log.error("Ошибка потоковой генерации: {}", error.getMessage(), error);
                callback.onError(error);
            }
        });
    }

    private List<ChatMessage> buildMessages(String question, List<HistoryMessage> history, List<TextSegment> chunks) {
        String chunksContext = buildChunksContext(chunks);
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
        return messages;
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

    private String loadSystemPrompt()  {
        ClassPathResource resource = new ClassPathResource("prompts/system.txt");
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public interface StreamCallback {
        void onSources(List<Source> sources);
        void onToken(String token);
        void onComplete();
        void onError(Throwable error);
    }

    public record ChatResponse(String answer, List<Source> sources) {}
    public record HistoryMessage(String role, String content) {}
}
