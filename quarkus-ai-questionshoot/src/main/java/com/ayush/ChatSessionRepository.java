package com.ayush;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;

@ApplicationScoped
public class ChatSessionRepository implements PanacheRepositoryBase<ChatSession, String> {

    public List<ChatSession> findAllByUserNewestFirst(Long userId) {
        return list("userId", Sort.descending("startedAt"), userId);
    }

    public ChatSession findBySessionIdAndUser(String sessionId, Long userId) {
        return find("sessionId = ?1 and userId = ?2", sessionId, userId).firstResult();
    }
}