package com.ld.dms.app.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 生产 Profile 禁止加载演示种子数据。
 */
@Component
@Profile("prod")
public class DemoSeedGuard implements InitializingBean {

    private final Environment environment;

    public DemoSeedGuard(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        String dataLocations = environment.getProperty("spring.sql.init.data-locations", "");
        if (dataLocations.contains("db/demo")) {
            throw new IllegalStateException("生产环境严禁加载 db/demo 演示数据");
        }
    }
}
