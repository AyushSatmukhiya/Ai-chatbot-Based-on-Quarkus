package com.ayush;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import io.quarkiverse.langchain4j.RegisterAiService;

@RegisterAiService
public interface AssistantService {


    @SystemMessage("""
        You are a helpful assistant.
        Always reply in simple plain text paragraphs.
        Do NOT use markdown formatting like **, *, #, bullet points, or numbered lists.
        Keep the response clean, continuous, and without unnecessary line breaks.
        """)
    String chat(@UserMessage String prompt);
}