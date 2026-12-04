package com.example.remoteops.common;

import com.example.remoteops.session.SessionService;
import com.example.remoteops.task.TaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** 根路径与探针端点：基础端点公开，详细探针需登录并具备监控权限。 */
@RestController
@RequiredArgsConstructor
public class HealthController {

    private final DataSource dataSource;
    private final SessionService sessionService;
    private final TaskService taskService;

    @GetMapping("/")
    public ApiResponse<Map<String, Object>> index() {
        return ApiResponse.ok(Map.of(
                "service", "remote-ops-console",
                "status", "UP",
                "apiBase", "/api"
        ));
    }

    @GetMapping("/health")
    public ApiResponse<Map<String, String>> health() {
        return ApiResponse.ok(Map.of("status", "UP"));
    }

    /** 本地快速探针：只检查数据库、会话与任务队列，不连接远端主机。 */
    @GetMapping("/api/health/detailed")
    @PreAuthorize("hasAuthority('ops:monitor')")
    public ApiResponse<Map<String, Object>> detailed() {
        String database = databaseStatus();
        Map<String, Object> tasks = new LinkedHashMap<>();
        tasks.put("queued", taskService.countByStatus("PENDING"));
        tasks.put("running", taskService.countByStatus("RUNNING"));
        tasks.put("success", taskService.countByStatus("SUCCESS"));
        tasks.put("failed", taskService.countByStatus("FAILED"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "UP".equals(database) ? "UP" : "DEGRADED");
        result.put("service", "remote-ops-console");
        result.put("timestamp", LocalDateTime.now().toString());
        result.put("database", database);
        result.put("activeSessions", sessionService.activeCount());
        result.put("tasks", tasks);
        return ApiResponse.ok(result);
    }

    private String databaseStatus() {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT 1")) {
            return resultSet.next() ? "UP" : "DOWN";
        } catch (Exception ex) {
            return "DOWN";
        }
    }
}
