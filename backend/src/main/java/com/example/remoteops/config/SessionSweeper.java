package com.example.remoteops.config;

import com.example.remoteops.session.SessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Closes SSH sessions that have been idle beyond the configured timeout. */
@Component
@EnableScheduling
@RequiredArgsConstructor
public class SessionSweeper {

    private final SessionService sessionService;

    @Value("${security.ssh.session-idle-timeout-ms}")
    private long idleTimeoutMs;

    @Scheduled(fixedDelayString = "${security.ssh.sweep-interval-ms:60000}")
    public void sweep() {
        sessionService.sweepIdle(idleTimeoutMs);
    }
}
