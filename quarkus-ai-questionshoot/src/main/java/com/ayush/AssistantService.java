package com.ayush;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import io.quarkiverse.langchain4j.RegisterAiService;

@RegisterAiService
public interface AssistantService {

    record EvaluationResult(
            Integer scoreOutOf10,
            String feedback,
            String expectedResult
    ) {}

    @SystemMessage("""
        You are a technical interviewer evaluating a candidate's answer.
        Rules:
        - Output strictly valid JSON with only these 3 keys: scoreOutOf10 (integer 0 to 10), feedback (string), expectedResult (string).
        - Write actual technical content in feedback and expectedResult. Never repeat instructions.
        - Always use the "Previous Conversation" provided below to resolve any pronouns or follow-up references like "this gateway", "this tower", "it", "that", or "who built this".
        - In feedback: first say what is correct, then mention what is missing or could be better.
        - In expectedResult: write the ideal short technical answer to the question.
        """)
    @UserMessage("""
        Previous Conversation:
        {{history}}

        Current Question: {{question}}
        Candidate's Assumed Answer: {{assumedAnswer}}
        """)
    EvaluationResult evaluate(
            @V("history") String history,
            @V("question") String question,
            @V("assumedAnswer") String assumedAnswer
    );
}