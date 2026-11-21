package com.example.learning.ai.dto;

import java.util.List;

public record UserAiConfigSnapshotVO(
        List<UserAiProviderVO> providers,
        UserAiPreferenceVO preference
) {
}
