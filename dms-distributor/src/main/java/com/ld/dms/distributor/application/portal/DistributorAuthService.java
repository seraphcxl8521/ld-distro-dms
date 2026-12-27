package com.ld.dms.distributor.application.portal;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.outbox.OutboxEvent;
import com.ld.dms.common.outbox.OutboxEventPublisher;
import com.ld.dms.common.security.DataMasker;
import com.ld.dms.common.security.PasswordPolicy;
import com.ld.dms.common.security.PasswordService;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.distributor.domain.DistributorCodeGenerator;
import com.ld.dms.distributor.domain.DistributorEntity;
import com.ld.dms.distributor.domain.DistributorStatus;
import com.ld.dms.distributor.domain.DistributorTreeConstants;
import com.ld.dms.distributor.domain.MobileValidator;
import com.ld.dms.distributor.domain.TierEntity;
import com.ld.dms.distributor.infrastructure.mapper.DistributorMapper;
import com.ld.dms.distributor.infrastructure.mapper.TierMapper;
import com.ld.dms.tenant.api.DistributorAuthSessionFacade;
import com.ld.dms.tenant.api.LoginAttemptFacade;
import com.ld.dms.tenant.api.TenantQueryFacade;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.TenantStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 分销商移动端认证服务：注册入驻（自动通过/人工审核/拒绝重申）、防枚举登录、登出与修改密码。
 * 所有数据访问均绑定租户上下文；日志与审计严禁输出明文手机号、密码或 Token。
 */
@Service
public class DistributorAuthService {

    private static final String CHANNEL_DISTRIBUTOR = "distributor";
    private static final String TARGET_DISTRIBUTOR = "DISTRIBUTOR";
    private static final String RESULT_SUCCESS = "SUCCESS";
    private static final String RESULT_FAIL = "FAIL";

    private static final String ACTION_LOGIN = "DISTRIBUTOR_LOGIN";
    private static final String ACTION_LOGOUT = "DISTRIBUTOR_LOGOUT";
    private static final String ACTION_CHANGE_PASSWORD = "DISTRIBUTOR_CHANGE_PASSWORD";

    private static final String EVENT_TYPE_ACTIVATED = "DistributorActivated";
    private static final String AGGREGATE_TYPE_DISTRIBUTOR = "DISTRIBUTOR";
    private static final int CODE_GENERATE_MAX_ATTEMPTS = 5;
    private static final int NICKNAME_MAX_LENGTH = 64;
    private static final String FIELD_REJECT_REASON = "rejectReason";
    private static final String FIELD_LAST_REJECT_REASON = "lastRejectReason";
    private static final String FIELD_RESUBMIT_COUNT = "resubmitCount";

    private final TenantQueryFacade tenantQueryFacade;
    private final DistributorMapper distributorMapper;
    private final TierMapper tierMapper;
    private final PasswordService passwordService;
    private final PiiCryptoService piiCryptoService;
    private final LoginAttemptFacade loginAttemptFacade;
    private final DistributorAuthSessionFacade authSessionFacade;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider;

    public DistributorAuthService(TenantQueryFacade tenantQueryFacade,
                                  DistributorMapper distributorMapper,
                                  TierMapper tierMapper,
                                  PasswordService passwordService,
                                  PiiCryptoService piiCryptoService,
                                  LoginAttemptFacade loginAttemptFacade,
                                  DistributorAuthSessionFacade authSessionFacade,
                                  ObjectMapper objectMapper,
                                  ObjectProvider<OutboxEventPublisher> outboxEventPublisherProvider) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.distributorMapper = distributorMapper;
        this.tierMapper = tierMapper;
        this.passwordService = passwordService;
        this.piiCryptoService = piiCryptoService;
        this.loginAttemptFacade = loginAttemptFacade;
        this.authSessionFacade = authSessionFacade;
        this.objectMapper = objectMapper;
        this.outboxEventPublisherProvider = outboxEventPublisherProvider;
    }

    @Transactional
    public DistributorRegisterResult register(DistributorRegisterCommand command, String clientIp) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "注册命令不能为空");
        }
        TenantSummary tenant = tenantQueryFacade.findByCode(command.tenantCode())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "租户不存在"));
        if (tenant.status() != TenantStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
        long tenantId = tenant.id();
        return TenantContext.runInTenant(tenantId, () -> registerInTenant(tenantId, command));
    }

    public DistributorLoginResult login(DistributorLoginCommand command, String clientIp) {
        if (command == null || isBlank(command.mobile()) || command.password() == null) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        TenantSummary tenant = tenantQueryFacade.findByCode(command.tenantCode())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        if (tenant.status() != TenantStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.TENANT_SUSPENDED);
        }
        long tenantId = tenant.id();
        return TenantContext.runInTenant(tenantId, () -> loginInTenant(tenantId, command, clientIp));
    }

    public void logout(long distributorId) {
        authSessionFacade.kickout(distributorId);
        audit(TenantContext.getTenantId(), distributorId, ACTION_LOGOUT, String.valueOf(distributorId),
                RESULT_SUCCESS, null, null);
    }

    @Transactional
    public void changePassword(long distributorId, DistributorChangePasswordCommand command, String clientIp) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "修改密码命令不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        DistributorEntity entity = distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at"));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分销商不存在");
        }
        if (!passwordService.matches(command.oldPassword(), entity.getPasswordHash())) {
            audit(tenantId, distributorId, ACTION_CHANGE_PASSWORD, String.valueOf(distributorId),
                    RESULT_FAIL, clientIp, "old password mismatch");
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "原密码不正确");
        }
        PasswordPolicy.validate(command.newPassword());
        distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("id", distributorId)
                .isNull("deleted_at")
                .set("password_hash", passwordService.encode(command.newPassword())));
        authSessionFacade.kickout(distributorId);
        audit(tenantId, distributorId, ACTION_CHANGE_PASSWORD, String.valueOf(distributorId),
                RESULT_SUCCESS, clientIp, "password changed");
    }

    private DistributorRegisterResult registerInTenant(long tenantId, DistributorRegisterCommand command) {
        String mobile = MobileValidator.normalizeAndValidate(command.mobile());
        PasswordPolicy.validate(command.password());
        String nickname = normalizeNickname(command.nickname());
        String mobileHash = piiCryptoService.hmacBlindIndex(mobile);

        DistributorEntity existing = distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("mobile_hash", mobileHash)
                .isNull("deleted_at"));
        if (existing != null && existing.getStatus() != DistributorStatus.REJECTED) {
            throw new BusinessException(ErrorCode.CONFLICT, "该手机号已注册");
        }

        long parentId = DistributorTreeConstants.ROOT_PARENT_ID;
        String ancestorPath = DistributorTreeConstants.ROOT_ANCESTOR_PATH;
        int depth = 0;
        if (!isBlank(command.inviteCode())) {
            QueryWrapper<DistributorEntity> parentQuery = new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("invite_code", command.inviteCode().trim())
                    .isNull("deleted_at");
            if (existing != null) {
                parentQuery.ne("id", existing.getId());
            }
            DistributorEntity parent = distributorMapper.selectOne(parentQuery);
            if (parent == null || parent.getStatus() != DistributorStatus.ACTIVE) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "邀请码无效或邀请人不可用");
            }
            int parentDepth = parent.getDepth() == null ? 0 : parent.getDepth();
            if (parentDepth + 1 > DistributorTreeConstants.MAX_TREE_DEPTH) {
                throw new BusinessException(ErrorCode.DISTRIBUTOR_TREE_DEPTH_EXCEEDED);
            }
            String parentPath = parent.getAncestorPath() == null
                    ? DistributorTreeConstants.ROOT_ANCESTOR_PATH : parent.getAncestorPath();
            parentId = parent.getId();
            ancestorPath = parentPath + parent.getId() + "/";
            depth = parentDepth + 1;
        }

        boolean autoApprove = tenantQueryFacade.getTenantSetting(tenantId).autoApproveDistributor();
        DistributorStatus status = autoApprove ? DistributorStatus.ACTIVE : DistributorStatus.PENDING;
        Long tierId = null;
        int tierLevel = 0;
        if (autoApprove) {
            TierEntity lowestTier = findLowestTier(tenantId);
            if (lowestTier != null) {
                tierId = lowestTier.getId();
                tierLevel = lowestTier.getTierLevel() == null ? 0 : lowestTier.getTierLevel();
            }
        }
        String encodedPassword = passwordService.encode(command.password());

        DistributorEntity entity;
        if (existing == null) {
            entity = new DistributorEntity();
            entity.setTenantId(tenantId);
            entity.setDistributorNo(generateUniqueDistributorNo(tenantId));
            entity.setInviteCode(generateUniqueInviteCode(tenantId));
            entity.setMobileEncrypted(piiCryptoService.encrypt(mobile));
            entity.setMobileHash(mobileHash);
            entity.setMobileMasked(DataMasker.maskMobile(mobile));
            entity.setPasswordHash(encodedPassword);
            entity.setNickname(nickname);
            entity.setParentId(parentId);
            entity.setAncestorPath(ancestorPath);
            entity.setDepth(depth);
            entity.setTierId(tierId);
            entity.setTierLevel(tierLevel);
            entity.setStatus(status);
            entity.setSettledSalesAmount(0L);
            entity.setSettledOrderCount(0);
            entity.setDirectActiveCount(0);
            entity.setDeleteToken(0L);
            try {
                distributorMapper.insert(entity);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.CONFLICT, "该手机号已注册");
            }
        } else {
            entity = existing;
            String extraJson = mergeResubmitExtraJson(existing.getExtraJson());
            try {
                distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", existing.getId())
                        .isNull("deleted_at")
                        .set("password_hash", encodedPassword)
                        .set("nickname", nickname)
                        .set("parent_id", parentId)
                        .set("ancestor_path", ancestorPath)
                        .set("depth", depth)
                        .set("tier_id", tierId)
                        .set("tier_level", tierLevel)
                        .set("status", status)
                        .set("extra_json", extraJson));
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.CONFLICT, "该手机号已注册");
            }
            entity.setPasswordHash(encodedPassword);
            entity.setNickname(nickname);
            entity.setParentId(parentId);
            entity.setAncestorPath(ancestorPath);
            entity.setDepth(depth);
            entity.setTierId(tierId);
            entity.setTierLevel(tierLevel);
            entity.setStatus(status);
            entity.setExtraJson(extraJson);
        }

        if (autoApprove) {
            if (parentId > DistributorTreeConstants.ROOT_PARENT_ID) {
                distributorMapper.update(null, new UpdateWrapper<DistributorEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("id", parentId)
                        .isNull("deleted_at")
                        .setSql("direct_active_count = direct_active_count + 1"));
            }
            publishDistributorActivated(tenantId, entity.getId());
        }
        return new DistributorRegisterResult(entity.getId(), entity.getDistributorNo(),
                entity.getInviteCode(), status);
    }

    private DistributorLoginResult loginInTenant(long tenantId, DistributorLoginCommand command, String clientIp) {
        String mobile = MobileValidator.normalizeAndValidate(command.mobile());
        String mobileHash = piiCryptoService.hmacBlindIndex(mobile);
        loginAttemptFacade.checkNotLocked(CHANNEL_DISTRIBUTOR, tenantId, mobileHash);

        DistributorEntity entity = distributorMapper.selectOne(new QueryWrapper<DistributorEntity>()
                .eq("tenant_id", tenantId)
                .eq("mobile_hash", mobileHash)
                .isNull("deleted_at"));
        if (entity == null || !passwordService.matches(command.password(), entity.getPasswordHash())) {
            loginAttemptFacade.recordFailure(CHANNEL_DISTRIBUTOR, tenantId, mobileHash);
            audit(tenantId, entity == null ? null : entity.getId(), ACTION_LOGIN,
                    entity == null ? null : String.valueOf(entity.getId()), RESULT_FAIL, clientIp,
                    "invalid credentials");
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptFacade.clearFailures(CHANNEL_DISTRIBUTOR, tenantId, mobileHash);

        DistributorStatus status = entity.getStatus();
        if (status == DistributorStatus.PENDING) {
            audit(tenantId, entity.getId(), ACTION_LOGIN, String.valueOf(entity.getId()), RESULT_FAIL, clientIp,
                    "status=PENDING");
            throw new BusinessException(ErrorCode.DISTRIBUTOR_PENDING, "分销商入驻审核中");
        }
        if (status == DistributorStatus.REJECTED) {
            audit(tenantId, entity.getId(), ACTION_LOGIN, String.valueOf(entity.getId()), RESULT_FAIL, clientIp,
                    "status=REJECTED");
            String reason = extractRejectReason(entity.getExtraJson());
            throw new BusinessException(ErrorCode.DISTRIBUTOR_REJECTED,
                    reason == null ? ErrorCode.DISTRIBUTOR_REJECTED.message() : "入驻申请已拒绝：" + reason);
        }
        if (status == DistributorStatus.FROZEN || status == DistributorStatus.TERMINATED) {
            audit(tenantId, entity.getId(), ACTION_LOGIN, String.valueOf(entity.getId()), RESULT_FAIL, clientIp,
                    "status=" + status);
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED,
                    status == DistributorStatus.FROZEN ? "账号已被冻结" : "账号已清退");
        }
        String token = authSessionFacade.issueToken(tenantId, entity.getId());
        audit(tenantId, entity.getId(), ACTION_LOGIN, String.valueOf(entity.getId()), RESULT_SUCCESS, clientIp,
                "status=ACTIVE");
        return new DistributorLoginResult(token, tenantId, entity.getId(), entity.getDistributorNo(),
                DistributorStatus.ACTIVE);
    }

    private TierEntity findLowestTier(long tenantId) {
        return tierMapper.selectOne(new QueryWrapper<TierEntity>()
                .eq("tenant_id", tenantId)
                .isNull("deleted_at")
                .orderByAsc("tier_level")
                .orderByAsc("id")
                .last("LIMIT 1"));
    }

    private String generateUniqueDistributorNo(long tenantId) {
        for (int i = 0; i < CODE_GENERATE_MAX_ATTEMPTS; i++) {
            String candidate = DistributorCodeGenerator.generateDistributorNo();
            Long count = distributorMapper.selectCount(new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("distributor_no", candidate)
                    .isNull("deleted_at"));
            if (count == null || count == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ErrorCode.INTERNAL_ERROR, "生成分销商编号失败");
    }

    private String generateUniqueInviteCode(long tenantId) {
        for (int i = 0; i < CODE_GENERATE_MAX_ATTEMPTS; i++) {
            String candidate = DistributorCodeGenerator.generateInviteCode();
            Long count = distributorMapper.selectCount(new QueryWrapper<DistributorEntity>()
                    .eq("tenant_id", tenantId)
                    .eq("invite_code", candidate)
                    .isNull("deleted_at"));
            if (count == null || count == 0) {
                return candidate;
            }
        }
        throw new BusinessException(ErrorCode.INTERNAL_ERROR, "生成邀请码失败");
    }

    private void publishDistributorActivated(long tenantId, long distributorId) {
        OutboxEventPublisher publisher = outboxEventPublisherProvider.getIfAvailable();
        if (publisher == null) {
            return;
        }
        OutboxEvent event = new OutboxEvent();
        event.setTenantId(tenantId);
        event.setAggregateType(AGGREGATE_TYPE_DISTRIBUTOR);
        event.setAggregateId(distributorId);
        event.setEventType(EVENT_TYPE_ACTIVATED);
        event.setPayloadJson(serializeActivatedPayload(tenantId, distributorId));
        event.setStatus(OutboxEvent.Status.NEW);
        event.setRetryCount(0);
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        publisher.publish(event);
    }

    private String serializeActivatedPayload(long tenantId, long distributorId) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "tenant_id", tenantId,
                    "distributor_id", distributorId));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("DistributorActivated 事件序列化失败", e);
        }
    }

    private String mergeResubmitExtraJson(String oldExtraJson) {
        Map<String, Object> merged = new LinkedHashMap<>();
        String previousRejectReason = extractRejectReason(oldExtraJson);
        int resubmitCount = 0;
        if (!isBlank(oldExtraJson)) {
            try {
                JsonNode node = objectMapper.readTree(oldExtraJson);
                if (node != null && node.isObject()) {
                    if (previousRejectReason == null && node.hasNonNull(FIELD_LAST_REJECT_REASON)) {
                        previousRejectReason = node.get(FIELD_LAST_REJECT_REASON).asText(null);
                    }
                    JsonNode countNode = node.get(FIELD_RESUBMIT_COUNT);
                    if (countNode != null && countNode.isIntegralNumber()) {
                        resubmitCount = countNode.asInt();
                    }
                }
            } catch (JsonProcessingException ignored) {
                // 历史 extraJson 非法时仅保留空记录，不阻断重申
            }
        }
        if (previousRejectReason != null) {
            merged.put(FIELD_LAST_REJECT_REASON, previousRejectReason);
        }
        merged.put(FIELD_RESUBMIT_COUNT, resubmitCount + 1);
        try {
            return objectMapper.writeValueAsString(merged);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("extraJson 序列化失败", e);
        }
    }

    private String extractRejectReason(String extraJson) {
        if (isBlank(extraJson)) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(extraJson);
            if (node == null || !node.isObject()) {
                return null;
            }
            JsonNode reason = node.get(FIELD_REJECT_REASON);
            if (reason == null || reason.isNull()) {
                return null;
            }
            String text = reason.asText();
            return isBlank(text) ? null : text;
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String normalizeNickname(String nickname) {
        if (isBlank(nickname)) {
            return null;
        }
        String trimmed = nickname.trim();
        if (trimmed.length() > NICKNAME_MAX_LENGTH) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "昵称长度不能超过 64 个字符");
        }
        return trimmed;
    }

    private static void audit(Long tenantId, Long operatorId, String action, String targetId,
                              String result, String clientIp, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, CHANNEL_DISTRIBUTOR, tenantId, operatorId, action, TARGET_DISTRIBUTOR, targetId,
                result, clientIp, detail));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
