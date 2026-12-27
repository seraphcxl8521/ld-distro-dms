package com.ld.dms.tenant.infrastructure.security;

import org.springframework.context.annotation.Configuration;

/**
 * Spring 启动时把三套 StpLogic 绑定回 SaManager：IamStpKit 静态初始化只构造纯配置对象，
 * 这里在容器启动阶段确保注册表与配置就绪，不提前访问 SaTokenDao / SaTokenContext。
 */
@Configuration
public class IamSaTokenConfiguration {

    public IamSaTokenConfiguration() {
        IamStpKit.registerToSaManager();
    }
}
