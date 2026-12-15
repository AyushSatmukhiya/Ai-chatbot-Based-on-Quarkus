package com.ayush;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.util.List;

@ApplicationScoped
public class ChatHistoryRepository implements PanacheRepository<ChatHistory> {

    @Transactional
    public ChatHistory saveChat(Long userId, String question, String answer) {
        ChatHistory chat = new ChatHistory();
        chat.userId = userId;
        chat.question = question;
        chat.answer = answer;
        persist(chat);
        return chat;
    }

    public List<ChatHistory> findAllByUserNewestFirst(Long userId) {
        return list("userId", Sort.descending("id"), userId);
    }

    public ChatHistory findByIdAndUser(Long id, Long userId) {
        return find("id = ?1 and userId = ?2", id, userId).firstResult();
    }

    public boolean deleteByIdAndUser(Long id, Long userId) {
        return delete("id = ?1 and userId = ?2", id, userId) > 0;
    }

    public long deleteAllByUser(Long userId) {
        return delete("userId", userId);
    }
}