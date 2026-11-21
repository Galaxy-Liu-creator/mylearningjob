package com.example.learning.ai.repository;

import com.example.learning.ai.entity.UserAiPreference;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAiPreferenceRepository extends JpaRepository<UserAiPreference, Long> {
}
