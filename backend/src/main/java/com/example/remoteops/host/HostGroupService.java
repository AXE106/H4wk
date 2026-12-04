package com.example.remoteops.host;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.host.dto.HostDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HostGroupService {

    private final HostGroupRepository groupRepository;
    private final HostRepository hostRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<HostDtos.GroupView> list() {
        // 一次分组统计替代逐组 count，避免 N+1 查询
        Map<Long, Long> counts = hostRepository.countGrouped().stream()
                .collect(Collectors.toMap(HostRepository.GroupCount::getGroupId,
                        HostRepository.GroupCount::getTotal, (a, b) -> a));
        return groupRepository.findAllByOrderByIdAsc().stream()
                .map(group -> new HostDtos.GroupView(
                        group.getId(), group.getName(), group.getDescription(), group.getColor(),
                        counts.getOrDefault(group.getId(), 0L)))
                .toList();
    }

    @Transactional
    public HostDtos.GroupView create(HostDtos.CreateGroupRequest request) {
        if (groupRepository.existsByName(request.name())) {
            throw BusinessException.conflict("分组名称已存在");
        }
        HostGroup group = new HostGroup();
        group.setName(request.name());
        group.setDescription(request.description());
        group.setColor(request.color() == null || request.color().isBlank() ? "#409EFF" : request.color());
        HostGroup saved = groupRepository.save(group);
        auditService.record("GROUP_CREATE", "host_group", "创建分组" + request.name());
        return toView(saved, 0);
    }

    @Transactional
    public HostDtos.GroupView update(Long id, HostDtos.UpdateGroupRequest request) {
        HostGroup group = groupRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("主机分组"));
        groupRepository.findByName(request.name())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw BusinessException.conflict("分组名称已存在");
                });
        group.setName(request.name());
        group.setDescription(request.description());
        if (request.color() != null && !request.color().isBlank()) {
            group.setColor(request.color());
        }
        groupRepository.save(group);
        auditService.record("GROUP_UPDATE", "host_group", "更新分组" + request.name());
        return toView(group, hostRepository.countByGroupId(id));
    }

    @Transactional
    public void delete(Long id) {
        HostGroup group = groupRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("主机分组"));
        groupRepository.delete(group);
        auditService.record("GROUP_DELETE", "host_group", "删除分组" + group.getName());
    }

    private HostDtos.GroupView toView(HostGroup group, long hostCount) {
        return new HostDtos.GroupView(group.getId(), group.getName(), group.getDescription(),
                group.getColor(), hostCount);
    }
}
