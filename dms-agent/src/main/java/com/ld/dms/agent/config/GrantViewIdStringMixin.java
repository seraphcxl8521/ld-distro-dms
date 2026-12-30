package com.ld.dms.agent.config;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

/**
 * 将 OAuthModels.GrantView 的雪花 id 以 JSON 字符串输出，避免浏览器 JSON.parse 丢失 19 位精度。
 */
public interface GrantViewIdStringMixin {

    @JsonSerialize(using = ToStringSerializer.class)
    long id();
}
