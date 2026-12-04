package com.example.remoteops.host;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HostGroupRepository extends JpaRepository<HostGroup, Long> {

    boolean existsByName(String name);

    Optional<HostGroup> findByName(String name);

    List<HostGroup> findAllByOrderByIdAsc();
}
