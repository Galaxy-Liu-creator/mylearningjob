package com.example.learning.ai.controller;

import com.example.learning.ai.dto.SaveAiProviderRequest;
import com.example.learning.ai.dto.TestAiProviderRequest;
import com.example.learning.ai.dto.TestAiProviderResultVO;
import com.example.learning.ai.dto.UpdateAiPreferenceRequest;
import com.example.learning.ai.dto.UserAiConfigSnapshotVO;
import com.example.learning.ai.dto.UserAiPreferenceVO;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.common.result.Result;
import com.example.learning.security.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前用户的个人 AI 供应商、模型与思考强度配置接口。
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class UserAiConfigController {

    private final UserAiConfigService userAiConfigService;

    @GetMapping("/providers")
    public Result<UserAiConfigSnapshotVO> listProviders() {
        return Result.ok(userAiConfigService.getConfigSnapshot(SecurityUtils.currentUserId()));
    }

    @PostMapping("/providers")
    public Result<UserAiConfigSnapshotVO> createProvider(@Valid @RequestBody SaveAiProviderRequest request) {
        return Result.ok(userAiConfigService.createProvider(SecurityUtils.currentUserId(), request));
    }

    @PutMapping("/providers/{id}")
    public Result<UserAiConfigSnapshotVO> updateProvider(@PathVariable Long id,
                                                         @Valid @RequestBody SaveAiProviderRequest request) {
        return Result.ok(userAiConfigService.updateProvider(SecurityUtils.currentUserId(), id, request));
    }

    @PatchMapping("/providers/{id}/toggle")
    public Result<UserAiConfigSnapshotVO> toggleProvider(@PathVariable Long id) {
        return Result.ok(userAiConfigService.toggleProvider(SecurityUtils.currentUserId(), id));
    }

    @DeleteMapping("/providers/{id}")
    public Result<UserAiConfigSnapshotVO> deleteProvider(@PathVariable Long id) {
        return Result.ok(userAiConfigService.deleteProvider(SecurityUtils.currentUserId(), id));
    }

    @PutMapping("/preference")
    public Result<UserAiPreferenceVO> updatePreference(@Valid @RequestBody UpdateAiPreferenceRequest request) {
        return Result.ok(userAiConfigService.updatePreference(SecurityUtils.currentUserId(), request));
    }

    @PostMapping("/providers/test")
    public Result<TestAiProviderResultVO> testProvider(@Valid @RequestBody TestAiProviderRequest request) {
        return Result.ok(userAiConfigService.testProvider(SecurityUtils.currentUserId(), request));
    }
}
