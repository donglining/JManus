package com.br.aurora.service.tool;

import com.alibaba.cloud.ai.manus.tool.AbstractBaseTool;

/**
 * 推理工具基类
 * 为Aurora推理Agent提供基础工具能力
 */
public abstract class ReasoningTool<I> extends AbstractBaseTool<I> {
    
    @Override
    public boolean isSelectable() {
        return false; // 推理工具不在前端展示
    }
    
    @Override
    public String getServiceGroup() {
        return "reasoning-service";
    }
    
    @Override
    public void cleanup(String planId) {
        // 推理工具无状态，无需清理
    }
    
    @Override
    public String getCurrentToolStateString() {
        return String.format("%s is stateless", getName());
    }
}

