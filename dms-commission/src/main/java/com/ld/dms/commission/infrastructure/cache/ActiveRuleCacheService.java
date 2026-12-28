package com.ld.dms.commission.infrastructure.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ld.dms.commission.application.event.ActiveRuleProvider;
import com.ld.dms.commission.application.event.ActiveRuleSnapshot;
import com.ld.dms.commission.application.event.DatabaseActiveRuleProvider;
import com.ld.dms.commission.application.rule.ActiveRuleCacheInvalidator;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.config.CommissionProperties;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 租户生效默认规则的 Redis 缓存：空值防穿透、Redis 异常降级直查数据库、写事务提交后主动淘汰。
 */
@Service
@Primary
public class ActiveRuleCacheService implements ActiveRuleProvider, ActiveRuleCacheInvalidator {

    static final String KEY_PREFIX = "dms:commission:active-rule:";
    static final String EMPTY_MARKER = "__EMPTY__";

    private static final Logger log = LoggerFactory.getLogger(ActiveRuleCacheService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final ActiveRuleProvider databaseRuleProvider;
    private final CommissionProperties commissionProperties;

    @Autowired
    public ActiveRuleCacheService(ObjectProvider<StringRedisTemplate> redisTemplateProvider,
                                  CommissionRuleMapper ruleMapper,
                                  CommissionRuleOverrideMapper overrideMapper,
                                  RuleConfigCodec ruleConfigCodec,
                                  CommissionProperties commissionProperties) {
        this(redisTemplateProvider,
                new DatabaseActiveRuleProvider(ruleMapper, overrideMapper, ruleConfigCodec),
                commissionProperties);
    }

    public ActiveRuleCacheService(ObjectProvider<StringRedisTemplate> redisTemplateProvider,
                                  ActiveRuleProvider databaseRuleProvider,
                                  CommissionProperties commissionProperties) {
        this.redisTemplateProvider = Objects.requireNonNull(redisTemplateProvider, "redisTemplateProvider");
        this.databaseRuleProvider = Objects.requireNonNull(databaseRuleProvider, "databaseRuleProvider");
        this.commissionProperties = Objects.requireNonNull(commissionProperties, "commissionProperties");
    }

    @Override
    public Optional<ActiveRuleSnapshot> getActiveDefaultRule(long tenantId) {
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return databaseRuleProvider.getActiveDefaultRule(tenantId);
        }
        String key = cacheKey(tenantId);
        String cached;
        try {
            cached = redisTemplate.opsForValue().get(key);
        } catch (RuntimeException e) {
            logRedisFailure("COMMISSION_RULE_CACHE_READ_FAILED", tenantId, key, e);
            return databaseRuleProvider.getActiveDefaultRule(tenantId);
        }
        if (EMPTY_MARKER.equals(cached)) {
            return Optional.empty();
        }
        if (cached != null) {
            ActiveRuleSnapshot parsed = parseCache(tenantId, key, cached);
            if (parsed != null) {
                return Optional.of(parsed);
            }
            evictNow(redisTemplate, tenantId, key);
        }

        Optional<ActiveRuleSnapshot> loaded = databaseRuleProvider.getActiveDefaultRule(tenantId);
        writeCache(redisTemplate, tenantId, key, loaded);
        return loaded;
    }

    @Override
    public void evictAfterCommit(long tenantId) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                private final AtomicBoolean evicted = new AtomicBoolean(false);

                @Override
                public void afterCommit() {
                    evictOnce();
                }

                @Override
                public void afterCompletion(int status) {
                    // shortcut: afterCommit 回调内再注册的同步拿不到 afterCommit，提交完成回调兜底，避免重复删除
                    if (status == STATUS_COMMITTED) {
                        evictOnce();
                    }
                }

                private void evictOnce() {
                    if (evicted.compareAndSet(false, true)) {
                        evictNow(tenantId);
                    }
                }
            });
            return;
        }
        evictNow(tenantId);
    }

    private void evictNow(long tenantId) {
        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return;
        }
        evictNow(redisTemplate, tenantId, cacheKey(tenantId));
    }

    private void evictNow(StringRedisTemplate redisTemplate, long tenantId, String key) {
        try {
            redisTemplate.delete(key);
        } catch (RuntimeException e) {
            logRedisFailure("COMMISSION_RULE_CACHE_EVICT_FAILED", tenantId, key, e);
        }
    }

    private void writeCache(StringRedisTemplate redisTemplate,
                            long tenantId,
                            String key,
                            Optional<ActiveRuleSnapshot> snapshot) {
        try {
            if (snapshot.isPresent()) {
                String json = MAPPER.writeValueAsString(ActiveRuleSnapshotCache.from(snapshot.get()));
                redisTemplate.opsForValue().set(key, json,
                        Duration.ofSeconds(commissionProperties.getActiveRuleCacheTtlSeconds()));
            } else {
                redisTemplate.opsForValue().set(key, EMPTY_MARKER,
                        Duration.ofSeconds(commissionProperties.getEmptyRuleCacheTtlSeconds()));
            }
        } catch (Exception e) {
            logRedisFailure("COMMISSION_RULE_CACHE_WRITE_FAILED", tenantId, key, e);
        }
    }

    private ActiveRuleSnapshot parseCache(long tenantId, String key, String json) {
        try {
            ActiveRuleSnapshotCache cache = MAPPER.readValue(json, ActiveRuleSnapshotCache.class);
            if (cache == null || cache.defaultRule() == null) {
                throw new IllegalStateException("cache payload missing defaultRule");
            }
            return cache.toSnapshot();
        } catch (Exception e) {
            logRedisFailure("COMMISSION_RULE_CACHE_DESERIALIZE_FAILED", tenantId, key, e);
            return null;
        }
    }

    private static String cacheKey(long tenantId) {
        return KEY_PREFIX + tenantId;
    }

    private static void logRedisFailure(String code, long tenantId, String key, Exception e) {
        log.warn("{} tenantId={} key={} errorType={} message={}",
                code, tenantId, key, e.getClass().getSimpleName(), e.getMessage());
    }
}
