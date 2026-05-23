package com.example.wiki.api;

import com.example.wiki.api.dto.ChatRequest;
import com.example.wiki.api.dto.ChatResponse;
import com.example.wiki.consult.AssistantService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final AssistantService assistantService;

    public ChatController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @PostMapping
    public ChatResponse chat(@RequestBody ChatRequest request) {
        List<AssistantService.HistoryMessage> history = List.of();
        if (request.history() != null) {
            history = request.history().stream()
                    .map(h -> new AssistantService.HistoryMessage(h.role(), h.content()))
                    .toList();
        }
        AssistantService.ChatResponse response = assistantService.ask(request.message(), history);
        return new ChatResponse(response.answer(), response.sources());
    }
}
