package com.ld.dms.order.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.ld.dms.order.domain.OrderItemEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItemEntity> {

    List<OrderItemRowEntity> selectItemRows(IPage<OrderItemRowEntity> page, @Param("q") OrderItemRowQuery q);

    long selectItemCount(@Param("q") OrderItemRowQuery q);

    OrderItemRowEntity selectItemRowById(@Param("tenantId") long tenantId, @Param("itemId") long itemId);
}
