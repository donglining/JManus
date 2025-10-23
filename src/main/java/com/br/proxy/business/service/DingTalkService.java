package com.br.proxy.business.service;

import com.alibaba.cloud.ai.manus.config.ConfigService;
import com.alibaba.fastjson.JSONObject;
import com.br.aurora.component.redis.RedisClientTemplate;
import com.br.common.consts.AuthConst;
import com.br.common.dto.DingTalkConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class DingTalkService {

    @Resource
    private RedisClientTemplate redisTemplateClient;

    @Resource
    private ConfigService configService;

    @Resource
    private WebClient.Builder webClientBuilder;

    private DingTalkConfig dingTalkConfig;

    /**
     * 根据code获取钉钉当前登录用户信息
     *
     * @param code 认证code
     * @return 用户ID
     */
    public String getUserId(String code) {
        DingTalkConfig dingTalkConfig = configService.getConfigValueAsEntity("app.dingTalk.config", DingTalkConfig.class);
        this.dingTalkConfig = dingTalkConfig;
        if (dingTalkConfig == null) {
           log.error("钉钉配置为空");
            throw new RuntimeException("钉钉配置为空");
        }
        String accessToken = getAccessToken();
        String url = "https://oapi.dingtalk.com/topapi/v2/user/getuserinfo?access_token=" + accessToken;
        
        // 使用 WebClient 替代 RestTemplate（支持代理）
        WebClient webClient = webClientBuilder.build();
        Map<String, String> body = new HashMap<>();
        body.put("code", code);
        
        JSONObject response = webClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JSONObject.class)
                .block();
        
        log.info("获取钉钉用户信息: {}, code: {}", response, code);
        if (response != null && response.getInteger("errcode") == 0) {
            JSONObject result = response.getJSONObject("result");
            if (result != null) {
                return result.getString("userid");
            }
        } else {
            log.error("获取钉钉用户信息失败，errcode: {}, errmsg: {}", response != null ? response.getInteger("errcode") : null, response != null ? response.getString("errmsg") : null);
            throw new RuntimeException("获取钉钉用户信息失败");
        }
        return null;
    }

    private String getAccessToken() {
        String redisKey = AuthConst.DING_ACCESS_TOKEN + this.dingTalkConfig.getClientId();
        String accessToken = redisTemplateClient.get(redisKey);
        if (StringUtils.hasText(accessToken)) {
            return accessToken;
        } else {
            return setAccessToken();
        }
    }

    private String setAccessToken() {
        String url = "https://oapi.dingtalk.com/gettoken?appkey=" + this.dingTalkConfig.getClientId() + "&appsecret=" + this.dingTalkConfig.getClientSecret();
        
        // 使用 WebClient 替代 RestTemplate（支持代理）
        WebClient webClient = webClientBuilder.build();
        JSONObject response = webClient.get()
                .uri(url)
                .retrieve()
                .bodyToMono(JSONObject.class)
                .block();
        
        log.info("获取钉钉AccessToken: {}", response);
        String accessToken;
        if (response != null && response.getInteger("errcode") == 0) {
            accessToken = response.getString("access_token");
            Integer expireIn = response.getInteger("expire_in");
            String redisKey = AuthConst.DING_ACCESS_TOKEN + this.dingTalkConfig.getClientId();
            redisTemplateClient.setex(redisKey, accessToken, expireIn != null ? expireIn - 200 : 7000, TimeUnit.SECONDS);
            log.info("钉钉AccessToken缓存成功，过期时间: {}秒", expireIn);
        } else {
            log.error("获取钉钉AccessToken失败，errcode: {}, errmsg: {}", response != null ? response.getInteger("errcode") : null, response != null ? response.getString("errmsg") : null);
            throw new RuntimeException("获取钉钉AccessToken失败");
        }
        return accessToken;
    }
}
