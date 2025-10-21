package com.br.common.enums;


/**
 * code码枚举统一管理
 *
 */
public enum ResultEnums {
    /**
     * code码枚举统一管理
     */
    NO_LOGIN(10401, "未登录"),
    NO_PERMISSIONS(10403, "权限不足"),
    UNKNOWN_ERROR(500, "未知错误"),
    EXPORT_ERROR(500, "导出功能异常"),
    RELEASE_ERROR(500, "资源释放异常"),
    PARAM_ERROR(500, "传入参数错误"),
    HANDLER_ERROR(500, "无法获取操作者信息"),
    ALREADY_EXIST_ERROR(300, "同类报警早已存在,新建无效!"),
    SAVE_USER_ERROR(500, "用户已存在"),
    SUCCESS(0, "成功"),
    TOKEN_NO_PERMISSION(403, "权限不足，缺少token或token已失效"),
    LOGIN_FAIL_USER_DISABLE(1000, "用户已被禁用"),
    LOGIN_FAIL_NO_USER(1001, "用户或密码错误"),
    LOGIN_FAIL(1002, "用户或密码错误"),
    NONE_DATA(1003, "无数据"),
    PWD_USED(1004, "该密码已使用过,请更换!"),
    LOGIN_FAIL_OTHER(1005, "用户或密码错误或权限配置错误"),
    PWD_INVALID(1006, "密码复杂度不符合规范!"),
    PWD_ERROR(1007, "原密码错误，请重新输入!"),
    PWD_CODE_ERROR(1008, "code码错误"),
    PWD_CODE_INVALID(1009, "code码无效"),
    DATA_EXIST(1010, "数据已存在"),
    CAS_VALIDATE_FAILED(3002, "CAS认证失败"),
    NO_DATA(4004, "未查询到数据"),
    NO_PROJECT_PERMISSION(4001, "没有该项目权限"),
    PARAM_MISS(4002, "缺少参数"),
    NO_PROJECT(4005, "您还没有项目权限，可以通过系统申请"),
    PROJECT_AUTH_FAILED(5001, "项目授权失败!"),
    PROJECT_APPLY_EXIST(5002, "该项目已有申请单,请在我的申请查看"),
    PROJECT_TYPE_ERROR(5003, "项目类型错误"),
    USER_PROJECT_EXIST(6001, "用户已有该项目权限"),
    USER_UN_EXIST(6002, "用户不存在"),
    AUTH_FAILED(7001, "用户名或密码错误!"),
    AUTH_USER_LOCKED(7002, "用户账号已被锁定!"),
    CODE_RECEIVE_MAIL_ERROR(7003, "请输入公司邮件进行身份验证~"),
    DT_GET_USER_ERROR(7004, "获取钉钉用户失败!"),
    BIZ_ERROR(101, "业务异常"),
    UPLOAD_FAIL(100015, "文件上传失败"),
    EMAIL_MORE_THAN_ONE(4006, "查询邮箱数据存在重复数据，请联系对应产品经理处理"),
    ;

    private Integer code;
    private String message;

    ResultEnums(Integer code, String message) {
        this.code = code;
        this.message = message;
    }

    public Integer getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
