package com.example.remoteops.host;

import com.example.remoteops.alert.AlertService;
import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.host.dto.HostDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HostService {

    private final HostRepository hostRepository;
    private final HostGroupRepository groupRepository;
    private final AuditService auditService;
    private final AlertService alertService;
    private final CredentialService credentialService;

    @Transactional(readOnly = true)
    public PageResponse<HostDtos.HostView> page(String keyword, Long groupId, String status, Pageable pageable) {
        Page<HostDtos.HostView> page = hostRepository.search(keyword, groupId, status, pageable).map(this::toView);
        return PageResponse.from(page);
    }

    @Transactional
    public HostDtos.HostView create(HostDtos.CreateHostRequest request) {
        if (hostRepository.existsByName(request.name())) {
            throw BusinessException.conflict("主机名称已存在");
        }
        ManagedHost host = new ManagedHost();
        host.setName(request.name());
        host.setHostname(request.hostname());
        host.setPort(request.port() == null ? 22 : request.port());
        host.setUsername(request.username());
        host.setAuthType(request.authType() == null || request.authType().isBlank()
                ? "PASSWORD" : request.authType());
        host.setOsType(request.osType() == null || request.osType().isBlank()
                ? "UNKNOWN" : request.osType());
        host.setDescription(request.description());
        host.setTags(request.tags());
        host.setStatus("UNKNOWN");
        host.setGroup(resolveGroup(request.groupId()));

        ManagedHost saved = hostRepository.save(host);
        auditService.record("HOST_CREATE", "managed_host", "创建主机" + request.name());
        return toView(saved);
    }

    /**
     * 创建主机及其首个凭据。凭据加密或保存失败时，主机记录也会随事务回滚，
     * 避免前端重试时留下“主机已创建但凭据缺失”的半成品。
     */
    @Transactional
    public HostDtos.HostView createWithCredential(HostDtos.CreateHostWithCredentialRequest request) {
        HostDtos.HostView host = create(request.host());
        credentialService.create(host.id(), request.credential());
        return host;
    }

    @Transactional
    public HostDtos.HostView update(Long id, HostDtos.UpdateHostRequest request) {
        ManagedHost host = hostRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("主机"));
        hostRepository.findByName(request.name())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw BusinessException.conflict("主机名称已存在");
                });
        host.setName(request.name());
        host.setHostname(request.hostname());
        host.setPort(request.port() == null ? 22 : request.port());
        host.setUsername(request.username());
        host.setAuthType(request.authType() == null || request.authType().isBlank()
                ? host.getAuthType() : request.authType());
        host.setOsType(request.osType() == null || request.osType().isBlank()
                ? host.getOsType() : request.osType());
        host.setDescription(request.description());
        host.setTags(request.tags());
        if (request.status() != null && !request.status().isBlank()) {
            host.setStatus(request.status());
        }
        host.setGroup(resolveGroup(request.groupId()));

        hostRepository.save(host);
        auditService.record("HOST_UPDATE", "managed_host", "更新主机" + request.name());
        return toView(host);
    }

    @Transactional
    public void delete(Long id) {
        ManagedHost host = hostRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("主机"));
        alertService.resolveForHost(id, "auto");
        hostRepository.delete(host);
        auditService.record("HOST_DELETE", "managed_host", "删除主机" + host.getName());
    }

    private HostGroup resolveGroup(Long groupId) {
        if (groupId == null) {
            return null;
        }
        return groupRepository.findById(groupId)
                .orElseThrow(() -> BusinessException.notFound("主机分组"));
    }

    private HostDtos.HostView toView(ManagedHost host) {
        HostGroup group = host.getGroup();
        return new HostDtos.HostView(
                host.getId(), host.getName(), host.getHostname(), host.getPort(), host.getUsername(),
                host.getAuthType(), host.getOsType(), host.getDescription(), host.getStatus(),
                host.getTags(), group == null ? null : group.getId(), group == null ? null : group.getName());
    }
}
