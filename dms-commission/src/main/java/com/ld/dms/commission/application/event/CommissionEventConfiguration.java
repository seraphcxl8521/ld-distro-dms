package com.ld.dms.commission.application.event;

import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 分润事件装配：默认提供数据库版生效规则查询，缓存实现注册自己的 ActiveRuleProvider 后自动让位。
 */
@Configuration
public class CommissionEventConfiguration {

    @Bean
    @ConditionalOnMissingBean(ActiveRuleProvider.class)
    public ActiveRuleProvider activeRuleProvider(CommissionRuleMapper ruleMapper,
                                                 CommissionRuleOverrideMapper overrideMapper,
                                                 RuleConfigCodec ruleConfigCodec) {
        return new DatabaseActiveRuleProvider(ruleMapper, overrideMapper, ruleConfigCodec);
    }
}
