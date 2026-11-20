package com.example.learning.user.repository;

import com.example.learning.user.entity.EmailRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmailRegistrationRepository extends JpaRepository<EmailRegistration, String> {
    boolean existsByVerificationId(String verificationId);
}
