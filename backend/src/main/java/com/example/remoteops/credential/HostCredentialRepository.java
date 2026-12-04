package com.example.remoteops.credential;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HostCredentialRepository extends JpaRepository<HostCredential, Long> {

    List<HostCredential> findByHostIdOrderByIdDesc(Long hostId);

    List<HostCredential> findByHostIdOrderByIdAsc(Long hostId);

    Optional<HostCredential> findByIdAndHostId(Long id, Long hostId);

    boolean existsByHostIdAndName(Long hostId, String name);
}
