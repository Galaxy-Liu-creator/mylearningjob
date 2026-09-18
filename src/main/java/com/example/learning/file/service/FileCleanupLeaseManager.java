package com.example.learning.file.service;

import com.example.learning.file.repository.FileCleanupControlRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class FileCleanupLeaseManager {
    private final FileCleanupControlRepository repository;

    @Transactional
    public boolean tryAcquire(String owner, Duration duration) {
        LocalDateTime now = LocalDateTime.now();
        return repository.tryAcquireLease(owner, now, now.plus(duration)) == 1;
    }

    @Transactional
    public boolean renew(String owner, Duration duration) {
        LocalDateTime now = LocalDateTime.now();
        return repository.renewLease(owner, now, now.plus(duration)) == 1;
    }

    @Transactional(readOnly = true)
    public boolean isActive(String owner) {
        return repository.countActiveLease(owner, LocalDateTime.now()) == 1;
    }

    @Transactional
    public boolean release(String owner) {
        return repository.releaseLease(owner) == 1;
    }
}
