package com.ld.dms.assistant.spi;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.cxl.ai.copilot.core.support.IdGenerator;

/**
 * 复用 DMS 既有 MyBatis-Plus 雪花 ID 生成器，保证 AI 会话/消息与业务表主键同源。
 */
public class DmsIdGenerator implements IdGenerator {

    @Override
    public long nextId() {
        return IdWorker.getId();
    }
}
