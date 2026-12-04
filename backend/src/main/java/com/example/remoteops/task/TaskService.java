package com.example.remoteops.task;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.module.OperationModule;
import com.example.remoteops.module.OperationModuleRegistry;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import com.example.remoteops.task.dto.TaskDtos;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

/**
 * 异步任务引擎。提交阶段只写库并派发，SSH 执行始终在事务外进行，
 * 每个状态变更使用独立短事务，避免长事务占用连接池。
 */
@Service
@RequiredArgsConstructor
public class TaskService {

    private static final int MAX_BATCH_SIZE = 20;
    private static final int MAX_RESULT_LENGTH = 200_000;
    private static final int PREVIEW_LENGTH = 300;

    private final TaskExecutionRepository repository;
    private final OperationModuleRegistry registry;
    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final AuditService auditService;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Resource(name = "taskExecutor")
    private ThreadPoolTaskExecutor executor;

    private final ConcurrentHashMap<Long, Future<?>> running = new ConcurrentHashMap<>();

    @Transactional
    public TaskDtos.BatchSubmitResponse submit(TaskDtos.BatchSubmitRequest request,
                                                String operator, String clientIp) {
        OperationModule module = registry.require(request.moduleCode());
        List<Long> hostIds = request.hostIds();
        if (hostIds == null || hostIds.isEmpty()) {
            throw new BusinessException(400, "请至少选择一台主机");
        }
        if (hostIds.size() > MAX_BATCH_SIZE) {
            throw new BusinessException(400, "单次任务最多选择 " + MAX_BATCH_SIZE + " 台主机");
        }
        List<Long> distinct = hostIds.stream().filter(Objects::nonNull).distinct().toList();
        String batchId = UUID.randomUUID().toString().replace("-", "");
        String now = LocalDateTime.now().toString();
        List<TaskExecution> tasks = new ArrayList<>();
        for (Long hostId : distinct) {
            ManagedHost host = hostRepository.findById(hostId)
                    .orElseThrow(() -> BusinessException.notFound("主机"));
            TaskExecution task = new TaskExecution();
            task.setTaskUuid(UUID.randomUUID().toString().replace("-", ""));
            task.setBatchId(batchId);
            task.setModuleCode(module.code());
            task.setModuleName(module.name());
            task.setHostId(hostId);
            task.setHostName(host.getName());
            task.setCredentialId(request.credentialId());
            task.setParamsJson(toJson(request.params() == null ? Map.of() : request.params()));
            task.setStatus("PENDING");
            task.setOperator(operator);
            task.setClientIp(clientIp);
            task.setCreatedAt(LocalDateTime.now());
            tasks.add(task);
        }
        repository.saveAll(tasks);
        auditService.record("TASK_SUBMIT", "task_execution",
                "提交 " + tasks.size() + " 个 " + module.name() + " 任务（批次 " + batchId + "）" + now);

        List<Long> taskIds = tasks.stream().map(TaskExecution::getId).toList();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                taskIds.forEach(TaskService.this::dispatch);
            }
        });
        return new TaskDtos.BatchSubmitResponse(batchId, taskIds, taskIds.size());
    }

    private void dispatch(Long taskId) {
        try {
            Future<?> future = executor.submit(() -> execute(taskId));
            running.put(taskId, future);
        } catch (TaskRejectedException ex) {
            finishFailed(taskId, "任务队列已满，请稍后重试");
        }
    }

    /** 由线程池调用：加载上下文 → 事务外执行 SSH → 独立事务写回结果。 */
    public void execute(Long taskId) {
        long start = System.currentTimeMillis();
        TaskContext context = null;
        try {
            transactionTemplate.executeWithoutResult(status -> {
                TaskExecution task = repository.findById(taskId)
                        .orElseThrow(() -> BusinessException.notFound("任务"));
                task.setStatus("RUNNING");
                task.setStartedAt(LocalDateTime.now());
                repository.save(task);
            });

            context = loadContext(taskId);
            Object result;
            try (SshHandle handle = connectionService.open(context.host(), context.credential())) {
                result = context.module().run(handle, context.params());
            }
            finishSuccess(taskId, toJson(result), System.currentTimeMillis() - start);
            auditService.recordAs(context.operator(), "TASK_SUCCESS", "task_execution",
                    "任务 " + taskId + " 执行成功：" + context.module().code());
        } catch (Exception ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            finishFailed(taskId, message, System.currentTimeMillis() - start);
            String operator = context == null ? "system" : context.operator();
            auditService.recordAs(operator, "TASK_FAILED", "task_execution",
                    "任务 " + taskId + " 执行失败：" + message);
        } finally {
            running.remove(taskId);
        }
    }

    private TaskContext loadContext(Long taskId) {
        return Objects.requireNonNull(transactionTemplate.execute(status -> {
            TaskExecution task = repository.findById(taskId)
                    .orElseThrow(() -> BusinessException.notFound("任务"));
            ManagedHost host = hostRepository.findById(task.getHostId())
                    .orElseThrow(() -> BusinessException.notFound("主机"));
            HostCredential credential = credentialService.loadForHost(task.getHostId(), task.getCredentialId());
            OperationModule module = registry.require(task.getModuleCode());
            return new TaskContext(module, host, credential, parseParams(task.getParamsJson()),
                    task.getOperator(), task.getClientIp());
        }));
    }

    private void finishSuccess(Long taskId, String resultJson, long durationMs) {
        transactionTemplate.executeWithoutResult(status -> {
            TaskExecution task = repository.findById(taskId).orElseThrow();
            task.setStatus("SUCCESS");
            task.setResultJson(resultJson);
            task.setErrorMessage(null);
            task.setDurationMs(durationMs);
            task.setFinishedAt(LocalDateTime.now());
            repository.save(task);
        });
    }

    private void finishFailed(Long taskId, String message) {
        finishFailed(taskId, message, null);
    }

    private void finishFailed(Long taskId, String message, Long durationMs) {
        transactionTemplate.executeWithoutResult(status -> {
            TaskExecution task = repository.findById(taskId).orElseThrow();
            task.setStatus("FAILED");
            task.setErrorMessage(message == null ? "未知错误" : message);
            task.setDurationMs(durationMs);
            task.setFinishedAt(LocalDateTime.now());
            repository.save(task);
        });
    }

    public void cancel(Long taskId, String operator) {
        TaskExecution task = repository.findById(taskId)
                .orElseThrow(() -> BusinessException.notFound("任务"));
        if (!"PENDING".equals(task.getStatus())) {
            throw new BusinessException(409, "只有排队中的任务可以取消");
        }
        Future<?> future = running.get(taskId);
        if (future != null) future.cancel(true);
        task.setStatus("CANCELLED");
        task.setErrorMessage("已被操作员取消");
        task.setFinishedAt(LocalDateTime.now());
        repository.save(task);
        auditService.recordAs(operator, "TASK_CANCEL", "task_execution", "取消任务 " + taskId);
    }

    public void deleteHistory(Long taskId) {
        TaskExecution task = repository.findById(taskId)
                .orElseThrow(() -> BusinessException.notFound("任务"));
        if (List.of("PENDING", "RUNNING").contains(task.getStatus())) {
            throw new BusinessException(409, "正在执行或排队中的任务不能删除");
        }
        repository.delete(task);
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskDtos.TaskView> list(String status, String moduleCode,
                                                 String keyword, int page, int size) {
        String kw = blankToNull(keyword);
        Page<TaskExecution> result = repository.search(
                blankToNull(status), blankToNull(moduleCode), kw,
                PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 200)),
                        Sort.by(Sort.Direction.DESC, "id")));
        return PageResponse.from(result.map(this::toView));
    }

    @Transactional(readOnly = true)
    public TaskDtos.TaskDetail detail(Long taskId) {
        TaskExecution task = repository.findById(taskId)
                .orElseThrow(() -> BusinessException.notFound("任务"));
        return new TaskDtos.TaskDetail(task.getId(), task.getTaskUuid(), task.getBatchId(),
                task.getModuleCode(), task.getModuleName(), task.getHostName(), task.getStatus(),
                task.getParamsJson(), task.getResultJson(), task.getErrorMessage(), task.getOperator(),
                task.getStartedAt(), task.getFinishedAt(), task.getDurationMs());
    }

    @Transactional(readOnly = true)
    public TaskDtos.BatchProgress progress(String batchId) {
        List<TaskExecution> tasks = repository.findByBatchIdOrderByIdAsc(batchId);
        if (tasks.isEmpty()) throw BusinessException.notFound("任务批次");
        int pending = 0, running = 0, success = 0, failed = 0, cancelled = 0;
        for (TaskExecution task : tasks) {
            switch (task.getStatus()) {
                case "PENDING" -> pending++;
                case "RUNNING" -> running++;
                case "SUCCESS" -> success++;
                case "FAILED" -> failed++;
                case "CANCELLED" -> cancelled++;
                default -> { }
            }
        }
        return new TaskDtos.BatchProgress(batchId, tasks.size(), pending, running,
                success, failed, cancelled, pending + running == 0);
    }

    @Transactional(readOnly = true)
    public long countByStatus(String status) {
        return repository.countByStatus(status);
    }

    private TaskDtos.TaskView toView(TaskExecution task) {
        String preview = task.getResultJson();
        if (preview != null && preview.length() > PREVIEW_LENGTH) {
            preview = preview.substring(0, PREVIEW_LENGTH) + "...";
        }
        return new TaskDtos.TaskView(task.getId(), task.getTaskUuid(), task.getBatchId(),
                task.getModuleCode(), task.getModuleName(), task.getHostId(), task.getHostName(),
                task.getStatus(), task.getOperator(), task.getClientIp(), task.getStartedAt(),
                task.getFinishedAt(), task.getDurationMs(), preview, task.getErrorMessage(),
                task.getCreatedAt());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Map<String, String> parseParams(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String toJson(Object value) {
        if (value == null) return "null";
        try {
            String json = objectMapper.writeValueAsString(value);
            return json.length() > MAX_RESULT_LENGTH
                    ? json.substring(0, MAX_RESULT_LENGTH) + "\n... [结果已截断]"
                    : json;
        } catch (Exception ex) {
            return String.valueOf(value);
        }
    }

    private record TaskContext(OperationModule module, ManagedHost host, HostCredential credential,
                               Map<String, String> params, String operator, String clientIp) {}
}
