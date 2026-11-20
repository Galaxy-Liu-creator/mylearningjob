package com.example.learning.user.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record SliderChallengeRequest(@NotNull UUID requestId) { }
