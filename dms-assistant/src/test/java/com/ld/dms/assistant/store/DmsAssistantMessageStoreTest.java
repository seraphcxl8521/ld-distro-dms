package com.ld.dms.assistant.store;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cxl.ai.copilot.assistant.store.AssistantMessage;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DmsAssistantMessageStoreTest {

    private final AssistantMessageMapper messageMapper = mock(AssistantMessageMapper.class);
    private final DmsAssistantMessageStore store = new DmsAssistantMessageStore(messageMapper);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AssistantMessageEntity.class);
    }

    @Test
    void savePersistsReferencesRoutesAndOwnerIds() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
        AssistantMessage message = new AssistantMessage(2001L, "42", 1001L, "7", "ASSISTANT", "内容",
                "/orders", "[{\"title\":\"help\"}]", "[\"/orders\"]", "gpt-4o", 12, 34, 560,
                "LLM", null, null, null, now, now);

        store.save(message);

        ArgumentCaptor<AssistantMessageEntity> captor = ArgumentCaptor.forClass(AssistantMessageEntity.class);
        verify(messageMapper).insert(captor.capture());
        AssistantMessageEntity entity = captor.getValue();
        assertThat(entity.getId()).isEqualTo(2001L);
        assertThat(entity.getTenantId()).isEqualTo(42L);
        assertThat(entity.getSessionId()).isEqualTo(1001L);
        assertThat(entity.getUserId()).isEqualTo(7L);
        assertThat(entity.getRole()).isEqualTo("ASSISTANT");
        assertThat(entity.getReferencesJson()).isEqualTo("[{\"title\":\"help\"}]");
        assertThat(entity.getRoutesJson()).isEqualTo("[\"/orders\"]");
        assertThat(entity.getPromptTokens()).isEqualTo(12);
        assertThat(entity.getCompletionTokens()).isEqualTo(34);
        assertThat(entity.getLatencyMs()).isEqualTo(560);
        assertThat(entity.getFallbackMode()).isEqualTo("LLM");
    }

    @Test
    void updateFeedbackScopesByTenantAndMessageId() {
        store.updateFeedback("42", 2001L, "DOWN", "答案不准确");

        ArgumentCaptor<LambdaUpdateWrapper> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(messageMapper).update(org.mockito.ArgumentMatchers.isNull(), captor.capture());
        LambdaUpdateWrapper<AssistantMessageEntity> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("feedback").contains("feedback_reason").contains("updated_at");
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(42L, 2001L, "DOWN", "答案不准确");
    }

    @Test
    void listBySessionIsolatesOwnerAndAudienceSession() {
        AssistantMessageEntity row = new AssistantMessageEntity();
        row.setId(2001L);
        row.setTenantId(42L);
        row.setSessionId(1001L);
        row.setUserId(7L);
        row.setRole("USER");
        row.setContent("问题");
        row.setReferencesJson("[]");
        row.setRoutesJson("[]");
        row.setFallbackMode("LLM");
        when(messageMapper.selectList(any())).thenReturn(List.of(row));

        List<AssistantMessage> result = store.listBySession("42", "7", 1001L);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).tenantId()).isEqualTo("42");
        assertThat(result.get(0).userId()).isEqualTo("7");
        assertThat(result.get(0).referencesJson()).isEqualTo("[]");
        ArgumentCaptor<LambdaQueryWrapper> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(messageMapper).selectList(captor.capture());
        LambdaQueryWrapper<AssistantMessageEntity> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("user_id").contains("session_id")
                .contains("ORDER BY created_at ASC,id ASC");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(42L, 7L, 1001L);
    }

    @Test
    void latestBySessionReturnsAscendingTailAndSkipsNonPositiveLimit() {
        assertThat(store.latestBySession("42", "7", 1001L, 0)).isEmpty();
        verify(messageMapper, never()).selectPage(any(), any());

        AssistantMessageEntity newer = new AssistantMessageEntity();
        newer.setId(2002L);
        newer.setTenantId(42L);
        newer.setSessionId(1001L);
        newer.setUserId(7L);
        newer.setRole("ASSISTANT");
        newer.setContent("新");
        AssistantMessageEntity older = new AssistantMessageEntity();
        older.setId(2001L);
        older.setTenantId(42L);
        older.setSessionId(1001L);
        older.setUserId(7L);
        older.setRole("USER");
        older.setContent("旧");
        Page<AssistantMessageEntity> page = new Page<>(1, 2, false);
        page.setRecords(List.of(newer, older));
        when(messageMapper.selectPage(any(Page.class), any())).thenReturn(page);

        List<AssistantMessage> result = store.latestBySession("42", "7", 1001L, 2);

        assertThat(result).extracting(AssistantMessage::id).containsExactly(2001L, 2002L);
        ArgumentCaptor<LambdaQueryWrapper> wrapperCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(messageMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        LambdaQueryWrapper<AssistantMessageEntity> wrapper = wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("user_id").contains("session_id")
                .contains("ORDER BY created_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(42L, 7L, 1001L);
    }

    @Test
    void findByIdMapsRowToRecordByTenant() {
        AssistantMessageEntity row = new AssistantMessageEntity();
        row.setId(2001L);
        row.setTenantId(42L);
        row.setSessionId(1001L);
        row.setUserId(7L);
        row.setRole("ASSISTANT");
        row.setContent("内容");
        row.setModel("gpt-4o");
        row.setFallbackMode("LLM");
        row.setFeedback("UP");
        when(messageMapper.selectOne(any())).thenReturn(row);

        Optional<AssistantMessage> found = store.findById("42", 2001L);

        assertThat(found).isPresent();
        assertThat(found.get().sessionId()).isEqualTo(1001L);
        assertThat(found.get().userId()).isEqualTo("7");
        assertThat(found.get().feedback()).isEqualTo("UP");
        ArgumentCaptor<LambdaQueryWrapper> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(messageMapper).selectOne(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(42L, 2001L);
    }

    @Test
    void deleteBySessionScopesByTenantAndSession() {
        when(messageMapper.delete(any())).thenReturn(3);

        int deleted = store.deleteBySession("42", 1001L);

        assertThat(deleted).isEqualTo(3);
        ArgumentCaptor<LambdaQueryWrapper> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(messageMapper).delete(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tenant_id").contains("session_id");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(42L, 1001L);
    }

    @Test
    void invalidNumericIdentifiersAreRejectedFailClosed() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
        AssistantMessage message = new AssistantMessage(2001L, "42", 1001L, "user-x", "USER", "内容",
                null, null, null, null, 0, 0, 0, "LLM", null, null, null, now, now);
        assertThatThrownBy(() -> store.save(message)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.updateFeedback("abc", 2001L, "UP", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.findById("42", null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(messageMapper, never()).insert(any(AssistantMessageEntity.class));
        verify(messageMapper, never()).update(any(), any());
        verify(messageMapper, never()).selectOne(any());
    }
}
