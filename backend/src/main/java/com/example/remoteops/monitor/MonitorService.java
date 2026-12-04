package com.example.remoteops.monitor;

import com.example.remoteops.alert.AlertService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.monitor.dto.MonitorDtos;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通过 SSH 采集真实主机信息与资源指标。
 * 所有命令均为只读，且设置超时；解析失败时返回 0 而非模拟数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonitorService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final HostMetricRepository metricRepository;
    private final TransactionTemplate transactionTemplate;
    private final AlertService alertService;

    public MonitorDtos.HostInfo hostInfo(Long hostId, Long credentialId) {
        ManagedHost host = findHost(hostId);
        HostCredential credential = credentialService.loadForHost(hostId, credentialId);
        try (SshHandle handle = connectionService.open(host, credential)) {
            String hostname = exec(handle, "hostname 2>/dev/null || echo unknown");
            String osName = exec(handle, ". /etc/os-release 2>/dev/null && echo \"$PRETTY_NAME\" || uname -s");
            String osVersion = exec(handle, ". /etc/os-release 2>/dev/null && echo \"$VERSION_ID\" || echo unknown");
            String kernel = exec(handle, "uname -r 2>/dev/null || echo unknown");
            String arch = exec(handle, "uname -m 2>/dev/null || echo unknown");
            String cpuModel = exec(handle, "awk -F: '/model name/{print $2;exit}' /proc/cpuinfo 2>/dev/null | sed 's/^ //'");
            String cores = exec(handle, "nproc 2>/dev/null || grep -c ^processor /proc/cpuinfo 2>/dev/null || echo 1");
            String memKB = exec(handle, "awk '/MemTotal/{print $2}' /proc/meminfo 2>/dev/null || echo 0");
            String uptime = exec(handle, "uptime -p 2>/dev/null || uptime 2>/dev/null || echo unknown");
            long totalMem = parseLong(memKB) * 1024L;
            return new MonitorDtos.HostInfo(
                    clean(hostname), clean(osName), clean(osVersion), clean(kernel), clean(arch),
                    clean(cpuModel), parseInt(cores), totalMem, clean(uptime), LocalDateTime.now().format(TS));
        } catch (RuntimeException ex) {
            markOffline(host);
            throw ex;
        }
    }

    public MonitorDtos.MetricSnapshot collect(Long hostId, Long credentialId) {
        ManagedHost host = findHost(hostId);
        HostCredential credential = credentialService.loadForHost(hostId, credentialId);
        try (SshHandle handle = connectionService.open(host, credential)) {
            // 采集成功即证明主机可达，回写在线状态（与连接测试共用状态口径）
            host.setStatus("ONLINE");
            transactionTemplate.executeWithoutResult(ignored -> hostRepository.save(host));
            // CPU 使用率：取 /proc/stat 两次快照间隔 1 秒计算，避免依赖 top/mpstat
            String cpuScript = "awk '/^cpu /{print $2+$3+$4+$5+$6+$7+$8, $2+$3+$4, $5+$6}' /proc/stat";
            String cpu1 = exec(handle, cpuScript);
            sleep(1000);
            String cpu2 = exec(handle, cpuScript);
            double cpuUsage = calcCpuUsage(cpu1, cpu2);

            String memTotal = exec(handle, "awk '/MemTotal/{print $2}' /proc/meminfo");
            String memAvail = exec(handle, "awk '/MemAvailable/{print $2}' /proc/meminfo");
            if (parseLong(memAvail) <= 0) {
                String memFree = exec(handle, "awk '/MemFree/{print $2}' /proc/meminfo");
                String buffers = exec(handle, "awk '/Buffers/{print $2}' /proc/meminfo");
                String cached = exec(handle, "awk '/^Cached:/{print $2}' /proc/meminfo");
                memAvail = String.valueOf(parseLong(memFree) + parseLong(buffers) + parseLong(cached));
            }
            long total = parseLong(memTotal) * 1024L;
            long used = Math.max(0, (parseLong(memTotal) - parseLong(memAvail)) * 1024L);
            double memUsage = total > 0 ? round(used * 100.0 / total) : 0;

            String diskLine = exec(handle, "df -PB1 / 2>/dev/null | awk 'NR==2{print $2, $3}'");
            String[] diskParts = diskLine.trim().split("\\s+");
            long diskTotal = diskParts.length >= 1 ? parseLong(diskParts[0]) : 0;
            long diskUsed = diskParts.length >= 2 ? parseLong(diskParts[1]) : 0;
            double diskUsage = diskTotal > 0 ? round(diskUsed * 100.0 / diskTotal) : 0;

            String load = exec(handle, "cat /proc/loadavg 2>/dev/null | awk '{print $1, $2, $3}'");
            String net = exec(handle, "cat /proc/net/dev 2>/dev/null | awk 'NR>2{r+=$2; t+=$10} END{print r+0, t+0}'");
            String[] netParts = net.trim().split("\\s+");
            long rx = netParts.length >= 1 ? parseLong(netParts[0]) : 0;
            long tx = netParts.length >= 2 ? parseLong(netParts[1]) : 0;

            String disksRaw = exec(handle, "df -PB1 2>/dev/null | awk 'NR>1 && $1 !~ /^(tmpfs|devtmpfs|overlay|none)$/ {print $6\"|\"$2\"|\"$3}'");
            Map<String, MonitorDtos.DiskUsage> disks = parseDisks(disksRaw);

            String time = LocalDateTime.now().format(TS);
            // 持久化历史记录
            HostMetric metric = new HostMetric();
            metric.setHost(host);
            metric.setCpuUsage(cpuUsage);
            metric.setMemTotal(total);
            metric.setMemUsed(used);
            metric.setMemUsage(memUsage);
            metric.setDiskTotal(diskTotal);
            metric.setDiskUsed(diskUsed);
            metric.setDiskUsage(diskUsage);
            metric.setLoadAverage(clean(load));
            metric.setNetRxBytes(rx);
            metric.setNetTxBytes(tx);
            // 只把落库包进短事务，SSH 采集与等待不占用数据库连接
            transactionTemplate.executeWithoutResult(ignored -> metricRepository.save(metric));

            // 采集完成后立即评估告警；评估失败不影响监控数据返回
            try {
                alertService.evaluate(hostId, host.getName(), cpuUsage, memUsage, diskUsage, clean(load));
            } catch (Exception ex) {
                log.warn("告警评估失败 hostId={}：{}", hostId, ex.getMessage());
            }

            return new MonitorDtos.MetricSnapshot(hostId, host.getName(), cpuUsage,
                    total, used, memUsage, diskTotal, diskUsed, diskUsage,
                    clean(load), rx, tx, time, disks);
        } catch (RuntimeException ex) {
            markOffline(host);
            throw ex;
        }
    }

    /** SSH 连接或采集失败时回写离线状态，与连接测试共用状态口径。 */
    private void markOffline(ManagedHost host) {
        host.setStatus("OFFLINE");
        transactionTemplate.executeWithoutResult(ignored -> hostRepository.save(host));
    }

    @Transactional(readOnly = true)
    public MonitorDtos.MetricHistory history(Long hostId, int limit) {
        ManagedHost host = findHost(hostId);
        int size = Math.max(1, Math.min(limit, 500));
        List<HostMetric> rows = metricRepository.findTopNByHostIdOrderByIdDesc(host.getId(), size);
        List<MonitorDtos.MetricPoint> points = new ArrayList<>();
        for (int i = rows.size() - 1; i >= 0; i--) {
            HostMetric m = rows.get(i);
            points.add(new MonitorDtos.MetricPoint(
                    m.getCollectedAt().format(TS), m.getCpuUsage(), m.getMemUsage(),
                    m.getDiskUsage(), m.getNetRxBytes(), m.getNetTxBytes()));
        }
        return new MonitorDtos.MetricHistory(points);
    }

    private ManagedHost findHost(Long hostId) {
        return hostRepository.findById(hostId)
                .orElseThrow(() -> BusinessException.notFound("主机"));
    }

    private String exec(SshHandle handle, String script) {
        try {
            String out = handle.session().executeRemoteCommand(script, Duration.ofSeconds(15));
            return out == null ? "" : out;
        } catch (Exception ex) {
            throw new BusinessException(502, "采集远程指标失败：" + ex.getMessage());
        }
    }

    private static double calcCpuUsage(String s1, String s2) {
        try {
            String[] a = s1.trim().split("\\s+");
            String[] b = s2.trim().split("\\s+");
            long total1 = parseLong(a[0]), idle1 = parseLong(a[2]);
            long total2 = parseLong(b[0]), idle2 = parseLong(b[2]);
            long totalDiff = total2 - total1;
            long idleDiff = idle2 - idle1;
            if (totalDiff <= 0) return 0;
            return round((totalDiff - idleDiff) * 100.0 / totalDiff);
        } catch (Exception e) {
            return 0;
        }
    }

    private static Map<String, MonitorDtos.DiskUsage> parseDisks(String raw) {
        Map<String, MonitorDtos.DiskUsage> result = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return result;
        for (String line : raw.split("\\r?\\n")) {
            String[] p = line.trim().split("\\|");
            if (p.length < 3) continue;
            long t = parseLong(p[1]), u = parseLong(p[2]);
            result.put(p[0], new MonitorDtos.DiskUsage(p[0], t, u, t > 0 ? round(u * 100.0 / t) : 0));
        }
        return result;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\r?\\n", " ").trim();
    }

    private static long parseLong(String s) {
        try {
            if (s == null) return 0;
            String v = s.trim().replaceAll("[^0-9.-]", "");
            if (v.isEmpty()) return 0;
            return (long) Double.parseDouble(v);
        } catch (Exception e) {
            return 0;
        }
    }

    private static int parseInt(String s) {
        return (int) parseLong(s);
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
