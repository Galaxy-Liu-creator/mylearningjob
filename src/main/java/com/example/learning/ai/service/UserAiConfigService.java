package com.example.learning.ai.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.ai.dto.AiProtocol;
import com.example.learning.ai.dto.ReasoningEffort;
import com.example.learning.ai.dto.SaveAiProviderRequest;
import com.example.learning.ai.dto.TestAiProviderRequest;
import com.example.learning.ai.dto.TestAiProviderResultVO;
import com.example.learning.ai.dto.UpdateAiPreferenceRequest;
import com.example.learning.ai.dto.UserAiConfigSnapshotVO;
import com.example.learning.ai.dto.UserAiPreferenceVO;
import com.example.learning.ai.dto.UserAiProviderVO;
import com.example.learning.ai.entity.UserAiPreference;
import com.example.learning.ai.entity.UserAiProvider;
import com.example.learning.ai.repository.UserAiPreferenceRepository;
import com.example.learning.ai.repository.UserAiProviderRepository;
import com.example.learning.ai.security.AiKeyCrypto;
import com.example.learning.ai.security.AiUrlValidator;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 个人 AI 供应商配置与激活状态管理。
 * 所有 API 密钥均由 AES-256-GCM 加密入库，前端仅接收掩码尾号；严禁任何回退全局 .env 密钥的逻辑。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserAiConfigService {

    private static final int MAX_PROVIDERS_PER_USER = 30;
    private static final int MAX_MODEL_NAME_LENGTH = 120;

    private final UserAiProviderRepository providerRepository;
    private final UserAiPreferenceRepository preferenceRepository;
    private final AiKeyCrypto keyCrypto;
    private final AiUrlValidator urlValidator;
    private final AiClient aiClient;
    private final ObjectMapper objectMapper;

    public UserAiConfigSnapshotVO getConfigSnapshot(Long userId) {
        List<UserAiProvider> providers = providerRepository.findByUserIdOrderByIdAsc(userId);
        UserAiPreference pref = preferenceRepository.findById(userId).orElse(null);
        UserAiPreferenceVO prefVo = resolvePreferenceView(providers, pref);
        return new UserAiConfigSnapshotVO(providers.stream().map(this::toProviderVo).toList(), prefVo);
    }

    @Transactional
    public UserAiConfigSnapshotVO createProvider(Long userId, SaveAiProviderRequest req) {
        List<UserAiProvider> existing = providerRepository.findByUserIdOrderByIdAsc(userId);
        if (existing.size() >= MAX_PROVIDERS_PER_USER) {
            throw new BusinessException(ErrorCode.INVALID_OPERATION, "最多保存 30 个供应商配置");
        }
        if (req.apiKey() == null || req.apiKey().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写 API Key");
        }
        AiProtocol protocol = AiProtocol.fromCode(req.protocol());
        String normalizedBaseUrl = urlValidator.validateAndNormalizeBaseUrl(req.baseUrl());
        List<String> cleanModels = sanitizeModels(req.models());
        String rawKey = req.apiKey().trim();

        UserAiProvider entity = new UserAiProvider();
        entity.setUserId(userId);
        entity.setName(req.name().trim());
        entity.setProtocol(protocol.code());
        entity.setBaseUrl(normalizedBaseUrl);
        entity.setApiKeyEncrypted(keyCrypto.encrypt(rawKey));
        entity.setApiKeyHint(AiKeyCrypto.maskKey(rawKey));
        entity.setModelsJson(serializeModels(cleanModels));
        entity.setEnabled(req.enabled() == null || req.enabled());
        entity = providerRepository.save(entity);

        List<UserAiProvider> updated = providerRepository.findByUserIdOrderByIdAsc(userId);
        UserAiPreference pref = ensureAndRepairPreference(userId, updated, entity.getEnabled() ? entity : null, cleanModels.get(0));
        return new UserAiConfigSnapshotVO(updated.stream().map(this::toProviderVo).toList(), toPreferenceVo(pref));
    }

    @Transactional
    public UserAiConfigSnapshotVO updateProvider(Long userId, Long providerId, SaveAiProviderRequest req) {
        UserAiProvider entity = requireOwnedProvider(userId, providerId);
        AiProtocol protocol = AiProtocol.fromCode(req.protocol());
        String normalizedBaseUrl = urlValidator.validateAndNormalizeBaseUrl(req.baseUrl());
        List<String> cleanModels = sanitizeModels(req.models());

        entity.setName(req.name().trim());
        entity.setProtocol(protocol.code());
        entity.setBaseUrl(normalizedBaseUrl);
        entity.setModelsJson(serializeModels(cleanModels));
        if (req.enabled() != null) {
            entity.setEnabled(req.enabled());
        }
        if (req.apiKey() != null && !req.apiKey().isBlank()) {
            String rawKey = req.apiKey().trim();
            entity.setApiKeyEncrypted(keyCrypto.encrypt(rawKey));
            entity.setApiKeyHint(AiKeyCrypto.maskKey(rawKey));
        }
        providerRepository.save(entity);

        List<UserAiProvider> updated = providerRepository.findByUserIdOrderByIdAsc(userId);
        UserAiPreference pref = ensureAndRepairPreference(userId, updated, null, null);
        return new UserAiConfigSnapshotVO(updated.stream().map(this::toProviderVo).toList(), toPreferenceVo(pref));
    }

    @Transactional
    public UserAiConfigSnapshotVO toggleProvider(Long userId, Long providerId) {
        UserAiProvider entity = requireOwnedProvider(userId, providerId);
        entity.setEnabled(!Boolean.TRUE.equals(entity.getEnabled()));
        providerRepository.save(entity);

        List<UserAiProvider> updated = providerRepository.findByUserIdOrderByIdAsc(userId);
        UserAiPreference pref = ensureAndRepairPreference(userId, updated,
                Boolean.TRUE.equals(entity.getEnabled()) ? entity : null,
                parseModels(entity.getModelsJson()).stream().findFirst().orElse(null));
        return new UserAiConfigSnapshotVO(updated.stream().map(this::toProviderVo).toList(), toPreferenceVo(pref));
    }

    @Transactional
    public UserAiConfigSnapshotVO deleteProvider(Long userId, Long providerId) {
        UserAiProvider entity = requireOwnedProvider(userId, providerId);
        UserAiPreference pref = preferenceRepository.findById(userId).orElse(null);
        if (pref != null && providerId.equals(pref.getActiveProviderId())) {
            pref.setActiveProviderId(null);
            pref.setActiveModel(null);
            preferenceRepository.save(pref);
        }
        providerRepository.delete(entity);

        List<UserAiProvider> updated = providerRepository.findByUserIdOrderByIdAsc(userId);
        UserAiPreference repaired = ensureAndRepairPreference(userId, updated, null, null);
        return new UserAiConfigSnapshotVO(updated.stream().map(this::toProviderVo).toList(), toPreferenceVo(repaired));
    }

    @Transactional
    public UserAiPreferenceVO updatePreference(Long userId, UpdateAiPreferenceRequest req) {
        ReasoningEffort effort = ReasoningEffort.fromCode(req.reasoningEffort());
        List<UserAiProvider> providers = providerRepository.findByUserIdOrderByIdAsc(userId);
        UserAiPreference pref = preferenceRepository.findById(userId).orElseGet(() -> {
            UserAiPreference created = new UserAiPreference();
            created.setUserId(userId);
            return created;
        });

        if (req.activeProviderId() != null) {
            UserAiProvider selected = providers.stream()
                    .filter(p -> p.getId().equals(req.activeProviderId()))
                    .findFirst()
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "所选供应商不存在"));
            if (!Boolean.TRUE.equals(selected.getEnabled())) {
                throw new BusinessException(ErrorCode.INVALID_OPERATION, "该供应商已停用，请先启用后再切换");
            }
            List<String> models = parseModels(selected.getModelsJson());
            if (models.isEmpty()) {
                throw new BusinessException(ErrorCode.DATA_NOT_READY, "该供应商下暂无可用模型");
            }
            String chosenModel = req.activeModel() == null ? "" : req.activeModel().trim();
            if (!models.contains(chosenModel)) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "所选模型不在该供应商的模型列表中");
            }
            pref.setActiveProviderId(selected.getId());
            pref.setActiveModel(chosenModel);
        } else {
            // 仅切换思考强度时保留当前已修整过的激活模型
            UserAiPreferenceVO repaired = resolvePreferenceView(providers, pref);
            pref.setActiveProviderId(repaired.activeProviderId());
            pref.setActiveModel(repaired.activeModel());
        }
        pref.setReasoningEffort(effort.code());
        pref = preferenceRepository.save(pref);
        return toPreferenceVo(pref);
    }

    @Transactional
    public TestAiProviderResultVO testProvider(Long userId, TestAiProviderRequest req) {
        UserAiProvider saved = req.providerId() != null ? requireOwnedProvider(userId, req.providerId()) : null;

        AiProtocol protocol = (req.protocol() != null && !req.protocol().isBlank())
                ? AiProtocol.fromCode(req.protocol())
                : (saved != null ? AiProtocol.fromCode(saved.getProtocol()) : AiProtocol.OPENAI);

        String rawBaseUrl = (req.baseUrl() != null && !req.baseUrl().isBlank())
                ? req.baseUrl()
                : (saved != null ? saved.getBaseUrl() : null);
        String normalizedBaseUrl = urlValidator.validateAndNormalizeBaseUrl(rawBaseUrl);

        String rawKey;
        if (req.apiKey() != null && !req.apiKey().isBlank()) {
            rawKey = req.apiKey().trim();
        } else if (saved != null) {
            rawKey = keyCrypto.decrypt(saved.getApiKeyEncrypted());
        } else {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请填写 API Key 后再测试连通性");
        }

        String model = (req.model() != null && !req.model().isBlank())
                ? req.model().trim()
                : (saved != null ? parseModels(saved.getModelsJson()).stream().findFirst().orElse("") : "");
        if (model.isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请至少填写一个模型 ID 后再测试连通性");
        }

        String endpoint = urlValidator.validateAndResolveEndpoint(normalizedBaseUrl, protocol);
        AiCallTarget target = new AiCallTarget(protocol, normalizedBaseUrl, rawKey, model, ReasoningEffort.LOW,
                saved != null ? saved.getName() : "连通性测试");
        try {
            long latencyMs = aiClient.testConnection(target);
            if (saved != null) {
                saved.setLastLatencyMs((int) Math.min(Integer.MAX_VALUE, latencyMs));
                saved.setLastTestedAt(LocalDateTime.now());
                providerRepository.save(saved);
            }
            return new TestAiProviderResultVO(true, latencyMs, endpoint, model,
                    "连接成功，响应耗时 " + latencyMs + " ms");
        } catch (RuntimeException e) {
            String msg = e.getMessage() == null || e.getMessage().isBlank() ? "连通性测试失败" : e.getMessage();
            throw new BusinessException(ErrorCode.INVALID_OPERATION, msg);
        }
    }

    /**
     * 解析当前用户可用于 AI 请求的个人目标与密钥。
     * 未配置或未启用时显式失败，绝不回退服务端全局 .env Key。
     */
    public AiCallTarget requireActiveTarget(Long userId) {
        return requireActiveTarget(userId, null, null, null);
    }

    public AiCallTarget requireActiveTarget(Long userId,
                                            Long overrideProviderId,
                                            String overrideModel,
                                            String overrideEffort) {
        List<UserAiProvider> providers = providerRepository.findByUserIdOrderByIdAsc(userId);
        List<UserAiProvider> enabled = providers.stream()
                .filter(p -> Boolean.TRUE.equals(p.getEnabled()) && !parseModels(p.getModelsJson()).isEmpty())
                .toList();
        if (enabled.isEmpty()) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "请先点击右上角「配置 API」，添加并启用个人供应商与密钥");
        }

        UserAiPreference pref = preferenceRepository.findById(userId).orElse(null);
        UserAiProvider chosen;
        String chosenModel;

        if (overrideProviderId != null) {
            chosen = enabled.stream()
                    .filter(p -> p.getId().equals(overrideProviderId))
                    .findFirst()
                    .orElseThrow(() -> new BusinessException(ErrorCode.DATA_NOT_READY, "所选个人模型供应商不可用，请重新选择或检查启用状态"));
            List<String> models = parseModels(chosen.getModelsJson());
            String trimmedModel = overrideModel == null ? "" : overrideModel.trim();
            if (!trimmedModel.isBlank()) {
                if (!models.contains(trimmedModel)) {
                    throw new BusinessException(ErrorCode.PARAM_ERROR, "所选模型不在该供应商的模型列表中");
                }
                chosenModel = trimmedModel;
            } else {
                chosenModel = models.get(0);
            }
        } else {
            Long prefProviderId = pref != null ? pref.getActiveProviderId() : null;
            chosen = enabled.stream()
                    .filter(p -> p.getId().equals(prefProviderId))
                    .findFirst()
                    .orElse(enabled.get(0));
            List<String> models = parseModels(chosen.getModelsJson());
            String prefModel = pref != null ? pref.getActiveModel() : null;
            chosenModel = (prefModel != null && models.contains(prefModel)) ? prefModel : models.get(0);
        }

        ReasoningEffort defaultEffort = ReasoningEffort.fromCodeOrDefault(
                pref != null ? pref.getReasoningEffort() : null, ReasoningEffort.HIGH);
        ReasoningEffort effort = ReasoningEffort.fromCodeOrDefault(overrideEffort, defaultEffort);

        String decryptedKey = keyCrypto.decrypt(chosen.getApiKeyEncrypted());
        if (decryptedKey == null || decryptedKey.isBlank()) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "个人 API 密钥缺失，请重新填写保存");
        }
        String cleanUrl = urlValidator.validateAndNormalizeBaseUrl(chosen.getBaseUrl());
        return new AiCallTarget(
                AiProtocol.fromCode(chosen.getProtocol()),
                cleanUrl,
                decryptedKey,
                chosenModel,
                effort,
                chosen.getName());
    }

    private UserAiProvider requireOwnedProvider(Long userId, Long providerId) {
        return providerRepository.findByIdAndUserId(providerId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "供应商配置不存在"));
    }

    private UserAiPreference ensureAndRepairPreference(Long userId,
                                                     List<UserAiProvider> allProviders,
                                                     UserAiProvider preferredProvider,
                                                     String preferredModel) {
        UserAiPreference pref = preferenceRepository.findById(userId).orElseGet(() -> {
            UserAiPreference p = new UserAiPreference();
            p.setUserId(userId);
            p.setReasoningEffort(ReasoningEffort.HIGH.code());
            return p;
        });

        List<UserAiProvider> enabled = allProviders.stream()
                .filter(p -> Boolean.TRUE.equals(p.getEnabled()) && !parseModels(p.getModelsJson()).isEmpty())
                .toList();

        if (enabled.isEmpty()) {
            pref.setActiveProviderId(null);
            pref.setActiveModel(null);
        } else {
            UserAiProvider current = enabled.stream()
                    .filter(p -> p.getId().equals(pref.getActiveProviderId()))
                    .findFirst()
                    .orElse(null);

            if (current != null) {
                List<String> models = parseModels(current.getModelsJson());
                if (pref.getActiveModel() == null || !models.contains(pref.getActiveModel())) {
                    pref.setActiveModel(models.get(0));
                }
            } else if (preferredProvider != null && enabled.stream().anyMatch(p -> p.getId().equals(preferredProvider.getId()))) {
                List<String> models = parseModels(preferredProvider.getModelsJson());
                pref.setActiveProviderId(preferredProvider.getId());
                pref.setActiveModel((preferredModel != null && models.contains(preferredModel)) ? preferredModel : models.get(0));
            } else {
                UserAiProvider first = enabled.get(0);
                pref.setActiveProviderId(first.getId());
                pref.setActiveModel(parseModels(first.getModelsJson()).get(0));
            }
        }
        return preferenceRepository.save(pref);
    }

    private UserAiPreferenceVO resolvePreferenceView(List<UserAiProvider> allProviders, UserAiPreference pref) {
        String effort = ReasoningEffort.fromCodeOrDefault(pref != null ? pref.getReasoningEffort() : null, ReasoningEffort.HIGH).code();
        List<UserAiProvider> enabled = allProviders.stream()
                .filter(p -> Boolean.TRUE.equals(p.getEnabled()) && !parseModels(p.getModelsJson()).isEmpty())
                .toList();
        if (enabled.isEmpty()) {
            return new UserAiPreferenceVO(null, null, effort);
        }
        Long targetId = pref != null ? pref.getActiveProviderId() : null;
        UserAiProvider chosen = enabled.stream()
                .filter(p -> p.getId().equals(targetId))
                .findFirst()
                .orElse(enabled.get(0));
        List<String> models = parseModels(chosen.getModelsJson());
        String model = (pref != null && pref.getActiveModel() != null && models.contains(pref.getActiveModel()))
                ? pref.getActiveModel()
                : models.get(0);
        return new UserAiPreferenceVO(chosen.getId(), model, effort);
    }

    private UserAiPreferenceVO toPreferenceVo(UserAiPreference pref) {
        return new UserAiPreferenceVO(pref.getActiveProviderId(), pref.getActiveModel(),
                ReasoningEffort.fromCodeOrDefault(pref.getReasoningEffort(), ReasoningEffort.HIGH).code());
    }

    private UserAiProviderVO toProviderVo(UserAiProvider p) {
        return new UserAiProviderVO(
                p.getId(),
                p.getName(),
                p.getProtocol(),
                p.getBaseUrl(),
                p.getApiKeyHint(),
                parseModels(p.getModelsJson()),
                Boolean.TRUE.equals(p.getEnabled()),
                p.getLastLatencyMs(),
                p.getLastTestedAt(),
                p.getUpdatedAt());
    }

    private List<String> sanitizeModels(List<String> rawModels) {
        if (rawModels == null || rawModels.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请至少添加一个模型 ID");
        }
        LinkedHashSet<String> deduped = new LinkedHashSet<>();
        for (String item : rawModels) {
            if (item == null) continue;
            String trimmed = item.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.length() > MAX_MODEL_NAME_LENGTH) {
                throw new BusinessException(ErrorCode.PARAM_ERROR, "单个模型 ID 不能超过 120 字符");
            }
            deduped.add(trimmed);
        }
        if (deduped.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请至少添加一个有效模型 ID");
        }
        return new ArrayList<>(deduped);
    }

    private String serializeModels(List<String> models) {
        try {
            return objectMapper.writeValueAsString(models);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化模型列表失败", e);
        }
    }

    List<String> parseModels(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (JsonProcessingException e) {
            log.warn("解析供应商模型列表 JSON 失败");
            return List.of();
        }
    }
}
