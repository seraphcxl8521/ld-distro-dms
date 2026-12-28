package com.ld.dms.order.infrastructure.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OrderItemMapperXmlTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 12, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 12, 31, 0, 0);
    private static Configuration configuration;

    @BeforeAll
    static void parseMapperXml() throws Exception {
        configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        try (InputStream in = OrderItemMapperXmlTest.class.getClassLoader()
                .getResourceAsStream("mapper/OrderItemMapper.xml")) {
            assertThat(in).as("mapper/OrderItemMapper.xml").isNotNull();
            new XMLMapperBuilder(in, configuration, "mapper/OrderItemMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
    }

    @Test
    void selectItemRowsRendersStaticSortAndTimeColumns() {
        OrderItemRowQuery query = new OrderItemRowQuery(7L, 55L, "ORD", "EXT",
                null, false, "SKU-1", "CAT-1", "paidAt", FROM, TO, "paidAmount", true);
        String sql = boundSql("com.ld.dms.order.infrastructure.mapper.OrderItemMapper.selectItemRows",
                Map.of("q", query));

        assertThat(sql)
                .contains("INNER JOIN ord_distribution_order o ON o.id = i.order_id")
                .contains("i.tenant_id = ?")
                .contains("o.tenant_id = ?")
                .contains("o.distributor_id = ?")
                .contains("o.order_no LIKE CONCAT('%', ?, '%')")
                .contains("o.external_order_no LIKE CONCAT('%', ?, '%')")
                .contains("o.settlement_hold = ?")
                .contains("i.external_sku_id = ?")
                .contains("i.external_category_id = ?")
                .contains("AND o.paid_at >= ?")
                .contains("AND o.paid_at < ?")
                .contains("ORDER BY i.paid_amount ASC, i.id ASC")
                .doesNotContain("${");
    }

    @Test
    void selectItemRowsDefaultsToCreatedAtDescAndOmitsAbsentFilters() {
        OrderItemRowQuery query = new OrderItemRowQuery(7L, null, null, null,
                null, null, null, null, "createdAt", null, null, "createdAt", false);
        String sql = boundSql("com.ld.dms.order.infrastructure.mapper.OrderItemMapper.selectItemRows",
                Map.of("q", query));

        assertThat(sql)
                .doesNotContain("AND o.distributor_id = ?")
                .doesNotContain("LIKE")
                .doesNotContain("AND i.external_sku_id")
                .doesNotContain("o.created_at >=")
                .contains("ORDER BY o.created_at DESC, i.id DESC")
                .doesNotContain("${");
    }

    @Test
    void selectItemCountRendersSameFiltersAsList() {
        OrderItemRowQuery query = new OrderItemRowQuery(7L, 55L, null, null,
                null, null, null, null, "settledAt", FROM, TO, "createdAt", false);
        String sql = boundSql("com.ld.dms.order.infrastructure.mapper.OrderItemMapper.selectItemCount",
                Map.of("q", query));

        assertThat(sql)
                .contains("SELECT COUNT(*)")
                .contains("FROM ord_order_item i")
                .contains("INNER JOIN ord_distribution_order o ON o.id = i.order_id")
                .contains("AND o.settled_at >= ?")
                .contains("AND o.settled_at < ?")
                .doesNotContain("ORDER BY")
                .doesNotContain("${");
    }

    private static String boundSql(String statementId, Object parameter) {
        BoundSql boundSql = configuration.getMappedStatement(statementId).getBoundSql(parameter);
        return boundSql.getSql().replaceAll("\\s+", " ").replace(" ,", ",");
    }
}
