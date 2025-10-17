package com.br.common.vo;

import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工具调用响应封装类
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResponseCallTool {
    private String toolId;
    private Map<String, Object> parameters;
    private String planId;
    
    public ResponseCallTool(String toolId, Map<String, Object> parameters) {
        this.toolId = toolId;
        this.parameters = parameters;
    }
}
