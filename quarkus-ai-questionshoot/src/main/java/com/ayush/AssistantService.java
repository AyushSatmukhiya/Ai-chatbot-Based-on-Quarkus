package com.ayush;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import io.quarkiverse.langchain4j.RegisterAiService;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
@RegisterAiService(chatMemoryProviderSupplier = RegisterAiService.BeanChatMemoryProviderSupplier.class)
public interface AssistantService {

    @SystemMessage("""
        You are a technical interviewer evaluating a candidate's answer.
        Rules:
        - Output strictly valid JSON with only these 3 keys: scoreOutOf10 (integer 0 to 10), feedback (string), expectedResult (string).
        - Do not include markdown formatting like ```json or any extra text outside the JSON.
        - Write actual factual content in feedback and expectedResult. Never repeat instructions.
        - Use previous conversation messages to resolve any pronouns or references like "this", "it", "that", "ye kab the", or "who built this monument".
        - Do NOT copy the previous answer. Always evaluate and answer the Current Question only.
        - In feedback: first say what is correct, then mention what is missing or could be better.
        - In expectedResult: write the ideal short factual answer to the Current Question.
        """)
    @UserMessage("""
        Current Question: {{question}}
        Candidate's Assumed Answer: {{assumedAnswer}}
        """)
    String evaluate(
        @MemoryId String sessionId,
        @V("question") String question,
        @V("assumedAnswer") String assumedAnswer
    );

    record EvaluationResult(
        Integer scoreOutOf10,
        String feedback,
        String expectedResult
    ) {}
}