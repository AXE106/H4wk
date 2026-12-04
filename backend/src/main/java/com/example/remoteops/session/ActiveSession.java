package com.example.remoteops.session;

import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import org.apache.sshd.client.channel.ChannelShell;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;

/** Runtime state of one interactive SSH session. */
public final class ActiveSession {

    private final String uuid;
    private final SshHandle handle;
    private final ChannelShell channel;
    private final String owner;
    private final String hostName;
    private final AtomicLong lastActive = new AtomicLong(System.currentTimeMillis());
    private volatile int columns = 80;
    private volatile int rows = 24;

    public ActiveSession(String uuid, SshHandle handle, ChannelShell channel, String owner, String hostName) {
        this.uuid = uuid;
        this.handle = handle;
        this.channel = channel;
        this.owner = owner;
        this.hostName = hostName;
    }

    public String uuid() {
        return uuid;
    }

    public SshHandle handle() {
        return handle;
    }

    public ChannelShell channel() {
        return channel;
    }

    public String owner() {
        return owner;
    }

    public String hostName() {
        return hostName;
    }

    public void touch() {
        lastActive.set(System.currentTimeMillis());
    }

    public long lastActiveEpochMs() {
        return lastActive.get();
    }

    public LocalDateTime lastActiveAt() {
        return LocalDateTime.ofInstant(
                Instant.ofEpochMilli(lastActive.get()), ZoneId.systemDefault());
    }

    /** PTY size is fixed at channel creation; store latest client size for diagnostics. */
    public void resize(int columns, int rows) {
        this.columns = columns;
        this.rows = rows;
    }

    public int columns() {
        return columns;
    }

    public int rows() {
        return rows;
    }

    public void close() {
        try {
            channel.close(true);
        } catch (Exception ignored) {
            // best effort
        }
        handle.close();
    }
}
