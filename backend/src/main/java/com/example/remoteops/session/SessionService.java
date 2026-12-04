package com.example.remoteops.session;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.session.dto.SessionDtos;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.future.OpenFuture;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SessionService {

    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final SshSessionRecordRepository recordRepository;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;

    private final Map<String, ActiveSession> active = new ConcurrentHashMap<>();

    /** SSH 建连在事务外完成，只有数据库写入使用独立短事务，避免长事务占用连接池。 */
    public ActiveSession create(SessionDtos.CreateSessionRequest request, String platformUser, String clientIp) {
        ManagedHost host = hostRepository.findById(request.hostId())
                .orElseThrow(() -> BusinessException.notFound("主机"));
        if (request.credentialId() == null) {
            throw new BusinessException(400, "必须指定 SSH 凭据");
        }

        HostCredential credential = credentialService.loadForHost(host.getId(), request.credentialId());
        String uuid = UUID.randomUUID().toString();
        SshHandle handle = null;
        ChannelShell channel = null;
        try {
            handle = connectionService.open(host, credential);
            // 首次成功认证时固定观察到的主机指纹；后续 open() 必须匹配此指纹。
            credentialService.recordSuccessfulConnection(host.getId(), credential.getId(), handle.fingerprint());
            channel = handle.session().createShellChannel();
            channel.setPtyType("xterm-256color");
            channel.setPtyColumns(request.columns() == null ? 120 : request.columns());
            channel.setPtyLines(request.rows() == null ? 32 : request.rows());
            channel.setPtyWidth(800);
            channel.setPtyHeight(400);
            // 输入通过 channel.getInvertedIn() 由 WebSocket 处理器写入；
            // 不能调用 setIn()，否则 MINA 的 pump 线程会读取未连接的管道并关闭通道。
            channel.setRedirectErrorStream(true);

            OpenFuture openFuture = channel.open();
            openFuture.verify(10, TimeUnit.SECONDS);
            if (!openFuture.isOpened()) {
                throw new IOException("无法打开 shell 通道");
            }

            persistRecord(uuid, host.getId(), credential.getId(), platformUser, clientIp,
                    "ACTIVE", null);
            ActiveSession session = new ActiveSession(uuid, handle, channel, platformUser, host.getName());
            // 先落库再放入内存，避免事务失败留下幽灵会话
            active.put(uuid, session);
            auditService.record("SESSION_OPEN", "ssh_session", "打开会话：" + host.getName());
            return session;
        } catch (Exception ex) {
            if (channel != null) {
                try {
                    channel.close(true);
                } catch (Exception ignored) {
                    // best effort
                }
            }
            if (handle != null) {
                handle.close();
            }
            persistRecord(uuid, host.getId(), credential.getId(), platformUser, clientIp,
                    "FAILED", ex.getMessage());
            if (ex instanceof BusinessException businessException) {
                throw businessException;
            }
            throw new BusinessException(502, "无法建立 SSH 会话：" + ex.getMessage());
        }
    }

    private void persistRecord(String uuid, Long hostId, Long credentialId, String platformUser,
                               String clientIp, String status, String errorMessage) {
        transactionTemplate.executeWithoutResult(ignored -> {
            SshSessionRecord record = new SshSessionRecord();
            record.setSessionUuid(uuid);
            record.setHost(hostRepository.getReferenceById(hostId));
            record.setCredentialId(credentialId);
            record.setUsername(platformUser);
            record.setClientIp(clientIp);
            record.setStatus(status);
            if (errorMessage != null) {
                record.setErrorMessage(errorMessage);
                record.setEndedAt(java.time.LocalDateTime.now());
            }
            recordRepository.save(record);
        });
    }

    public ActiveSession get(String uuid) {
        return active.get(uuid);
    }

    public int activeCount() {
        return active.size();
    }

    /** 仪表盘与会话列表使用同一内存态，避免把重启后的 ACTIVE 历史记录计入当前活跃数。 */
    public int activeCount(String platformUser) {
        return (int) active.values().stream()
                .filter(session -> platformUser == null || session.owner().equals(platformUser))
                .count();
    }

    

    public ActiveSession require(String uuid, String platformUser) {
        ActiveSession session = active.get(uuid);
        if (session == null) {
            throw BusinessException.notFound("会话");
        }
        if (!session.owner().equals(platformUser)) {
            throw BusinessException.forbidden("该会话属于其他用户");
        }
        session.touch();
        return session;
    }

    /**
     * Rebuilds the SSH channel for an existing session UUID.
     * A dropped shell leaves the session ACTIVE in memory, so connecting the WebSocket
     * again only attaches to a dead channel. Reopening the channel here makes the
     * terminal "reconnect" button actually restore the session.
     */
    public ActiveSession reconnect(String uuid, String platformUser) {
        ActiveSession current = require(uuid, platformUser);
        // Read the detached record inside a short transaction to avoid lazy-loading issues.
        ReconnectTarget target = transactionTemplate.execute(status -> {
            SshSessionRecord record = recordRepository.findBySessionUuid(uuid)
                    .orElseThrow(() -> BusinessException.notFound("会话"));
            return new ReconnectTarget(record.getHost().getId(), record.getCredentialId());
        });
        if (target == null) {
            throw BusinessException.notFound("会话");
        }
        ManagedHost host = hostRepository.findById(target.hostId())
                .orElseThrow(() -> BusinessException.notFound("主机"));
        HostCredential credential = credentialService.loadForHost(host.getId(), target.credentialId());

        SshHandle handle = connectionService.open(host, credential);
        ChannelShell channel = null;
        try {
            channel = handle.session().createShellChannel();
            channel.setPtyType("xterm-256color");
            channel.setPtyColumns(current.columns());
            channel.setPtyLines(current.rows());
            channel.setPtyWidth(800);
            channel.setPtyHeight(400);
            channel.setRedirectErrorStream(true);
            OpenFuture openFuture = channel.open();
            openFuture.verify(10, TimeUnit.SECONDS);
            if (!openFuture.isOpened()) {
                throw new IOException("无法重新打开 shell 通道");
            }
            credentialService.recordSuccessfulConnection(host.getId(), credential.getId(), handle.fingerprint());
            ActiveSession replacement = new ActiveSession(
                    uuid, handle, channel, current.owner(), current.hostName());
            active.put(uuid, replacement);
            current.close();
            auditService.recordAs(platformUser, "SESSION_RECONNECT", "ssh_session", "重连会话 " + uuid);
            return replacement;
        } catch (Exception ex) {
            if (channel != null) {
                try {
                    channel.close(true);
                } catch (Exception ignored) {
                    // best effort
                }
            }
            handle.close();
            if (ex instanceof BusinessException businessException) {
                throw businessException;
            }
            throw new BusinessException(502, "无法重新连接 SSH 会话：" + ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<SessionDtos.SessionView> listActive(String platformUser) {
        List<ActiveSession> sessions = active.values().stream()
                .filter(s -> platformUser == null || s.owner().equals(platformUser))
                .toList();
        if (sessions.isEmpty()) return List.of();
        // 一次查询取回全部记录，替代逐条 findBySessionUuid 的 N+1 访问
        List<SshSessionRecord> records = recordRepository.findAllBySessionUuidIn(
                sessions.stream().map(ActiveSession::uuid).toList());
        Map<String, SshSessionRecord> byUuid = records.stream()
                .collect(Collectors.toMap(SshSessionRecord::getSessionUuid, Function.identity(), (a, b) -> a));
        return sessions.stream().map(s -> toView(s, byUuid.get(s.uuid()))).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<SessionDtos.SessionView> history(String status, int page, int size) {
        Page<SshSessionRecord> records = recordRepository.search(
                status,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "startedAt")));
        return PageResponse.from(records.map(this::toView));
    }

    public void close(String uuid, String platformUser, boolean forced) {
        ActiveSession session = active.get(uuid);
        if (session == null) {
            return;
        }
        // 先校验归属再原子移除，避免并发窗口内其他请求看到半关闭状态
        if (!forced && !session.owner().equals(platformUser)) {
            throw BusinessException.forbidden("该会话属于其他用户");
        }
        if (!active.remove(uuid, session)) {
            return;
        }
        session.close();
        transactionTemplate.executeWithoutResult(ignored -> {
            SshSessionRecord record = recordRepository.findBySessionUuid(uuid).orElse(null);
            if (record != null) {
                record.setStatus("CLOSED");
                record.setEndedAt(java.time.LocalDateTime.now());
                record.setClosedBy(platformUser);
                recordRepository.save(record);
            }
        });
        auditService.record(forced ? "SESSION_TIMEOUT" : "SESSION_CLOSE", "ssh_session", "关闭会话 " + uuid);
    }

    @PreDestroy
    public void closeAll() {
        active.keySet().forEach(uuid -> close(uuid, "system", true));
    }

    public void sweepIdle(long idleTimeoutMs) {
        long now = System.currentTimeMillis();
        active.values().stream()
                .filter(s -> now - s.lastActiveEpochMs() > idleTimeoutMs)
                .map(ActiveSession::uuid)
                .forEach(uuid -> close(uuid, "system", true));
    }

    private SessionDtos.SessionView toView(ActiveSession session, SshSessionRecord record) {
        return new SessionDtos.SessionView(
                session.uuid(),
                record != null && record.getHost() != null ? record.getHost().getId() : null,
                session.hostName(),
                record != null && record.getHost() != null ? record.getHost().getHostname() : null,
                session.owner(),
                "ACTIVE",
                record != null ? record.getStartedAt() : null,
                session.lastActiveAt(),
                record != null ? record.getEndedAt() : null,
                record != null ? record.getClientIp() : null
        );
    }

    private record ReconnectTarget(Long hostId, Long credentialId) {}

    private SessionDtos.SessionView toView(SshSessionRecord record) {
        return new SessionDtos.SessionView(
                record.getSessionUuid(),
                record.getHost() != null ? record.getHost().getId() : null,
                record.getHost() != null ? record.getHost().getName() : null,
                record.getHost() != null ? record.getHost().getHostname() : null,
                record.getUsername(),
                record.getStatus(),
                record.getStartedAt(),
                record.getEndedAt() != null ? record.getEndedAt() : record.getStartedAt(),
                record.getEndedAt(),
                record.getClientIp()
        );
    }
}
