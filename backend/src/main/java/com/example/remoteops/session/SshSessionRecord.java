package com.example.remoteops.session;

import com.example.remoteops.host.ManagedHost;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ssh_session_record")
public class SshSessionRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_uuid", nullable = false, length = 64, unique = true)
    private String sessionUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "host_id", nullable = false)
    private ManagedHost host;

    @Column(name = "credential_id")
    private Long credentialId;

    @Column(nullable = false, length = 64)
    private String username;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(nullable = false, length = 16)
    private String status = "ACTIVE";

    @Column(name = "started_at", updatable = false)
    private LocalDateTime startedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    @Column(name = "closed_by", length = 64)
    private String closedBy;

    @Column(name = "error_message", length = 255)
    private String errorMessage;

    @PrePersist
    void onCreate() {
        this.startedAt = LocalDateTime.now();
    }
}
