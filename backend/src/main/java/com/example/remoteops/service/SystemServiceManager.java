package com.example.remoteops.service;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.service.dto.ServiceDtos;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 系统服务查询与受控启停。服务名经过白名单正则校验，
 * 仅允许字母数字、点、下划线、短横线和 @ 符号，防止命令注入。
 */
@Service
@RequiredArgsConstructor
public class SystemServiceManager {

    private static final Pattern SAFE_SERVICE = Pattern.compile("^[A-Za-z0-9._@-]{1,128}$");

    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final AuditService auditService;

    public ServiceDtos.ServiceList list(Long hostId, Long credentialId, boolean all) {
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            // systemctl 的 --no-pager --all 输出固定列：UNIT LOAD ACTIVE SUB DESCRIPTION
            String raw = exec(handle, "systemctl --no-pager --all list-units --type=service " +
                    (all ? "" : "--state=running ") + "2>/dev/null || echo ''");
            List<ServiceDtos.ServiceInfo> list = new ArrayList<>();
            for (String line : raw.split("\\r?\\n")) {
                String[] p = line.trim().split("\\s+", 5);
                if (p.length < 4 || !p[0].endsWith(".service")) continue;
                list.add(new ServiceDtos.ServiceInfo(
                        p[0], p[1], p[2], p[3], p.length >= 5 ? p[4] : ""));
            }
            return new ServiceDtos.ServiceList(list, host.getName(), list.size());
        }
    }

    public ServiceDtos.ServiceActionResult action(Long hostId, Long credentialId, String service, String action) {
        String name = service == null ? "" : service.trim();
        if (!SAFE_SERVICE.matcher(name).matches()) {
            throw new BusinessException(400, "服务名称不合法");
        }
        String act = switch (action == null ? "" : action.toLowerCase()) {
            case "start", "stop", "restart" -> action.toLowerCase();
            default -> throw new BusinessException(400, "不支持的服务操作，仅允许 start/stop/restart");
        };
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            String out = exec(handle, "systemctl " + act + " " + name + " 2>&1; echo __EXIT__:$?");
            boolean success = out.contains("__EXIT__:0");
            String message = success
                    ? "服务 " + name + " 已" + actionLabel(act)
                    : "服务 " + name + " 操作失败：" + cleanError(out);
            auditService.record("SERVICE_ACTION", "managed_host", "服务 " + name + " " + act + " 于 " + host.getName());
            return new ServiceDtos.ServiceActionResult(success, message, name, act);
        }
    }

    private ManagedHost findHost(Long hostId) {
        return hostRepository.findById(hostId).orElseThrow(() -> BusinessException.notFound("主机"));
    }

    private String exec(SshHandle handle, String script) {
        try {
            String out = handle.session().executeRemoteCommand(script, Duration.ofSeconds(25));
            return out == null ? "" : out;
        } catch (Exception ex) {
            throw new BusinessException(502, "服务操作失败：" + ex.getMessage());
        }
    }

    private static String actionLabel(String act) {
        return switch (act) {
            case "start" -> "启动";
            case "stop" -> "停止";
            case "restart" -> "重启";
            default -> act;
        };
    }

    private static String cleanError(String out) {
        return out.replace("__EXIT__:0", "").replace("__EXIT__:", "退出码 ")
                .replaceAll("\\r?\\n", " ").trim();
    }
}
