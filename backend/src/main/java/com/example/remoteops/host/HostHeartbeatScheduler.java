package com.example.remoteops.host;

import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 主机存活心跳：定期对每个已配置凭据的主机发起一次真实 SSH 连接（TCP + 认证），
 * 成功标记 ONLINE，失败标记 OFFLINE，使主机状态不再依赖人工点击「连接测试」。
 * 未配置凭据的主机保持原状态。探测使用独立有界线程池，不与批量任务抢占资源。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HostHeartbeatScheduler {

    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.heartbeat.enabled:true}")
    private boolean enabled;

    @Value("${app.heartbeat.pool-size:4}")
    private int poolSize;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService workers;

    @PostConstruct
    public void init() {
        workers = Executors.newFixedThreadPool(Math.max(1, poolSize), r -> {
            Thread t = new Thread(r, "host-heartbeat");
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    public void shutdown() {
        if (workers != null) workers.shutdownNow();
    }

    @Scheduled(fixedDelayString = "${app.heartbeat.interval-ms:60000}",
            initialDelayString = "${app.heartbeat.initial-delay-ms:30000}")
    public void probeAll() {
        if (!enabled) return;
        // 上一轮未结束就跳过，避免慢主机导致探测任务堆积
        if (!running.compareAndSet(false, true)) {
            log.debug("上一轮心跳探测尚未完成，跳过本轮");
            return;
        }
        try {
            List<ManagedHost> hosts = hostRepository.findAll();
            if (hosts.isEmpty()) return;
            CountDownLatch latch = new CountDownLatch(hosts.size());
            for (ManagedHost host : hosts) {
                workers.submit(() -> {
                    try {
                        probe(host.getId());
                    } catch (Exception ex) {
                        log.debug("主机 {} 心跳探测异常：{}", host.getName(), ex.getMessage());
                    } finally {
                        latch.countDown();
                    }
                });
            }
            latch.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            running.set(false);
        }
    }

    private void probe(Long hostId) {
        Long credentialId;
        try {
            credentialId = credentialService.defaultCredentialId(hostId);
        } catch (BusinessException ex) {
            // 没有凭据的主机无法探测，保持原状态
            return;
        }
        HostCredential credential = credentialService.loadForHost(hostId, credentialId);
        ManagedHost host = hostRepository.findById(hostId).orElse(null);
        if (host == null) return;

        SshHandle handle = null;
        boolean online = false;
        try {
            handle = connectionService.open(host, credential);
            online = true;
        } catch (Exception ex) {
            log.debug("主机 {} 心跳探测失败：{}", host.getName(), ex.getMessage());
        } finally {
            if (handle != null) handle.close();
        }

        final boolean result = online;
        transactionTemplate.executeWithoutResult(ignored -> {
            ManagedHost current = hostRepository.findById(hostId).orElse(null);
            if (current == null) return;
            String status = result ? "ONLINE" : "OFFLINE";
            if (!status.equals(current.getStatus())) {
                current.setStatus(status);
                hostRepository.save(current);
            }
        });
    }
}
