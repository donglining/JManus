package com.br.proxy.business.service;

import cn.hutool.crypto.SecureUtil;
import com.alibaba.cloud.ai.manus.config.ConfigService;
import com.alibaba.fastjson.JSONObject;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class LoginService {
    @Resource
    private EmployeeOnJobService employeeOnJobService;
    @Resource
    private WebClient.Builder webClientBuilder;
    @Resource
    private ConfigService configService;
    @Resource
    private RedisClientTemplate redisTemplateClient;

    public UserContext login(String code, HttpServletResponse response) {
        String casDingTalkUrl = configService.getConfigValue("cas.dingTalk.url");
        String url = casDingTalkUrl + "?code=" + code;
        log.info("调用 CAS 获取用户信息，URL: {}, code: {}", url, code);
        
        // 使用 WebClient 替代 RestTemplate（支持代理配置）
        WebClient webClient = webClientBuilder.build();
        
        // 发送请求并获取响应（包含响应头）
        Mono<ResponseEntity<String>> responseMono = webClient.post()
                .uri(url)
                .retrieve()
                .toEntity(String.class);
        
        ResponseEntity<String> responseEntity = responseMono.block();
        
        if (responseEntity == null || !responseEntity.getStatusCode().is2xxSuccessful()) {
            log.error("调用 CAS 登录失败，status: {}, body: {}", 
                    responseEntity != null ? responseEntity.getStatusCode() : "null", 
                    responseEntity != null ? responseEntity.getBody() : "null");
            throw new RuntimeException("调用 CAS 登录失败，status: " + 
                    (responseEntity != null ? responseEntity.getStatusCode() : "null"));
        }
        
        log.info("CAS 返回状态码: {}", responseEntity.getStatusCode());

        // 获取响应头中的Cookie值
        String casCookieValue = null;
        List<String> setCookieHeaders = responseEntity.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (setCookieHeaders != null) {
            for (String setCookieHeader : setCookieHeaders) {
                if (setCookieHeader != null && setCookieHeader.startsWith("cas_cookie_key=")) {
                    String cookieValue = setCookieHeader.split("=", 2)[1].split(";")[0];
                    if (cookieValue != null && !cookieValue.isEmpty()) {
                        casCookieValue = cookieValue;
                        break;
                    }
                }
            }
        }
        log.info("CAS 返回的 cas_cookie_key 值: {}", casCookieValue);

        log.info("CAS 返回数据: {}", responseEntity.getBody());
        JSONObject responseBody = JSONObject.parseObject(responseEntity.getBody());
        Integer resultCode = responseBody.getInteger("code");
        if (resultCode != 0) {
            log.error("调用 CAS 登录失败，resultCode: {}, msg: {}", resultCode, responseBody.getString("msg"));
            throw new RuntimeException("调用 CAS 登录失败，resultCode: " + resultCode + ", msg: " + responseBody.getString("msg"));
        }
        String result = responseBody.getString("result");
        JSONObject jsonObject = JSONObject.parseObject(result);
        String username = jsonObject.getString("username");
        log.info("CAS 返回用户名: {}", username);

        EmployeeBean employee = employeeOnJobService.getEmployeeByUsername(username);
        if (employee == null) {
            log.error("调用 EHR 查询用户失败，username: {}", username);
            throw new RuntimeException("调用 EHR 查询用户失败，username: " + username);
        }
        UserContext userContext = new UserContext();
        BeanUtils.copyProperties(employee, userContext);
        userContext.setUserId(employee.getLoginName());
        userContext.setUserName(employee.getName());
        userContext.setUserEmail(employee.getEmailAddress());
        // userContext.setUserRole(employee.getRole());
        userContext.setCasCookie(casCookieValue);
        String auroraToken = loginCookieAndCacheUser(userContext, response);
        userContext.setAuroraToken(auroraToken);
        log.info("登录成功，{}", JSONObject.toJSONString(userContext));
        return userContext;
    }

    private String loginCookieAndCacheUser(UserContext user, HttpServletResponse response) {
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
        user.setAuroraToken(key);
        redisTemplateClient.setex(key, JSONObject.toJSONString(user), sessionTimeoutSeconds, TimeUnit.SECONDS);
        return key;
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
