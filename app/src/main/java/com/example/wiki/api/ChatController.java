package com.example.wiki.api;

import com.example.wiki.api.dto.ChatRequest;
import com.example.wiki.api.dto.ChatResponse;
import com.example.wiki.consult.AssistantService;
import com.example.wiki.model.Source;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final AssistantService assistantService;
    private final ObjectMapper objectMapper;

    @PostMapping
    public ChatResponse chat(@RequestBody ChatRequest request) {
        AssistantService.ChatResponse response = assistantService.ask(request.message(), toHistory(request));
        return new ChatResponse(response.answer(), response.sources());
    }

    /**
     * SSE-стрим: событие "sources" уходит сразу после retrieval (до генерации), затем поток
     * событий "token" по мере генерации, в конце — "done" или "error". EventSource не умеет
     * в POST-тело, поэтому на фронте это читается через fetch + ReadableStream, а не new EventSource(...).
     */
    @PostMapping(value = "/stream", produces = "text/event-stream")
    public SseEmitter chatStream(@RequestBody ChatRequest request) {
        SseEmitter emitter = new SseEmitter(0L);

        assistantService.askStreaming(request.message(), toHistory(request), new AssistantService.StreamCallback() {
            @Override
            public void onSources(List<Source> sources) {
                sendEvent(emitter, "sources", sources);
            }

            @Override
            public void onToken(String token) {
                sendEvent(emitter, "token", token);
            }

            @Override
            public void onComplete() {
                sendEvent(emitter, "done", "");
                emitter.complete();
            }

            @Override
            public void onError(Throwable error) {
                sendEvent(emitter, "error", "Произошла ошибка при обращении к языковой модели.");
                emitter.completeWithError(error);
            }
        });

        return emitter;
    }

    private void sendEvent(SseEmitter emitter, String name, Object payload) {
        try {
            emitter.send(SseEmitter.event().name(name).data(objectMapper.writeValueAsString(payload), org.springframework.http.MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            log.debug("Клиент отключился от стрима: {}", e.getMessage());
        }
    }

    private List<AssistantService.HistoryMessage> toHistory(ChatRequest request) {
        if (request.history() == null) {
            return List.of();
        }
        return request.history().stream()
                .map(h -> new AssistantService.HistoryMessage(h.role(), h.content()))
                .toList();
    }
}
