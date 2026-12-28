package com.ld.dms.integration.application.payout;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ld.dms.common.error.BusinessException;
import com.ld.dms.common.error.ErrorCode;
import com.ld.dms.common.tenant.TenantContext;
import com.ld.dms.integration.api.PayoutExecuteCommand;
import com.ld.dms.integration.api.PayoutExecuteResult;
import com.ld.dms.integration.api.PayoutGatewayFacade;
import com.ld.dms.integration.api.PayoutQueryCommand;
import com.ld.dms.integration.api.PayoutQueryResult;
import com.ld.dms.integration.domain.ChannelConfigEntity;
import com.ld.dms.integration.domain.ChannelStatus;
import com.ld.dms.integration.domain.ChannelType;
import com.ld.dms.integration.infrastructure.mapper.ChannelConfigMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 出站打款网关服务：校验命令、解析当前租户打款通道并路由到匹配适配器。
 * 严禁标注 {@code @Transactional}：外部打款调用不得占用数据库事务。
 */
@Service
public class PayoutGatewayService implements PayoutGatewayFacade {

    private final ChannelConfigMapper channelConfigMapper;
    private final List<PayoutChannelAdapter> adapters;

    public PayoutGatewayService(ChannelConfigMapper channelConfigMapper, List<PayoutChannelAdapter> adapters) {
        this.channelConfigMapper = channelConfigMapper;
        this.adapters = adapters == null ? List.of() : adapters;
    }

    @Override
    public PayoutExecuteResult executePayout(PayoutExecuteCommand command) {
        validateExecuteCommand(command);
        ChannelConfigEntity channel = requirePayoutChannel(command.tenantId(), command.channelCode());
        ChannelType channelType = resolvePayoutType(channel);
        return requireAdapter(channelType).execute(channel, command);
    }

    @Override
    public PayoutQueryResult queryPayout(PayoutQueryCommand command) {
        validateQueryCommand(command);
        ChannelConfigEntity channel = requirePayoutChannel(command.tenantId(), command.channelCode());
        ChannelType channelType = resolvePayoutType(channel);
        return requireAdapter(channelType).query(channel, command);
    }

    private void validateExecuteCommand(PayoutExecuteCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "打款命令不能为空");
        }
        if (command.tenantId() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户 ID 必须大于 0");
        }
        requireText(command.channelCode(), "渠道编码不能为空");
        requireText(command.payoutNo(), "打款单号不能为空");
        if (command.amount() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "打款金额必须大于 0");
        }
        requireText(command.payeeAccount(), "收款账号不能为空");
        requireText(command.payeeName(), "收款人姓名不能为空");
    }

    private void validateQueryCommand(PayoutQueryCommand command) {
        if (command == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "查单命令不能为空");
        }
        if (command.tenantId() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "租户 ID 必须大于 0");
        }
        requireText(command.channelCode(), "渠道编码不能为空");
        requireText(command.payoutNo(), "打款单号不能为空");
    }

    private void requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, message);
        }
    }

    private ChannelConfigEntity requirePayoutChannel(long tenantId, String channelCode) {
        ChannelConfigEntity channel = TenantContext.runInTenant(tenantId, () ->
                channelConfigMapper.selectOne(new QueryWrapper<ChannelConfigEntity>()
                        .eq("tenant_id", tenantId)
                        .eq("channel_code", channelCode)
                        .eq("delete_token", 0L)
                        .in("channel_type", List.of(
                                ChannelType.PAYOUT_WECHAT.name(),
                                ChannelType.PAYOUT_ALIPAY.name(),
                                ChannelType.PAYOUT_BANK.name()))));
        if (channel == null) {
            List<ChannelConfigEntity> anyType = TenantContext.runInTenant(tenantId, () ->
                    channelConfigMapper.selectList(new QueryWrapper<ChannelConfigEntity>()
                            .eq("tenant_id", tenantId)
                            .eq("channel_code", channelCode)
                            .eq("delete_token", 0L)));
            if (anyType != null && !anyType.isEmpty()) {
                throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "渠道类型不支持出站打款");
            }
            throw new BusinessException(ErrorCode.NOT_FOUND, "打款通道不存在");
        }
        return channel;
    }

    private ChannelType resolvePayoutType(ChannelConfigEntity channel) {
        ChannelType channelType;
        try {
            channelType = ChannelType.valueOf(channel.getChannelType());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "渠道类型不支持出站打款");
        }
        if (!channelType.isPayout()) {
            throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "渠道类型不支持出站打款");
        }
        if (!ChannelStatus.ACTIVE.name().equals(channel.getStatus())) {
            throw new BusinessException(ErrorCode.UNPROCESSABLE_ENTITY, "打款通道已停用");
        }
        return channelType;
    }

    private PayoutChannelAdapter requireAdapter(ChannelType channelType) {
        return adapters.stream()
                .filter(adapter -> adapter.supports(channelType))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNPROCESSABLE_ENTITY, "当前打款通道尚未接入可用适配器"));
    }
}
