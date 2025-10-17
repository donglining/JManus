package com.br.aurora.service.intent;

import com.br.aurora.service.IntentParserService.Intent;

/**
 * 意图处理器接口
 * 使用策略模式处理不同类型的意图
 */
public interface IntentHandler {
    
    /**
     * 处理意图
     * 
     * @param intent 意图对象
     * @param userId 用户ID
     * @return 处理结果文本
     */
    String handle(Intent intent, String userId);
    
}

