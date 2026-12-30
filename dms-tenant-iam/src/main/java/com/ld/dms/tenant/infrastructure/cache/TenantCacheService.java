package com.ld.dms.tenant.infrastructure.cache;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.tenant.api.TenantBrandingView;
import com.ld.dms.tenant.api.TenantSettingSnapshot;
import com.ld.dms.tenant.api.TenantSummary;
import com.ld.dms.tenant.domain.TenantEntity;
import com.ld.dms.tenant.domain.TenantSettingEntity;
import com.ld.dms.tenant.infrastructure.mapper.TenantMapper;
import com.ld.dms.tenant.infrastructure.mapper.TenantSettingMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * 租户基础信息与业务规则配置的 Redis 短缓存（默认 5 分钟）；未命中时回源持久层。
 * 租户停用、配置变更后由调用方主动失效对应 Key。
 */
@Component
public class TenantCacheService {

    public static final Duration DEFAULT_TTL = Duration.ofMinutes(5);

    private static final String TENANT_ID_KEY_PREFIX = "dms:iam:tenant:id:";
    private static final String TENANT_CODE_KEY_PREFIX = "dms:iam:tenant:code:";
    private static final String TENANT_SETTING_KEY_PREFIX = "dms:iam:tenant:setting:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final TenantMapper tenantMapper;
    private final TenantSettingMapper tenantSettingMapper;

    public TenantCacheService(StringRedisTemplate redisTemplate,
                              ObjectMapper objectMapper,
                              TenantMapper tenantMapper,
                              TenantSettingMapper tenantSettingMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.tenantMapper = tenantMapper;
        this.tenantSettingMapper = tenantSettingMapper;
    }

    public TenantSummary getTenant(long tenantId) {
        if (tenantId <= 0) {
            return null;
        }
        String key = tenantIdKey(tenantId);
        TenantSummary cached = read(key, TenantSummary.class);
        if (cached != null) {
            return cached;
        }
        TenantEntity entity = tenantMapper.selectOne(new QueryWrapper<TenantEntity>()
                .eq("id", tenantId)
                .isNull("deleted_at"));
        if (entity == null) {
            return null;
        }
        TenantSummary summary = toSummary(entity);
        write(key, summary);
        return summary;
    }

    public Optional<TenantSummary> findByCode(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            return Optional.empty();
        }
        String key = tenantCodeKey(tenantCode);
        TenantSummary cached = read(key, TenantSummary.class);
        if (cached != null) {
            return Optional.of(cached);
        }
        TenantEntity entity = tenantMapper.selectOne(new QueryWrapper<TenantEntity>()
                .eq("tenant_code", tenantCode)
                .isNull("deleted_at"));
        if (entity == null) {
            return Optional.empty();
        }
        TenantSummary summary = toSummary(entity);
        write(key, summary);
        return Optional.of(summary);
    }

    public TenantSettingSnapshot getTenantSetting(long tenantId) {
        if (tenantId <= 0) {
            return null;
        }
        String key = tenantSettingKey(tenantId);
        TenantSettingSnapshot cached = read(key, TenantSettingSnapshot.class);
        if (cached != null) {
            return cached;
        }
        TenantSettingEntity entity = TenantContext.runInTenant(tenantId, () ->
                tenantSettingMapper.selectOne(new QueryWrapper<TenantSettingEntity>()
                        .eq("tenant_id", tenantId)
                        .isNull("deleted_at")));
        if (entity == null) {
            return null;
        }
        TenantSettingSnapshot snapshot = toSettingSnapshot(tenantId, entity);
        write(key, snapshot);
        return snapshot;
    }

    public TenantBrandingView getBranding(long tenantId) {
        if (tenantId <= 0) {
            return null;
        }
        TenantEntity entity = tenantMapper.selectOne(new QueryWrapper<TenantEntity>()
                .eq("id", tenantId)
                .isNull("deleted_at"));
        if (entity == null) {
            return null;
        }
        return new TenantBrandingView(entity.getId(), entity.getTenantName(),
                entity.getLogoUrl(), entity.getThemeColor());
    }

    public void evictTenant(long tenantId, String tenantCode) {
        if (tenantId > 0) {
            redisTemplate.delete(tenantIdKey(tenantId));
        }
        if (tenantCode != null && !tenantCode.isBlank()) {
            redisTemplate.delete(tenantCodeKey(tenantCode));
        }
    }

    public void evictTenantSetting(long tenantId) {
        if (tenantId > 0) {
            redisTemplate.delete(tenantSettingKey(tenantId));
        }
    }

    private <T> T read(String key, Class<T> type) {
        String json = redisTemplate.opsForValue().get(key);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            redisTemplate.delete(key);
            return null;
        }
    }

    private void write(String key, Object value) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(value), DEFAULT_TTL);
        } catch (JsonProcessingException e) {
            // 序列化失败时不写缓存，直接返回已查到的数据
        }
    }

    private static TenantSummary toSummary(TenantEntity entity) {
        return new TenantSummary(entity.getId(), entity.getTenantCode(), entity.getTenantName(), entity.getStatus());
    }

    private static TenantSettingSnapshot toSettingSnapshot(long tenantId, TenantSettingEntity entity) {
        return new TenantSettingSnapshot(
                tenantId,
                Boolean.TRUE.equals(entity.getAutoApproveDistributor()),
                Boolean.TRUE.equals(entity.getSelfPurchaseCommission()),
                entity.getSettlementWindowDays(),
                entity.getMaxCommissionDepth(),
                entity.getWithdrawMinAmount(),
                entity.getWithdrawFeeRateBps(),
                entity.getWithdrawAutoApproveLimit());
    }

    private static String tenantIdKey(long tenantId) {
        return TENANT_ID_KEY_PREFIX + tenantId;
    }

    private static String tenantCodeKey(String tenantCode) {
        return TENANT_CODE_KEY_PREFIX + tenantCode;
    }

    private static String tenantSettingKey(long tenantId) {
        return TENANT_SETTING_KEY_PREFIX + tenantId;
    }
}
