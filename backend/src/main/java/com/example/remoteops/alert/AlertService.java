package com.example.remoteops.alert;

import com.example.remoteops.alert.dto.AlertDtos;
import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 告警规则与事件服务。
 *
 * 评估逻辑在每次采集指标后调用：命中阈值的规则激活事件，未命中时自动恢复；
 * 同一规则 + 主机只保留一条活动事件，避免重复告警占满列表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertService {

    private static final Set<String> METRICS = Set.of("CPU", "MEMORY", "DISK", "LOAD");
    private static final Set<String> COMPARATORS = Set.of("GT", "GE", "LT", "LE");
    private static final Set<String> LEVELS = Set.of("INFO", "WARNING", "CRITICAL");
    private static final List<String> ACTIVE_STATUSES = List.of("FIRING", "ACKNOWLEDGED");

    private final AlertRuleRepository ruleRepository;
    private final AlertEventRepository eventRepository;
    private final HostRepository hostRepository;
    private final AuditService auditService;

    // ---------------- 规则 ----------------

    @Transactional(readOnly = true)
    public List<AlertDtos.RuleView> listRules() {
        List<AlertRule> rules = ruleRepository.findAllByOrderByIdAsc();
        Map<Long, String> hostNames = hostNames(rules.stream().map(AlertRule::getHostId).distinct().toList());
        return rules.stream().map(rule -> toRuleView(rule, hostNames)).toList();
    }

    @Transactional
    public AlertDtos.RuleView createRule(AlertDtos.RuleRequest request, String actor) {
        validate(request, null);
        AlertRule rule = new AlertRule();
        apply(rule, request);
        rule.setCreatedBy(actor);
        ruleRepository.save(rule);
        auditService.recordAs(actor, "ALERT_RULE_CREATE", "alert_rule", "创建告警规则：" + rule.getName());
        return toRuleView(rule, hostNames(rule.getHostId() == null ? List.of() : List.of(rule.getHostId())));
    }

    @Transactional
    public AlertDtos.RuleView updateRule(Long id, AlertDtos.RuleRequest request, String actor) {
        AlertRule rule = requireRule(id);
        validate(request, id);
        boolean wasEnabled = Boolean.TRUE.equals(rule.getEnabled());
        apply(rule, request);
        if (wasEnabled && !Boolean.TRUE.equals(rule.getEnabled())) {
            resolveActiveEvents(rule, "disabled", LocalDateTime.now());
        }
        ruleRepository.save(rule);
        auditService.recordAs(actor, "ALERT_RULE_UPDATE", "alert_rule", "更新告警规则：" + rule.getName());
        return toRuleView(rule, hostNames(rule.getHostId() == null ? List.of() : List.of(rule.getHostId())));
    }

    @Transactional
    public void deleteRule(Long id, String actor) {
        AlertRule rule = requireRule(id);
        resolveActiveEvents(rule, "rule-deleted", LocalDateTime.now());
        ruleRepository.delete(rule);
        auditService.recordAs(actor, "ALERT_RULE_DELETE", "alert_rule", "删除告警规则：" + rule.getName());
    }

    // ---------------- 事件 ----------------

    @Transactional(readOnly = true)
    public PageResponse<AlertDtos.EventView> listEvents(String status, String level, String keyword,
                                                        int page, int size) {
        Page<AlertEvent> result = eventRepository.search(blankToNull(status), blankToNull(level),
                blankToNull(keyword), PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 200)),
                        Sort.by(Sort.Direction.DESC, "triggeredAt").and(Sort.by(Sort.Direction.DESC, "id"))));
        return PageResponse.from(result.map(this::toEventView));
    }

    @Transactional(readOnly = true)
    public AlertDtos.Summary summary() {
        Map<String, Long> byLevel = new HashMap<>();
        for (AlertEventRepository.LevelCount row : eventRepository.countGroupByLevel(ACTIVE_STATUSES)) {
            byLevel.put(row.getLevel(), row.getTotal());
        }
        long active = byLevel.values().stream().mapToLong(Long::longValue).sum();
        long firingCount = eventRepository.countByStatusIn(List.of("FIRING"));
        long acknowledged = eventRepository.countByStatusIn(List.of("ACKNOWLEDGED"));
        return new AlertDtos.Summary(active,
                byLevel.getOrDefault("CRITICAL", 0L),
                byLevel.getOrDefault("WARNING", 0L),
                byLevel.getOrDefault("INFO", 0L),
                firingCount, acknowledged,
                ruleRepository.count(), ruleRepository.countByEnabledTrue(),
                eventRepository.findTop5ByStatusInOrderByTriggeredAtDesc(ACTIVE_STATUSES)
                        .stream().map(this::toEventView).toList());
    }

    @Transactional
    public AlertDtos.EventView acknowledge(Long eventId, String actor) {
        AlertEvent event = requireEvent(eventId);
        if (!"FIRING".equals(event.getStatus())) {
            throw new BusinessException(409, "只有触发中的告警可以确认");
        }
        event.setStatus("ACKNOWLEDGED");
        event.setAcknowledgedAt(LocalDateTime.now());
        event.setAcknowledgedBy(actor);
        eventRepository.save(event);
        auditService.recordAs(actor, "ALERT_ACK", "alert_event",
                "确认告警：" + event.getMessage());
        return toEventView(event);
    }

    @Transactional
    public AlertDtos.EventView resolve(Long eventId, String actor) {
        AlertEvent event = requireEvent(eventId);
        if (!ACTIVE_STATUSES.contains(event.getStatus())) {
            throw new BusinessException(409, "该告警已恢复");
        }
        event.setStatus("RESOLVED");
        event.setResolvedAt(LocalDateTime.now());
        event.setResolvedBy(actor);
        eventRepository.save(event);
        auditService.recordAs(actor, "ALERT_RESOLVE", "alert_event",
                "手动恢复告警：" + event.getMessage());
        return toEventView(event);
    }

    /**
     * 主机删除前自动恢复其活动告警。`alert_rule.host_id` 由数据库级联删除，
     * 但 `alert_event` 刻意无外键，必须在此显式收尾，避免活动告警永久残留。
     */
    @Transactional
    public void resolveForHost(Long hostId, String actor) {
        LocalDateTime now = LocalDateTime.now();
        eventRepository.findByHostIdAndStatusIn(hostId, ACTIVE_STATUSES)
                .forEach(event -> resolveInternal(event, actor, now));
    }

    // ---------------- 评估 ----------------

    /** 采集完成后按规则评估，异常只记录日志，绝不影响监控采集。 */
    @Transactional
    public void evaluate(Long hostId, String hostName, Double cpuUsage, Double memUsage,
                         Double diskUsage, String loadAverage) {
        List<AlertRule> rules = ruleRepository.findByEnabledTrueOrderByIdAsc();
        if (rules.isEmpty()) return;
        LocalDateTime now = LocalDateTime.now();
        for (AlertRule rule : rules) {
            if (rule.getHostId() != null && !rule.getHostId().equals(hostId)) continue;
            Double actual = metricValue(rule.getMetric(), cpuUsage, memUsage, diskUsage, loadAverage);
            if (actual == null) continue;
            boolean breached = compare(actual, rule.getComparator(), rule.getThreshold());
            List<AlertEvent> active = eventRepository.findByRuleIdAndHostIdAndStatusIn(
                    rule.getId(), hostId, ACTIVE_STATUSES);
            if (!breached) {
                active.forEach(event -> resolveInternal(event, "auto", now));
                continue;
            }
            if (!active.isEmpty()) {
                AlertEvent event = active.get(0);
                event.setActualValue(actual);
                event.setMessage(buildMessage(rule, actual));
                event.setLastSeenAt(now);
                eventRepository.save(event);
                for (int i = 1; i < active.size(); i++) resolveInternal(active.get(i), "auto", now);
                continue;
            }
            if (withinSilenceWindow(rule, hostId, now)) continue;
            AlertEvent event = new AlertEvent();
            event.setRuleId(rule.getId());
            event.setRuleName(rule.getName());
            event.setHostId(hostId);
            event.setHostName(hostName);
            event.setMetric(rule.getMetric());
            event.setComparator(rule.getComparator());
            event.setThreshold(rule.getThreshold());
            event.setActualValue(actual);
            event.setLevel(rule.getLevel());
            event.setMessage(buildMessage(rule, actual));
            event.setStatus("FIRING");
            event.setTriggeredAt(now);
            event.setLastSeenAt(now);
            eventRepository.save(event);
            log.info("告警触发：{} @ {} = {}", rule.getName(), hostName, actual);
        }
    }

    private boolean withinSilenceWindow(AlertRule rule, Long hostId, LocalDateTime now) {
        int minutes = rule.getSilenceMinutes() == null ? 0 : Math.max(0, rule.getSilenceMinutes());
        if (minutes == 0) return false;
        return eventRepository.findFirstByRuleIdAndHostIdOrderByTriggeredAtDesc(rule.getId(), hostId)
                .map(last -> last.getTriggeredAt() != null
                        && last.getTriggeredAt().isAfter(now.minusMinutes(minutes)))
                .orElse(false);
    }

    private void resolveInternal(AlertEvent event, String actor, LocalDateTime now) {
        event.setStatus("RESOLVED");
        event.setResolvedAt(now);
        event.setResolvedBy(actor);
        eventRepository.save(event);
    }

    private void resolveActiveEvents(AlertRule rule, String actor, LocalDateTime now) {
        for (AlertEvent event : eventRepository.findByRuleIdAndStatusIn(rule.getId(), ACTIVE_STATUSES)) {
            resolveInternal(event, actor, now);
        }
    }

    private static Double metricValue(String metric, Double cpu, Double mem, Double disk, String load) {
        return switch (metric) {
            case "CPU" -> cpu;
            case "MEMORY" -> mem;
            case "DISK" -> disk;
            case "LOAD" -> parseLoad(load);
            default -> null;
        };
    }

    private static Double parseLoad(String loadAverage) {
        if (loadAverage == null || loadAverage.isBlank()) return null;
        String first = loadAverage.trim().split("\\s+")[0];
        try {
            return Double.parseDouble(first);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean compare(double actual, String comparator, double threshold) {
        return switch (comparator) {
            case "GE" -> actual >= threshold;
            case "LT" -> actual < threshold;
            case "LE" -> actual <= threshold;
            default -> actual > threshold;
        };
    }

    private static String buildMessage(AlertRule rule, double actual) {
        String metric = metricLabel(rule.getMetric());
        String op = comparatorLabel(rule.getComparator());
        String unit = "LOAD".equals(rule.getMetric()) ? "" : "%";
        return String.format("%s %s %s%s，当前 %.2f%s",
                metric, op, format(rule.getThreshold()), unit, actual, unit);
    }

    static String metricLabel(String metric) {
        return switch (metric) {
            case "CPU" -> "CPU 使用率";
            case "MEMORY" -> "内存使用率";
            case "DISK" -> "磁盘使用率";
            case "LOAD" -> "系统负载";
            default -> metric;
        };
    }

    static String comparatorLabel(String comparator) {
        return switch (comparator) {
            case "GE" -> "大于等于";
            case "LT" -> "小于";
            case "LE" -> "小于等于";
            default -> "大于";
        };
    }

    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format("%.2f", value);
    }

    // ---------------- 内部工具 ----------------

    private void validate(AlertDtos.RuleRequest request, Long currentId) {
        if (!METRICS.contains(request.metric())) {
            throw new BusinessException(400, "指标必须是 CPU、MEMORY、DISK 或 LOAD");
        }
        if (!COMPARATORS.contains(request.comparator())) {
            throw new BusinessException(400, "比较方式无效");
        }
        if (!LEVELS.contains(request.level())) {
            throw new BusinessException(400, "告警级别无效");
        }
        if (request.threshold() < 0 || request.threshold() > 1_000_000) {
            throw new BusinessException(400, "阈值必须在 0 到 1000000 之间");
        }
        if (request.silenceMinutes() != null && (request.silenceMinutes() < 0 || request.silenceMinutes() > 1440)) {
            throw new BusinessException(400, "静默时长必须在 0 到 1440 分钟之间");
        }
        if (request.hostId() != null && !hostRepository.existsById(request.hostId())) {
            throw new BusinessException(404, "目标主机不存在");
        }
        ruleRepository.findByName(request.name().trim()).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new BusinessException(409, "规则名称已存在");
            }
        });
    }

    private static void apply(AlertRule rule, AlertDtos.RuleRequest request) {
        rule.setName(request.name().trim());
        rule.setHostId(request.hostId());
        rule.setMetric(request.metric());
        rule.setComparator(request.comparator());
        rule.setThreshold(request.threshold());
        rule.setLevel(request.level());
        rule.setEnabled(request.enabled() == null || request.enabled());
        rule.setSilenceMinutes(request.silenceMinutes() == null ? 30 : request.silenceMinutes());
        rule.setDescription(trimToNull(request.description()));
    }

    private AlertRule requireRule(Long id) {
        return ruleRepository.findById(id).orElseThrow(() -> BusinessException.notFound("告警规则"));
    }

    private AlertEvent requireEvent(Long id) {
        return eventRepository.findById(id).orElseThrow(() -> BusinessException.notFound("告警事件"));
    }

    private Map<Long, String> hostNames(List<Long> hostIds) {
        List<Long> ids = hostIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        for (ManagedHost host : hostRepository.findAllById(ids)) {
            result.put(host.getId(), host.getName());
        }
        return result;
    }

    private AlertDtos.RuleView toRuleView(AlertRule rule, Map<Long, String> hostNames) {
        return new AlertDtos.RuleView(rule.getId(), rule.getName(), rule.getHostId(),
                rule.getHostId() == null ? "全部主机" : hostNames.get(rule.getHostId()),
                rule.getMetric(), rule.getComparator(), rule.getThreshold(), rule.getLevel(),
                Boolean.TRUE.equals(rule.getEnabled()), rule.getSilenceMinutes(), rule.getDescription(),
                rule.getCreatedBy(), rule.getCreatedAt(), rule.getUpdatedAt());
    }

    private AlertDtos.EventView toEventView(AlertEvent event) {
        return new AlertDtos.EventView(event.getId(), event.getRuleId(), event.getRuleName(),
                event.getHostId(), event.getHostName(), event.getMetric(), event.getComparator(),
                event.getThreshold(), event.getActualValue(), event.getLevel(), event.getMessage(),
                event.getStatus(), event.getTriggeredAt(), event.getLastSeenAt(),
                event.getAcknowledgedAt(), event.getAcknowledgedBy(),
                event.getResolvedAt(), event.getResolvedBy());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
