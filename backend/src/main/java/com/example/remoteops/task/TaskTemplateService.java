package com.example.remoteops.task;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.module.OperationModule;
import com.example.remoteops.module.OperationModuleRegistry;
import com.example.remoteops.task.dto.TaskDtos;
import com.example.remoteops.task.dto.TaskTemplateDtos;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 任务模板服务：保存常用模块 + 参数 + 主机组合，并复用任务中心执行。 */
@Service
@RequiredArgsConstructor
public class TaskTemplateService {

    private static final int MAX_HOSTS = 20;

    private final TaskTemplateRepository repository;
    private final OperationModuleRegistry registry;
    private final HostRepository hostRepository;
    private final TaskService taskService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional(readOnly = true)
    public List<TaskTemplateDtos.TemplateView> list() {
        return repository.findAllByOrderByIdDesc().stream().map(this::toView).toList();
    }

    @Transactional
    public TaskTemplateDtos.TemplateView create(TaskTemplateDtos.TemplateRequest request, String actor) {
        String name = requireName(request.name());
        if (repository.existsByName(name)) {
            throw new BusinessException(409, "模板名称已存在");
        }
        List<Long> hostIds = validateHosts(request.hostIds());
        OperationModule module = registry.require(request.moduleCode());

        TaskTemplate template = new TaskTemplate();
        template.setName(name);
        template.setModuleCode(module.code());
        template.setModuleName(module.name());
        template.setParamsJson(toJson(request.params()));
        template.setHostIds(joinIds(hostIds));
        template.setDescription(trimToNull(request.description()));
        template.setCreatedBy(actor);
        repository.save(template);
        auditService.recordAs(actor, "TASK_TEMPLATE_CREATE", "task_template", "创建任务模板：" + name);
        return toView(template);
    }

    @Transactional
    public TaskTemplateDtos.TemplateView update(Long id, TaskTemplateDtos.TemplateRequest request, String actor) {
        TaskTemplate template = require(id);
        String name = requireName(request.name());
        repository.findByName(name).ifPresent(existing -> {
            if (!existing.getId().equals(id)) {
                throw new BusinessException(409, "模板名称已存在");
            }
        });
        List<Long> hostIds = validateHosts(request.hostIds());
        OperationModule module = registry.require(request.moduleCode());

        template.setName(name);
        template.setModuleCode(module.code());
        template.setModuleName(module.name());
        template.setParamsJson(toJson(request.params()));
        template.setHostIds(joinIds(hostIds));
        template.setDescription(trimToNull(request.description()));
        repository.save(template);
        auditService.recordAs(actor, "TASK_TEMPLATE_UPDATE", "task_template", "更新任务模板：" + name);
        return toView(template);
    }

    @Transactional
    public void delete(Long id, String actor) {
        TaskTemplate template = require(id);
        repository.delete(template);
        auditService.recordAs(actor, "TASK_TEMPLATE_DELETE", "task_template",
                "删除任务模板：" + template.getName());
    }

    /** 按模板内容下发批量任务，执行链路与任务中心完全一致，便于审计与追踪。 */
    public TaskDtos.BatchSubmitResponse run(Long id, String operator, String clientIp) {
        TaskTemplate template = require(id);
        List<Long> hostIds = parseIds(template.getHostIds());
        if (hostIds.isEmpty()) {
            throw new BusinessException(409, "模板未配置目标主机");
        }
        TaskDtos.BatchSubmitRequest request = new TaskDtos.BatchSubmitRequest(
                template.getModuleCode(), hostIds, null, parseParams(template.getParamsJson()));
        TaskDtos.BatchSubmitResponse response = taskService.submit(request, operator, clientIp);
        auditService.recordAs(operator, "TASK_TEMPLATE_RUN", "task_template",
                "按模板 " + template.getName() + " 下发批次 " + response.batchId());
        return response;
    }

    private TaskTemplate require(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("任务模板"));
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException(400, "模板名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 128) {
            throw new BusinessException(400, "模板名称不能超过 128 个字符");
        }
        return trimmed;
    }

    private List<Long> validateHosts(List<Long> hostIds) {
        if (hostIds == null || hostIds.isEmpty()) {
            throw new BusinessException(400, "请至少选择一台目标主机");
        }
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(
                hostIds.stream().filter(Objects::nonNull).toList()));
        if (distinct.isEmpty()) {
            throw new BusinessException(400, "请至少选择一台目标主机");
        }
        if (distinct.size() > MAX_HOSTS) {
            throw new BusinessException(400, "单个模板最多包含 " + MAX_HOSTS + " 台主机");
        }
        for (Long hostId : distinct) {
            if (!hostRepository.existsById(hostId)) {
                throw new BusinessException(404, "目标主机不存在：" + hostId);
            }
        }
        return distinct;
    }

    private TaskTemplateDtos.TemplateView toView(TaskTemplate template) {
        List<Long> hostIds = parseIds(template.getHostIds());
        List<String> hostNames = hostNamesOrdered(hostIds);
        return new TaskTemplateDtos.TemplateView(template.getId(), template.getName(),
                template.getModuleCode(), template.getModuleName(), parseParams(template.getParamsJson()),
                hostIds, hostNames, template.getDescription(), template.getCreatedBy(),
                template.getCreatedAt(), template.getUpdatedAt());
    }

    private List<String> hostNamesOrdered(List<Long> hostIds) {
        if (hostIds.isEmpty()) return List.of();
        Map<Long, String> names = new HashMap<>();
        for (ManagedHost host : hostRepository.findAllById(hostIds)) {
            names.put(host.getId(), host.getName());
        }
        return hostIds.stream().map(id -> names.getOrDefault(id, "已删除主机 #" + id)).toList();
    }

    private static String joinIds(List<Long> ids) {
        return ids.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("");
    }

    private static List<Long> parseIds(String value) {
        if (value == null || value.isBlank()) return List.of();
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .toList();
    }

    private Map<String, String> parseParams(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String toJson(Map<String, String> params) {
        if (params == null || params.isEmpty()) return "{}";
        try {
            return objectMapper.writeValueAsString(params);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
