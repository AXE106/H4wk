package com.example.remoteops.module;

import com.example.remoteops.common.BusinessException;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 内置运维模块注册表。启动时收集所有 OperationModule Bean。 */
@Component
public class OperationModuleRegistry {

    private final Map<String, OperationModule> modules = new LinkedHashMap<>();

    public OperationModuleRegistry(List<OperationModule> beans) {
        beans.stream()
                .sorted(Comparator.comparing(OperationModule::code))
                .forEach(m -> {
                    OperationModule previous = modules.putIfAbsent(m.code(), m);
                    if (previous != null) {
                        throw new IllegalStateException("运维模块编号重复：" + m.code());
                    }
                });
    }

    public Map<String, OperationModule> all() {
        return Map.copyOf(modules);
    }

    public OperationModule require(String code) {
        OperationModule m = modules.get(code);
        if (m == null) {
            throw BusinessException.notFound("运维模块");
        }
        return m;
    }
}
