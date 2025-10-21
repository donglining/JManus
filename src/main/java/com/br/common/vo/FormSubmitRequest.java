package com.br.common.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 表单提交请求封装类
 * 用于从Proxy层通过MQ传递到Aurora层
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FormSubmitRequest {
    /**
     * 计划ID
     */
    private String planId;
    
    /**
     * 表单数据 (key: 字段名, value: 字段值)
     */
    private Map<String, String> formData;
}

