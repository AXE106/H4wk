package com.example.remoteops.host;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "managed_host")
public class ManagedHost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(nullable = false, length = 255)
    private String hostname;

    @Column(nullable = false)
    private Integer port = 22;

    @Column(length = 64)
    private String username;

    @Column(name = "auth_type", nullable = false, length = 16)
    private String authType = "PASSWORD";

    @Column(name = "os_type", length = 32)
    private String osType;

    @Column(length = 255)
    private String description;

    @Column(nullable = false, length = 16)
    private String status = "UNKNOWN";

    @Column(length = 255)
    private String tags;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private HostGroup group;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
