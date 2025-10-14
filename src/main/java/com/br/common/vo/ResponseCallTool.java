package com.br.common.vo;

import java.util.Map;

public class ResponseCallTool {
    private String toolId;
    private Map<String, Object> parameters;

    public ResponseCallTool() {
    }

    public ResponseCallTool(String toolId,Map<String, Object> parameters) {
        this.toolId = toolId;
        this.parameters = parameters;
    }

    public String getToolId() {
        return toolId;
    }

    public Map<String, Object> getParameters() {
        return parameters;
    }

    public void setToolId(String toolId) {
        this.toolId = toolId;
    }

    public void setParameters(Map<String, Object> parameters) {
        this.parameters = parameters;
    }
}
