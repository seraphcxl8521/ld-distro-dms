package com.ld.dms.integration.application.channel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.audit.SecurityAuditEvent;
import com.ld.dms.common.audit.SecurityAuditLogger;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.security.PiiCryptoService;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.integration.domain.ChannelStatus;
import com.ld.dms.integration.domain.ChannelType;
import com.ld.dms.integration.infrastructure.mapper.ChannelConfigMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 租户渠道配置管理与密钥治理：MALL_WEBHOOK 服务端生成高熵凭据并一次性回显、立即轮换；
 * PAYOUT_* 密文管理且永不回显；所有写操作记录安全审计（不含明文密钥）。
 */
@Service
public class ChannelConfigService {

    private static final Pattern CHANNEL_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{2,64}$");
    private static final String CHANNEL_TENANT = "tenant";
    private static final String TARGET_TYPE = "CHANNEL_CONFIG";
    private static final String RESULT_SUCCESS = "SUCCESS";
    private static final String ACTION_CREATE = "CHANNEL_CREATE";
    private static final String ACTION_UPDATE = "CHANNEL_UPDATE";
    private static final String ACTION_STATUS_UPDATE = "CHANNEL_STATUS_UPDATE";
    private static final String ACTION_SECRET_ROTATE = "CHANNEL_SECRET_ROTATE";
    private static final String ACTION_DELETE = "CHANNEL_DELETE";
    private static final String DUPLICATE_MESSAGE = "渠道编码或 AppKey 已存在";
    private static final int APP_KEY_BYTES = 12;
    private static final int SECRET_BYTES = 32;

    private final ChannelConfigMapper channelConfigMapper;
    private final PiiCryptoService piiCryptoService;
    private final ObjectMapper objectMapper;
    private final SecureRandom secureRandom = new SecureRandom();

    public ChannelConfigService(ChannelConfigMapper channelConfigMapper,
                                PiiCryptoService piiCryptoService,
                                ObjectMapper objectMapper) {
        this.channelConfigMapper = channelConfigMapper;
        this.piiCryptoService = piiCryptoService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ChannelSecretCreatedView createChannel(CreateChannelCommand cmd, long operatorUserId) {
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "创建渠道命令不能为空");
        }
        if (cmd.channelType() == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "渠道类型不能为空");
        }
        String channelCode = validateChannelCode(cmd.channelCode());
        String extraConfigJson = normalizeOptionalJson(cmd.extraConfigJson());
        long tenantId = TenantContext.requireTenantId();

        ChannelType type = cmd.channelType();
        String appKey;
        String plainSecret;
        if (type.isMallWebhook()) {
            appKey = generateAppKey();
            plainSecret = generateSecret();
        } else {
            if (isBlank(cmd.appKey())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "AppKey 不能为空");
            }
            if (isBlank(cmd.secret())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "密钥不能为空");
            }
            appKey = cmd.appKey().trim();
            plainSecret = null;
        }
        String secretEncrypted = piiCryptoService.encrypt(type.isMallWebhook() ? plainSecret : cmd.secret());

        LocalDateTime now = LocalDateTime.now();
        ChannelConfigEntity entity = new ChannelConfigEntity();
        entity.setTenantId(tenantId);
        entity.setChannelType(type.name());
        entity.setChannelCode(channelCode);
        entity.setAppKey(appKey);
        entity.setSecretEncrypted(secretEncrypted);
        entity.setExtraConfigJson(extraConfigJson);
        entity.setStatus(ChannelStatus.ACTIVE.name());
        entity.setDeletedAt(null);
        entity.setDeleteToken(0L);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            channelConfigMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CONFLICT, DUPLICATE_MESSAGE);
        }

        audit(tenantId, operatorUserId, ACTION_CREATE, entity.getId(), describe(type, channelCode));
        return new ChannelSecretCreatedView(toView(entity), plainSecret);
    }

    public List<ChannelConfigView> listChannels(ChannelType channelType, ChannelStatus status) {
        long tenantId = TenantContext.requireTenantId();
        LambdaQueryWrapper<ChannelConfigEntity> query = new LambdaQueryWrapper<ChannelConfigEntity>()
                .eq(ChannelConfigEntity::getTenantId, tenantId)
                .eq(ChannelConfigEntity::getDeleteToken, 0L);
        if (channelType != null) {
            query.eq(ChannelConfigEntity::getChannelType, channelType.name());
        }
        if (status != null) {
            query.eq(ChannelConfigEntity::getStatus, status.name());
        }
        query.orderByDesc(ChannelConfigEntity::getId);
        List<ChannelConfigEntity> rows = channelConfigMapper.selectList(query);
        return rows == null ? List.of() : rows.stream().map(ChannelConfigService::toView).toList();
    }

    public ChannelConfigView getChannel(long id) {
        long tenantId = TenantContext.requireTenantId();
        return toView(requireChannel(tenantId, id));
    }

    @Transactional
    public ChannelConfigView updateChannel(long id, UpdateChannelCommand cmd, long operatorUserId) {
        if (cmd == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "更新渠道命令不能为空");
        }
        String normalizedExtra = cmd.extraConfigJson() == null ? null : normalizeOptionalJson(cmd.extraConfigJson());
        long tenantId = TenantContext.requireTenantId();
        ChannelConfigEntity existing = requireChannel(tenantId, id);
        ChannelType type = ChannelType.valueOf(existing.getChannelType());

        String newAppKey = existing.getAppKey();
        String newSecretEncrypted = existing.getSecretEncrypted();
        String newExtraConfigJson = existing.getExtraConfigJson();
        if (type.isMallWebhook()) {
            boolean appKeyChanged = !isBlank(cmd.appKey()) && !cmd.appKey().trim().equals(existing.getAppKey());
            if (appKeyChanged || !isBlank(cmd.secret())) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY,
                        "商城回调渠道不支持直接修改 AppKey 或密钥，请使用轮换密钥");
            }
        } else {
            if (!isBlank(cmd.appKey())) {
                newAppKey = cmd.appKey().trim();
            }
            if (!isBlank(cmd.secret())) {
                newSecretEncrypted = piiCryptoService.encrypt(cmd.secret());
            }
        }
        if (cmd.extraConfigJson() != null) {
            newExtraConfigJson = normalizedExtra;
        }

        LocalDateTime now = LocalDateTime.now();
        try {
            channelConfigMapper.update(null, new LambdaUpdateWrapper<ChannelConfigEntity>()
                    .eq(ChannelConfigEntity::getTenantId, tenantId)
                    .eq(ChannelConfigEntity::getId, id)
                    .eq(ChannelConfigEntity::getDeleteToken, 0L)
                    .set(ChannelConfigEntity::getAppKey, newAppKey)
                    .set(ChannelConfigEntity::getSecretEncrypted, newSecretEncrypted)
                    .set(ChannelConfigEntity::getExtraConfigJson, newExtraConfigJson)
                    .set(ChannelConfigEntity::getUpdatedAt, now));
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.CONFLICT, DUPLICATE_MESSAGE);
        }
        existing.setAppKey(newAppKey);
        existing.setSecretEncrypted(newSecretEncrypted);
        existing.setExtraConfigJson(newExtraConfigJson);
        existing.setUpdatedAt(now);
        audit(tenantId, operatorUserId, ACTION_UPDATE, id, describe(type, existing.getChannelCode()));
        return toView(existing);
    }

    @Transactional
    public ChannelConfigView updateStatus(long id, ChannelStatus targetStatus, long operatorUserId) {
        if (targetStatus == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "渠道状态不能为空");
        }
        long tenantId = TenantContext.requireTenantId();
        ChannelConfigEntity existing = requireChannel(tenantId, id);
        LocalDateTime now = LocalDateTime.now();
        channelConfigMapper.update(null, new LambdaUpdateWrapper<ChannelConfigEntity>()
                .eq(ChannelConfigEntity::getTenantId, tenantId)
                .eq(ChannelConfigEntity::getId, id)
                .eq(ChannelConfigEntity::getDeleteToken, 0L)
                .set(ChannelConfigEntity::getStatus, targetStatus.name())
                .set(ChannelConfigEntity::getUpdatedAt, now));
        existing.setStatus(targetStatus.name());
        existing.setUpdatedAt(now);
        audit(tenantId, operatorUserId, ACTION_STATUS_UPDATE, id,
                describe(ChannelType.valueOf(existing.getChannelType()), existing.getChannelCode())
                        + ", status=" + targetStatus.name());
        return toView(existing);
    }

    @Transactional
    public ChannelSecretCreatedView rotateSecret(long id, long operatorUserId) {
        long tenantId = TenantContext.requireTenantId();
        ChannelConfigEntity existing = requireChannel(tenantId, id);
        if (!ChannelType.MALL_WEBHOOK.name().equals(existing.getChannelType())) {
            throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "仅商城回调渠道支持轮换密钥");
        }
        String plainSecret = generateSecret();
        String secretEncrypted = piiCryptoService.encrypt(plainSecret);
        LocalDateTime now = LocalDateTime.now();
        channelConfigMapper.update(null, new LambdaUpdateWrapper<ChannelConfigEntity>()
                .eq(ChannelConfigEntity::getTenantId, tenantId)
                .eq(ChannelConfigEntity::getId, id)
                .eq(ChannelConfigEntity::getDeleteToken, 0L)
                .set(ChannelConfigEntity::getSecretEncrypted, secretEncrypted)
                .set(ChannelConfigEntity::getUpdatedAt, now));
        existing.setSecretEncrypted(secretEncrypted);
        existing.setUpdatedAt(now);
        audit(tenantId, operatorUserId, ACTION_SECRET_ROTATE, id,
                describe(ChannelType.MALL_WEBHOOK, existing.getChannelCode()));
        return new ChannelSecretCreatedView(toView(existing), plainSecret);
    }

    @Transactional
    public void deleteChannel(long id, long operatorUserId) {
        long tenantId = TenantContext.requireTenantId();
        ChannelConfigEntity existing = requireChannel(tenantId, id);
        LocalDateTime now = LocalDateTime.now();
        channelConfigMapper.update(null, new LambdaUpdateWrapper<ChannelConfigEntity>()
                .eq(ChannelConfigEntity::getTenantId, tenantId)
                .eq(ChannelConfigEntity::getId, id)
                .eq(ChannelConfigEntity::getDeleteToken, 0L)
                .set(ChannelConfigEntity::getDeletedAt, now)
                .set(ChannelConfigEntity::getDeleteToken, id)
                .set(ChannelConfigEntity::getStatus, ChannelStatus.INACTIVE.name())
                .set(ChannelConfigEntity::getUpdatedAt, now));
        audit(tenantId, operatorUserId, ACTION_DELETE, id,
                describe(ChannelType.valueOf(existing.getChannelType()), existing.getChannelCode()));
    }

    /**
     * 供开放回调验签按 X-App-Key 跨租户反查活跃商城回调渠道（受控白名单：仅限本方法在 ignore 作用域运行）。
     */
    public Optional<ChannelConfigEntity> findActiveMallWebhookByAppKey(String appKey) {
        if (isBlank(appKey)) {
            return Optional.empty();
        }
        return TenantContext.runIgnoreTenant(() -> Optional.ofNullable(channelConfigMapper.selectOne(
                new LambdaQueryWrapper<ChannelConfigEntity>()
                        .eq(ChannelConfigEntity::getChannelType, ChannelType.MALL_WEBHOOK.name())
                        .eq(ChannelConfigEntity::getAppKey, appKey)
                        .eq(ChannelConfigEntity::getDeleteToken, 0L)
                        .eq(ChannelConfigEntity::getStatus, ChannelStatus.ACTIVE.name()))));
    }

    private ChannelConfigEntity requireChannel(long tenantId, long id) {
        ChannelConfigEntity entity = channelConfigMapper.selectOne(new LambdaQueryWrapper<ChannelConfigEntity>()
                .eq(ChannelConfigEntity::getTenantId, tenantId)
                .eq(ChannelConfigEntity::getId, id)
                .eq(ChannelConfigEntity::getDeleteToken, 0L));
        if (entity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "渠道配置不存在");
        }
        return entity;
    }

    private static String validateChannelCode(String channelCode) {
        if (isBlank(channelCode)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "渠道编码不能为空");
        }
        String trimmed = channelCode.trim();
        if (!CHANNEL_CODE_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "渠道编码须为 2-64 位字母、数字、下划线或连字符");
        }
        return trimmed;
    }

    private String normalizeOptionalJson(String json) {
        if (isBlank(json)) {
            return null;
        }
        String trimmed = json.trim();
        try {
            objectMapper.readTree(trimmed);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "扩展配置不是合法的 JSON");
        }
        return trimmed;
    }

    private String generateAppKey() {
        byte[] bytes = new byte[APP_KEY_BYTES];
        secureRandom.nextBytes(bytes);
        return "ak_" + HexFormat.of().formatHex(bytes);
    }

    private String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String describe(ChannelType type, String channelCode) {
        return "channelType=" + type.name() + ", channelCode=" + channelCode;
    }

    private static void audit(long tenantId, long operatorUserId, String action, Long targetId, String detail) {
        SecurityAuditLogger.log(new SecurityAuditEvent(
                null, CHANNEL_TENANT, tenantId, operatorUserId, action, TARGET_TYPE,
                targetId == null ? "" : String.valueOf(targetId),
                RESULT_SUCCESS, null, detail));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static ChannelConfigView toView(ChannelConfigEntity entity) {
        return new ChannelConfigView(
                entity.getId() == null ? 0L : entity.getId(),
                ChannelType.valueOf(entity.getChannelType()),
                entity.getChannelCode(),
                entity.getAppKey(),
                !isBlank(entity.getSecretEncrypted()),
                entity.getExtraConfigJson(),
                ChannelStatus.valueOf(entity.getStatus()),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
