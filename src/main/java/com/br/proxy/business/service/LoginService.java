package com.br.proxy.business.service;

import cn.hutool.crypto.SecureUtil;
import com.alibaba.cloud.ai.manus.config.ConfigService;
import com.alibaba.fastjson2.JSONObject;
import com.br.aurora.component.redis.RedisClientTemplate;
import com.br.aurora.context.UserContext;
import com.br.common.consts.AuthConst;
import com.br.common.util.CookieKit;
import com.br.erp.ehr.model.EmployeeBean;
import com.br.erp.ehr.service.EmployeeOnJobService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class LoginService {
    @Resource
    private EmployeeOnJobService employeeOnJobService;
    @Resource
    private RestTemplate restTemplate;
    @Resource
    private ConfigService configService;
    @Resource
    private RedisClientTemplate redisTemplateClient;
    @Resource
    private DingTalkService dingTalkService;

    public UserContext login(String code, HttpServletResponse response) {
        String userId = dingTalkService.getUserId(code);
        EmployeeBean employee = employeeOnJobService.getEmployeeByUsername(userId);
        if (employee == null) {
            log.error("调用 EHR 查询用户失败，username: {}", userId);
            throw new RuntimeException("调用 EHR 查询用户失败，username: " + userId);
        }
        UserContext userContext = new UserContext();
        BeanUtils.copyProperties(employee, userContext);
        userContext.setUserId(employee.getLoginName());
        userContext.setUserName(employee.getName());
        userContext.setUserEmail(employee.getEmailAddress());
        // userContext.setUserRole(employee.getRole());
        loginCookieAndCacheUser(userContext, response);
        return userContext;
    }

    private void loginCookieAndCacheUser(UserContext user, HttpServletResponse response) {
        log.info("loginCookieAndCacheUser, user={}", user);
        String originalCookieKey = AuthConst.PROJECT_CODE + user.getUserId() + RandomStringUtils.randomAlphabetic(10);
        log.info("loginCookieAndCacheUser, originalCookieKey={}", originalCookieKey);
        String key = SecureUtil.sha1(originalCookieKey);
        Integer sessionTimeoutSeconds = configService.getConfigValueInt("cookie.sessionTimeoutSeconds");
        // Cookie过期时间,浏览器打开有效
        CookieKit.setCookie(response, AuthConst.COOKIE_NAME, key, cookieDomainName(), sessionTimeoutSeconds);
        // session数据时间，比如固定的1小时，每次访问会刷新
        log.info("cache loginUser to redis,key={},timeout={},user={}", key, sessionTimeoutSeconds, user);
        // BrRedisClient redisClient = RedisUtils.getRedisClient();
        redisTemplateClient.setex(key, JSONObject.toJSONString(user), sessionTimeoutSeconds, TimeUnit.SECONDS);
    }

    private String cookieDomainName() {
        return configService.getConfigValue(AuthConst.COOKIE_DOMAIN_NAME);
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        String key = CookieKit.getCookieValue(request, AuthConst.COOKIE_NAME);
        // BrRedisClient redisClient = RedisUtils.getRedisClient();
        redisTemplateClient.del(key);
        CookieKit.clearCookie(response, AuthConst.COOKIE_NAME, this.cookieDomainName());
        log.info("This user has logged out.");
        // String logoutUrl = this.configBizQueryService.getConfigValue("logoutUrl");
        // return ResultUtils.success(logoutUrl);
    }
}
