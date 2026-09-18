package com.example.learning.security.recovery;

public record AdminRecoveryRequest(
        String username,
        String operatorIdentifier,
        String approvalReference,
        String reason
) {
}
