package com.ld.dms.distributor.domain;

import com.baomidou.mybatisplus.annotation.TableName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class EntityMappingTest {

    @Test
    void entitiesMapToExpectedTables() {
        assertThat(tableName(TierEntity.class)).isEqualTo("dst_tier");
        assertThat(tableName(DistributorEntity.class)).isEqualTo("dst_distributor");
        assertThat(tableName(ReparentLogEntity.class)).isEqualTo("dst_reparent_log");
        assertThat(tableName(TierChangeLogEntity.class)).isEqualTo("dst_tier_change_log");
    }

    @Test
    void entitiesDeclareAllSchemaColumns() {
        assertThat(fieldNames(TierEntity.class, DistributorTreeConstantsTestSupport.BASE_FIELDS))
                .contains("tenantId", "tierCode", "tierName", "tierLevel", "upgradeRuleJson", "deletedAt", "deleteToken");
        assertThat(fieldNames(DistributorEntity.class, DistributorTreeConstantsTestSupport.BASE_FIELDS))
                .contains("tenantId", "distributorNo", "inviteCode", "mobileEncrypted", "mobileHash",
                        "mobileMasked", "passwordHash", "wxOpenid", "nickname", "parentId", "ancestorPath",
                        "depth", "tierId", "tierLevel", "status", "settledSalesAmount", "settledOrderCount",
                        "directActiveCount", "deletedAt", "deleteToken");
        assertThat(fieldNames(ReparentLogEntity.class, DistributorTreeConstantsTestSupport.BASE_FIELDS))
                .contains("tenantId", "distributorId", "oldParentId", "newParentId", "oldAncestorPath",
                        "newAncestorPath", "affectedSubtreeCount", "reason", "operatorId");
        assertThat(fieldNames(TierChangeLogEntity.class, DistributorTreeConstantsTestSupport.BASE_FIELDS))
                .contains("tenantId", "distributorId", "oldTierId", "newTierId", "changeType",
                        "triggerOrderId", "reason", "operatorId");
    }

    @Test
    void treeConstantsMatchSchemaDefaults() {
        assertThat(DistributorTreeConstants.ROOT_PARENT_ID).isZero();
        assertThat(DistributorTreeConstants.ROOT_ANCESTOR_PATH).isEqualTo("/0/");
        assertThat(DistributorTreeConstants.MAX_TREE_DEPTH).isEqualTo(40);
        assertThat(DistributorTreeConstants.TREE_LOCK_KEY_PREFIX).isEqualTo("dms:dst:tree:lock:");
        assertThat(Arrays.stream(TierChangeType.values()).map(Enum::name))
                .containsExactly("AUTO_UPGRADE", "MANUAL_ADJUST");
    }

    private static String tableName(Class<?> entityClass) {
        TableName annotation = entityClass.getAnnotation(TableName.class);
        assertThat(annotation).as(entityClass.getSimpleName() + " @TableName").isNotNull();
        return annotation.value();
    }

    private static Set<String> fieldNames(Class<?> entityClass, Set<String> baseFields) {
        Set<String> all = new java.util.HashSet<>();
        for (Class<?> current = entityClass; current != null && current != Object.class; current = current.getSuperclass()) {
            Arrays.stream(current.getDeclaredFields()).map(Field::getName).forEach(all::add);
        }
        assertThat(all).containsAll(baseFields);
        return all;
    }
}
