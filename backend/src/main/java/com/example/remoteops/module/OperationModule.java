package com.example.remoteops.module;

import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;

import java.time.Duration;
import java.util.Map;

/**
 * 内置运维模块的统一接口。所有模块通过 Spring Bean 自动注册到
 * {@link OperationModuleRegistry}，由控制器按编号调用。
 * 不加载任何不受信任的第三方代码。
 */
public interface OperationModule {

    /** 模块唯一编号，例如 HOST_INFO。 */
    String code();

    /** 模块中文名称。 */
    String name();

    /** 功能描述。 */
    String description();

    /** 支持的操作系统：LINUX / WINDOWS / ALL。 */
    String supportedOs();

    /** 风险等级：LOW / MEDIUM / HIGH。 */
    String riskLevel();

    /** 输入参数名列表（供前端展示）。 */
    default java.util.List<String> parameters() {
        return java.util.List.of();
    }

    /**
     * 执行模块。默认实现打开一次 SSH 连接并调用 {@link #run(SshHandle, Map)}。
     * 子类可覆写以自定义连接生命周期。
     */
    default Object execute(Long hostId, Long credentialId, Map<String, String> params,
                           HostRepository hostRepository, CredentialService credentialService,
                           SshConnectionService connectionService) {
        ManagedHost host = hostRepository.findById(hostId)
                .orElseThrow(() -> BusinessException.notFound("主机"));
        HostCredential credential = credentialService.loadForHost(hostId, credentialId);
        try (SshHandle handle = connectionService.open(host, credential)) {
            return run(handle, params == null ? Map.of() : params);
        }
    }

    /** 在已认证的 SSH 连接上执行具体逻辑。 */
    Object run(SshHandle handle, Map<String, String> params);

    /** 便捷方法：执行远程命令并限制输出大小与超时。 */
    default String command(SshHandle handle, String script) {
        try {
            String out = handle.session().executeRemoteCommand(script, Duration.ofSeconds(20));
            return out == null ? "" : out;
        } catch (Exception ex) {
            throw new BusinessException(502, "远程命令执行失败：" + ex.getMessage());
        }
    }
}
