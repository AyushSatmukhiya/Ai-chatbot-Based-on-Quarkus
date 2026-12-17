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
        Respond ONLY with valid JSON containing these exact three fields:
        {
          "scoreOutOf10": 7,
          "feedback": "2-3 sentences: mention the plus point first, then what was missing so marks were deducted.",
          "expectedResult": "2-3 concise sentences giving the ideal complete answer."
        }
        Keep each field short so the JSON finishes completely with closing braces.
        """)
    @UserMessage("""
        Question: {{question}}
        Candidate's Assumed Answer: {{assumedAnswer}}
        """)
    EvaluationResult evaluate(
            @V("question") String question,
            @V("assumedAnswer") String assumedAnswer
    );
}