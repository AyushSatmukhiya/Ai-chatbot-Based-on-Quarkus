package com.ayush;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "chat_sessions")
public class ChatSession {

    @Id
    @Column(name = "session_id", nullable = false, unique = true)
    public String sessionId;

    @Column(name = "user_id", nullable = false)
    public Long userId;

    @Column(nullable = false)
    public String username;

    @Column(name = "started_at", nullable = false)
    public LocalDateTime startedAt;

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("askedAt ASC")
    public List<ChatMessage> messages = new ArrayList<>();
}