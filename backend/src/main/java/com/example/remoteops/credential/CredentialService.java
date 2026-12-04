package com.example.remoteops.credential;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.dto.CredentialDtos;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.ssh.SshConnectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CredentialService {

    private final HostCredentialRepository credentialRepository;
    private final HostRepository hostRepository;
    private final CredentialEncryptionService encryption;
    private final SshConnectionService ssh;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<CredentialDtos.CredentialView> list(Long hostId) {
        return credentialRepository.findByHostIdOrderByIdDesc(hostId).stream()
                .map(this::toView)
                .toList();
    }

    @Transactional
    public CredentialDtos.CredentialView create(Long hostId, CredentialDtos.CreateCredentialRequest request) {
        ManagedHost host = findHost(hostId);
        if (credentialRepository.existsByHostIdAndName(hostId, request.name())) {
            throw BusinessException.conflict("该主机下凭据名称已存在");
        }
        HostCredential credential = new HostCredential();
        credential.setHost(host);
        apply(credential, request.name(), request.username(), request.authType(), request.secret(), request.passphrase());
        if (request.hostFingerprint() != null && !request.hostFingerprint().isBlank()) {
            credential.setHostFingerprint(request.hostFingerprint().trim());
        }
        credentialRepository.save(credential);
        auditService.record("CREDENTIAL_CREATE", "host_credential", "创建凭据 " + request.name() + "，主机：" + host.getName());
        return toView(credential);
    }

    @Transactional
    public CredentialDtos.CredentialView update(Long hostId, Long id, CredentialDtos.UpdateCredentialRequest request) {
        HostCredential credential = credentialRepository.findByIdAndHostId(id, hostId)
                .orElseThrow(() -> BusinessException.notFound("凭据"));
        boolean nameTaken = credentialRepository.findByHostIdOrderByIdDesc(hostId).stream()
                .anyMatch(c -> !c.getId().equals(id) && c.getName().equals(request.name()));
        if (nameTaken) {
            throw BusinessException.conflict("该主机下凭据名称已存在");
        }
        // Empty secret means "keep existing".
        String secret = request.secret() == null || request.secret().isBlank()
                ? encryption.decrypt(credential.getSecretCipher()) : request.secret();
        String passphrase = request.passphrase() == null || request.passphrase().isBlank()
                ? encryption.decrypt(credential.getPassphraseCipher()) : request.passphrase();
        apply(credential, request.name(), request.username(), request.authType(), secret, passphrase);
        auditService.record("CREDENTIAL_UPDATE", "host_credential", "更新凭据 " + request.name());
        return toView(credential);
    }

    @Transactional
    public void delete(Long hostId, Long id) {
        HostCredential credential = credentialRepository.findByIdAndHostId(id, hostId)
                .orElseThrow(() -> BusinessException.notFound("凭据"));
        auditService.record("CREDENTIAL_DELETE", "host_credential", "删除凭据 " + credential.getName());
        credentialRepository.delete(credential);
    }

    @Transactional(readOnly = true)
    public HostCredential loadForHost(Long hostId, Long credentialId) {
        Long resolved = credentialId;
        if (resolved == null) {
            resolved = defaultCredentialId(hostId);
        }
        HostCredential credential = credentialRepository.findByIdAndHostId(resolved, hostId)
                .orElseThrow(() -> BusinessException.notFound("凭据"));
        return credential;
    }

    /** 返回某主机的首个凭据 ID；没有凭据时抛出业务异常。 */
    @Transactional(readOnly = true)
    public Long defaultCredentialId(Long hostId) {
        return credentialRepository.findByHostIdOrderByIdAsc(hostId).stream()
                .findFirst()
                .map(HostCredential::getId)
                .orElseThrow(() -> new BusinessException(400, "该主机尚未配置 SSH 凭据"));
    }

    @Transactional
    public SshConnectionService.ConnectionTestResult test(Long hostId, Long credentialId) {
        HostCredential credential = loadForHost(hostId, credentialId);
        SshConnectionService.ConnectionTestResult result = ssh.test(credential.getHost(), credential);
        ManagedHost host = credential.getHost();
        // 主机状态 = 最近一次真实 SSH 连通性结果：成功 ONLINE / 失败 OFFLINE / 从未测试 UNKNOWN
        host.setStatus(result.success() ? "ONLINE" : "OFFLINE");
        hostRepository.save(host);
        if (result.success()) {
            if (result.osType() != null && !"UNKNOWN".equals(result.osType())) {
                host.setOsType(result.osType());
            }
            if (result.fingerprint() != null) {
                credential.setHostFingerprint(result.fingerprint());
            }
            credentialRepository.save(credential);
            auditService.record("SSH_TEST", "managed_host", "连接测试" + host.getName());
        }
        return result;
    }

    /**
     * Persist the fingerprint observed during a successful authenticated connection.
     * The first successful connection establishes the TOFU pin; subsequent connections
     * are already checked by SshConnectionService before this method is reached.
     */
    @Transactional
    public void recordSuccessfulConnection(Long hostId, Long credentialId, String fingerprint) {
        if (fingerprint == null || fingerprint.isBlank()) {
            throw new BusinessException(502, "SSH 主机未提供有效指纹，已拒绝建立会话");
        }
        HostCredential credential = credentialRepository.findByIdAndHostId(credentialId, hostId)
                .orElseThrow(() -> BusinessException.notFound("凭据"));
        String pinned = credential.getHostFingerprint();
        if (pinned != null && !pinned.isBlank() && !pinned.equals(fingerprint)) {
            throw new BusinessException(409, "SSH 主机指纹发生变化，请人工核验后更新凭据");
        }
        if (pinned == null || pinned.isBlank()) {
            credential.setHostFingerprint(fingerprint);
            auditService.record("SSH_HOST_KEY_TRUST", "host_credential", "首次固定 SSH 主机指纹，凭据：" + credential.getName());
        }
        ManagedHost host = credential.getHost();
        host.setStatus("ONLINE");
        hostRepository.save(host);
    }

    private void apply(HostCredential credential, String name, String username, String authType,
                       String secret, String passphrase) {
        credential.setName(name);
        credential.setUsername(username);
        credential.setAuthType(authType == null || authType.isBlank() ? "PASSWORD" : authType);
        credential.setSecretCipher(encryption.encrypt(secret));
        credential.setPassphraseCipher(encryption.encrypt(passphrase));
    }

    private ManagedHost findHost(Long hostId) {
        return hostRepository.findById(hostId).orElseThrow(() -> BusinessException.notFound("主机"));
    }

    private CredentialDtos.CredentialView toView(HostCredential credential) {
        return new CredentialDtos.CredentialView(
                credential.getId(),
                credential.getHost().getId(),
                credential.getHost().getName(),
                credential.getName(),
                credential.getUsername(),
                credential.getAuthType(),
                credential.getPassphraseCipher() != null,
                credential.getHostFingerprint() != null && !credential.getHostFingerprint().isBlank(),
                credential.getCreatedAt()
        );
    }
}
