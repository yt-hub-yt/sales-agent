package com.jichi.salesAgent.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.aspectj.weaver.loadtime.definition.Definition;

import java.time.LocalDateTime;

@Data
@Entity
@NoArgsConstructor
@Table(name = "sa_chat_memory")
public class ChatMemoryEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false, unique = true, length = 100)
    private String sessionId;

    @Column(name = "messages", nullable = false, columnDefinition = "LONGTEXT")
    private String messages;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touch(){
        updatedAt = LocalDateTime.now();
    }
}
