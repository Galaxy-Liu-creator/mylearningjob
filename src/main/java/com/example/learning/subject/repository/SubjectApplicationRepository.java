package com.example.learning.subject.repository;

import com.example.learning.subject.entity.SubjectApplication;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SubjectApplicationRepository extends JpaRepository<SubjectApplication, Long> {
    Optional<SubjectApplication> findByIdAndOwnerUserId(Long id, Long ownerUserId);
}
