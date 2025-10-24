package com.br.aurora.service.tool;

import com.alibaba.cloud.ai.manus.tool.code.ToolExecuteResult;
import com.br.aurora.context.UserContext;
import com.br.aurora.service.UserInfoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;

/**
 * 查询用户个人信息工具
 * 用于获取当前用户的详细信息，如姓名、部门、入职时间等
 * 复现SimpleIntentHandler的逻辑，但不通过SSE发送，直接返回数据供ReasoningAgent使用
 */
@Slf4j
public class GetUserInfoTool extends ReasoningTool<GetUserInfoTool.Input> {
    
    private final UserInfoService userInfoService;
    private final ObjectMapper objectMapper;
    private final String userId;
    
    public GetUserInfoTool(UserInfoService userInfoService, ObjectMapper objectMapper, String userId) {
        this.userInfoService = userInfoService;
        this.objectMapper = objectMapper;
        this.userId = userId;
    }
    
    @Data
    public static class Input {
        private String query; // 可选：用户想查询的具体信息（如"年假"、"入职时间"）
    }
    
    @Override
    public String getName() {
        return "get_user_info";
    }
    
    @Override
    public String getDescription() {
        return """
                查询当前用户的个人信息。可以获取用户的姓名、工号、部门、入职时间、司龄、上级等信息。
                注意：此工具返回的是用户的基础信息，不包括年假余额等需要计算的数据。
                如果用户信息中没有某个字段（如年假天数），说明该信息需要通过其他方式获取或计算。
                """;
    }
    
    @Override
    public String getParameters() {
        return """
                {
                    "type": "object",
                    "properties": {
                        "query": {
                            "type": "string",
                            "description": "可选：用户想查询的具体信息关键词（如'年假'、'入职时间'、'部门'），用于日志记录"
                        }
                    },
                    "required": []
                }
                """;
    }
    
    @Override
    public Class<Input> getInputType() {
        return Input.class;
    }
    
    @Override
    public ToolExecuteResult run(Input input) {
        try {
            log.info("[GetUserInfoTool] 查询用户信息（不通过SSE），userId={}, query={}", userId, input.getQuery());
            
            // 复现SimpleIntentHandler的逻辑：直接获取用户信息
            UserContext userContext = userInfoService.getUserInfo(userId);
            
            if (userContext == null) {
                return new ToolExecuteResult("未找到用户信息");
            }
            
            // 构建用户信息摘要（JSON格式）
            Map<String, Object> userInfo = new HashMap<>();
            userInfo.put("姓名", userContext.getUserName() != null ? userContext.getUserName() : "");
            userInfo.put("工号", userContext.getJobNumber() != null ? userContext.getJobNumber() : "");
            userInfo.put("部门", userContext.getUserDepartment() != null ? userContext.getUserDepartment() : "");
            userInfo.put("部门全路径", userContext.getWholeName() != null ? userContext.getWholeName() : "");
            userInfo.put("职位", userContext.getUserRole() != null ? userContext.getUserRole() : "");
            userInfo.put("入职时间", userContext.getEntryTime() != null ? userContext.getEntryTime() : "");
            userInfo.put("转正时间", userContext.getPositiveDate() != null ? userContext.getPositiveDate() : "");
            userInfo.put("直属上级", userContext.getSuperiorName() != null ? userContext.getSuperiorName() : "");
            userInfo.put("上级casId", userContext.getSuperiorCasId() != null ? userContext.getSuperiorCasId() : "");
            userInfo.put("公司", userContext.getCurCompany() != null ? userContext.getCurCompany() : "");
            userInfo.put("基地", userContext.getBase() != null ? userContext.getBase() : "");
            userInfo.put("员工类型", userContext.getTypeDesc());  // 使用 getTypeDesc() 方法，已处理 null
            userInfo.put("在职状态", userContext.getLeaveStatusDesc());  // 使用 getLeaveStatusDesc() 方法，已处理 null
            
            String result = objectMapper.writeValueAsString(userInfo);
            log.info("[GetUserInfoTool] 用户信息查询成功，返回数据不通过SSE");
            
            return new ToolExecuteResult(result);
            
        } catch (Exception e) {
            log.error("[GetUserInfoTool] 查询用户信息失败", e);
            return new ToolExecuteResult("查询用户信息失败: " + e.getMessage());
        }
    }
}

