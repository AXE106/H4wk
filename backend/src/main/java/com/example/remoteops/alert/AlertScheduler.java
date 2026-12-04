package com.example.remoteops.alert;

import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.monitor.MonitorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 为启用了告警规则的主机定期采集一次指标，使告警无需人工点击「采集」也能持续生效。
 * 单轮有限流；规则主机与「全部主机」规则都采用游标轮转，保证主机较多时也能逐步覆盖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AlertScheduler {

    private final AlertRuleRepository ruleRepository;
    private final HostRepository hostRepository;
    private final MonitorService monitorService;

    /** 仅主机规则：在规则主机集合上轮转。 */
    private final AtomicInteger ruleCursor = new AtomicInteger();
    /** 存在「全部主机」规则：按页轮转所有主机。 */
    private final AtomicInteger hostPageCursor = new AtomicInteger();

    @Value("${app.alert.auto-collect:true}")
    private boolean autoCollect;

    @Value("${app.alert.max-hosts-per-cycle:10}")
    private int maxHostsPerCycle;

    @Scheduled(fixedDelayString = "${app.alert.collect-interval-ms:120000}",
            initialDelayString = "${app.alert.initial-delay-ms:60000}")
    public void collectForAlerts() {
        if (!autoCollect) return;
        int limit = Math.max(1, maxHostsPerCycle);
        List<Long> targets = ruleRepository.countEnabledGlobalRules() > 0
                ? nextHostPage(limit)
                : rotate(ruleRepository.findEnabledHostIds(), limit);
        for (Long hostId : targets) {
            try {
                monitorService.collect(hostId, null);
            } catch (Exception ex) {
                log.debug("告警自动采集失败 hostId={}：{}", hostId, ex.getMessage());
            }
        }
    }

    private List<Long> nextHostPage(int size) {
        long total = hostRepository.count();
        if (total == 0) return List.of();
        int pages = (int) ((total + size - 1) / size);
        int page = hostPageCursor.getAndUpdate(current -> current + 1 >= pages ? 0 : current + 1);
        return hostRepository.findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id")))
                .map(ManagedHost::getId)
                .getContent();
    }

    private List<Long> rotate(List<Long> hostIds, int size) {
        if (hostIds.isEmpty()) return List.of();
        int start = ruleCursor.getAndUpdate(current -> (current + size) % hostIds.size());
        if (start >= hostIds.size()) start = 0;
        List<Long> result = new ArrayList<>();
        for (int i = 0; i < Math.min(size, hostIds.size()); i++) {
            result.add(hostIds.get((start + i) % hostIds.size()));
        }
        return result;
    }
}
