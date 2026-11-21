package com.example.learning.ai.repository;

import com.example.learning.ai.entity.UserAiProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserAiProviderRepository extends JpaRepository<UserAiProvider, Long> {

    List<UserAiProvider> findByUserIdOrderByIdAsc(Long userId);

    Optional<UserAiProvider> findByIdAndUserId(Long id, Long userId);
}
