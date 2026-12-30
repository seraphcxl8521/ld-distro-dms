package com.ld.dms.assistant.store;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cxl.ai.copilot.assistant.store.AssistantSession;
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

class DmsAssistantSessionStoreTest {

    private final AssistantSessionMapper sessionMapper = mock(AssistantSessionMapper.class);
    private final AssistantMessageMapper messageMapper = mock(AssistantMessageMapper.class);
    private final DmsAssistantSessionStore store = new DmsAssistantSessionStore(sessionMapper, messageMapper);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, AssistantSessionEntity.class);
        TableInfoHelper.initTableInfo(assistant, AssistantMessageEntity.class);
    }

    @Test
    void savePersistsOwnerAudienceAndSoftDeleteColumns() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
        AssistantSession session = new AssistantSession(1001L, "42", "7", "TENANT", "标题", "/orders",
                0, false, null, now, now);

        store.save(session);

        ArgumentCaptor<AssistantSessionEntity> captor = ArgumentCaptor.forClass(AssistantSessionEntity.class);
        verify(sessionMapper).insert(captor.capture());
        AssistantSessionEntity entity = captor.getValue();
        assertThat(entity.getId()).isEqualTo(1001L);
        assertThat(entity.getTenantId()).isEqualTo(42L);
        assertThat(entity.getUserId()).isEqualTo(7L);
        assertThat(entity.getAudience()).isEqualTo("TENANT");
        assertThat(entity.getTitle()).isEqualTo("标题");
        assertThat(entity.getLastPagePath()).isEqualTo("/orders");
        assertThat(entity.getMessageCount()).isZero();
        assertThat(entity.getDeletedAt()).isNull();
        assertThat(entity.getDeleteToken()).isZero();
    }

    @Test
    void saveDeletedSessionMarksSoftDeleteToken() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 10, 0);
        AssistantSession session = new AssistantSession(1001L, "42", "7", "TENANT", "标题", null,
                1, true, null, now, now);

        store.save(session);

        ArgumentCaptor<AssistantSessionEntity> captor = ArgumentCaptor.forClass(AssistantSessionEntity.class);
        verify(sessionMapper).insert(captor.capture());
        assertThat(captor.getValue().getDeletedAt()).isEqualTo(now);
        assertThat(captor.getValue().getDeleteToken()).isEqualTo(1001L);
    }

    @Test
    void listActiveFiltersTenantUserAudienceAndSoftDeletedRows() {
        AssistantSessionEntity row = new AssistantSessionEntity();
        row.setId(1001L);
        row.setTenantId(42L);
        row.setUserId(7L);
        row.setAudience("TENANT");
        row.setTitle("标题");
        row.setMessageCount(3);
        row.setCreatedAt(LocalDateTime.of(2026, 12, 30, 10, 0));
        row.setUpdatedAt(LocalDateTime.of(2026, 12, 30, 10, 5));
        when(sessionMapper.selectList(any())).thenReturn(List.of(row));

        List<AssistantSession> result = store.listActive("42", "7", "TENANT");

        assertThat(result).hasSize(1);
        assertThat(result.get(0).tenantId()).isEqualTo("42");
        assertThat(result.get(0).userId()).isEqualTo("7");
        assertThat(result.get(0).audience()).isEqualTo("TENANT");
        assertThat(result.get(0).deleted()).isFalse();

        ArgumentCaptor<LambdaQueryWrapper> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(sessionMapper).selectList(captor.capture());
        LambdaQueryWrapper<AssistantSessionEntity> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("tenant_id").contains("user_id").contains("audience")
                .contains("deleted_at IS NULL")
                .contains("ORDER BY updated_at DESC,id DESC");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(42L, 7L, "TENANT");
    }

    @Test
    void updateSoftDeleteSetsDeletedAtAndDeleteTokenToId() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 11, 0);
        AssistantSession session = new AssistantSession(1001L, "42", "7", "TENANT", "标题", "/orders",
                2, true, null, now.minusHours(1), now);

        store.update(session);

        ArgumentCaptor<LambdaUpdateWrapper> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(sessionMapper).update(org.mockito.ArgumentMatchers.isNull(), captor.capture());
        LambdaUpdateWrapper<AssistantSessionEntity> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("deleted_at").contains("delete_token").contains("updated_at");
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(42L, 1001L, now);
    }

    @Test
    void updateRestoresActiveSessionClearsDeleteColumns() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 11, 0);
        AssistantSession session = new AssistantSession(1001L, "42", "7", "TENANT", "标题", null,
                2, false, null, now.minusHours(1), now);

        store.update(session);

        ArgumentCaptor<LambdaUpdateWrapper> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(sessionMapper).update(org.mockito.ArgumentMatchers.isNull(), captor.capture());
        LambdaUpdateWrapper<AssistantSessionEntity> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSet()).contains("deleted_at").contains("delete_token");
        assertThat(wrapper.getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(wrapper.getParamNameValuePairs().values()).contains(42L, 1001L, 0L);
    }

    @Test
    void findByIdIsolatesByTenantAndFlagsSoftDeletedRow() {
        AssistantSessionEntity row = new AssistantSessionEntity();
        row.setId(1001L);
        row.setTenantId(42L);
        row.setUserId(7L);
        row.setAudience("TENANT");
        row.setDeletedAt(LocalDateTime.of(2026, 12, 30, 11, 0));
        row.setDeleteToken(1001L);
        when(sessionMapper.selectOne(any())).thenReturn(row);

        Optional<AssistantSession> found = store.findById("42", 1001L);

        assertThat(found).isPresent();
        assertThat(found.get().deleted()).isTrue();
        assertThat(found.get().userId()).isEqualTo("7");
        assertThat(found.get().audience()).isEqualTo("TENANT");
        ArgumentCaptor<LambdaQueryWrapper> captor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(sessionMapper).selectOne(captor.capture());
        assertThat(captor.getValue().getSqlSegment()).contains("tenant_id").contains("id");
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(42L, 1001L);
    }

    @Test
    void purgeExpiredRemovesMessagesThenSessionsPerTenant() {
        when(sessionMapper.selectExpired(any())).thenReturn(List.of(
                new AssistantSessionMapper.ExpiredSession(11L, 42L),
                new AssistantSessionMapper.ExpiredSession(12L, 0L)));
        when(messageMapper.delete(any())).thenReturn(2, 1);
        when(sessionMapper.delete(any())).thenReturn(1, 1);

        int removed = store.purgeExpired(LocalDateTime.of(2026, 12, 1, 0, 0));

        assertThat(removed).isEqualTo(2);
        ArgumentCaptor<LambdaQueryWrapper> messageCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(messageMapper, org.mockito.Mockito.times(2)).delete(messageCaptor.capture());
        LambdaQueryWrapper<AssistantMessageEntity> first = messageCaptor.getAllValues().get(0);
        LambdaQueryWrapper<AssistantMessageEntity> second = messageCaptor.getAllValues().get(1);
        assertThat(first.getSqlSegment()).contains("tenant_id").contains("session_id");
        assertThat(second.getSqlSegment()).contains("tenant_id").contains("session_id");
        assertThat(first.getParamNameValuePairs().values()).contains(42L, 11L);
        assertThat(second.getParamNameValuePairs().values()).contains(0L, 12L);
        verify(sessionMapper, org.mockito.Mockito.times(2)).delete(any());
    }

    @Test
    void invalidNumericIdentifiersAreRejectedFailClosed() {
        AssistantSession session = new AssistantSession(1001L, "tenant-x", "7", "TENANT", "标题", null,
                0, false, null, null, null);
        assertThatThrownBy(() -> store.save(session)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.listActive("42", "abc", "TENANT"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.listActive("42", "0", "TENANT"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.findById("-1", 1001L))
                .isInstanceOf(IllegalArgumentException.class);
        verify(sessionMapper, never()).insert(any(AssistantSessionEntity.class));
        verify(sessionMapper, never()).selectList(any());
        verify(sessionMapper, never()).selectOne(any());
    }
}
