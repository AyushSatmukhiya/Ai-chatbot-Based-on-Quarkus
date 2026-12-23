package com.ayush;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

@ApplicationScoped
public class ChatMemoryConfig {

    private final Map<Object, ChatMemory> memories = new ConcurrentHashMap<>();

    @Produces
    @ApplicationScoped
    public ChatMemoryProvider chatMemoryProvider() {
        return memoryId -> memories.computeIfAbsent(
                memoryId,
                id -> MessageWindowChatMemory.withMaxMessages(12)
        );
    }
}