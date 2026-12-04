package com.example.remoteops.user;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<SysUser, Long> {

    Optional<SysUser> findByUsername(String username);

    boolean existsByUsername(String username);

    @Query("""
            SELECT u FROM SysUser u
            WHERE (:keyword IS NULL OR :keyword = '' OR
                   LOWER(u.username) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   LOWER(u.nickname) LIKE LOWER(CONCAT('%', :keyword, '%')))
            """)
    Page<SysUser> search(@Param("keyword") String keyword, Pageable pageable);
}
