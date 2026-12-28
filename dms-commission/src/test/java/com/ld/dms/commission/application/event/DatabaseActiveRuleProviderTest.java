package com.ld.dms.commission.application.event;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ld.dms.commission.domain.CommissionStrategyType;
import com.ld.dms.commission.infrastructure.codec.RuleConfigCodec;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleEntity;
import com.ld.dms.commission.infrastructure.entity.CommissionRuleOverrideEntity;
import com.ld.dms.commission.infrastructure.entity.RuleStatus;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleMapper;
import com.ld.dms.commission.infrastructure.mapper.CommissionRuleOverrideMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DatabaseActiveRuleProviderTest {

    private static final long TENANT_ID = 42L;
    private static final long RULE_ID = 9L;
    private static final String RULE_CONFIG_JSON =
            "{\"strategyType\":\"MULTI_LEVEL_RATE\",\"calculationMode\":\"RATE_BPS\",\"levelRates\":{\"1\":500}}";

    private CommissionRuleMapper ruleMapper;
    private CommissionRuleOverrideMapper overrideMapper;
    private DatabaseActiveRuleProvider provider;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, CommissionRuleEntity.class);
        TableInfoHelper.initTableInfo(assistant, CommissionRuleOverrideEntity.class);
    }

    @BeforeEach
    void setUp() {
        ruleMapper = mock(CommissionRuleMapper.class);
        overrideMapper = mock(CommissionRuleOverrideMapper.class);
        provider = new DatabaseActiveRuleProvider(ruleMapper, overrideMapper, new RuleConfigCodec());
    }

    @Test
    @SuppressWarnings("unchecked")
    void fetchesOnlyOneActiveDefaultRuleWithoutLastClause() {
        CommissionRuleEntity activeRule = rule(RULE_ID);
        when(ruleMapper.selectPage(any(Page.class), any(AbstractWrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRuleEntity> page = invocation.getArgument(0);
            page.setRecords(List.of(activeRule));
            return page;
        });
        when(overrideMapper.selectList(any(AbstractWrapper.class))).thenReturn(List.of());

        Optional<ActiveRuleSnapshot> result = provider.getActiveDefaultRule(TENANT_ID);

        assertThat(result).isPresent();
        assertThat(result.get().ruleId()).isEqualTo(RULE_ID);
        assertThat(result.get().defaultRule().strategyType()).isEqualTo(CommissionStrategyType.MULTI_LEVEL_RATE);
        assertThat(result.get().overrides()).isEmpty();

        ArgumentCaptor<Page<CommissionRuleEntity>> pageCaptor = ArgumentCaptor.forClass(Page.class);
        ArgumentCaptor<AbstractWrapper<CommissionRuleEntity, ?, ?>> wrapperCaptor =
                ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(ruleMapper).selectPage(pageCaptor.capture(), wrapperCaptor.capture());
        verify(ruleMapper, never()).selectOne(any());

        assertThat(pageCaptor.getValue().getCurrent()).isEqualTo(1);
        assertThat(pageCaptor.getValue().getSize()).isEqualTo(1);
        assertThat(pageCaptor.getValue().searchCount()).isFalse();

        LambdaQueryWrapper<CommissionRuleEntity> wrapper =
                (LambdaQueryWrapper<CommissionRuleEntity>) (Object) wrapperCaptor.getValue();
        String sqlSegment = wrapper.getSqlSegment();
        assertThat(sqlSegment)
                .contains("tenant_id").contains("status").contains("is_default")
                .contains("deleted_at IS NULL").contains("ORDER BY id DESC")
                .doesNotContain("LIMIT");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(TENANT_ID, RuleStatus.ACTIVE, true);
    }

    @Test
    void returnsEmptyWhenNoActiveDefaultRuleExists() {
        when(ruleMapper.selectPage(any(Page.class), any(AbstractWrapper.class))).thenAnswer(invocation -> {
            Page<CommissionRuleEntity> page = invocation.getArgument(0);
            page.setRecords(List.of());
            return page;
        });

        Optional<ActiveRuleSnapshot> result = provider.getActiveDefaultRule(TENANT_ID);

        assertThat(result).isEmpty();
        verifyNoInteractions(overrideMapper);
    }

    @Test
    void returnsEmptyWhenPageResultIsNull() {
        when(ruleMapper.selectPage(any(Page.class), any(AbstractWrapper.class))).thenReturn(null);

        Optional<ActiveRuleSnapshot> result = provider.getActiveDefaultRule(TENANT_ID);

        assertThat(result).isEmpty();
        verifyNoInteractions(overrideMapper);
    }

    @Test
    void sourceContainsNoLastClause() throws IOException {
        Path source = locateRepoRoot().resolve(
                "dms-commission/src/main/java/com/ld/dms/commission/application/event/DatabaseActiveRuleProvider.java");
        String content = Files.readString(source, StandardCharsets.UTF_8);

        assertThat(content).doesNotContain(".last(").doesNotContain("LIMIT 1");
    }

    private static CommissionRuleEntity rule(long id) {
        CommissionRuleEntity entity = new CommissionRuleEntity();
        entity.setId(id);
        entity.setTenantId(TENANT_ID);
        entity.setStrategyType(CommissionStrategyType.MULTI_LEVEL_RATE);
        entity.setRuleConfigJson(RULE_CONFIG_JSON);
        entity.setIsDefault(true);
        entity.setStatus(RuleStatus.ACTIVE);
        return entity;
    }

    private static Path locateRepoRoot() {
        Path current = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6 && current != null; i++) {
            if (Files.exists(current.resolve("pom.xml")) && Files.exists(current.resolve("docs"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("无法定位仓库根目录");
    }
}
