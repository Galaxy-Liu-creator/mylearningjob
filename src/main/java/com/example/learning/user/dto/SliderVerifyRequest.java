package com.example.learning.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.util.UUID;

public record SliderVerifyRequest(@NotNull UUID challengeId, @NotNull UUID requestId,
        @NotNull @Min(0) @Max(272) Integer offset) { }
