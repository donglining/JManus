package com.br.aurora.service;

import com.alibaba.cloud.ai.manus.prompt.model.enums.PromptEnum;
import com.alibaba.cloud.ai.manus.prompt.service.PromptService;
import com.br.aurora.context.UserContext;
import com.br.aurora.context.UserContextHolder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * 提示词构建服务
 * 负责构建各种场景下的 AI 提示词，包括个性化信息、用户上下文等
 */
@Slf4j
@Service
public class PromptBuilderService {
    
    @Autowired
    private PromptService promptService;
    
    /**
     * 构建包含用户上下文的个性化提示词（用于简单问题）
     * @return 个性化提示词内容
     */
    public String buildPersonalizedPrompt() {
        UserContext userContext = getUserContextOrDefault();
        Map<String, Object> variables = buildUserContextVariables(userContext);
        
        log.info("[PromptBuilderService] 构建个性化提示词，用户: {} ({}), 部门: {}, 上级: {}, 当前日期: {}", 
                userContext.getUserName(), 
                userContext.getJobNumber(),
                userContext.getWholeName(), 
                userContext.getSuperiorName(),
                getCurrentDate());
        
        return promptService.renderPrompt(
            PromptEnum.PLANNING_JMANUS_SIMPLE_CHAT.getPromptName(), 
            variables
        );
    }
    
    /**
     * 构建知识库回答的系统提示词
     * @param knowledgeAnswer 知识库返回的原始答案
     * @return 知识库回答的系统提示词
     */
    public String buildKnowledgeBasePrompt(String knowledgeAnswer) {
        UserContext userContext = getUserContextOrDefault();
        Map<String, Object> variables = buildUserContextVariables(userContext);
        
        // 添加知识库内容
        variables.put("knowledgeContent", knowledgeAnswer);
        
        log.info("[PromptBuilderService] 构建知识库提示词，用户: {} ({}), 部门: {}, 当前日期: {}, 知识库内容长度: {}",
                userContext.getUserName(), 
                userContext.getJobNumber(),
                userContext.getWholeName(),
                getCurrentDate(),
                knowledgeAnswer != null ? knowledgeAnswer.length() : 0);
        
        return promptService.renderPrompt(
            PromptEnum.PLANNING_KNOWLEDGE_BASE_ANSWER.getPromptName(), 
            variables
        );
    }
    
    /**
     * 获取用户上下文，如果不存在则返回默认值
     * @return UserContext
     */
    private UserContext getUserContextOrDefault() {
        UserContext userContext = UserContextHolder.getContext();
        if (userContext == null) {
            userContext = UserContext.getDefault("unknown");
            log.warn("[PromptBuilderService] 未找到用户上下文，使用默认值");
        }
        return userContext;
    }
    
    /**
     * 构建用户上下文变量 Map
     * @param userContext 用户上下文
     * @return 变量 Map
     */
    private Map<String, Object> buildUserContextVariables(UserContext userContext) {
        Map<String, Object> variables = new HashMap<>();
        
        // 基础信息
        variables.put("userId", userContext.getUserId());
        variables.put("userName", userContext.getUserName());
        variables.put("userEmail", userContext.getUserEmail() != null ? userContext.getUserEmail() : "");
        variables.put("jobNumber", userContext.getJobNumber() != null ? userContext.getJobNumber() : "");
        
        // 职位信息
        variables.put("userRole", userContext.getUserRole() != null ? userContext.getUserRole() : "");
        variables.put("employeeType", userContext.getTypeDesc());
        
        // 部门信息
        variables.put("userDepartment", userContext.getUserDepartment() != null ? userContext.getUserDepartment() : "");
        variables.put("departmentPath", userContext.getWholeName() != null ? userContext.getWholeName() : "");
        variables.put("firstDepartment", userContext.getFirstDepOaName() != null ? userContext.getFirstDepOaName() : "");
        
        // 上级信息
        variables.put("superiorName", userContext.getSuperiorName() != null ? userContext.getSuperiorName() : "");
        
        // 公司信息
        variables.put("company", userContext.getCurCompany() != null ? userContext.getCurCompany() : "");
        variables.put("location", userContext.getBase() != null ? userContext.getBase() : "");
        
        // 员工状态信息
        variables.put("entryTime", userContext.getEntryTime() != null ? userContext.getEntryTime() : "");
        variables.put("leaveStatusDesc", userContext.getLeaveStatusDesc());
        variables.put("leaveTime", userContext.getLeaveTime() != null ? userContext.getLeaveTime() : "");
        
        // 系统时间信息
        variables.put("currentDate", getCurrentDate());
        variables.put("currentDateTime", getCurrentDateTime());
        
        return variables;
    }
    
    /**
     * 获取当前日期（格式：yyyy-MM-dd）
     * @return 当前日期字符串
     */
    public String getCurrentDate() {
        return LocalDate.now().toString();
    }
    
    /**
     * 获取当前日期时间（格式：yyyy-MM-dd HH:mm:ss）
     * @return 当前日期时间字符串
     */
    public String getCurrentDateTime() {
        LocalDateTime now = LocalDateTime.now();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return now.format(formatter);
    }
}

