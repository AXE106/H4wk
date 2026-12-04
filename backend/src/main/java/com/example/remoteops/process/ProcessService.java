package com.example.remoteops.process;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.process.dto.ProcessDtos;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 进程查询与受控终止。终止操作仅允许明确的数字 PID，
 * 通过 kill -TERM 发出常规终止信号，避免任意命令注入。
 */
@Service
@RequiredArgsConstructor
public class ProcessService {

    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final AuditService auditService;

    public ProcessDtos.ProcessList list(Long hostId, Long credentialId, String keyword, int limit) {
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            // 使用 ps 输出固定字段，避免解析表头歧义
            String raw = exec(handle, "ps -eo pid,user,pcpu,pmem,comm --sort=-pcpu 2>/dev/null | head -n " + safeLimit(limit));
            List<ProcessDtos.ProcessInfo> list = new ArrayList<>();
            String kw = keyword == null ? "" : keyword.toLowerCase();
            for (String line : raw.split("\\r?\\n")) {
                String[] p = line.trim().split("\\s+", 5);
                if (p.length < 5 || !p[0].matches("\\d+")) continue;
                String command = p[4];
                if (!kw.isEmpty() && !command.toLowerCase().contains(kw) && !p[1].toLowerCase().contains(kw)) continue;
                list.add(new ProcessDtos.ProcessInfo(
                        Integer.parseInt(p[0]), p[1], parseDouble(p[2]), parseDouble(p[3]), command));
            }
            list.sort(Comparator.comparingDouble(ProcessDtos.ProcessInfo::cpu).reversed());
            return new ProcessDtos.ProcessList(list, host.getName(), list.size());
        }
    }

    public ProcessDtos.ProcessActionResult terminate(Long hostId, Long credentialId, int pid, String signal) {
        if (pid <= 1) {
            throw new BusinessException(400, "无效的进程 PID（不能终止 PID 0 或 1）");
        }
        String sig = "KILL".equalsIgnoreCase(signal) ? "KILL" : "TERM";
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            exec(handle, "kill -" + sig + " " + pid);
            auditService.record("PROCESS_TERMINATE", "managed_host",
                    "终止进程 " + pid + "（信号 " + sig + "）于 " + host.getName());
            return new ProcessDtos.ProcessActionResult(true, "已向进程 " + pid + " 发送 " + sig + " 信号");
        }
    }

    private ManagedHost findHost(Long hostId) {
        return hostRepository.findById(hostId).orElseThrow(() -> BusinessException.notFound("主机"));
    }

    private String exec(SshHandle handle, String script) {
        try {
            String out = handle.session().executeRemoteCommand(script, Duration.ofSeconds(15));
            return out == null ? "" : out;
        } catch (Exception ex) {
            throw new BusinessException(502, "进程操作失败：" + ex.getMessage());
        }
    }

    private static int safeLimit(int limit) {
        return Math.max(1, Math.min(limit, 500));
    }

    private static double parseDouble(String s) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return 0; }
    }
}
