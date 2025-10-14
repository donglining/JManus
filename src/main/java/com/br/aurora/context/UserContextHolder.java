package com.br.aurora.context;

/**
 * 用户上下文持有者
 * 使用 ThreadLocal 存储当前线程的用户上下文信息
 * 类似 Spring Security 的 SecurityContextHolder
 */
public class UserContextHolder {
    
    private static final ThreadLocal<UserContext> contextHolder = new ThreadLocal<>();
    
    /**
     * 设置当前线程的用户上下文
     * @param context 用户上下文
     */
    public static void setContext(UserContext context) {
        contextHolder.set(context);
    }
    
    /**
     * 获取当前线程的用户上下文
     * @return 用户上下文，如果不存在则返回 null
     */
    public static UserContext getContext() {
        return contextHolder.get();
    }
    
    /**
     * 清除当前线程的用户上下文
     * 重要：请求结束后必须调用此方法，避免内存泄漏
     */
    public static void clear() {
        contextHolder.remove();
    }
    
    /**
     * 检查当前线程是否有用户上下文
     * @return true 如果存在用户上下文
     */
    public static boolean hasContext() {
        return contextHolder.get() != null;
    }
}

