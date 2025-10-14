package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * 个性化提示词服务
 * 负责构建包含用户上下文信息的个性化 AI 提示词
 */
@Slf4j
@Service
public class PersonalizedPromptService {
    
    @Autowired
    private PromptService promptService;
    
    /**
     * 构建 Jmanus 助手的系统提示词（包含用户上下文信息）
     * 使用 PromptService 从数据库加载标准提示词，并注入当前用户信息
     * @return Jmanus 助手的个性化人设描述
     */
    public String buildJmanusSystemPrompt() {
        // 从 ThreadLocal 获取当前用户上下文
        UserContext userContext = UserContextHolder.getContext();
        
        // 如果没有用户上下文，使用默认值
        if (userContext == null) {
            userContext = UserContext.getDefault("unknown");
            log.warn("⚠️ 未找到用户上下文，使用默认值");
        }
        
        // 构建变量 Map，用于替换提示词中的占位符
        Map<String, Object> variables = new HashMap<>();
        variables.put("userId", userContext.getUserId());
        variables.put("userName", userContext.getUserName());
        variables.put("userRole", userContext.getUserRole());
        variables.put("userDepartment", userContext.getUserDepartment());
        
        log.info("📝 构建个性化提示词，用户: {}, 角色: {}, 部门: {}", 
                userContext.getUserName(), 
                userContext.getUserRole(), 
                userContext.getUserDepartment());
        
        // 使用 PromptService 渲染提示词（自动替换占位符）
        return promptService.renderPrompt(
            PromptEnum.PLANNING_JMANUS_SIMPLE_CHAT.getPromptName(), 
            variables
        );
    }
    
    /**
     * 构建包含用户上下文的自定义提示词
     * @param promptName 提示词名称
     * @param additionalVariables 额外的变量（可选）
     * @return 渲染后的提示词内容
     */
    public String buildPersonalizedPrompt(String promptName, Map<String, Object> additionalVariables) {
        UserContext userContext = UserContextHolder.getContext();
        
        if (userContext == null) {
            userContext = UserContext.getDefault("unknown");
            log.warn("⚠️ 未找到用户上下文，使用默认值");
        }
        
        // 构建变量 Map
        Map<String, Object> variables = new HashMap<>();
        variables.put("userId", userContext.getUserId());
        variables.put("userName", userContext.getUserName());
        variables.put("userRole", userContext.getUserRole());
        variables.put("userDepartment", userContext.getUserDepartment());
        
        // 合并额外的变量
        if (additionalVariables != null && !additionalVariables.isEmpty()) {
            variables.putAll(additionalVariables);
        }
        
        log.debug("📝 构建个性化提示词: {}, 用户: {}", promptName, userContext.getUserName());
        
        return promptService.renderPrompt(promptName, variables);
    }
}

