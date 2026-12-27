package com.krikbuzz.live.repository;

import com.krikbuzz.live.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity, Long> {
    Optional<UserEntity> findByEmailIgnoreCase(String email);
    List<UserEntity> findByRoleIgnoreCase(String role);
    boolean existsByEmailIgnoreCase(String email);
    long countByRole(String role);
}
