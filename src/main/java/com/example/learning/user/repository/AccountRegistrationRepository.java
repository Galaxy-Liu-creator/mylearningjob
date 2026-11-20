package com.example.learning.user.repository;

import com.example.learning.user.entity.AccountRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRegistrationRepository extends JpaRepository<AccountRegistration, String> {
    boolean existsByChallengeId(String challengeId);
}
