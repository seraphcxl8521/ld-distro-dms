package com.ld.dms.distributor.application.tenant;

/**
 * 人工调级命令：目标等级必须存在且未软删。
 */
public record AdjustTierCommand(Long targetTierId, String reason) {
}
