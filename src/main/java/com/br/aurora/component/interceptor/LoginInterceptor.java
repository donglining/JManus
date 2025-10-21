package com.br.aurora.component.interceptor;

import com.alibaba.cloud.ai.manus.config.ConfigService;
import com.br.aurora.component.redis.RedisClientTemplate;
import com.br.aurora.context.UserContextHolder;
import com.br.aurora.service.UserInfoService;
import com.br.common.consts.AuthConst;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Slf4j
@Component
public class LoginInterceptor implements HandlerInterceptor {

    @Resource
    private ConfigService configService;
    @Resource
    private UserInfoService userInfoService;
    // @Resource
    // private ErpStringRedisTemplateClient redisTemplateClient;
    @Resource
    private RedisClientTemplate redisClientTemplate;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        UserContextHolder.setContext(null);
        boolean isAssignableFrom = handler.getClass().isAssignableFrom(HandlerMethod.class);
        if (!isAssignableFrom) {
            log.info("isAssignableFrom=false");
            return true;
        }
        // 检测是否有 @NoLogin 注解
        // HandlerMethod handlerMethod = (HandlerMethod) handler;
        // NoLogin methodAnnotation = handlerMethod.getMethod().getAnnotation(NoLogin.class);
        // NoLogin classAnnotation = handlerMethod.getMethod().getDeclaringClass().getAnnotation(NoLogin.class);
        // // 如果类上和调用的方法上有一处有该注解，就放行，否则就校验session中是否有该用户
        // if (classAnnotation != null || methodAnnotation != null) {
        //     // log.info("NewLoginInterceptor,url={}", request.getRequestURI());
        //     return true;
        // }
        // 从session中获取用户对象
        // 有访问，刷新过期时间
        Integer sessionTimeoutSeconds = configService.getConfigValueInt("cookie.sessionTimeoutSeconds");
        // String cookieDomainName=configQueryService.getConfigValue(AuthConst.COOKIE_DOMAIN_NAME);
        // BrRedisClient redisClient = RedisUtils.getRedisClient();
        UserContextHolder.initContext(request, redisClientTemplate, sessionTimeoutSeconds, AuthConst.COOKIE_NAME);
        // login
        return userInfoService.isLogin(response);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContextHolder.clear();
    }
}
