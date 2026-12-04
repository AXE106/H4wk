package com.example.remoteops.task;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaskTemplateRepository extends JpaRepository<TaskTemplate, Long> {

    boolean existsByName(String name);

    Optional<TaskTemplate> findByName(String name);

    List<TaskTemplate> findAllByOrderByIdDesc();
}
