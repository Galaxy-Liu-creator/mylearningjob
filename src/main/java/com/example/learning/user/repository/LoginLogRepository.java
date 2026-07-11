package com.example.learning.user.repository;

import com.example.learning.user.entity.LoginLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LoginLogRepository extends JpaRepository<LoginLog, Long> {

    List<LoginLog> findTop5ByUserIdOrderByCreatedAtDesc(Long userId);
}
