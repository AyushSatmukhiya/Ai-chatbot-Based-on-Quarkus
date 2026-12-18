package com.ayush;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "chat_messages")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = false)
    public ChatSession session;

    @Column(columnDefinition = "TEXT", nullable = false)
    public String question;

    @Column(columnDefinition = "TEXT", nullable = false)
    public String assumedAnswer;

    public int scoreOutOf10;

    @Column(columnDefinition = "TEXT")
    public String feedback;

    @Column(columnDefinition = "TEXT")
    public String expectedResult;

    @Column(nullable = false)
    public int questionNumber;

    @Column(name = "asked_at", nullable = false)
    public LocalDateTime askedAt;

    @PrePersist
    public void onCreate() {
        this.askedAt = LocalDateTime.now();
    }
}