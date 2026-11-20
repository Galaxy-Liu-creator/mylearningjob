package com.example.learning.user.repository;

import com.example.learning.user.entity.PhoneRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhoneRegistrationRepository extends JpaRepository<PhoneRegistration, String> {
    boolean existsByVerificationId(String verificationId);
}
