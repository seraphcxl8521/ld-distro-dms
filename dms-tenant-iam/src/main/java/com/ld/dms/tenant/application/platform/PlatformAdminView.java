package com.ld.dms.tenant.application.platform;

import com.ld.dms.tenant.domain.UserStatus;

import java.time.LocalDateTime;

/**
 * 平台管理员脱敏视图：不暴露密码哈希、密文与盲索引。
 */
public record PlatformAdminView(long id,
                                String username,
                                String mobileMasked,
                                UserStatus status,
                                LocalDateTime createdAt) {
}
