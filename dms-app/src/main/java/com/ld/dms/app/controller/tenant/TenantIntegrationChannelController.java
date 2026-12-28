package com.ld.dms.app.controller.tenant;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.ld.dms.app.controller.tenant.integration.CreateIntegrationChannelRequest;
import com.ld.dms.app.controller.tenant.integration.UpdateIntegrationChannelRequest;
import com.ld.dms.app.controller.tenant.integration.UpdateIntegrationChannelStatusRequest;
import com.ld.dms.common.response.ApiResponse;
import com.ld.dms.integration.application.channel.ChannelConfigService;
import com.ld.dms.integration.application.channel.ChannelConfigView;
import com.ld.dms.integration.application.channel.ChannelSecretCreatedView;
import com.ld.dms.integration.application.channel.CreateChannelCommand;
import com.ld.dms.integration.application.channel.UpdateChannelCommand;
import com.ld.dms.integration.domain.ChannelStatus;
import com.ld.dms.integration.domain.ChannelType;
import com.ld.dms.tenant.infrastructure.security.IamStpKit;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tenant/v1/integration/channels")
public class TenantIntegrationChannelController {

    private final ChannelConfigService channelConfigService;

    public TenantIntegrationChannelController(ChannelConfigService channelConfigService) {
        this.channelConfigService = channelConfigService;
    }

    @SaCheckPermission(value = "tenant:setting:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping
    public ApiResponse<List<ChannelConfigView>> listChannels(
            @RequestParam(required = false) ChannelType channelType,
            @RequestParam(required = false) ChannelStatus status) {
        return TenantControllerSupport.success(channelConfigService.listChannels(channelType, status));
    }

    @SaCheckPermission(value = "tenant:setting:read", type = IamStpKit.TYPE_TENANT)
    @GetMapping("/{id}")
    public ApiResponse<ChannelConfigView> getChannel(@PathVariable long id) {
        return TenantControllerSupport.success(channelConfigService.getChannel(id));
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping
    public ApiResponse<ChannelSecretCreatedView> createChannel(
            @Valid @RequestBody CreateIntegrationChannelRequest request) {
        return TenantControllerSupport.success(channelConfigService.createChannel(
                new CreateChannelCommand(request.channelType(), request.channelCode(),
                        request.appKey(), request.secret(), request.extraConfigJson()),
                IamStpKit.TENANT.getLoginIdAsLong()));
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @PutMapping("/{id}")
    public ApiResponse<ChannelConfigView> updateChannel(
            @PathVariable long id,
            @Valid @RequestBody UpdateIntegrationChannelRequest request) {
        return TenantControllerSupport.success(channelConfigService.updateChannel(id,
                new UpdateChannelCommand(request.appKey(), request.secret(), request.extraConfigJson()),
                IamStpKit.TENANT.getLoginIdAsLong()));
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @PatchMapping("/{id}/status")
    public ApiResponse<ChannelConfigView> updateChannelStatus(
            @PathVariable long id,
            @Valid @RequestBody UpdateIntegrationChannelStatusRequest request) {
        return TenantControllerSupport.success(channelConfigService.updateStatus(id, request.status(),
                IamStpKit.TENANT.getLoginIdAsLong()));
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @PostMapping("/{id}/rotate-secret")
    public ApiResponse<ChannelSecretCreatedView> rotateSecret(@PathVariable long id) {
        return TenantControllerSupport.success(channelConfigService.rotateSecret(
                id, IamStpKit.TENANT.getLoginIdAsLong()));
    }

    @SaCheckPermission(value = "tenant:setting:write", type = IamStpKit.TYPE_TENANT)
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteChannel(@PathVariable long id) {
        channelConfigService.deleteChannel(id, IamStpKit.TENANT.getLoginIdAsLong());
        return TenantControllerSupport.success(null);
    }
}
