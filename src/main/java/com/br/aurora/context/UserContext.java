package com.br.aurora.context;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户上下文信息
 * 用于在提示词中注入个性化的用户信息
 * 基于 EHR 系统的员工信息结构
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserContext {
    
    // ========== 基础信息 ==========
    /**
     * 用户ID（CAS账号）
     */
    private String userId;
    
    /**
     * 用户姓名
     */
    private String userName;
    
    /**
     * 用户邮箱
     */
    private String userEmail;
    
    /**
     * 工号（带前缀）
     */
    private String jobNumber;
    
    /**
     * 工号（不带前缀）
     */
    private String code;
    
    // ========== 职位信息 ==========
    /**
     * 用户角色/职位
     */
    private String userRole;
    
    /**
     * 员工类型：1试用期 2正式员工 4劳务员工 5实习员工 6众联子公司员工
     */
    private Integer type;
    
    // ========== 部门信息 ==========
    /**
     * 所属部门（末级部门）
     */
    private String userDepartment;
    
    /**
     * 部门全路径（以/分隔）
     */
    private String wholeName;
    
    /**
     * 一级部门名称
     */
    private String firstDepOaName;
    
    /**
     * 二级部门名称
     */
    private String secondDepOaName;
    
    /**
     * 三级部门名称
     */
    private String thirdDepOaName;
    
    /**
     * 末级部门ID
     */
    private String basicDepOaId;
    
    /**
     * 部门层级
     */
    private Integer deptLevel;
    
    // ========== 上级信息 ==========
    /**
     * 直属上级CAS账号
     */
    private String superiorCasId;
    
    /**
     * 直属上级姓名
     */
    private String superiorName;
    
    // ========== 公司信息 ==========
    /**
     * 公司主体
     */
    private String curCompany;
    
    /**
     * 所属地区
     */
    private String base;
    
    /**
     * 国籍
     */
    private String nationality;
    
    // ========== 员工状态 ==========
    /**
     * 性别
     */
    private String gender;
    
    /**
     * 入职时间
     */
    private String entryTime;
    
    /**
     * 转正时间
     */
    private String positiveDate;
    
    /**
     * 离职状态：0-在职,1-离职,2-待离职
     */
    private Integer leaveStatus;
    
    /**
     * 离职时间
     */
    private String leaveTime;
    
    /**
     * 是否坐班：0否，1是
     */
    private Integer requiresAttendance;

    /**
     * Cas Cookie
     */
    private String casCookie;

    /**
     * aurora Token
     */
    private String auroraToken;

    /**
     * 额外的用户属性（可选）
     */
    private java.util.Map<String, Object> attributes;
    
    /**
     * 获取默认的用户上下文（当无法获取用户信息时使用）
     */
    public static UserContext getDefault(String userId) {
        return UserContext.builder()
                .userId(userId != null ? userId : "default-user")
                .userName("访客用户")
                .userRole("普通用户")
                .userDepartment("未分配")
                .userEmail("guest@company.com")
                .build();
    }
    
    /**
     * 获取员工类型描述
     */
    public String getTypeDesc() {
        if (type == null) return "未知";
        switch (type) {
            case 1: return "试用期";
            case 2: return "正式员工";
            case 4: return "劳务员工";
            case 5: return "实习员工";
            case 6: return "众联子公司员工";
            default: return "未知";
        }
    }
    
    /**
     * 获取离职状态描述
     */
    public String getLeaveStatusDesc() {
        if (leaveStatus == null) return "未知";
        switch (leaveStatus) {
            case 0: return "在职";
            case 1: return "离职";
            case 2: return "待离职";
            default: return "未知";
        }
    }

}

