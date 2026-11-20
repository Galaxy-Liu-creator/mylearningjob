package com.example.learning.user.dto;

public record PhoneRegistrationCodeVO(String verificationId, int expiresIn, int retryAfter) {}
