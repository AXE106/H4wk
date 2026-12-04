package com.example.remoteops.module;

import com.example.remoteops.common.BusinessException;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 内置运维模块集合。每个模块实现 OperationModule 接口，
 * 由 OperationModuleRegistry 自动注册。全部为只读低风险模块。
 */
public final class BuiltinModules {

    private BuiltinModules() {}

    /** 主机信息采集模块：原来 6 次 SSH 往返合并为 1 次脚本执行。 */
    @Component
    public static class HostInfoModule implements OperationModule {
        public String code() { return "HOST_INFO"; }
        public String name() { return "主机信息采集"; }
        public String description() { return "采集操作系统、内核、CPU 型号、内存容量与运行时长"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public List<String> parameters() { return List.of(); }

        public Object run(SshHandle handle, Map<String, String> params) {
            String script = String.join("\n",
                    "echo '###HOSTNAME###'", "hostname 2>/dev/null",
                    "echo '###OS###'", ". /etc/os-release 2>/dev/null && echo \"$PRETTY_NAME\" || uname -s",
                    "echo '###KERNEL###'", "uname -r 2>/dev/null",
                    "echo '###CPU###'", "awk -F: '/model name/{print $2;exit}' /proc/cpuinfo 2>/dev/null | sed 's/^ //'",
                    "echo '###CORES###'", "nproc 2>/dev/null || echo 1",
                    "echo '###UPTIME###'", "uptime -p 2>/dev/null || echo unknown");
            String raw = command(handle, script);
            return new HostInfoResult(
                    section(raw, "HOSTNAME"), section(raw, "OS"), section(raw, "KERNEL"),
                    section(raw, "CPU"), section(raw, "CORES"), section(raw, "UPTIME"));
        }

        private static String section(String raw, String marker) {
            if (raw == null) return "";
            String[] parts = raw.split("###" + marker + "###", 2);
            if (parts.length < 2) return "";
            String value = parts[1];
            int next = value.indexOf("###");
            return (next >= 0 ? value.substring(0, next) : value).trim();
        }

        public record HostInfoResult(String hostname, String os, String kernel,
                                     String cpuModel, String cpuCores, String uptime) {}
    }

    /** 磁盘使用情况模块。 */
    @Component
    public static class DiskUsageModule implements OperationModule {
        public String code() { return "DISK_USAGE"; }
        public String name() { return "磁盘使用情况"; }
        public String description() { return "列出各挂载点的容量与使用率"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, "df -hT 2>/dev/null | grep -v tmpfs");
        }
    }

    /** 网络连接概览模块。 */
    @Component
    public static class NetworkOverviewModule implements OperationModule {
        public String code() { return "NETWORK_OVERVIEW"; }
        public String name() { return "网络连接概览"; }
        public String description() { return "显示监听端口与 established 连接统计"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, "(ss -tuln 2>/dev/null || netstat -tuln 2>/dev/null) | head -n 50");
        }
    }

    /** 最近登录用户模块。 */
    @Component
    public static class LastLoginModule implements OperationModule {
        public String code() { return "LAST_LOGIN"; }
        public String name() { return "最近登录记录"; }
        public String description() { return "显示最近 20 条登录记录"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, "last -n 20 2>/dev/null || echo 'last command unavailable'");
        }
    }

    /** 监听端口与进程归属。 */
    @Component
    public static class PortInfoModule implements OperationModule {
        public String code() { return "PORT_INFO"; }
        public String name() { return "端口监听信息"; }
        public String description() { return "列出 TCP/UDP 监听端口及关联进程（只读）"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, String.join("\n",
                    "if command -v ss >/dev/null 2>&1; then",
                    "  ss -tulnp 2>/dev/null | head -n 80;",
                    "else",
                    "  netstat -tulnp 2>/dev/null | head -n 80 || echo 'ss/netstat unavailable';",
                    "fi"));
        }
    }

    /** Docker 容器与镜像概览（只读）。 */
    @Component
    public static class DockerInfoModule implements OperationModule {
        public String code() { return "DOCKER_INFO"; }
        public String name() { return "Docker 概览"; }
        public String description() { return "列出容器状态与镜像清单，未安装 Docker 时给出提示"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, String.join("\n",
                    "if command -v docker >/dev/null 2>&1; then",
                    "  echo '###CONTAINERS###';",
                    "  docker ps -a --format '{{.Names}}\\t{{.Status}}\\t{{.Image}}' 2>/dev/null | head -n 50;",
                    "  echo '###IMAGES###';",
                    "  docker images --format '{{.Repository}}:{{.Tag}}\\t{{.Size}}' 2>/dev/null | head -n 30;",
                    "else",
                    "  echo 'docker not installed';",
                    "fi"));
        }
    }

    /** systemd 运行中的服务。 */
    @Component
    public static class ServiceStatusModule implements OperationModule {
        public String code() { return "SERVICE_STATUS"; }
        public String name() { return "服务运行状态"; }
        public String description() { return "列出正在运行的 systemd 服务及加载状态（只读）"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, String.join("\n",
                    "if command -v systemctl >/dev/null 2>&1; then",
                    "  systemctl list-units --type=service --state=running --no-pager 2>/dev/null | head -n 60;",
                    "else",
                    "  service --status-all 2>/dev/null | head -n 60 || echo 'systemctl/service unavailable';",
                    "fi"));
        }
    }

    /** 系统日志摘要。 */
    @Component
    public static class SystemLogModule implements OperationModule {
        public String code() { return "SYSTEM_LOG"; }
        public String name() { return "系统日志摘要"; }
        public String description() { return "读取 journalctl 或 syslog 的最近 80 行（只读）"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public Object run(SshHandle handle, Map<String, String> params) {
            return command(handle, String.join("\n",
                    "if command -v journalctl >/dev/null 2>&1; then",
                    "  journalctl -n 80 --no-pager 2>/dev/null || journalctl -n 40 2>/dev/null;",
                    "elif [ -r /var/log/syslog ]; then tail -n 80 /var/log/syslog;",
                    "elif [ -r /var/log/messages ]; then tail -n 80 /var/log/messages;",
                    "else echo 'no readable system log';",
                    "fi"));
        }
    }

    /** 参数化日志尾部读取，路径限制在 /var/log 下，行数限制 1-500。 */
    @Component
    public static class LogTailModule implements OperationModule {
        public String code() { return "LOG_TAIL"; }
        public String name() { return "日志尾部查看"; }
        public String description() { return "读取 /var/log 下指定日志文件的末尾内容（路径与行数严格校验）"; }
        public String supportedOs() { return "LINUX"; }
        public String riskLevel() { return "LOW"; }
        public List<String> parameters() { return List.of("path", "lines"); }
        public Object run(SshHandle handle, Map<String, String> params) {
            String path = params.getOrDefault("path", "/var/log/messages").trim();
            if (!path.matches("^/var/log/[A-Za-z0-9._/-]+$") || path.contains("..")) {
                throw new BusinessException(400, "日志路径必须位于 /var/log 下且不能包含 ..");
            }
            int lines;
            try {
                lines = Integer.parseInt(params.getOrDefault("lines", "100").trim());
            } catch (NumberFormatException ex) {
                throw new BusinessException(400, "行数必须是数字");
            }
            if (lines < 1 || lines > 500) {
                throw new BusinessException(400, "行数必须在 1 到 500 之间");
            }
            return command(handle, "tail -n " + lines + " -- " + path + " 2>&1");
        }
    }
}
