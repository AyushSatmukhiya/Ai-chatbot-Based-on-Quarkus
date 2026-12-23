package com.ayush;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;

@ApplicationScoped
public class ChatMemoryConfig {

    @Inject
    ChatSessionRepository sessionRepository;

    private final Map<Object, ChatMemory> memories = new ConcurrentHashMap<>();

    @Produces
    @ApplicationScoped
    public ChatMemoryProvider chatMemoryProvider() {
        return memoryId -> memories.computeIfAbsent(memoryId, id -> {
            ChatMemory memory = MessageWindowChatMemory.withMaxMessages(12);

            // DB se purane session ke last 6 Q&A pairs preload karo
            ChatSession session = sessionRepository.findById(String.valueOf(id));
            if (session != null && session.messages != null && !session.messages.isEmpty()) {
                List<ChatMessage> existing = session.messages;
                int start = Math.max(0, existing.size() - 6);
                for (int i = start; i < existing.size(); i++) {
                    ChatMessage msg = existing.get(i);
                    memory.add(UserMessage.from(
                        "Current Question: " + msg.question +
                        "\nCandidate's Assumed Answer: " + msg.assumedAnswer
                    ));
                    // AI ka purana response JSON format me daal rahe hain
                    String prevAiJson = String.format(
                        "{\"scoreOutOf10\":%d,\"feedback\":\"%s\",\"expectedResult\":\"%s\"}",
                        msg.scoreOutOf10,
                        escapeJson(msg.feedback),
                        escapeJson(msg.expectedResult)
                    );
                    memory.add(AiMessage.from(prevAiJson));
                }
            }
            return memory;
        });
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}